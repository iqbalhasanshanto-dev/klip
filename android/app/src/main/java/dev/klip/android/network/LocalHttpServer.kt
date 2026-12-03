package dev.klip.android.network

import dev.klip.android.data.ClipboardHistoryStore
import dev.klip.android.data.KlipSettings
import dev.klip.android.protocol.ClipEntry
import dev.klip.android.protocol.CryptoAuth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedWriter
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class LocalHttpServer(
    private val store: ClipboardHistoryStore,
    private val settingsProvider: () -> KlipSettings,
    private val onRemoteClipReceived: (ClipEntry) -> Unit,
    private val scope: CoroutineScope,
) {
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    private val sseSubscribers = CopyOnWriteArrayList<LinkedBlockingQueue<String>>()
    private val pollSignal = Object()

    fun start() {
        if (acceptJob != null) return
        acceptJob = scope.launch(Dispatchers.IO) {
            try {
                val server = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(PORT))
                }
                serverSocket = server
                while (isActive && !server.isClosed) {
                    val client = server.accept()
                    launch(Dispatchers.IO) { handleClient(client) }
                }
            } catch (_: Exception) {
            }
        }
    }

    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        sseSubscribers.clear()
    }

    fun notifyLocalClip(entry: ClipEntry) {
        val ssePayload = "event: clip\ndata: ${entry.toJson()}\n\n"
        for (queue in sseSubscribers) {
            queue.offer(ssePayload)
        }
        synchronized(pollSignal) {
            pollSignal.notifyAll()
        }
    }

    private fun handleClient(socket: Socket) {
        try {
            socket.soTimeout = 30_000
            val input = BufferedInputStream(socket.getInputStream())
            val requestLine = readLine(input) ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) {
                sendJson(socket, 400, "Bad Request", JSONObject().put("error", "bad_request").toString())
                return
            }
            val method = parts[0].uppercase()
            val fullTarget = parts[1]
            val qIdx = fullTarget.indexOf('?')
            val path = if (qIdx >= 0) fullTarget.substring(0, qIdx) else fullTarget
            val query = if (qIdx >= 0) parseQuery(fullTarget.substring(qIdx + 1)) else emptyMap()

            val headers = HashMap<String, String>()
            while (true) {
                val line = readLine(input) ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
                }
            }

            val settings = settingsProvider()
            val providedToken = headers["x-klip-token"]
            if (!CryptoAuth.verifyHttpToken(settings.sharedToken, providedToken)) {
                sendJson(socket, 401, "Unauthorized", JSONObject().put("error", "unauthorized").toString())
                return
            }

            when {
                method == "GET" && path == "/v1/health" -> {
                    val body = JSONObject().apply {
                        put("v", 1)
                        put("deviceId", settings.deviceId)
                        put("deviceName", settings.deviceName)
                        put("platform", "android")
                        put("status", "ok")
                    }.toString()
                    sendJson(socket, 200, "OK", body)
                }

                method == "GET" && path == "/v1/clips" -> {
                    val since = query["since"]?.toLongOrNull() ?: 0L
                    val clips = store.getClipsSince(since)
                    val body = JSONObject().put("clips", ClipEntry.listToJsonArray(clips)).toString()
                    sendJson(socket, 200, "OK", body)
                }

                method == "POST" && path == "/v1/clips" -> {
                    val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
                    if (contentLength <= 0 || contentLength > MAX_BODY_BYTES) {
                        sendJson(socket, 400, "Bad Request", JSONObject().put("error", "invalid_body").toString())
                        return
                    }
                    val bodyBytes = ByteArray(contentLength)
                    var offset = 0
                    while (offset < contentLength) {
                        val read = input.read(bodyBytes, offset, contentLength - offset)
                        if (read < 0) break
                        offset += read
                    }
                    val rawBody = String(bodyBytes, 0, offset, StandardCharsets.UTF_8)
                    val entry = ClipEntry.fromJson(JSONObject(rawBody))
                    if (entry == null || entry.expectedHash() != entry.hash.lowercase()) {
                        sendJson(socket, 400, "Bad Request", JSONObject().put("error", "invalid_clip").toString())
                        return
                    }

                    if (entry.isImage && !settings.syncImagesEnabled) {
                        sendJson(socket, 200, "OK", JSONObject().put("accepted", false).put("deduplicated", false).toString())
                        return
                    }

                    store.markReceivedRemote(entry.hash)
                    val result = store.upsertClip(
                        text = entry.text,
                        sourceDevice = entry.sourceDevice,
                        createdAt = entry.createdAt,
                        id = entry.id,
                        contentType = entry.contentType,
                        imageBase64 = entry.imageBase64,
                    )
                    if (!result.expired) {
                        onRemoteClipReceived(result.entry ?: entry)
                    }
                    val resp = JSONObject().apply {
                        put("accepted", true)
                        put("deduplicated", result.deduplicated)
                    }.toString()
                    sendJson(socket, 200, "OK", resp)
                }

                method == "GET" && path == "/v1/events" -> {
                    if (query["mode"] == "poll") {
                        val since = query["since"]?.toLongOrNull() ?: 0L
                        handleLongPoll(socket, since)
                    } else {
                        handleSse(socket)
                    }
                }

                else -> {
                    sendJson(socket, 404, "Not Found", JSONObject().put("error", "not_found").toString())
                }
            }
        } catch (_: Exception) {
        } finally {
            try {
                socket.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun handleLongPoll(socket: Socket, since: Long) {
        var clips = store.getClipsSince(since)
        if (clips.isEmpty()) {
            synchronized(pollSignal) {
                try {
                    pollSignal.wait(25_000L)
                } catch (_: InterruptedException) {
                }
            }
            clips = store.getClipsSince(since)
        }
        val body = JSONObject().put("clips", ClipEntry.listToJsonArray(clips)).toString()
        sendJson(socket, 200, "OK", body)
    }

    private fun handleSse(socket: Socket) {
        socket.soTimeout = 0
        val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))
        writer.write(
            "HTTP/1.1 200 OK\r\n" +
                "Content-Type: text/event-stream\r\n" +
                "Cache-Control: no-cache\r\n" +
                "Connection: keep-alive\r\n\r\n"
        )
        writer.flush()

        val queue = LinkedBlockingQueue<String>()
        sseSubscribers.add(queue)
        try {
            while (!socket.isClosed) {
                val event = queue.poll(10, TimeUnit.SECONDS) ?: "event: ping\ndata: {}\n\n"
                writer.write(event)
                writer.flush()
            }
        } catch (_: Exception) {
        } finally {
            sseSubscribers.remove(queue)
        }
    }

    private fun sendJson(socket: Socket, code: Int, reason: String, body: String) {
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        val header = "HTTP/1.1 $code $reason\r\n" +
            "Content-Type: application/json; charset=utf-8\r\n" +
            "Content-Length: ${bytes.size}\r\n" +
            "Connection: close\r\n\r\n"
        val out = socket.getOutputStream()
        out.write(header.toByteArray(StandardCharsets.UTF_8))
        out.write(bytes)
        out.flush()
    }

    private fun readLine(input: BufferedInputStream): String? {
        val sb = StringBuilder()
        var b = input.read()
        if (b == -1) return null
        while (b != -1) {
            if (b == '\n'.code) break
            if (b != '\r'.code) sb.append(b.toChar())
            b = input.read()
        }
        return sb.toString()
    }

    private fun parseQuery(queryStr: String): Map<String, String> {
        val map = HashMap<String, String>()
        for (pair in queryStr.split("&")) {
            val idx = pair.indexOf('=')
            if (idx > 0) {
                map[pair.substring(0, idx)] = pair.substring(idx + 1)
            }
        }
        return map
    }

    companion object {
        const val PORT = 5050
        private const val MAX_BODY_BYTES = 8 * 1024 * 1024 // 8 MB cap (supports ~5 MB base64 images)
    }
}
