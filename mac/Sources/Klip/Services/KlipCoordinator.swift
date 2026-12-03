import Foundation
import Observation

@MainActor
@Observable
public final class KlipCoordinator {
    public var settings: KlipSettings
    public let historyStore: ClipboardHistoryStore
    public let clipboardMonitor: ClipboardMonitor
    public let discoveryService: UDPDiscoveryService
    public let httpServer: LocalHTTPServer
    public let syncClient: PeerSyncClient
    public let updateManager: UpdateManager

    public private(set) var peers: [PeerDevice] = []
    public private(set) var lastCopiedId: String?
    private var maintenanceTimer: Timer?

    public init() {
        let settings = KlipSettings()
        let historyStore = ClipboardHistoryStore()
        let clipboardMonitor = ClipboardMonitor(
            deviceNameProvider: { settings.deviceName },
            isCaptureEnabled: { settings.autoSyncEnabled && settings.captureLocalClipboard },
            isImageSyncEnabled: { settings.autoSyncEnabled && settings.syncImagesEnabled }
        )
        let discoveryService = UDPDiscoveryService(settings: settings)
        let httpServer = LocalHTTPServer(settings: settings, historyStore: historyStore)
        let syncClient = PeerSyncClient(settings: settings)

        self.settings = settings
        self.historyStore = historyStore
        self.clipboardMonitor = clipboardMonitor
        self.discoveryService = discoveryService
        self.httpServer = httpServer
        self.syncClient = syncClient
        self.updateManager = UpdateManager()

        wireCallbacks()
    }

    public func start() {
        historyStore.purgeExpired()
        clipboardMonitor.start()
        httpServer.start()
        discoveryService.start()

        maintenanceTimer?.invalidate()
        maintenanceTimer = Timer.scheduledTimer(withTimeInterval: 5.0, repeats: true) { [weak self] _ in
            Task { @MainActor in
                self?.runMaintenanceTick()
            }
        }
        runMaintenanceTick()
    }

    public func stop() {
        maintenanceTimer?.invalidate()
        maintenanceTimer = nil
        clipboardMonitor.stop()
        discoveryService.stop()
        httpServer.stop()
        syncClient.disconnectAll()
    }

    public func onUIOpened() {
        historyStore.purgeExpired()
        updateManager.checkIfNeeded()
    }

    public func copyEntryToClipboard(_ entry: ClipEntry) {
        clipboardMonitor.writeUserSelectedEntry(entry)
        let nowMs = ClipboardHistoryStore.currentEpochMs()
        let bumped = ClipEntry(
            id: entry.id,
            text: entry.text,
            hash: entry.hash,
            sourceDevice: settings.deviceName,
            createdAt: nowMs,
            contentType: entry.contentType,
            imageBase64: entry.imageBase64
        )
        let result = historyStore.upsert(bumped, nowMs: nowMs)
        lastCopiedId = result.entry.id

        if settings.autoSyncEnabled {
            httpServer.broadcastClipToSubscribers(result.entry)
            syncClient.pushClip(result.entry, to: activePeers)
        }
    }

    public func addManualClip(_ text: String) {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }

        clipboardMonitor.writeUserSelectedText(text)
        let entry = ClipEntry(
            text: text,
            sourceDevice: settings.deviceName,
            createdAt: ClipboardHistoryStore.currentEpochMs()
        )
        let result = historyStore.upsert(entry)
        lastCopiedId = result.entry.id

        if settings.autoSyncEnabled {
            httpServer.broadcastClipToSubscribers(result.entry)
            syncClient.pushClip(result.entry, to: activePeers)
        }
    }

    public var activePeers: [PeerDevice] {
        let nowMs = ClipboardHistoryStore.currentEpochMs()
        return peers.filter { $0.isOnline(nowMs: nowMs) }
    }

    public var primaryConnectedPeer: PeerDevice? {
        activePeers.first ?? peers.first
    }

    private func wireCallbacks() {
        clipboardMonitor.onLocalClipCaptured = { [weak self] entry in
            guard let self else { return }
            let result = self.historyStore.upsert(entry)
            if self.settings.autoSyncEnabled {
                self.httpServer.broadcastClipToSubscribers(result.entry)
                self.syncClient.pushClip(result.entry, to: self.activePeers)
            }
        }

        httpServer.onRemoteClipReceived = { [weak self] entry in
            guard let self else { return false }
            return self.handleIncomingRemoteClip(entry)
        }

        syncClient.onRemoteClipReceived = { [weak self] entry in
            guard let self else { return }
            _ = self.handleIncomingRemoteClip(entry)
        }

        discoveryService.onPeerAnnounced = { [weak self] peer in
            self?.registerOrUpdatePeer(peer)
        }

        syncClient.onPeerHealthVerified = { [weak self] peer in
            self?.registerOrUpdatePeer(peer)
        }
    }

    @discardableResult
    private func handleIncomingRemoteClip(_ entry: ClipEntry) -> Bool {
        guard settings.autoSyncEnabled else { return false }
        if entry.isImage && !settings.syncImagesEnabled { return false }
        let trimmed = entry.text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return false }
        guard entry.expectedHash == entry.hash.lowercased() else { return false }

        let latestLocalCreatedAt = historyStore.entries.first?.createdAt ?? 0
        let result = historyStore.upsert(entry)
        // Apply to local pasteboard with loop-prevention hash recorded only if this clip is newest
        if entry.createdAt >= latestLocalCreatedAt {
            clipboardMonitor.applyRemoteClip(result.entry)
        }
        return result.deduplicated
    }

    public func removePeer(deviceId: String) {
        peers.removeAll { $0.deviceId == deviceId }
    }

    private func registerOrUpdatePeer(_ peer: PeerDevice) {
        let nowMs = ClipboardHistoryStore.currentEpochMs()
        if let idx = peers.firstIndex(where: { $0.deviceId == peer.deviceId }) {
            let lastSynced = peers[idx].lastSyncedAtMs
            peers[idx].deviceName = peer.deviceName
            peers[idx].platform = peer.platform
            peers[idx].host = peer.host
            peers[idx].httpPort = peer.httpPort
            peers[idx].lastSeenMs = nowMs
            peers[idx].lastSyncedAtMs = nowMs
            syncClient.ensureConnected(to: peers[idx], lastSyncedAtMs: lastSynced)
        } else {
            var newPeer = peer
            newPeer.lastSyncedAtMs = nowMs
            peers.append(newPeer)
            syncClient.ensureConnected(to: newPeer, lastSyncedAtMs: 0)
        }
    }

    private func runMaintenanceTick() {
        historyStore.purgeExpired()

        let staticIP = settings.staticPeerIP.trimmingCharacters(in: .whitespacesAndNewlines)
        if !staticIP.isEmpty && settings.autoSyncEnabled {
            let port = settings.staticPeerPort
            Task { [weak self] in
                guard let self else { return }
                if let peer = await self.syncClient.probeStaticPeer(host: staticIP, port: port) {
                    self.registerOrUpdatePeer(peer)
                }
            }
        }
    }
}
