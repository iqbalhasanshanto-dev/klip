package dev.klip.android.data

import android.content.ClipData
import android.content.ClipDescription
import android.content.Context
import android.net.Uri

object ClipboardFilter {
    private val ALLOWED_MIME_TYPES = setOf(
        ClipDescription.MIMETYPE_TEXT_PLAIN,
        ClipDescription.MIMETYPE_TEXT_URILIST,
        ClipDescription.MIMETYPE_TEXT_HTML,
    )

    fun extractImageUri(context: Context, clipData: ClipData?): Uri? {
        if (clipData == null || clipData.itemCount == 0) return null
        val item = clipData.getItemAt(0)
        val uri = item.uri ?: return null
        val description = clipData.description
        for (i in 0 until description.mimeTypeCount) {
            if (description.getMimeType(i).lowercase().startsWith("image/")) {
                return uri
            }
        }
        val resolvedType = runCatching { context.contentResolver.getType(uri) }.getOrNull()?.lowercase()
        if (resolvedType != null && resolvedType.startsWith("image/")) {
            return uri
        }
        val uriStr = uri.toString().lowercase()
        if (uriStr.contains("screenshot") || uriStr.contains("/images/")) {
            return uri
        }
        return null
    }

    /**
     * Extracts plain text or URL content from [clipData].
     * Strictly ignores images, screenshots, and binary blobs so they never overwrite text history.
     */
    fun extractPlainText(clipData: ClipData?): String? {
        if (clipData == null || clipData.itemCount == 0) return null
        val description = clipData.description

        // Reject any clip containing image or binary media MIME types
        for (i in 0 until description.mimeTypeCount) {
            val mime = description.getMimeType(i).lowercase()
            if (mime.startsWith("image/") ||
                mime.startsWith("video/") ||
                mime.startsWith("audio/") ||
                (mime.startsWith("application/") && mime != "application/octet-stream" && !hasAllowedTextMime(description))
            ) {
                return null
            }
        }

        if (!hasAllowedTextMime(description)) {
            return null
        }

        val item = clipData.getItemAt(0)
        val rawText = when {
            !item.text.isNullOrBlank() -> item.text.toString()
            item.uri != null && description.hasMimeType(ClipDescription.MIMETYPE_TEXT_URILIST) -> {
                val uriStr = item.uri.toString()
                if (uriStr.startsWith("http://", ignoreCase = true) ||
                    uriStr.startsWith("https://", ignoreCase = true)
                ) {
                    uriStr
                } else {
                    null
                }
            }
            else -> null
        }

        return rawText?.takeIf { it.isNotBlank() }
    }

    private fun hasAllowedTextMime(description: ClipDescription): Boolean {
        for (i in 0 until description.mimeTypeCount) {
            if (description.getMimeType(i).lowercase() in ALLOWED_MIME_TYPES) {
                return true
            }
        }
        return false
    }
}
