package dev.klip.android

import dev.klip.android.data.ClipboardHistoryStore
import dev.klip.android.protocol.ClipEntry
import dev.klip.android.protocol.ClipKind
import dev.klip.android.protocol.CryptoAuth
import dev.klip.android.update.UpdateManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolAndStoreTest {

    @Test
    fun `sha256 and hmac tokenProof verification`() {
        val hash = CryptoAuth.sha256Hex("hello klip")
        assertEquals(64, hash.length)
        assertEquals(hash, CryptoAuth.sha256Hex("hello klip"))

        val token = "my-secret-token"
        val deviceId = "device-123"
        val now = 1_764_695_283_000L
        val proof = CryptoAuth.buildTokenProof(token, deviceId, now)

        assertTrue(CryptoAuth.verifyTokenProof(token, deviceId, now, proof, now + 5_000L))
        assertFalse(CryptoAuth.verifyTokenProof("wrong-token", deviceId, now, proof, now + 5_000L))
        assertFalse(CryptoAuth.verifyTokenProof(token, deviceId, now, proof, now + 61_000L))
        assertTrue(CryptoAuth.verifyHttpToken(token, "my-secret-token"))
        assertFalse(CryptoAuth.verifyHttpToken(token, "wrong"))
    }

    @Test
    fun `deduplication bumps timestamp instead of inserting duplicate`() {
        val store = ClipboardHistoryStore()
        val t1 = 1_000_000_000L
        val t2 = t1 + 60_000L

        val first = store.upsertClip("https://example.com", "MacBook Pro", createdAt = t1, nowMs = t1)
        assertFalse(first.deduplicated)
        store.upsertClip("second item", "S24 Ultra", createdAt = t1 + 10_000L, nowMs = t1 + 10_000L)

        val bumped = store.upsertClip("https://example.com", "S24 Ultra", createdAt = t2, nowMs = t2)
        assertTrue(bumped.deduplicated)

        val entries = store.entries.value
        assertEquals(2, entries.size)
        assertEquals("https://example.com", entries.first().text)
        assertEquals("S24 Ultra", entries.first().sourceDevice)
        assertEquals(t2, entries.first().createdAt)
        assertEquals(ClipKind.LINK, entries.first().kind)
    }

    @Test
    fun `8 hour rolling retention purges expired entries`() {
        val store = ClipboardHistoryStore()
        val base = 2_000_000_000L
        val expiredTime = base - ClipboardHistoryStore.RETENTION_MS - 1L
        val validTime = base - ClipboardHistoryStore.RETENTION_MS + 1_000L

        store.upsertClip("old clip", "MacBook Pro", createdAt = expiredTime, nowMs = expiredTime)
        store.upsertClip("fresh clip", "S24 Ultra", createdAt = validTime, nowMs = validTime)

        val purged = store.purgeExpired(nowMs = base)
        assertTrue(purged)
        assertEquals(1, store.entries.value.size)
        assertEquals("fresh clip", store.entries.value.first().text)
    }

    @Test
    fun `loop prevention ignores lastReceivedRemoteHash`() {
        val store = ClipboardHistoryStore()
        val hash = CryptoAuth.sha256Hex("from mac")
        store.markReceivedRemote(hash)

        assertTrue(store.shouldIgnoreLocalClipboardHash(hash))
        assertFalse(store.shouldIgnoreLocalClipboardHash(CryptoAuth.sha256Hex("new local")))

        store.clearRemoteSuppressionIfDifferent(CryptoAuth.sha256Hex("new local"))
        assertFalse(store.shouldIgnoreLocalClipboardHash(hash))
    }

    @Test
    fun `clipEntry classifies colors and serializes cleanly`() {
        val colorHash = CryptoAuth.sha256Hex("#A9E9CC")
        val entry = ClipEntry(
            id = "id-1",
            text = "#A9E9CC",
            hash = colorHash,
            sourceDevice = "MacBook Pro",
            createdAt = 1_764_695_283_000L,
        )
        assertEquals(ClipKind.COLOR, entry.kind)
        val roundTrip = ClipEntry.fromJson(entry.toJson())
        assertNotNull(roundTrip)
        assertEquals(entry, roundTrip)
    }

    @Test
    fun `semver comparison handles v-prefix and patch bumps`() {
        assertTrue(UpdateManager.isNewerVersion("v1.0.1", "1.0.0"))
        assertTrue(UpdateManager.isNewerVersion("1.2.0", "1.1.9"))
        assertFalse(UpdateManager.isNewerVersion("v1.0.0", "1.0.0"))
        assertFalse(UpdateManager.isNewerVersion("0.9.9", "1.0.0"))
    }
}
