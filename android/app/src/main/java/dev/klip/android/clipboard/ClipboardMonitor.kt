package dev.klip.android.clipboard

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import dev.klip.android.data.ClipboardFilter
import dev.klip.android.data.ClipboardHistoryStore
import dev.klip.android.data.KlipSettings
import dev.klip.android.protocol.ClipEntry
import dev.klip.android.protocol.CryptoAuth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.InputStreamReader

class ClipboardMonitor(
    private val context: Context,
    private val store: ClipboardHistoryStore,
    private val settingsProvider: () -> KlipSettings,
    private val onLocalClipCaptured: (ClipEntry) -> Unit,
    private val scope: CoroutineScope,
) {
    private val clipboardManager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var logcatJob: Job? = null
    private var started = false

    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener {
        captureCurrentClipboard()
    }

    fun start() {
        if (started) return
        started = true
        mainHandler.post {
            clipboardManager.addPrimaryClipChangedListener(clipListener)
        }
        startLogcatWatcherIfPermitted()
    }

    fun stop() {
        if (!started) return
        started = false
        mainHandler.post {
            clipboardManager.removePrimaryClipChangedListener(clipListener)
        }
        logcatJob?.cancel()
        logcatJob = null
    }

    fun hasReadLogsPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_LOGS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * Reads the current OS clipboard if permitted by Android and captures plain text/URLs.
     * Returns true if a new or deduplicated clip was captured, false if blocked/empty/ignored.
     */
    fun captureCurrentClipboard(): Boolean {
        val settings = settingsProvider()
        if (!settings.autoSyncEnabled) return false

        val clipData = try {
            clipboardManager.primaryClip
        } catch (_: SecurityException) {
            null
        }
        val text = ClipboardFilter.extractPlainText(clipData) ?: return false
        val hash = CryptoAuth.sha256Hex(text)

        if (store.shouldIgnoreLocalClipboardHash(hash)) {
            return false
        }
        store.clearRemoteSuppressionIfDifferent(hash)

        val result = store.upsertClip(
            text = text,
            sourceDevice = settings.deviceName,
        )
        val entry = result.entry ?: return false
        onLocalClipCaptured(entry)
        return true
    }

    /**
     * Writes an incoming remote clip to the local Android clipboard while arming loop prevention.
     */
    fun writeRemoteClipToClipboard(entry: ClipEntry) {
        if (!settingsProvider().autoSyncEnabled) return
        store.markReceivedRemote(entry.hash)
        mainHandler.post {
            try {
                clipboardManager.setPrimaryClip(ClipData.newPlainText("Klip", entry.text))
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Copies a history entry to the local clipboard on user tap, bumps its timestamp, and syncs it.
     */
    fun copyEntryToClipboardAndSync(entry: ClipEntry) {
        val settings = settingsProvider()
        val bumped = store.bumpEntryToTop(entry, settings.deviceName)
        store.markReceivedRemote(bumped.hash)
        mainHandler.post {
            try {
                clipboardManager.setPrimaryClip(ClipData.newPlainText("Klip", bumped.text))
            } catch (_: Exception) {
            }
        }
        onLocalClipCaptured(bumped)
    }

    fun captureManualText(text: String): ClipEntry? {
        val clean = text.trim()
        if (clean.isEmpty()) return null
        val settings = settingsProvider()
        val result = store.upsertClip(
            text = clean,
            sourceDevice = settings.deviceName,
        )
        val entry = result.entry ?: return null
        store.markReceivedRemote(entry.hash)
        mainHandler.post {
            try {
                clipboardManager.setPrimaryClip(ClipData.newPlainText("Klip", entry.text))
            } catch (_: Exception) {
            }
        }
        onLocalClipCaptured(entry)
        return entry
    }

    fun refreshLogcatWatcher() {
        if (started && logcatJob == null && hasReadLogsPermission()) {
            startLogcatWatcherIfPermitted()
        }
    }

    private fun startLogcatWatcherIfPermitted() {
        if (!hasReadLogsPermission() || logcatJob != null) return
        logcatJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                var process: Process? = null
                try {
                    process = ProcessBuilder(
                        "logcat",
                        "-T", "1",
                        "-v", "brief",
                        "ClipboardService:D",
                        "SemClipboard:D",
                        "*:S",
                    ).redirectErrorStream(true).start()

                    val reader = BufferedReader(InputStreamReader(process.inputStream))
                    while (isActive) {
                        val line = reader.readLine() ?: break
                        if (line.contains("setPrimaryClip", ignoreCase = true) ||
                            line.contains("SemClipboard", ignoreCase = true)
                        ) {
                            delay(120L)
                            captureCurrentClipboard()
                        }
                    }
                } catch (_: Exception) {
                } finally {
                    process?.destroy()
                }
                delay(3_000L)
            }
        }
    }
}
