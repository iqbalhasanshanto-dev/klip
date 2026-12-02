package dev.klip.android.protocol

import org.json.JSONArray
import org.json.JSONObject

enum class ClipKind {
    TEXT,
    LINK,
    COLOR,
}

data class ClipEntry(
    val id: String,
    val text: String,
    val hash: String,
    val sourceDevice: String,
    val createdAt: Long,
) {
    val kind: ClipKind
        get() = classify(text)

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("text", text)
        put("hash", hash)
        put("sourceDevice", sourceDevice)
        put("createdAt", createdAt)
    }

    companion object {
        private val HEX_COLOR_REGEX = Regex("^#(?:[0-9a-fA-F]{3}|[0-9a-fA-F]{6}|[0-9a-fA-F]{8})$")

        fun classify(text: String): ClipKind {
            val trimmed = text.trim()
            if (trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true)
            ) {
                return ClipKind.LINK
            }
            if (HEX_COLOR_REGEX.matches(trimmed)) {
                return ClipKind.COLOR
            }
            return ClipKind.TEXT
        }

        fun fromJson(json: JSONObject): ClipEntry? {
            val id = json.optString("id", "").trim()
            val text = json.optString("text", "")
            val hash = json.optString("hash", "").trim().lowercase()
            val sourceDevice = json.optString("sourceDevice", "").trim()
            val createdAt = json.optLong("createdAt", -1L)
            if (id.isEmpty() || text.isBlank() || hash.length != 64 || sourceDevice.isEmpty() || createdAt <= 0L) {
                return null
            }
            return ClipEntry(
                id = id,
                text = text,
                hash = hash,
                sourceDevice = sourceDevice,
                createdAt = createdAt,
            )
        }

        fun listToJsonArray(entries: List<ClipEntry>): JSONArray = JSONArray().apply {
            entries.forEach { put(it.toJson()) }
        }

        fun listFromJsonArray(array: JSONArray): List<ClipEntry> {
            val result = ArrayList<ClipEntry>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                fromJson(obj)?.let { result.add(it) }
            }
            return result
        }
    }
}
