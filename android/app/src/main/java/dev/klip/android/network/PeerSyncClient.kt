package dev.klip.android.network

import dev.klip.android.data.ClipboardHistoryStore
import dev.klip.android.data.KlipSettings
import dev.klip.android.protocol.ClipEntry
import dev.klip.android.protocol.CryptoAuth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap

class PeerSyncClient(
    private val store: ClipboardHistoryStore,
    private val settingsFlow: StateFlow<KlipSettings>,
    private val discoveredPeersFlow: StateFlow<List<DiscoveredPeer>>,
    private val onRemoteClipReceived: (ClipEntry) -> Unit,
    private val scope: CoroutineScope,
) {
    private val activeStreamJobs = ConcurrentHashMap<String, Job>()
    private val activeTargets = ConcurrentHashMap<String, DiscoveredPeer>()

    private val _connectedPeerNames = MutableStateFlow<List<String>>(emptyList())
    val connectedPeerNames: StateFlow<List<String>> = _connectedPeerNames.asStateFlow()

    private val _lastSyncMs = MutableStateFlow<Long?>(null)
    val lastSyncMs: StateFlow<Long?> = _lastSyncMs.asStateFlow()

    private var watchJob: Job? = null

    @Volatile
    private var lastCatchUpSinceMs: Long = 0L

    fun start() {
        if (watchJob != null) return
        watchJob = scope.launch(Dispatchers.IO) {
            combine(discoveredPeersFlow, settingsFlow) { discovered, settings ->
                buildTargetList(discovered, settings)
            }.collect { targets ->
                reconcileTargets(targets)
            }
        }
    }

    fun stop() {
        watchJob?.cancel()
        watchJob = null
        activeStreamJobs.values.forEach { it.cancel() }
        activeStreamJobs.clear()
        activeTargets.clear()
        _connectedPeerNames.value = emptyList()
    }

    fun pushClipToPeers(entry: ClipEntry) {
        val settings = settingsFlow.value
        if (!settings.autoSyncEnabled) return
        val targets = activeTargets.values.toList()
        if (targets.isEmpty()) return

        scope.launch(Dispatchers.IO) {
            for (peer in targets) {
                postClip(peer.baseUrl, settings.sharedToken, entry)
            }
        }
    }

    private fun buildTargetList(
        discovered: List<DiscoveredPeer>,
        settings: KlipSettings,
    ): List<DiscoveredPeer> {
        val now = System.currentTimeMillis()
        val result = linkedMapOf<String, DiscoveredPeer>()
        for (peer in discovered) {
            if (peer.isOnline(now)) {
                result[peer.baseUrl] = peer
            }
        }
        val override = parseStaticOverride(settings.staticPeerIp)
        if (override != null && !result.containsKey(override.baseUrl)) {
            result[override.baseUrl] = override
        }
        return result.values.toList()
    }

    private fun parseStaticOverride(raw: String): DiscoveredPeer? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val host: String
        val port: Int
        val colon = trimmed.lastIndexOf(':')
        if (colon > 0 && colon < trimmed.length - 1) {
            host = trimmed.substring(0, colon)
            port = trimmed.substring(colon + 1).toIntOrNull() ?: LocalHttpServer.PORT
        } else {
            host = trimmed
            port = LocalHttpServer.PORT
        }
        return DiscoveredPeer(
            deviceId = "static-$host",
            deviceName = "Mac ($host)",
            platform = "macos",
            ipAddress = host,
            httpPort = port,
            lastSeenMs = System.currentTimeMillis(),
            isStaticOverride = true,
        )
    }

    private fun reconcileTargets(targets: List<DiscoveredPeer>) {
        val desiredUrls = targets.map { it.baseUrl }.toSet()

        for (url in activeStreamJobs.keys.toList()) {
            if (url !in desiredUrls) {
                activeStreamJobs.remove(url)?.cancel()
                activeTargets.remove(url)
            }
        }

        for (peer in targets) {
            activeTargets[peer.baseUrl] = peer
            if (!activeStreamJobs.containsKey(peer.baseUrl)) {
                activeStreamJobs[peer.baseUrl] = scope.launch(Dispatchers.IO) {
                    runPeerLoop(peer.baseUrl)
                }
            }
        }
        updateConnectedNames()
    }

    private suspend fun runPeerLoop(baseUrl: String) {
        while (scope.isActive && activeTargets.containsKey(baseUrl)) {
            val settings = settingsFlow.value
            try {
                // 1. Verify health & get peer name
                val peerName = fetchHealth(baseUrl, settings.sharedToken)
                if (peerName != null) {
                    activeTargets[baseUrl]?.let { existing ->
                        activeTargets[baseUrl] = existing.copy(deviceName = peerName, lastSeenMs = System.currentTimeMillis())
                    }
                    updateConnectedNames()

                    // 2. Catch up missed clips since last sync
                    catchUpClips(baseUrl, settings.sharedToken)

                    // 3. Stream real-time SSE events (blocking until disconnect)
                    streamSse(baseUrl, settings.sharedToken)
                }
            } catch (_: Exception) {
            }
            delay(3_000L)
        }
    }

    private fun fetchHealth(baseUrl: String, token: String): String? {
        val conn = (URL("$baseUrl/v1/health").openConnection() as HttpURLConnection).apply {
            connectTimeout = 4_000
            readTimeout = 4_000
            setRequestProperty("X-Klip-Token", token)
        }
        return try {
            if (conn.responseCode != 200) return null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            json.optString("deviceName", "").ifBlank { null }
        } finally {
            conn.disconnect()
        }
    }

    private fun catchUpClips(baseUrl: String, token: String) {
        val since = maxOf(lastCatchUpSinceMs, System.currentTimeMillis() - ClipboardHistoryStore.RETENTION_MS)
        val conn = (URL("$baseUrl/v1/clips?since=$since").openConnection() as HttpURLConnection).apply {
            connectTimeout = 5_000
            readTimeout = 5_000
            setRequestProperty("X-Klip-Token", token)
        }
        try {
            if (conn.responseCode != 200) return
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val array = JSONObject(body).optJSONArray("clips") ?: return
            val clips = ClipEntry.listFromJsonArray(array).sortedBy { it.createdAt }
            for (clip in clips) {
                ingestRemoteClip(clip)
            }
            // Push any local clips we have back to the peer
            for (local in store.getClipsSince(since)) {
                postClip(baseUrl, token, local)
            }
            lastCatchUpSinceMs = System.currentTimeMillis()
        } finally {
            conn.disconnect()
        }
    }

    private fun streamSse(baseUrl: String, token: String) {
        val conn = (URL("$baseUrl/v1/events").openConnection() as HttpURLConnection).apply {
            connectTimeout = 5_000
            readTimeout = 25_000
            setRequestProperty("Accept", "text/event-stream")
            setRequestProperty("X-Klip-Token", token)
        }
        try {
            if (conn.responseCode != 200) return
            val reader = BufferedReader(InputStreamReader(conn.inputStream, StandardCharsets.UTF_8))
            var currentEvent = ""
            val dataBuilder = StringBuilder()

            while (true) {
                val line = reader.readLine() ?: break
                when {
                    line.startsWith("event:") -> currentEvent = line.removePrefix("event:").trim()
                    line.startsWith("data:") -> {
                        if (dataBuilder.isNotEmpty()) dataBuilder.append('\n')
                        dataBuilder.append(line.removePrefix("data:").trim())
                    }
                    line.isEmpty() -> {
                        if (currentEvent == "clip" && dataBuilder.isNotEmpty()) {
                            val entry = ClipEntry.fromJson(JSONObject(dataBuilder.toString()))
                            if (entry != null) ingestRemoteClip(entry)
                        }
                        currentEvent = ""
                        dataBuilder.clear()
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun ingestRemoteClip(entry: ClipEntry) {
        if (entry.expectedHash() != entry.hash.lowercase()) return
        if (entry.isImage && !settingsFlow.value.syncImagesEnabled) return
        val latestLocalCreatedAt = store.entries.value.firstOrNull()?.createdAt ?: 0L
        val result = store.upsertClip(
            text = entry.text,
            sourceDevice = entry.sourceDevice,
            createdAt = entry.createdAt,
            id = entry.id,
            contentType = entry.contentType,
            imageBase64 = entry.imageBase64,
        )
        if (!result.expired) {
            if (entry.createdAt >= latestLocalCreatedAt) {
                store.markReceivedRemote(entry.hash)
                onRemoteClipReceived(result.entry ?: entry)
            }
            _lastSyncMs.value = System.currentTimeMillis()
        }
    }

    private fun postClip(baseUrl: String, token: String, entry: ClipEntry) {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL("$baseUrl/v1/clips").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 4_000
                readTimeout = 4_000
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("X-Klip-Token", token)
            }
            OutputStreamWriter(conn.outputStream, StandardCharsets.UTF_8).use { writer ->
                writer.write(entry.toJson().toString())
                writer.flush()
            }
            if (conn.responseCode in 200..299) {
                _lastSyncMs.value = System.currentTimeMillis()
            }
        } catch (_: Exception) {
        } finally {
            conn?.disconnect()
        }
    }

    private fun updateConnectedNames() {
        _connectedPeerNames.value = activeTargets.values.map { it.deviceName }.distinct()
    }
}
