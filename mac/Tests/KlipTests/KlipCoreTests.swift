import XCTest
@testable import Klip

@MainActor
final class KlipCoreTests: XCTestCase {
    func testEightHourPurgeDeletesExpiredEntries() {
        let store = ClipboardHistoryStore(retentionMs: 28_800_000, storageURL: nil)
        let now: Int64 = 1_764_700_000_000

        let fresh = ClipEntry(text: "fresh item", sourceDevice: "Mac", createdAt: now - 10_000)
        let expired = ClipEntry(text: "old item", sourceDevice: "Mac", createdAt: now - 28_800_001)

        store.upsert(fresh, nowMs: now)
        store.upsert(expired, nowMs: now)

        XCTAssertEqual(store.entries.count, 1)
        XCTAssertEqual(store.entries.first?.text, "fresh item")
    }

    func testDeduplicationBumpsTimestampInsteadOfDuplicating() {
        let store = ClipboardHistoryStore(retentionMs: 28_800_000, storageURL: nil)
        let t1: Int64 = 1_764_700_000_000
        let t2: Int64 = t1 + 5_000
        let t3: Int64 = t1 + 10_000

        let first = ClipEntry(text: "https://github.com", sourceDevice: "MacBook", createdAt: t1)
        let other = ClipEntry(text: "second clip", sourceDevice: "MacBook", createdAt: t2)
        let duplicate = ClipEntry(text: "https://github.com", sourceDevice: "S24 Ultra", createdAt: t3)

        store.upsert(first, nowMs: t1)
        store.upsert(other, nowMs: t2)
        let result = store.upsert(duplicate, nowMs: t3)

        XCTAssertTrue(result.deduplicated)
        XCTAssertEqual(store.entries.count, 2)
        XCTAssertEqual(store.entries.first?.text, "https://github.com")
        XCTAssertEqual(store.entries.first?.sourceDevice, "S24 Ultra")
        XCTAssertEqual(store.entries.first?.createdAt, t3)
    }

    func testLoopPreventionSkipsMatchingRemoteHash() {
        let monitor = ClipboardMonitor(
            deviceNameProvider: { "MacBook" },
            isCaptureEnabled: { true }
        )

        let remote = ClipEntry(text: "from galaxy", sourceDevice: "S24 Ultra")
        monitor.applyRemoteClip(remote)

        // Same text echoed back from local pasteboard should be suppressed
        XCTAssertNil(monitor.processCapturedText("from galaxy"))

        // Different text copied locally should be captured normally
        let local = monitor.processCapturedText("copied on mac")
        XCTAssertNotNil(local)
        XCTAssertEqual(local?.text, "copied on mac")
    }

    func testHMACTokenProofVerificationAndSkew() {
        let token = "482910"
        let deviceId = "device-1"
        let now: Int64 = 1_764_700_000_000

        let proof = CryptoAuth.hmacProof(sharedToken: token, deviceId: deviceId, timestampMs: now)
        XCTAssertTrue(CryptoAuth.verifyHmacProof(sharedToken: token, deviceId: deviceId, timestampMs: now, proof: proof, nowMs: now + 30_000))
        XCTAssertFalse(CryptoAuth.verifyHmacProof(sharedToken: token, deviceId: deviceId, timestampMs: now, proof: proof, nowMs: now + 120_000))
        XCTAssertFalse(CryptoAuth.verifyHmacProof(sharedToken: "wrong", deviceId: deviceId, timestampMs: now, proof: proof, nowMs: now))
    }

    func testSemverComparison() {
        XCTAssertTrue(UpdateManager.isNewerVersion(latest: "v1.0.1", current: "1.0.0"))
        XCTAssertTrue(UpdateManager.isNewerVersion(latest: "1.2.0", current: "1.1.9"))
        XCTAssertFalse(UpdateManager.isNewerVersion(latest: "v1.0.0", current: "1.0.0"))
        XCTAssertFalse(UpdateManager.isNewerVersion(latest: "0.9.9", current: "1.0.0"))
    }
}
