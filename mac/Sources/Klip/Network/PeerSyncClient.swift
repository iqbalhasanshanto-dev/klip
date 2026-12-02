import Foundation

@MainActor
public final class PeerSyncClient {
    private let settings: KlipSettings
    private let session: URLSession
    private var sseTasks: [String: Task<Void, Never>] = [:]

    public var onRemoteClipReceived: ((ClipEntry) -> Void)?
    public var onPeerHealthVerified: ((PeerDevice) -> Void)?

    public init(settings: KlipSettings) {
        self.settings = settings
        let config = URLSessionConfiguration.default
        config.timeoutIntervalForRequest = 30
        config.timeoutIntervalForResource = 0
        self.session = URLSession(configuration: config)
    }

    public func ensureConnected(to peer: PeerDevice, lastSyncedAtMs: Int64) {
        guard settings.autoSyncEnabled else { return }
        if sseTasks[peer.deviceId] != nil { return }

        let task = Task { [weak self] in
            guard let self else { return }
            await self.reconcileHistory(from: peer, sinceMs: lastSyncedAtMs)
            await self.streamEvents(from: peer)
            _ = await MainActor.run {
                self.sseTasks.removeValue(forKey: peer.deviceId)
            }
        }
        sseTasks[peer.deviceId] = task
    }

    public func disconnectAll() {
        for (_, task) in sseTasks {
            task.cancel()
        }
        sseTasks.removeAll()
    }

    public func pushClip(_ entry: ClipEntry, to peers: [PeerDevice]) {
        guard settings.autoSyncEnabled else { return }
        guard let body = try? JSONEncoder().encode(entry) else { return }

        for peer in peers {
            guard let baseURL = peer.baseURL else { continue }
            let url = baseURL.appendingPathComponent("v1/clips")
            var request = URLRequest(url: url)
            request.httpMethod = "POST"
            request.setValue("application/json", forHTTPHeaderField: "Content-Type")
            request.setValue(settings.sharedToken, forHTTPHeaderField: "X-Klip-Token")
            request.httpBody = body
            request.timeoutInterval = 5

            Task {
                _ = try? await session.data(for: request)
            }
        }
    }

    public func probeStaticPeer(host: String, port: Int) async -> PeerDevice? {
        let trimmed = host.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty,
              let url = URL(string: "http://\(trimmed):\(port)/v1/health") else {
            return nil
        }

        var request = URLRequest(url: url)
        request.httpMethod = "GET"
        request.setValue(settings.sharedToken, forHTTPHeaderField: "X-Klip-Token")
        request.timeoutInterval = 4

        do {
            let (data, response) = try await session.data(for: request)
            guard let http = response as? HTTPURLResponse, http.statusCode == 200 else { return nil }
            let health = try JSONDecoder().decode(HealthResponse.self, from: data)
            let nowMs = ClipboardHistoryStore.currentEpochMs()
            return PeerDevice(
                deviceId: health.deviceId,
                deviceName: health.deviceName,
                platform: health.platform,
                host: trimmed,
                httpPort: port,
                lastSeenMs: nowMs,
                isManualOverride: true
            )
        } catch {
            return nil
        }
    }

    private func reconcileHistory(from peer: PeerDevice, sinceMs: Int64) async {
        guard let baseURL = peer.baseURL,
              var components = URLComponents(url: baseURL.appendingPathComponent("v1/clips"), resolvingAgainstBaseURL: false) else {
            return
        }
        components.queryItems = [URLQueryItem(name: "since", value: String(sinceMs))]
        guard let url = components.url else { return }

        var request = URLRequest(url: url)
        request.httpMethod = "GET"
        request.setValue(settings.sharedToken, forHTTPHeaderField: "X-Klip-Token")
        request.timeoutInterval = 8

        do {
            let (data, response) = try await session.data(for: request)
            guard let http = response as? HTTPURLResponse, http.statusCode == 200 else { return }
            let decoded = try JSONDecoder().decode(ClipsListResponse.self, from: data)
            for clip in decoded.clips.sorted(by: { $0.createdAt < $1.createdAt }) {
                if CryptoAuth.sha256Hex(clip.text) == clip.hash.lowercased() {
                    onRemoteClipReceived?(clip)
                }
            }
            onPeerHealthVerified?(peer)
        } catch {
            // Peer temporarily unreachable; SSE loop will retry on next announcement
        }
    }

    private func streamEvents(from peer: PeerDevice) async {
        guard let baseURL = peer.baseURL else { return }
        let url = baseURL.appendingPathComponent("v1/events")
        var request = URLRequest(url: url)
        request.httpMethod = "GET"
        request.setValue("text/event-stream", forHTTPHeaderField: "Accept")
        request.setValue(settings.sharedToken, forHTTPHeaderField: "X-Klip-Token")

        do {
            let (bytes, response) = try await session.bytes(for: request)
            guard let http = response as? HTTPURLResponse, http.statusCode == 200 else { return }

            var currentEvent = ""
            for try await line in bytes.lines {
                if Task.isCancelled { break }
                if line.hasPrefix("event:") {
                    currentEvent = line.dropFirst(6).trimmingCharacters(in: .whitespaces)
                } else if line.hasPrefix("data:") {
                    let payload = line.dropFirst(5).trimmingCharacters(in: .whitespaces)
                    if currentEvent == "clip", let data = payload.data(using: .utf8),
                       let clip = try? JSONDecoder().decode(ClipEntry.self, from: data),
                       CryptoAuth.sha256Hex(clip.text) == clip.hash.lowercased() {
                        onRemoteClipReceived?(clip)
                    }
                    onPeerHealthVerified?(peer)
                }
            }
        } catch {
            // Connection closed or failed; will reconnect on next discovery tick
        }
    }
}
