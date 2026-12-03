package dev.klip.android.data

import android.content.Context
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

data class KlipSettings(
    val deviceId: String,
    val deviceName: String,
    val sharedToken: String,
    val staticPeerIp: String,
    val autoSyncEnabled: Boolean,
    val syncImagesEnabled: Boolean,
)

class KlipPreferences(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<KlipSettings> = _settings.asStateFlow()

    private fun loadSettings(): KlipSettings {
        var deviceId = prefs.getString(KEY_DEVICE_ID, null)
        if (deviceId.isNullOrBlank()) {
            deviceId = UUID.randomUUID().toString()
            prefs.edit().putString(KEY_DEVICE_ID, deviceId).apply()
        }
        val defaultName = if (Build.MODEL.contains("S24", ignoreCase = true)) {
            "Galaxy S24 Ultra"
        } else {
            Build.MODEL.ifBlank { "Android" }
        }
        return KlipSettings(
            deviceId = deviceId,
            deviceName = prefs.getString(KEY_DEVICE_NAME, defaultName) ?: defaultName,
            sharedToken = prefs.getString(KEY_SHARED_TOKEN, DEFAULT_TOKEN) ?: DEFAULT_TOKEN,
            staticPeerIp = prefs.getString(KEY_STATIC_PEER_IP, "") ?: "",
            autoSyncEnabled = prefs.getBoolean(KEY_AUTO_SYNC, true),
            syncImagesEnabled = prefs.getBoolean(KEY_SYNC_IMAGES, true),
        )
    }

    fun updateSharedToken(token: String) {
        val clean = token.trim().ifEmpty { DEFAULT_TOKEN }
        prefs.edit().putString(KEY_SHARED_TOKEN, clean).apply()
        _settings.value = _settings.value.copy(sharedToken = clean)
    }

    fun updateDeviceName(name: String) {
        val clean = name.trim().ifEmpty { "Galaxy S24 Ultra" }
        prefs.edit().putString(KEY_DEVICE_NAME, clean).apply()
        _settings.value = _settings.value.copy(deviceName = clean)
    }

    fun updateStaticPeerIp(ip: String) {
        val clean = ip.trim()
        prefs.edit().putString(KEY_STATIC_PEER_IP, clean).apply()
        _settings.value = _settings.value.copy(staticPeerIp = clean)
    }

    fun updateAutoSyncEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_SYNC, enabled).apply()
        _settings.value = _settings.value.copy(autoSyncEnabled = enabled)
    }

    fun updateSyncImagesEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SYNC_IMAGES, enabled).apply()
        _settings.value = _settings.value.copy(syncImagesEnabled = enabled)
    }

    companion object {
        private const val PREFS_NAME = "klip_prefs"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_DEVICE_NAME = "device_name"
        private const val KEY_SHARED_TOKEN = "shared_token"
        private const val KEY_STATIC_PEER_IP = "static_peer_ip"
        private const val KEY_AUTO_SYNC = "auto_sync"
        private const val KEY_SYNC_IMAGES = "sync_images"
        const val DEFAULT_TOKEN = "klip-local-sync"
    }
}
