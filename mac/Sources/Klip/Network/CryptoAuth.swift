import CryptoKit
import Foundation

public enum CryptoAuth {
    public static func sha256Hex(_ text: String) -> String {
        let digest = SHA256.hash(data: Data(text.utf8))
        return digest.map { String(format: "%02x", $0) }.joined()
    }

    public static func hmacProof(sharedToken: String, deviceId: String, timestampMs: Int64) -> String {
        let key = SymmetricKey(data: Data(sharedToken.utf8))
        let message = Data("\(deviceId):\(timestampMs)".utf8)
        let code = HMAC<SHA256>.authenticationCode(for: message, using: key)
        return code.map { String(format: "%02x", $0) }.joined()
    }

    public static func verifyHmacProof(
        sharedToken: String,
        deviceId: String,
        timestampMs: Int64,
        proof: String,
        nowMs: Int64 = Int64(Date().timeIntervalSince1970 * 1000)
    ) -> Bool {
        guard !sharedToken.isEmpty else { return false }
        let skewMs = abs(nowMs - timestampMs)
        guard skewMs <= 60_000 else { return false }

        let expected = hmacProof(sharedToken: sharedToken, deviceId: deviceId, timestampMs: timestampMs)
        return constantTimeEqual(expected.lowercased(), proof.lowercased())
    }

    public static func constantTimeEqual(_ lhs: String, _ rhs: String) -> Bool {
        let a = Array(lhs.utf8)
        let b = Array(rhs.utf8)
        guard a.count == b.count else { return false }
        var diff: UInt8 = 0
        for i in 0..<a.count {
            diff |= a[i] ^ b[i]
        }
        return diff == 0
    }
}
