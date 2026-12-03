import Foundation
import Observation
import ServiceManagement

@MainActor
@Observable
public final class KlipSettings {
    nonisolated public static let udpPort: UInt16 = 5051
    nonisolated public static let httpPort: UInt16 = 5050
    nonisolated public static let retentionMs: Int64 = 28_800_000 // 8 hours

    private enum Keys {
        static let deviceId = "klip.deviceId"
        static let deviceName = "klip.deviceName"
        static let sharedToken = "klip.sharedToken"
        static let autoSyncEnabled = "klip.autoSyncEnabled"
        static let captureLocalClipboard = "klip.captureLocalClipboard"
        static let syncImagesEnabled = "klip.syncImagesEnabled"
        static let staticPeerIP = "klip.staticPeerIP"
        static let staticPeerPort = "klip.staticPeerPort"
    }

    private let defaults: UserDefaults

    public let deviceId: String

    public var deviceName: String {
        didSet { defaults.set(deviceName, forKey: Keys.deviceName) }
    }

    public var sharedToken: String {
        didSet { defaults.set(sharedToken, forKey: Keys.sharedToken) }
    }

    public var autoSyncEnabled: Bool {
        didSet { defaults.set(autoSyncEnabled, forKey: Keys.autoSyncEnabled) }
    }

    public var captureLocalClipboard: Bool {
        didSet { defaults.set(captureLocalClipboard, forKey: Keys.captureLocalClipboard) }
    }

    public var syncImagesEnabled: Bool {
        didSet { defaults.set(syncImagesEnabled, forKey: Keys.syncImagesEnabled) }
    }

    public var staticPeerIP: String {
        didSet { defaults.set(staticPeerIP, forKey: Keys.staticPeerIP) }
    }

    public var staticPeerPort: Int {
        didSet { defaults.set(staticPeerPort, forKey: Keys.staticPeerPort) }
    }

    public var launchAtLogin: Bool
    public var launchAtLoginStatus: String?

    public init(defaults: UserDefaults = .standard) {
        self.defaults = defaults

        if let existingId = defaults.string(forKey: Keys.deviceId), !existingId.isEmpty {
            self.deviceId = existingId
        } else {
            let newId = UUID().uuidString.lowercased()
            defaults.set(newId, forKey: Keys.deviceId)
            self.deviceId = newId
        }

        if let savedName = defaults.string(forKey: Keys.deviceName), !savedName.isEmpty {
            self.deviceName = savedName
        } else {
            let defaultName = Host.current().localizedName ?? "MacBook Air"
            defaults.set(defaultName, forKey: Keys.deviceName)
            self.deviceName = defaultName
        }

        if let savedToken = defaults.string(forKey: Keys.sharedToken), !savedToken.isEmpty {
            self.sharedToken = savedToken
        } else {
            let generated = Self.generatePairingCode()
            defaults.set(generated, forKey: Keys.sharedToken)
            self.sharedToken = generated
        }

        if defaults.object(forKey: Keys.autoSyncEnabled) != nil {
            self.autoSyncEnabled = defaults.bool(forKey: Keys.autoSyncEnabled)
        } else {
            self.autoSyncEnabled = true
        }

        if defaults.object(forKey: Keys.captureLocalClipboard) != nil {
            self.captureLocalClipboard = defaults.bool(forKey: Keys.captureLocalClipboard)
        } else {
            self.captureLocalClipboard = true
        }

        if defaults.object(forKey: Keys.syncImagesEnabled) != nil {
            self.syncImagesEnabled = defaults.bool(forKey: Keys.syncImagesEnabled)
        } else {
            self.syncImagesEnabled = true
        }

        self.staticPeerIP = defaults.string(forKey: Keys.staticPeerIP) ?? ""
        let savedPort = defaults.integer(forKey: Keys.staticPeerPort)
        self.staticPeerPort = savedPort > 0 ? savedPort : Int(Self.httpPort)

        let isAppBundle = Bundle.main.bundleURL.pathExtension == "app"
        if isAppBundle {
            let status = SMAppService.mainApp.status
            self.launchAtLogin = (status == .enabled)
            self.launchAtLoginStatus = status == .requiresApproval
                ? "Approve Klip in System Settings → Login Items"
                : nil
        } else {
            self.launchAtLogin = false
            self.launchAtLoginStatus = "Available when running from Klip.app"
        }
    }

    public func setLaunchAtLogin(_ enabled: Bool) {
        guard Bundle.main.bundleURL.pathExtension == "app" else {
            launchAtLogin = false
            launchAtLoginStatus = "Available when running from Klip.app"
            return
        }
        do {
            if enabled {
                try SMAppService.mainApp.register()
            } else {
                try SMAppService.mainApp.unregister()
            }
            let status = SMAppService.mainApp.status
            launchAtLogin = (status == .enabled)
            launchAtLoginStatus = status == .requiresApproval
                ? "Approve Klip in System Settings → Login Items"
                : nil
        } catch {
            launchAtLogin = (SMAppService.mainApp.status == .enabled)
            launchAtLoginStatus = "Could not update login item: \(error.localizedDescription)"
        }
    }

    public func regeneratePairingToken() {
        sharedToken = Self.generatePairingCode()
    }

    private static func generatePairingCode() -> String {
        let code = Int.random(in: 100_000...999_999)
        return String(code)
    }
}
