package dev.klip.android.protocol

import org.json.JSONArray
import org.json.JSONObject

enum class ClipKind {
    TEXT,
    LINK,
    COLOR,
    IMAGE,
}

data class ClipEntry(
    val id: String,
    val text: String,
    val hash: String,
    val sourceDevice: String,
    val createdAt: Long,
    val contentType: String = "text",
    val imageBase64: String? = null,
) {
    val isImage: Boolean
        get() = contentType == "image" && !imageBase64.isNullOrBlank()

    val kind: ClipKind
        get() = if (isImage) ClipKind.IMAGE else classify(text)

    fun expectedHash(): String {
        return if (isImage && imageBase64 != null) {
            CryptoAuth.sha256Hex(imageBase64)
        } else {
            CryptoAuth.sha256Hex(text)
        }
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("text", text)
        put("hash", hash)
        put("sourceDevice", sourceDevice)
        put("createdAt", createdAt)
        put("contentType", contentType)
        if (!imageBase64.isNullOrBlank()) {
            put("imageBase64", imageBase64)
        }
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
            val contentType = json.optString("contentType", "text").ifBlank { "text" }
            val imageBase64 = json.optString("imageBase64", "").ifBlank { null }
            if (id.isEmpty() || hash.length != 64 || sourceDevice.isEmpty() || createdAt <= 0L) {
                return null
            }
            if (contentType == "image") {
                if (imageBase64.isNullOrBlank()) return null
            } else if (text.isBlank()) {
                return null
            }
            return ClipEntry(
                id = id,
                text = text.ifBlank { "Image" },
                hash = hash,
                sourceDevice = sourceDevice,
                createdAt = createdAt,
                contentType = contentType,
                imageBase64 = imageBase64,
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
