import Foundation

public struct PeerDevice: Identifiable, Equatable, Hashable, Sendable {
    public let deviceId: String
    public var deviceName: String
    public var platform: String
    public var host: String
    public var httpPort: Int
    public var lastSeenMs: Int64
    public var lastSyncedAtMs: Int64
    public var isManualOverride: Bool

    public var id: String { deviceId }

    public init(
        deviceId: String,
        deviceName: String,
        platform: String,
        host: String,
        httpPort: Int = 5050,
        lastSeenMs: Int64,
        lastSyncedAtMs: Int64 = 0,
        isManualOverride: Bool = false
    ) {
        self.deviceId = deviceId
        self.deviceName = deviceName
        self.platform = platform
        self.host = host
        self.httpPort = httpPort
        self.lastSeenMs = lastSeenMs
        self.lastSyncedAtMs = lastSyncedAtMs
        self.isManualOverride = isManualOverride
    }

    public func isOnline(nowMs: Int64 = Int64(Date().timeIntervalSince1970 * 1000)) -> Bool {
        (nowMs - lastSeenMs) <= 15_000
    }

    public var baseURL: URL? {
        URL(string: "http://\(host):\(httpPort)")
    }
}

public struct DiscoveryAnnouncePayload: Codable, Sendable {
    public let v: Int
    public let type: String
    public let deviceId: String
    public let deviceName: String
    public let platform: String
    public let httpPort: Int
    public let timestampMs: Int64
    public let tokenProof: String
}

public struct HealthResponse: Codable, Sendable {
    public let v: Int
    public let deviceId: String
    public let deviceName: String
    public let platform: String
    public let status: String
}

public struct ClipsListResponse: Codable, Sendable {
    public let clips: [ClipEntry]
}

public struct ClipPushResponse: Codable, Sendable {
    public let accepted: Bool
    public let deduplicated: Bool
}
