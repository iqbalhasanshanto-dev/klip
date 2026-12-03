package dev.klip.android.data

import dev.klip.android.protocol.ClipEntry
import dev.klip.android.protocol.CryptoAuth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import java.io.File
import java.util.UUID

data class UpsertResult(
    val entry: ClipEntry?,
    val deduplicated: Boolean,
    val expired: Boolean = false,
)

class ClipboardHistoryStore(
    private val storageFile: File? = null,
) {
    private val lock = Any()
    private val entriesList = mutableListOf<ClipEntry>()
    private val _entries = MutableStateFlow<List<ClipEntry>>(emptyList())
    val entries: StateFlow<List<ClipEntry>> = _entries.asStateFlow()

    @Volatile
    var lastReceivedRemoteHash: String? = null
        private set

    init {
        loadFromDisk()
    }

    fun markReceivedRemote(hash: String) {
        lastReceivedRemoteHash = hash.lowercase()
    }

    fun shouldIgnoreLocalClipboardHash(hash: String): Boolean {
        return lastReceivedRemoteHash != null && lastReceivedRemoteHash == hash.lowercase()
    }

    fun clearRemoteSuppressionIfDifferent(hash: String) {
        if (lastReceivedRemoteHash != null && lastReceivedRemoteHash != hash.lowercase()) {
            lastReceivedRemoteHash = null
        }
    }

    /**
     * Purges any entry older than 8 hours (28,800,000 ms).
     * Returns true if any entries were removed.
     */
    fun purgeExpired(nowMs: Long = System.currentTimeMillis()): Boolean {
        synchronized(lock) {
            val changed = entriesList.removeAll { (nowMs - it.createdAt) > RETENTION_MS }
            if (changed) {
                publishAndPersistLocked()
            }
            return changed
        }
    }

    /**
     * Inserts or deduplicates a clip entry by SHA-256 hash within the 8-hour rolling window.
     * If an identical hash exists, updates its timestamp & sourceDevice and bumps it to the top.
     */
    fun upsertClip(
        text: String,
        sourceDevice: String,
        createdAt: Long = System.currentTimeMillis(),
        id: String = UUID.randomUUID().toString(),
        nowMs: Long = System.currentTimeMillis(),
        contentType: String = "text",
        imageBase64: String? = null,
    ): UpsertResult {
        val isImage = contentType == "image" && !imageBase64.isNullOrBlank()
        if (!isImage && text.isBlank()) {
            return UpsertResult(entry = null, deduplicated = false)
        }
        if ((nowMs - createdAt) > RETENTION_MS) {
            purgeExpired(nowMs)
            return UpsertResult(entry = null, deduplicated = false, expired = true)
        }

        val hash = if (isImage && imageBase64 != null) {
            CryptoAuth.sha256Hex(imageBase64)
        } else {
            CryptoAuth.sha256Hex(text)
        }
        synchronized(lock) {
            entriesList.removeAll { (nowMs - it.createdAt) > RETENTION_MS }

            val existingIndex = entriesList.indexOfFirst { it.hash == hash }
            val resultEntry: ClipEntry
            val deduplicated: Boolean

            if (existingIndex >= 0) {
                val existing = entriesList.removeAt(existingIndex)
                val bumpedTimestamp = maxOf(existing.createdAt, createdAt)
                resultEntry = existing.copy(
                    sourceDevice = if (createdAt >= existing.createdAt) sourceDevice else existing.sourceDevice,
                    createdAt = bumpedTimestamp,
                )
                deduplicated = true
            } else {
                resultEntry = ClipEntry(
                    id = id,
                    text = if (isImage) text.ifBlank { "Image" } else text,
                    hash = hash,
                    sourceDevice = sourceDevice,
                    createdAt = createdAt,
                    contentType = if (isImage) "image" else "text",
                    imageBase64 = if (isImage) imageBase64 else null,
                )
                deduplicated = false
            }

            entriesList.add(resultEntry)
            entriesList.sortByDescending { it.createdAt }
            publishAndPersistLocked()
            return UpsertResult(entry = resultEntry, deduplicated = deduplicated)
        }
    }

    fun bumpEntryToTop(
        entry: ClipEntry,
        newSourceDevice: String,
        nowMs: Long = System.currentTimeMillis(),
    ): ClipEntry {
        val result = upsertClip(
            text = entry.text,
            sourceDevice = newSourceDevice,
            createdAt = nowMs,
            id = entry.id,
            nowMs = nowMs,
            contentType = entry.contentType,
            imageBase64 = entry.imageBase64,
        )
        return result.entry ?: entry.copy(sourceDevice = newSourceDevice, createdAt = nowMs)
    }

    fun getClipsSince(
        sinceMs: Long,
        nowMs: Long = System.currentTimeMillis(),
    ): List<ClipEntry> {
        synchronized(lock) {
            val changed = entriesList.removeAll { (nowMs - it.createdAt) > RETENTION_MS }
            if (changed) {
                publishAndPersistLocked()
            }
            return entriesList.filter { it.createdAt > sinceMs }.sortedByDescending { it.createdAt }
        }
    }

    fun clearAll() {
        synchronized(lock) {
            entriesList.clear()
            publishAndPersistLocked()
        }
    }

    private fun publishAndPersistLocked() {
        val snapshot = entriesList.toList()
        _entries.value = snapshot
        saveToDiskLocked(snapshot)
    }

    private fun loadFromDisk() {
        val file = storageFile ?: return
        if (!file.exists()) return
        synchronized(lock) {
            try {
                val raw = file.readText()
                if (raw.isBlank()) return
                val parsed = ClipEntry.listFromJsonArray(JSONArray(raw))
                val now = System.currentTimeMillis()
                entriesList.clear()
                entriesList.addAll(parsed.filter { (now - it.createdAt) <= RETENTION_MS })
                entriesList.sortByDescending { it.createdAt }
                _entries.value = entriesList.toList()
            } catch (_: Exception) {
                entriesList.clear()
                _entries.value = emptyList()
            }
        }
    }

    private fun saveToDiskLocked(snapshot: List<ClipEntry>) {
        val file = storageFile ?: return
        try {
            val parent = file.parentFile
            if (parent != null && !parent.exists()) {
                parent.mkdirs()
            }
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(ClipEntry.listToJsonArray(snapshot).toString())
            if (!tmp.renameTo(file)) {
                file.writeText(ClipEntry.listToJsonArray(snapshot).toString())
                tmp.delete()
            }
        } catch (_: Exception) {
            // Ignore disk write failure; in-memory state remains valid
        }
    }

    companion object {
        const val RETENTION_MS = 28_800_000L // 8 hours
    }
}
