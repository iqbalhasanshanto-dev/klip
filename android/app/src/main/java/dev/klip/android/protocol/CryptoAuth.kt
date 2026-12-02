package dev.klip.android.protocol

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.abs

object CryptoAuth {
    const val MAX_CLOCK_SKEW_MS = 60_000L

    fun sha256Hex(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest(text.toByteArray(StandardCharsets.UTF_8))
        return bytes.toHexString()
    }

    fun hmacSha256Hex(secret: String, message: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        val keySpec = SecretKeySpec(secret.toByteArray(StandardCharsets.UTF_8), "HmacSHA256")
        mac.init(keySpec)
        val bytes = mac.doFinal(message.toByteArray(StandardCharsets.UTF_8))
        return bytes.toHexString()
    }

    fun buildTokenProof(sharedToken: String, deviceId: String, timestampMs: Long): String {
        return hmacSha256Hex(sharedToken, "$deviceId:$timestampMs")
    }

    fun verifyTokenProof(
        sharedToken: String,
        deviceId: String,
        timestampMs: Long,
        proof: String,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        if (sharedToken.isBlank() || deviceId.isBlank() || proof.isBlank()) return false
        if (abs(nowMs - timestampMs) > MAX_CLOCK_SKEW_MS) return false
        val expected = buildTokenProof(sharedToken, deviceId, timestampMs)
        return constantTimeEquals(expected, proof.lowercase())
    }

    fun verifyHttpToken(expectedToken: String, providedToken: String?): Boolean {
        if (expectedToken.isBlank() || providedToken.isNullOrBlank()) return false
        return constantTimeEquals(expectedToken, providedToken.trim())
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        val aBytes = a.toByteArray(StandardCharsets.UTF_8)
        val bBytes = b.toByteArray(StandardCharsets.UTF_8)
        return MessageDigest.isEqual(aBytes, bBytes)
    }

    private fun ByteArray.toHexString(): String {
        val hexChars = CharArray(size * 2)
        val digits = "0123456789abcdef"
        for (i in indices) {
            val v = this[i].toInt() and 0xFF
            hexChars[i * 2] = digits[v ushr 4]
            hexChars[i * 2 + 1] = digits[v and 0x0F]
        }
        return String(hexChars)
    }
}
