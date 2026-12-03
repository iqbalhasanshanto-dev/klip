package dev.klip.android.clipboard

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Base64
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import dev.klip.android.BuildConfig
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
import java.io.ByteArrayOutputStream
import java.io.File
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
     * Reads the current OS clipboard if permitted by Android and captures plain text, URLs, or images.
     * Returns true if a new or deduplicated clip was captured, false if blocked/empty/ignored.
     */
    fun captureCurrentClipboard(): Boolean {
        val settings = settingsProvider()
        if (!settings.autoSyncEnabled) return false

        val clipData = try {
            clipboardManager.primaryClip
        } catch (_: SecurityException) {
            null
        } ?: return false

        val text = ClipboardFilter.extractPlainText(clipData)
        if (text != null) {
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

        if (settings.syncImagesEnabled) {
            val imageUri = ClipboardFilter.extractImageUri(context, clipData)
            if (imageUri != null) {
                return captureImageUriInternal(imageUri, settings.deviceName, writeBackToClipboard = false)
            }
        }
        return false
    }

    fun captureSharedImage(uri: Uri): ClipEntry? {
        val settings = settingsProvider()
        if (!settings.syncImagesEnabled) return null
        val b64 = encodeCompressedImageBase64(uri) ?: return null
        val hash = CryptoAuth.sha256Hex(b64)
        store.markReceivedRemote(hash)
        val result = store.upsertClip(
            text = "Image",
            sourceDevice = settings.deviceName,
            contentType = "image",
            imageBase64 = b64,
        )
        val entry = result.entry ?: return null
        onLocalClipCaptured(entry)
        return entry
    }

    private fun captureImageUriInternal(
        uri: Uri,
        sourceDevice: String,
        writeBackToClipboard: Boolean,
    ): Boolean {
        val b64 = encodeCompressedImageBase64(uri) ?: return false
        val hash = CryptoAuth.sha256Hex(b64)
        if (store.shouldIgnoreLocalClipboardHash(hash)) {
            return false
        }
        store.clearRemoteSuppressionIfDifferent(hash)
        val result = store.upsertClip(
            text = "Image",
            sourceDevice = sourceDevice,
            contentType = "image",
            imageBase64 = b64,
        )
        val entry = result.entry ?: return false
        if (writeBackToClipboard) {
            writeEntryToLocalClipboard(entry)
        }
        onLocalClipCaptured(entry)
        return true
    }

    /**
     * Writes an incoming remote clip (text or image) to the local Android clipboard while arming loop prevention.
     */
    fun writeRemoteClipToClipboard(entry: ClipEntry) {
        val settings = settingsProvider()
        if (!settings.autoSyncEnabled) return
        if (entry.isImage && !settings.syncImagesEnabled) return
        store.markReceivedRemote(entry.hash)
        writeEntryToLocalClipboard(entry)
    }

    /**
     * Copies a history entry to the local clipboard on user tap, bumps its timestamp, and syncs it.
     */
    fun copyEntryToClipboardAndSync(entry: ClipEntry) {
        val settings = settingsProvider()
        val bumped = store.bumpEntryToTop(entry, settings.deviceName)
        store.markReceivedRemote(bumped.hash)
        writeEntryToLocalClipboard(bumped)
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
        writeEntryToLocalClipboard(entry)
        onLocalClipCaptured(entry)
        return entry
    }

    fun refreshLogcatWatcher() {
        if (started && logcatJob == null && hasReadLogsPermission()) {
            startLogcatWatcherIfPermitted()
        }
    }

    private fun writeEntryToLocalClipboard(entry: ClipEntry) {
        if (entry.isImage && !entry.imageBase64.isNullOrBlank()) {
            val clipUri = saveImageAndGetContentUri(entry.hash, entry.imageBase64)
            if (clipUri != null) {
                mainHandler.post {
                    try {
                        clipboardManager.setPrimaryClip(ClipData.newUri(context.contentResolver, "Klip", clipUri))
                    } catch (_: Exception) {
                    }
                }
            }
            return
        }
        mainHandler.post {
            try {
                clipboardManager.setPrimaryClip(ClipData.newPlainText("Klip", entry.text))
            } catch (_: Exception) {
            }
        }
    }

    private fun saveImageAndGetContentUri(hash: String, base64Data: String): Uri? {
        return try {
            val bytes = Base64.decode(base64Data, Base64.DEFAULT)
            val clipsDir = File(context.cacheDir, "clips").apply { mkdirs() }
            val imageFile = File(clipsDir, "$hash.png")
            if (!imageFile.exists()) {
                imageFile.writeBytes(bytes)
            }
            FileProvider.getUriForFile(
                context,
                "${BuildConfig.APPLICATION_ID}.fileprovider",
                imageFile,
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun encodeCompressedImageBase64(uri: Uri): String? {
        return try {
            val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            } ?: return null

            val bitmap = downscaleIfNeeded(decoded, MAX_IMAGE_DIMENSION)
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            var bytes = out.toByteArray()
            if (bytes.size > MAX_IMAGE_BYTES) {
                var quality = 85
                while (quality >= 50) {
                    out.reset()
                    bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
                    bytes = out.toByteArray()
                    if (bytes.size <= MAX_IMAGE_BYTES) break
                    quality -= 15
                }
            }
            if (bitmap !== decoded) {
                bitmap.recycle()
            }
            decoded.recycle()
            if (bytes.size > MAX_IMAGE_BYTES) return null
            Base64.encodeToString(bytes, Base64.NO_WRAP)
        } catch (_: Exception) {
            null
        }
    }

    private fun downscaleIfNeeded(src: Bitmap, maxDim: Int): Bitmap {
        val w = src.width
        val h = src.height
        if (w <= maxDim && h <= maxDim) return src
        val ratio = minOf(maxDim.toFloat() / w.toFloat(), maxDim.toFloat() / h.toFloat())
        val newW = (w * ratio).toInt().coerceAtLeast(1)
        val newH = (h * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, newW, newH, true)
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
                    ).redirectErrorStream(true).start()

                    val reader = BufferedReader(InputStreamReader(process.inputStream))
                    while (isActive) {
                        val line = reader.readLine() ?: break
                        if (line.contains("ClipboardService", ignoreCase = true) ||
                            line.contains("SemClipboard", ignoreCase = true) ||
                            line.contains("ClipboardEx", ignoreCase = true) ||
                            line.contains("onPrimaryClipChanged", ignoreCase = true) ||
                            line.contains("setPrimaryClip", ignoreCase = true)
                        ) {
                            delay(150L)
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

    companion object {
        private const val MAX_IMAGE_BYTES = 2 * 1024 * 1024
        private const val MAX_IMAGE_DIMENSION = 1600
    }
}
