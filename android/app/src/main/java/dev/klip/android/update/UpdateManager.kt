package dev.klip.android.update

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import dev.klip.android.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class AndroidReleaseInfo(
    val version: String,
    val tagName: String,
    val notes: String,
    val downloadUrl: String,
    val htmlUrl: String,
)

class UpdateManager(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _availableRelease = MutableStateFlow<AndroidReleaseInfo?>(null)
    val availableRelease: StateFlow<AndroidReleaseInfo?> = _availableRelease.asStateFlow()

    private val _isChecking = MutableStateFlow(false)
    val isChecking: StateFlow<Boolean> = _isChecking.asStateFlow()

    private val _downloadProgress = MutableStateFlow<Float?>(null)
    val downloadProgress: StateFlow<Float?> = _downloadProgress.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    val currentVersion: String
        get() = normalizeVersion(BuildConfig.VERSION_NAME)

    fun checkIfNeeded() {
        val nowMs = System.currentTimeMillis()
        val lastMs = prefs.getLong(KEY_LAST_CHECK_MS, 0L)
        if (lastMs == 0L || (nowMs - lastMs) >= CHECK_INTERVAL_MS) {
            checkForUpdates(manual = false)
        }
    }

    fun checkForUpdates(manual: Boolean) {
        if (_isChecking.value) return
        _isChecking.value = true
        if (manual) _statusMessage.value = null

        scope.launch(Dispatchers.IO) {
            try {
                var apiStatus: Int? = null
                var apiError: Exception? = null
                var conn: HttpURLConnection? = null

                try {
                    conn = (URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 8_000
                        readTimeout = 8_000
                        setRequestProperty("Accept", "application/vnd.github+json")
                        setRequestProperty("User-Agent", "Klip-Android/$currentVersion")
                    }
                    val code = conn.responseCode
                    if (code == 200) {
                        val body = conn.inputStream.bufferedReader().use { it.readText() }
                        val json = JSONObject(body)
                        val tagName = json.optString("tag_name", "")
                        val latestVersion = normalizeVersion(tagName)
                        val assets = json.optJSONArray("assets")
                        var apkUrl: String? = null
                        if (assets != null) {
                            for (i in 0 until assets.length()) {
                                val asset = assets.optJSONObject(i) ?: continue
                                if (asset.optString("name") == "Klip-android.apk") {
                                    apkUrl = asset.optString("browser_download_url")
                                    break
                                }
                            }
                        }
                        val htmlUrl = json.optString(
                            "html_url",
                            "https://github.com/iqbalhasanshanto-dev/klip/releases/tag/$tagName",
                        )
                        val downloadUrl = apkUrl
                            ?: "https://github.com/iqbalhasanshanto-dev/klip/releases/download/$tagName/Klip-android.apk"
                        applyFetchedRelease(
                            AndroidReleaseInfo(
                                version = latestVersion,
                                tagName = tagName,
                                notes = json.optString("body", "").trim(),
                                downloadUrl = downloadUrl,
                                htmlUrl = htmlUrl,
                            ),
                            manual = manual,
                        )
                        return@launch
                    } else {
                        apiStatus = code
                    }
                } catch (e: Exception) {
                    apiError = e
                } finally {
                    conn?.disconnect()
                }

                // Fallback: follow https://github.com/.../releases/latest redirect (no API rate limit)
                var webConn: HttpURLConnection? = null
                try {
                    webConn = (URL(LATEST_RELEASE_WEB).openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = true
                        connectTimeout = 8_000
                        readTimeout = 8_000
                        setRequestProperty("Accept", "text/html")
                        setRequestProperty("User-Agent", "Klip-Android/$currentVersion")
                    }
                    val webCode = webConn.responseCode
                    webConn.inputStream?.close()
                    val finalPath = webConn.url?.path ?: ""
                    val tagName = extractTagFromPath(finalPath)
                    if (webCode in 200..299 && tagName != null) {
                        applyFetchedRelease(
                            AndroidReleaseInfo(
                                version = normalizeVersion(tagName),
                                tagName = tagName,
                                notes = "",
                                downloadUrl = "https://github.com/iqbalhasanshanto-dev/klip/releases/download/$tagName/Klip-android.apk",
                                htmlUrl = "https://github.com/iqbalhasanshanto-dev/klip/releases/tag/$tagName",
                            ),
                            manual = manual,
                        )
                        return@launch
                    } else if (manual) {
                        _statusMessage.value = "Update check failed (API: ${apiStatus ?: apiError?.message ?: "err"}, Web: HTTP $webCode)."
                    }
                } catch (e: Exception) {
                    if (manual) {
                        _statusMessage.value = "Update check failed: ${e.message ?: apiError?.message ?: "network error"}"
                    }
                } finally {
                    webConn?.disconnect()
                }
            } finally {
                _isChecking.value = false
            }
        }
    }

    private fun applyFetchedRelease(release: AndroidReleaseInfo, manual: Boolean) {
        prefs.edit().putLong(KEY_LAST_CHECK_MS, System.currentTimeMillis()).apply()

        if (!isNewerVersion(release.version, currentVersion)) {
            _availableRelease.value = null
            if (manual) _statusMessage.value = "You're up to date (v$currentVersion)."
            return
        }

        val skipped = prefs.getString(KEY_SKIPPED_VERSION, null)
        if (!manual && skipped == release.version) {
            return
        }

        _availableRelease.value = release
        _statusMessage.value = null
    }

    private fun extractTagFromPath(path: String): String? {
        val marker = "/releases/tag/"
        val idx = path.indexOf(marker)
        if (idx < 0) return null
        return path.substring(idx + marker.length).trim('/').takeIf { it.isNotEmpty() }
    }

    fun skipAvailableVersion() {
        val release = _availableRelease.value ?: return
        prefs.edit().putString(KEY_SKIPPED_VERSION, release.version).apply()
        _availableRelease.value = null
    }

    fun downloadAndInstallUpdate() {
        val release = _availableRelease.value ?: return
        if (_downloadProgress.value != null) return

        if (!release.downloadUrl.endsWith(".apk", ignoreCase = true)) {
            val browserIntent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(release.htmlUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(browserIntent)
            return
        }

        _downloadProgress.value = 0f
        _statusMessage.value = "Downloading Klip v${release.version}..."

        scope.launch(Dispatchers.IO) {
            var conn: HttpURLConnection? = null
            try {
                val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
                val apkFile = File(updatesDir, "Klip-android.apk")
                if (apkFile.exists()) apkFile.delete()

                conn = (URL(release.downloadUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 10_000
                    readTimeout = 20_000
                    setRequestProperty("User-Agent", "Klip-Android/$currentVersion")
                }
                if (conn.responseCode !in 200..299) {
                    _statusMessage.value = "Download failed (HTTP ${conn.responseCode})."
                    return@launch
                }

                val totalBytes = conn.contentLengthLong
                var downloaded = 0L
                val buffer = ByteArray(16 * 1024)

                conn.inputStream.use { input ->
                    FileOutputStream(apkFile).use { output ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            if (totalBytes > 0) {
                                _downloadProgress.value = (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                            }
                        }
                        output.flush()
                    }
                }

                val uri = FileProvider.getUriForFile(
                    context,
                    "${BuildConfig.APPLICATION_ID}.fileprovider",
                    apkFile,
                )
                val installIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                _availableRelease.value = null
                _statusMessage.value = "Launching installer for v${release.version}..."
                context.startActivity(installIntent)
            } catch (e: Exception) {
                _statusMessage.value = "Install failed: ${e.message ?: "error"}"
            } finally {
                conn?.disconnect()
                _downloadProgress.value = null
            }
        }
    }

    companion object {
        private const val LATEST_RELEASE_API = "https://api.github.com/repos/iqbalhasanshanto-dev/klip/releases/latest"
        private const val LATEST_RELEASE_WEB = "https://github.com/iqbalhasanshanto-dev/klip/releases/latest"
        private const val CHECK_INTERVAL_MS = 12L * 60L * 60L * 1000L // 12 hours
        private const val PREFS_NAME = "klip_update_prefs"
        private const val KEY_SKIPPED_VERSION = "skipped_version"
        private const val KEY_LAST_CHECK_MS = "last_check_ms"

        fun normalizeVersion(raw: String): String {
            return raw.trim().removePrefix("v").removePrefix("V")
        }

        fun isNewerVersion(latest: String, current: String): Boolean {
            val lParts = normalizeVersion(latest).split(".").map { it.toIntOrNull() ?: 0 }
            val cParts = normalizeVersion(current).split(".").map { it.toIntOrNull() ?: 0 }
            val maxLen = maxOf(lParts.size, cParts.size)
            for (i in 0 until maxLen) {
                val l = lParts.getOrElse(i) { 0 }
                val c = cParts.getOrElse(i) { 0 }
                if (l != c) return l > c
            }
            return false
        }
    }
}
