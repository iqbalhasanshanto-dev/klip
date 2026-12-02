import Foundation
import Network

@MainActor
public final class LocalHTTPServer {
    private let port: UInt16
    private let settings: KlipSettings
    private let historyStore: ClipboardHistoryStore

    private var listener: NWListener?
    private let queue = DispatchQueue(label: "dev.klip.http.server", qos: .userInitiated)
    private var sseConnections: [ObjectIdentifier: NWConnection] = [:]
    private var longPollWaiters: [(id: UUID, since: Int64, connection: NWConnection)] = []
    private var pingTimer: Timer?

    public var onRemoteClipReceived: ((ClipEntry) -> Bool)?

    public init(
        port: UInt16 = KlipSettings.httpPort,
        settings: KlipSettings,
        historyStore: ClipboardHistoryStore
    ) {
        self.port = port
        self.settings = settings
        self.historyStore = historyStore
    }

    public func start() {
        stop()
        guard let nwPort = NWEndpoint.Port(rawValue: port) else { return }

        do {
            let params = NWParameters.tcp
            params.allowLocalEndpointReuse = true
            let newListener = try NWListener(using: params, on: nwPort)
            newListener.newConnectionHandler = { [weak self] connection in
                self?.handleNewConnection(connection)
            }
            newListener.start(queue: queue)
            self.listener = newListener

            pingTimer = Timer.scheduledTimer(withTimeInterval: 10.0, repeats: true) { [weak self] _ in
                Task { @MainActor in
                    self?.sendSSEPings()
                }
            }
        } catch {
            print("[Klip] Failed to start HTTP server on port \(port): \(error)")
        }
    }

    public func stop() {
        pingTimer?.invalidate()
        pingTimer = nil

        listener?.cancel()
        listener = nil

        for (_, conn) in sseConnections {
            conn.cancel()
        }
        sseConnections.removeAll()

        for waiter in longPollWaiters {
            waiter.connection.cancel()
        }
        longPollWaiters.removeAll()
    }

    public func broadcastClipToSubscribers(_ entry: ClipEntry) {
        guard let jsonData = try? JSONEncoder().encode(entry),
              let jsonString = String(data: jsonData, encoding: .utf8) else {
            return
        }

        let sseMessage = "event: clip\ndata: \(jsonString)\n\n"
        if let msgData = sseMessage.data(using: .utf8) {
            for (key, conn) in sseConnections {
                conn.send(content: msgData, completion: .contentProcessed { [weak self] error in
                    if error != nil {
                        Task { @MainActor in
                            self?.sseConnections.removeValue(forKey: key)
                        }
                    }
                })
            }
        }

        // Wake any active long-poll waiters
        let waiters = longPollWaiters
        longPollWaiters.removeAll()
        for waiter in waiters {
            let clips = historyStore.clips(since: waiter.since)
            if clips.isEmpty {
                longPollWaiters.append(waiter)
            } else {
                sendJSONResponse(connection: waiter.connection, status: "200 OK", body: ClipsListResponse(clips: clips), closeAfter: true)
            }
        }
    }

    private func sendSSEPings() {
        guard let pingData = "event: ping\ndata: {}\n\n".data(using: .utf8) else { return }
        for (key, conn) in sseConnections {
            conn.send(content: pingData, completion: .contentProcessed { [weak self] error in
                if error != nil {
                    Task { @MainActor in
                        self?.sseConnections.removeValue(forKey: key)
                    }
                }
            })
        }
    }

    private nonisolated func handleNewConnection(_ connection: NWConnection) {
        connection.start(queue: queue)
        receiveHTTPRequest(on: connection, accumulated: Data())
    }

    private nonisolated func receiveHTTPRequest(on connection: NWConnection, accumulated: Data) {
        connection.receive(minimumIncompleteLength: 1, maximumLength: 65536) { [weak self] data, _, isComplete, error in
            guard let self else { return }
            if error != nil {
                connection.cancel()
                return
            }

            var buffer = accumulated
            if let data {
                buffer.append(data)
            }

            if let parsed = Self.parseHTTPRequest(from: buffer) {
                Task { @MainActor in
                    self.routeRequest(parsed, on: connection)
                }
            } else if isComplete {
                connection.cancel()
            } else {
                self.receiveHTTPRequest(on: connection, accumulated: buffer)
            }
        }
    }

    private func routeRequest(_ req: HTTPRequestData, on connection: NWConnection) {
        let token = req.headers["x-klip-token"] ?? ""
        guard !settings.sharedToken.isEmpty,
              CryptoAuth.constantTimeEqual(token, settings.sharedToken) else {
            sendPlainResponse(connection: connection, status: "401 Unauthorized", body: "{\"error\":\"Unauthorized\"}", contentType: "application/json")
            return
        }

        switch (req.method, req.path) {
        case ("GET", "/v1/health"):
            let health = HealthResponse(
                v: 1,
                deviceId: settings.deviceId,
                deviceName: settings.deviceName,
                platform: "macos",
                status: "ok"
            )
            sendJSONResponse(connection: connection, status: "200 OK", body: health, closeAfter: true)

        case ("GET", "/v1/clips"):
            let since = Int64(req.queryParams["since"] ?? "0") ?? 0
            let clips = historyStore.clips(since: since)
            sendJSONResponse(connection: connection, status: "200 OK", body: ClipsListResponse(clips: clips), closeAfter: true)

        case ("POST", "/v1/clips"):
            guard let entry = try? JSONDecoder().decode(ClipEntry.self, from: req.body),
                  CryptoAuth.sha256Hex(entry.text) == entry.hash.lowercased() else {
                sendPlainResponse(connection: connection, status: "400 Bad Request", body: "{\"error\":\"Invalid ClipEntry\"}", contentType: "application/json")
                return
            }
            let deduplicated = onRemoteClipReceived?(entry) ?? false
            sendJSONResponse(connection: connection, status: "200 OK", body: ClipPushResponse(accepted: true, deduplicated: deduplicated), closeAfter: true)

        case ("GET", "/v1/events"):
            if req.queryParams["mode"] == "poll" {
                let since = Int64(req.queryParams["since"] ?? "0") ?? 0
                let immediate = historyStore.clips(since: since)
                if !immediate.isEmpty {
                    sendJSONResponse(connection: connection, status: "200 OK", body: ClipsListResponse(clips: immediate), closeAfter: true)
                    return
                }
                let waiterId = UUID()
                longPollWaiters.append((id: waiterId, since: since, connection: connection))
                DispatchQueue.main.asyncAfter(deadline: .now() + 25.0) { [weak self] in
                    guard let self else { return }
                    if let idx = self.longPollWaiters.firstIndex(where: { $0.id == waiterId }) {
                        let expired = self.longPollWaiters.remove(at: idx)
                        self.sendJSONResponse(connection: expired.connection, status: "200 OK", body: ClipsListResponse(clips: []), closeAfter: true)
                    }
                }
            } else {
                openSSEStream(on: connection)
            }

        default:
            sendPlainResponse(connection: connection, status: "404 Not Found", body: "{\"error\":\"Not Found\"}", contentType: "application/json")
        }
    }

    private func openSSEStream(on connection: NWConnection) {
        let headers = [
            "HTTP/1.1 200 OK",
            "Content-Type: text/event-stream",
            "Cache-Control: no-cache",
            "Connection: keep-alive",
            "",
            ""
        ].joined(separator: "\r\n")

        let key = ObjectIdentifier(connection)
        sseConnections[key] = connection
        connection.stateUpdateHandler = { [weak self] state in
            if case .cancelled = state {
                Task { @MainActor in self?.sseConnections.removeValue(forKey: key) }
            } else if case .failed = state {
                Task { @MainActor in self?.sseConnections.removeValue(forKey: key) }
            }
        }

        if let data = headers.data(using: .utf8) {
            connection.send(content: data, completion: .contentProcessed { _ in })
        }
    }

    private func sendJSONResponse<T: Encodable>(connection: NWConnection, status: String, body: T, closeAfter: Bool) {
        guard let data = try? JSONEncoder().encode(body),
              let jsonString = String(data: data, encoding: .utf8) else {
            connection.cancel()
            return
        }
        sendPlainResponse(connection: connection, status: status, body: jsonString, contentType: "application/json", closeAfter: closeAfter)
    }

    private func sendPlainResponse(connection: NWConnection, status: String, body: String, contentType: String, closeAfter: Bool = true) {
        let bodyData = Data(body.utf8)
        let header = [
            "HTTP/1.1 \(status)",
            "Content-Type: \(contentType); charset=utf-8",
            "Content-Length: \(bodyData.count)",
            "Connection: close",
            "",
            ""
        ].joined(separator: "\r\n")

        var fullData = Data(header.utf8)
        fullData.append(bodyData)

        connection.send(content: fullData, completion: .contentProcessed { _ in
            if closeAfter {
                connection.cancel()
            }
        })
    }

    private struct HTTPRequestData {
        let method: String
        let path: String
        let queryParams: [String: String]
        let headers: [String: String]
        let body: Data
    }

    private nonisolated static func parseHTTPRequest(from data: Data) -> HTTPRequestData? {
        let separator = Data("\r\n\r\n".utf8)
        guard let range = data.range(of: separator) else { return nil }

        let headerData = data[..<range.lowerBound]
        guard let headerString = String(data: headerData, encoding: .utf8) else { return nil }

        let lines = headerString.components(separatedBy: "\r\n")
        guard let requestLine = lines.first else { return nil }
        let parts = requestLine.split(separator: " ")
        guard parts.count >= 2 else { return nil }

        let method = String(parts[0]).uppercased()
        let rawTarget = String(parts[1])

        var headers: [String: String] = [:]
        for line in lines.dropFirst() {
            if let colonIdx = line.firstIndex(of: ":") {
                let key = line[..<colonIdx].trimmingCharacters(in: .whitespaces).lowercased()
                let value = line[line.index(after: colonIdx)...].trimmingCharacters(in: .whitespaces)
                headers[key] = value
            }
        }

        let contentLength = Int(headers["content-length"] ?? "0") ?? 0
        let bodyStart = range.upperBound
        let availableBodyBytes = data.count - bodyStart
        guard availableBodyBytes >= contentLength else {
            return nil
        }

        let body = data[bodyStart..<(bodyStart + contentLength)]
        let urlComponents = URLComponents(string: rawTarget)
        let path = urlComponents?.path ?? rawTarget
        var queryParams: [String: String] = [:]
        for item in urlComponents?.queryItems ?? [] {
            if let value = item.value {
                queryParams[item.name] = value
            }
        }

        return HTTPRequestData(
            method: method,
            path: path,
            queryParams: queryParams,
            headers: headers,
            body: Data(body)
        )
    }
}
