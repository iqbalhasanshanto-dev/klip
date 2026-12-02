import Darwin
import Foundation

@MainActor
public final class UDPDiscoveryService {
    private let port: UInt16
    private let settings: KlipSettings

    private var listenSocket: Int32 = -1
    private var readSource: DispatchSourceRead?
    private var broadcastTimer: Timer?
    private let socketQueue = DispatchQueue(label: "dev.klip.udp.discovery", qos: .utility)

    public var onPeerAnnounced: ((PeerDevice) -> Void)?

    public init(port: UInt16 = KlipSettings.udpPort, settings: KlipSettings) {
        self.port = port
        self.settings = settings
    }

    public func start() {
        stop()
        startListening()
        sendAnnouncement()
        broadcastTimer = Timer.scheduledTimer(withTimeInterval: 5.0, repeats: true) { [weak self] _ in
            Task { @MainActor in
                self?.sendAnnouncement()
            }
        }
    }

    public func stop() {
        broadcastTimer?.invalidate()
        broadcastTimer = nil

        readSource?.cancel()
        readSource = nil

        if listenSocket >= 0 {
            Darwin.close(listenSocket)
            listenSocket = -1
        }
    }

    public func sendAnnouncement() {
        guard settings.autoSyncEnabled else { return }

        let nowMs = ClipboardHistoryStore.currentEpochMs()
        let proof = CryptoAuth.hmacProof(
            sharedToken: settings.sharedToken,
            deviceId: settings.deviceId,
            timestampMs: nowMs
        )

        let payload = DiscoveryAnnouncePayload(
            v: 1,
            type: "announce",
            deviceId: settings.deviceId,
            deviceName: settings.deviceName,
            platform: "macos",
            httpPort: Int(KlipSettings.httpPort),
            timestampMs: nowMs,
            tokenProof: proof
        )

        guard let data = try? JSONEncoder().encode(payload) else { return }
        let targetPort = port

        socketQueue.async {
            let sock = Darwin.socket(AF_INET, SOCK_DGRAM, IPPROTO_UDP)
            guard sock >= 0 else { return }
            defer { Darwin.close(sock) }

            var broadcastEnable: Int32 = 1
            setsockopt(sock, SOL_SOCKET, SO_BROADCAST, &broadcastEnable, socklen_t(MemoryLayout<Int32>.size))

            var addr = sockaddr_in()
            addr.sin_len = UInt8(MemoryLayout<sockaddr_in>.size)
            addr.sin_family = sa_family_t(AF_INET)
            addr.sin_port = targetPort.bigEndian
            addr.sin_addr.s_addr = inet_addr("255.255.255.255")

            data.withUnsafeBytes { rawBuffer in
                guard let baseAddress = rawBuffer.baseAddress else { return }
                withUnsafePointer(to: &addr) { ptr in
                    ptr.withMemoryRebound(to: sockaddr.self, capacity: 1) { sockAddrPtr in
                        _ = Darwin.sendto(sock, baseAddress, data.count, 0, sockAddrPtr, socklen_t(MemoryLayout<sockaddr_in>.size))
                    }
                }
            }
        }
    }

    private func startListening() {
        let sock = Darwin.socket(AF_INET, SOCK_DGRAM, IPPROTO_UDP)
        guard sock >= 0 else { return }

        var reuse: Int32 = 1
        setsockopt(sock, SOL_SOCKET, SO_REUSEADDR, &reuse, socklen_t(MemoryLayout<Int32>.size))
        setsockopt(sock, SOL_SOCKET, SO_REUSEPORT, &reuse, socklen_t(MemoryLayout<Int32>.size))

        var addr = sockaddr_in()
        addr.sin_len = UInt8(MemoryLayout<sockaddr_in>.size)
        addr.sin_family = sa_family_t(AF_INET)
        addr.sin_port = port.bigEndian
        addr.sin_addr.s_addr = INADDR_ANY.bigEndian

        let bindResult = withUnsafePointer(to: &addr) { ptr in
            ptr.withMemoryRebound(to: sockaddr.self, capacity: 1) { sockAddrPtr in
                Darwin.bind(sock, sockAddrPtr, socklen_t(MemoryLayout<sockaddr_in>.size))
            }
        }

        guard bindResult == 0 else {
            Darwin.close(sock)
            return
        }

        _ = fcntl(sock, F_SETFL, O_NONBLOCK)
        self.listenSocket = sock

        let source = DispatchSource.makeReadSource(fileDescriptor: sock, queue: socketQueue)
        source.setEventHandler { [weak self] in
            self?.readIncomingPackets(from: sock)
        }
        source.setCancelHandler {
            if sock >= 0 {
                Darwin.close(sock)
            }
        }
        self.readSource = source
        source.resume()
    }

    private nonisolated func readIncomingPackets(from sock: Int32) {
        var buffer = [UInt8](repeating: 0, count: 4096)
        var senderAddr = sockaddr_in()
        var addrLen = socklen_t(MemoryLayout<sockaddr_in>.size)

        while true {
            let bytesRead = withUnsafeMutablePointer(to: &senderAddr) { ptr in
                ptr.withMemoryRebound(to: sockaddr.self, capacity: 1) { sockAddrPtr in
                    Darwin.recvfrom(sock, &buffer, buffer.count, 0, sockAddrPtr, &addrLen)
                }
            }
            if bytesRead <= 0 {
                break
            }

            let data = Data(buffer[0..<bytesRead])
            var hostBuffer = [CChar](repeating: 0, count: Int(INET_ADDRSTRLEN))
            var ipAddr = senderAddr.sin_addr
            inet_ntop(AF_INET, &ipAddr, &hostBuffer, socklen_t(INET_ADDRSTRLEN))
            let senderHost = String(cString: hostBuffer)

            guard let payload = try? JSONDecoder().decode(DiscoveryAnnouncePayload.self, from: data),
                  payload.type == "announce" else {
                continue
            }

            Task { @MainActor [weak self] in
                self?.handleAnnouncement(payload, senderHost: senderHost)
            }
        }
    }

    private func handleAnnouncement(_ payload: DiscoveryAnnouncePayload, senderHost: String) {
        guard payload.deviceId != settings.deviceId else { return }

        let nowMs = ClipboardHistoryStore.currentEpochMs()
        let isValid = CryptoAuth.verifyHmacProof(
            sharedToken: settings.sharedToken,
            deviceId: payload.deviceId,
            timestampMs: payload.timestampMs,
            proof: payload.tokenProof,
            nowMs: nowMs
        )
        guard isValid else { return }

        let peer = PeerDevice(
            deviceId: payload.deviceId,
            deviceName: payload.deviceName,
            platform: payload.platform,
            host: senderHost,
            httpPort: payload.httpPort,
            lastSeenMs: nowMs
        )
        onPeerAnnounced?(peer)
    }
}
