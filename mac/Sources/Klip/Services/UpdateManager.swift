import AppKit
import Foundation
import Observation

public struct ReleaseInfo: Equatable, Sendable {
    public let version: String
    public let tagName: String
    public let notes: String
    public let downloadURL: URL
    public let htmlURL: URL
}

@MainActor
@Observable
public final class UpdateManager {
    public static let latestReleaseAPI = URL(string: "https://api.github.com/repos/iqbalhasanshanto-dev/klip/releases/latest")!
    public static let checkIntervalMs: Int64 = 12 * 60 * 60 * 1000 // 12 hours

    private enum Keys {
        static let skippedVersion = "klip.skippedVersion"
        static let lastCheckMs = "klip.lastUpdateCheckMs"
    }

    private let defaults: UserDefaults

    public private(set) var availableRelease: ReleaseInfo?
    public private(set) var isChecking: Bool = false
    public private(set) var isDownloading: Bool = false
    public private(set) var statusMessage: String?

    public init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
    }

    public var currentVersion: String {
        let raw = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "1.0.0"
        return Self.normalizeVersion(raw)
    }

    public var skippedVersion: String? {
        defaults.string(forKey: Keys.skippedVersion)
    }

    public func checkIfNeeded() {
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        let lastMs = Int64(defaults.double(forKey: Keys.lastCheckMs))
        guard lastMs == 0 || (nowMs - lastMs) >= Self.checkIntervalMs else { return }

        Task {
            await checkForUpdates(manual: false)
        }
    }

    public func checkForUpdates(manual: Bool) async {
        guard !isChecking else { return }
        isChecking = true
        if manual {
            statusMessage = nil
        }
        defer { isChecking = false }

        var request = URLRequest(url: Self.latestReleaseAPI)
        request.setValue("application/vnd.github+json", forHTTPHeaderField: "Accept")
        request.setValue("Klip-macOS/\(currentVersion)", forHTTPHeaderField: "User-Agent")
        request.timeoutInterval = 10

        var apiStatus: Int?
        var apiError: Error?

        do {
            let (data, response) = try await URLSession.shared.data(for: request)
            if let http = response as? HTTPURLResponse, http.statusCode == 200 {
                let decoded = try JSONDecoder().decode(GitHubReleaseDTO.self, from: data)
                let latestVersion = Self.normalizeVersion(decoded.tag_name)
                let assetURLString = decoded.assets.first(where: { $0.name == "Klip-macOS.zip" })?.browser_download_url
                    ?? "https://github.com/iqbalhasanshanto-dev/klip/releases/download/\(decoded.tag_name)/Klip-macOS.zip"
                if let downloadURL = URL(string: assetURLString),
                   let htmlURL = URL(string: decoded.html_url) {
                    applyFetchedRelease(
                        ReleaseInfo(
                            version: latestVersion,
                            tagName: decoded.tag_name,
                            notes: decoded.body?.trimmingCharacters(in: .whitespacesAndNewlines) ?? "",
                            downloadURL: downloadURL,
                            htmlURL: htmlURL
                        ),
                        manual: manual
                    )
                    return
                }
            } else if let http = response as? HTTPURLResponse {
                apiStatus = http.statusCode
            }
        } catch {
            apiError = error
        }

        // Fallback: follow https://github.com/.../releases/latest redirect (no API rate limit)
        let webLatestURL = URL(string: "https://github.com/iqbalhasanshanto-dev/klip/releases/latest")!
        var webRequest = URLRequest(url: webLatestURL)
        webRequest.setValue("text/html", forHTTPHeaderField: "Accept")
        webRequest.setValue("Klip-macOS/\(currentVersion)", forHTTPHeaderField: "User-Agent")
        webRequest.timeoutInterval = 10

        do {
            let (_, webResponse) = try await URLSession.shared.data(for: webRequest)
            if let http = webResponse as? HTTPURLResponse,
               (200...299).contains(http.statusCode),
               let finalURL = http.url,
               let tagName = Self.extractTag(from: finalURL) {
                let latestVersion = Self.normalizeVersion(tagName)
                if let downloadURL = URL(string: "https://github.com/iqbalhasanshanto-dev/klip/releases/download/\(tagName)/Klip-macOS.zip"),
                   let htmlURL = URL(string: "https://github.com/iqbalhasanshanto-dev/klip/releases/tag/\(tagName)") {
                    applyFetchedRelease(
                        ReleaseInfo(
                            version: latestVersion,
                            tagName: tagName,
                            notes: "",
                            downloadURL: downloadURL,
                            htmlURL: htmlURL
                        ),
                        manual: manual
                    )
                    return
                }
            } else if manual {
                let webStatus = (webResponse as? HTTPURLResponse)?.statusCode
                statusMessage = Self.formatFailureMessage(apiStatus: apiStatus, apiError: apiError, webStatus: webStatus, webError: nil)
            }
        } catch {
            if manual {
                statusMessage = Self.formatFailureMessage(apiStatus: apiStatus, apiError: apiError, webStatus: nil, webError: error)
            }
        }
    }

    private func applyFetchedRelease(_ release: ReleaseInfo, manual: Bool) {
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        defaults.set(Double(nowMs), forKey: Keys.lastCheckMs)

        guard Self.isNewerVersion(latest: release.version, current: currentVersion) else {
            availableRelease = nil
            if manual {
                statusMessage = "You're up to date (v\(currentVersion))."
            }
            return
        }

        if !manual && skippedVersion == release.version {
            return
        }

        availableRelease = release
        statusMessage = nil
    }

    private static func extractTag(from url: URL) -> String? {
        let path = url.path
        guard let range = path.range(of: "/releases/tag/") else { return nil }
        let tag = String(path[range.upperBound...]).trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        return tag.isEmpty ? nil : tag
    }

    private static func formatFailureMessage(apiStatus: Int?, apiError: Error?, webStatus: Int?, webError: Error?) -> String {
        if let webError {
            return "Update check failed: \(webError.localizedDescription)"
        }
        if let webStatus {
            return "Update check failed (API: \(apiStatus.map(String.init) ?? "err"), Web: HTTP \(webStatus))."
        }
        if let apiError {
            return "Update check failed: \(apiError.localizedDescription)"
        }
        return "Update check failed (HTTP \(apiStatus ?? 0))."
    }

    public func skipAvailableVersion() {
        guard let release = availableRelease else { return }
        defaults.set(release.version, forKey: Keys.skippedVersion)
        availableRelease = nil
    }

    public func dismissPrompt() {
        availableRelease = nil
    }

    public func downloadAndRevealUpdate() async {
        guard let release = availableRelease, !isDownloading else { return }

        if release.downloadURL.pathExtension.lowercased() != "zip" {
            NSWorkspace.shared.open(release.downloadURL)
            return
        }

        isDownloading = true
        statusMessage = "Downloading Klip v\(release.version)..."
        defer { isDownloading = false }

        do {
            let (tempURL, response) = try await URLSession.shared.download(from: release.downloadURL)
            guard let http = response as? HTTPURLResponse, (200...299).contains(http.statusCode) else {
                statusMessage = "Download failed. Opening release page..."
                NSWorkspace.shared.open(release.htmlURL)
                return
            }

            let updateDir = URL(fileURLWithPath: "/tmp/klip-update", isDirectory: true)
            let fm = FileManager.default
            try? fm.removeItem(at: updateDir)
            try fm.createDirectory(at: updateDir, withIntermediateDirectories: true)

            let zipDest = updateDir.appendingPathComponent("Klip-macOS.zip")
            try fm.moveItem(at: tempURL, to: zipDest)

            let extractDir = updateDir.appendingPathComponent("extracted", isDirectory: true)
            try fm.createDirectory(at: extractDir, withIntermediateDirectories: true)

            let unzipProcess = Process()
            unzipProcess.executableURL = URL(fileURLWithPath: "/usr/bin/ditto")
            unzipProcess.arguments = ["-xk", zipDest.path, extractDir.path]
            try unzipProcess.run()
            unzipProcess.waitUntilExit()

            let extractedApp = extractDir.appendingPathComponent("Klip.app")
            guard unzipProcess.terminationStatus == 0, fm.fileExists(atPath: extractedApp.path) else {
                statusMessage = "Failed to extract update archive."
                return
            }

            let targetAppPath: String
            if Bundle.main.bundleURL.pathExtension == "app" {
                targetAppPath = Bundle.main.bundleURL.path
            } else {
                targetAppPath = "/Applications/Klip.app"
            }

            let escapedSrc = shellEscape(extractedApp.path)
            let escapedDst = shellEscape(targetAppPath)
            let script = """
            sleep 1
            rm -rf \(escapedDst)
            ditto \(escapedSrc) \(escapedDst)
            xattr -cr \(escapedDst)
            open \(escapedDst)
            """

            let updater = Process()
            updater.executableURL = URL(fileURLWithPath: "/bin/sh")
            updater.arguments = ["-c", script]
            updater.standardOutput = FileHandle.nullDevice
            updater.standardError = FileHandle.nullDevice
            try updater.run()

            availableRelease = nil
            statusMessage = "Installing v\(release.version)..."
            NSApplication.shared.terminate(nil)
        } catch {
            statusMessage = "Update failed: \(error.localizedDescription)"
        }
    }

    private func shellEscape(_ path: String) -> String {
        "'" + path.replacingOccurrences(of: "'", with: "'\\''") + "'"
    }

    public nonisolated static func normalizeVersion(_ raw: String) -> String {
        var s = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if s.hasPrefix("v") || s.hasPrefix("V") {
            s.removeFirst()
        }
        return s
    }

    public nonisolated static func isNewerVersion(latest: String, current: String) -> Bool {
        let lParts = normalizeVersion(latest).split(separator: ".").map { Int($0) ?? 0 }
        let cParts = normalizeVersion(current).split(separator: ".").map { Int($0) ?? 0 }
        let maxCount = max(lParts.count, cParts.count)
        for i in 0..<maxCount {
            let l = i < lParts.count ? lParts[i] : 0
            let c = i < cParts.count ? cParts[i] : 0
            if l != c {
                return l > c
            }
        }
        return false
    }
}

private struct GitHubReleaseDTO: Decodable {
    let tag_name: String
    let body: String?
    let html_url: String
    let assets: [GitHubAssetDTO]
}

private struct GitHubAssetDTO: Decodable {
    let name: String
    let browser_download_url: String
}
