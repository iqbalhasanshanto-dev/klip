package dev.klip.android.network

data class DiscoveredPeer(
    val deviceId: String,
    val deviceName: String,
    val platform: String,
    val ipAddress: String,
    val httpPort: Int,
    val lastSeenMs: Long,
    val isStaticOverride: Boolean = false,
) {
    val baseUrl: String
        get() = "http://$ipAddress:$httpPort"

    fun isOnline(nowMs: Long = System.currentTimeMillis()): Boolean {
        return (nowMs - lastSeenMs) <= OFFLINE_TIMEOUT_MS
    }

    companion object {
        const val OFFLINE_TIMEOUT_MS = 15_000L
    }
}
