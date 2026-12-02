package dev.klip.android.network

import android.content.Context
import android.net.wifi.WifiManager
import dev.klip.android.data.KlipSettings
import dev.klip.android.protocol.CryptoAuth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap

class UdpDiscoveryManager(
    context: Context,
    private val settingsProvider: () -> KlipSettings,
    private val scope: CoroutineScope,
) {
    private val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private var multicastLock: WifiManager.MulticastLock? = null

    private val peerMap = ConcurrentHashMap<String, DiscoveredPeer>()
    private val _peers = MutableStateFlow<List<DiscoveredPeer>>(emptyList())
    val peers: StateFlow<List<DiscoveredPeer>> = _peers.asStateFlow()

    private var broadcastJob: Job? = null
    private var listenJob: Job? = null
    private var pruneJob: Job? = null
    private var listenSocket: DatagramSocket? = null

    fun start() {
        if (broadcastJob != null) return
        acquireMulticastLock()

        listenJob = scope.launch(Dispatchers.IO) { runListener() }
        broadcastJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                sendAnnounce()
                delay(ANNOUNCE_INTERVAL_MS)
            }
        }
        pruneJob = scope.launch(Dispatchers.Default) {
            while (isActive) {
                publishPeers()
                delay(3_000L)
            }
        }
    }

    fun stop() {
        broadcastJob?.cancel()
        broadcastJob = null
        listenJob?.cancel()
        listenJob = null
        pruneJob?.cancel()
        pruneJob = null
        try {
            listenSocket?.close()
        } catch (_: Exception) {
        }
        listenSocket = null
        releaseMulticastLock()
    }

    private fun acquireMulticastLock() {
        try {
            if (multicastLock == null) {
                multicastLock = wifiManager?.createMulticastLock("klip_udp_discovery")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (multicastLock?.isHeld == false) {
                multicastLock?.acquire()
            }
        } catch (_: Exception) {
        }
    }

    private fun releaseMulticastLock() {
        try {
            if (multicastLock?.isHeld == true) {
                multicastLock?.release()
            }
        } catch (_: Exception) {
        }
    }

    private fun sendAnnounce() {
        val settings = settingsProvider()
        val now = System.currentTimeMillis()
        val proof = CryptoAuth.buildTokenProof(settings.sharedToken, settings.deviceId, now)
        val payload = JSONObject().apply {
            put("v", 1)
            put("type", "announce")
            put("deviceId", settings.deviceId)
            put("deviceName", settings.deviceName)
            put("platform", "android")
            put("httpPort", HTTP_PORT)
            put("timestampMs", now)
            put("tokenProof", proof)
        }.toString().toByteArray(StandardCharsets.UTF_8)

        try {
            DatagramSocket().use { socket ->
                socket.broadcast = true
                val targets = collectBroadcastAddresses()
                for (addr in targets) {
                    try {
                        val packet = DatagramPacket(payload, payload.size, addr, DISCOVERY_PORT)
                        socket.send(packet)
                    } catch (_: Exception) {
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun collectBroadcastAddresses(): List<InetAddress> {
        val addresses = linkedSetOf<InetAddress>()
        try {
            addresses.add(InetAddress.getByName("255.255.255.255"))
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return addresses.toList()
            while (interfaces.hasMoreElements()) {
                val nif = interfaces.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                for (ifa in nif.interfaceAddresses) {
                    val broadcast = ifa.broadcast
                    if (broadcast is Inet4Address) {
                        addresses.add(broadcast)
                    }
                }
            }
        } catch (_: Exception) {
        }
        return addresses.toList()
    }

    private fun runListener() {
        val buffer = ByteArray(4096)
        try {
            val socket = DatagramSocket(null).apply {
                reuseAddress = true
                broadcast = true
                bind(InetSocketAddress(DISCOVERY_PORT))
            }
            listenSocket = socket

            while (!socket.isClosed) {
                val packet = DatagramPacket(buffer, buffer.size)
                socket.receive(packet)
                val ip = packet.address?.hostAddress ?: continue
                val text = String(packet.data, 0, packet.length, StandardCharsets.UTF_8)
                handleAnnouncement(text, ip)
            }
        } catch (_: Exception) {
            // Socket closed or interrupted
        }
    }

    private fun handleAnnouncement(rawJson: String, senderIp: String) {
        try {
            val json = JSONObject(rawJson)
            if (json.optInt("v", 0) != 1 || json.optString("type") != "announce") return
            val deviceId = json.optString("deviceId", "").trim()
            val deviceName = json.optString("deviceName", "").trim()
            val platform = json.optString("platform", "unknown").trim()
            val httpPort = json.optInt("httpPort", HTTP_PORT)
            val timestampMs = json.optLong("timestampMs", 0L)
            val tokenProof = json.optString("tokenProof", "")

            val settings = settingsProvider()
            if (deviceId.isEmpty() || deviceId == settings.deviceId || deviceName.isEmpty()) return

            val now = System.currentTimeMillis()
            if (!CryptoAuth.verifyTokenProof(settings.sharedToken, deviceId, timestampMs, tokenProof, now)) {
                return
            }

            peerMap[deviceId] = DiscoveredPeer(
                deviceId = deviceId,
                deviceName = deviceName,
                platform = platform,
                ipAddress = senderIp,
                httpPort = httpPort,
                lastSeenMs = now,
            )
            publishPeers()
        } catch (_: Exception) {
        }
    }

    private fun publishPeers() {
        val now = System.currentTimeMillis()
        _peers.value = peerMap.values
            .sortedByDescending { it.lastSeenMs }
            .filter { (now - it.lastSeenMs) <= STALE_RETENTION_MS }
    }

    companion object {
        const val DISCOVERY_PORT = 5051
        const val HTTP_PORT = 5050
        const val ANNOUNCE_INTERVAL_MS = 5_000L
        private const val STALE_RETENTION_MS = 120_000L
    }
}
