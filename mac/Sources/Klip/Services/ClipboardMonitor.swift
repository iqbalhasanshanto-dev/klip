import AppKit
import Foundation

@MainActor
public final class ClipboardMonitor {
    private let pasteboard: NSPasteboard
    private var lastChangeCount: Int
    private var timer: Timer?
    public private(set) var lastReceivedRemoteHash: String?

    public var onLocalClipCaptured: ((ClipEntry) -> Void)?
    private let deviceNameProvider: () -> String
    private let isCaptureEnabled: () -> Bool
    private let isImageSyncEnabled: () -> Bool

    public init(
        pasteboard: NSPasteboard = .general,
        deviceNameProvider: @escaping () -> String,
        isCaptureEnabled: @escaping () -> Bool,
        isImageSyncEnabled: @escaping () -> Bool = { true }
    ) {
        self.pasteboard = pasteboard
        self.lastChangeCount = pasteboard.changeCount
        self.deviceNameProvider = deviceNameProvider
        self.isCaptureEnabled = isCaptureEnabled
        self.isImageSyncEnabled = isImageSyncEnabled
    }

    public func start() {
        stop()
        lastChangeCount = pasteboard.changeCount
        timer = Timer.scheduledTimer(withTimeInterval: 0.4, repeats: true) { [weak self] _ in
            Task { @MainActor in
                self?.pollPasteboard()
            }
        }
    }

    public func stop() {
        timer?.invalidate()
        timer = nil
    }

    /// Writes a remote clip to the local pasteboard while recording its hash to prevent echo loops.
    public func applyRemoteClip(_ entry: ClipEntry) {
        lastReceivedRemoteHash = entry.hash
        pasteboard.clearContents()
        if entry.isImage,
           let b64 = entry.imageBase64,
           let rawData = Data(base64Encoded: b64),
           let nsImage = NSImage(data: rawData),
           let tiff = nsImage.tiffRepresentation,
           let rep = NSBitmapImageRep(data: tiff),
           let pngData = rep.representation(using: .png, properties: [:]) {
            pasteboard.setData(pngData, forType: .png)
        } else {
            pasteboard.setString(entry.text, forType: .string)
        }
        lastChangeCount = pasteboard.changeCount
    }

    /// Writes a user-selected clip from the in-app history to the local pasteboard.
    public func writeUserSelectedEntry(_ entry: ClipEntry) {
        // Clear remote echo suppression since this is an explicit user action
        lastReceivedRemoteHash = nil
        pasteboard.clearContents()
        if entry.isImage,
           let b64 = entry.imageBase64,
           let rawData = Data(base64Encoded: b64),
           let nsImage = NSImage(data: rawData),
           let tiff = nsImage.tiffRepresentation,
           let rep = NSBitmapImageRep(data: tiff),
           let pngData = rep.representation(using: .png, properties: [:]) {
            pasteboard.setData(pngData, forType: .png)
        } else {
            pasteboard.setString(entry.text, forType: .string)
        }
        lastChangeCount = pasteboard.changeCount
    }

    /// Writes a user-selected clip text from the in-app history to the local pasteboard.
    public func writeUserSelectedText(_ text: String) {
        lastReceivedRemoteHash = nil
        pasteboard.clearContents()
        pasteboard.setString(text, forType: .string)
        lastChangeCount = pasteboard.changeCount
    }

    /// Evaluates text from a pasteboard change against loop-prevention and content-filtering rules.
    public func processCapturedText(_ rawText: String?) -> ClipEntry? {
        guard let rawText else { return nil }
        let trimmed = rawText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }

        let hash = CryptoAuth.sha256Hex(rawText)
        if hash == lastReceivedRemoteHash {
            // Loop prevention: do not re-broadcast an item that just arrived from a remote peer
            return nil
        }

        lastReceivedRemoteHash = nil
        return ClipEntry(
            text: rawText,
            hash: hash,
            sourceDevice: deviceNameProvider(),
            createdAt: ClipboardHistoryStore.currentEpochMs()
        )
    }

    private func pollPasteboard() {
        let currentCount = pasteboard.changeCount
        guard currentCount != lastChangeCount else { return }
        lastChangeCount = currentCount

        guard isCaptureEnabled() else { return }
        if let extractedText = extractPlainTextOrURL(from: pasteboard),
           let entry = processCapturedText(extractedText) {
            onLocalClipCaptured?(entry)
            return
        }

        if isImageSyncEnabled(), let imageEntry = extractCompressedImageEntry(from: pasteboard) {
            onLocalClipCaptured?(imageEntry)
        }
    }

    private func extractCompressedImageEntry(from pasteboard: NSPasteboard) -> ClipEntry? {
        let rawData = pasteboard.data(forType: .png) ?? pasteboard.data(forType: .tiff)
        guard let rawData,
              let nsImage = NSImage(data: rawData),
              let tiff = nsImage.tiffRepresentation,
              let rep = NSBitmapImageRep(data: tiff) else {
            return nil
        }

        // Prefer PNG; fall back to JPEG if PNG exceeds 4.5 MB
        let maxBytes = 5 * 1024 * 1024
        var compressed = rep.representation(using: .png, properties: [:])
        if let png = compressed, png.count > 4_500_000 {
            compressed = rep.representation(using: .jpeg, properties: [.compressionFactor: 0.82])
        }
        guard let imageData = compressed, imageData.count <= maxBytes else {
            return nil
        }

        let b64 = imageData.base64EncodedString()
        let hash = CryptoAuth.sha256Hex(b64)
        if hash == lastReceivedRemoteHash {
            return nil
        }
        lastReceivedRemoteHash = nil
        return ClipEntry(
            text: "Image",
            hash: hash,
            sourceDevice: deviceNameProvider(),
            createdAt: ClipboardHistoryStore.currentEpochMs(),
            contentType: "image",
            imageBase64: b64
        )
    }

    /// Reads plain text or URL only; ignores images, screenshots, and binary blobs.
    private func extractPlainTextOrURL(from pasteboard: NSPasteboard) -> String? {
        let types = pasteboard.types ?? []

        // Ignore image-only or file-URL-only pasteboard items (e.g. screenshots, Finder file copies)
        let imageOrBinaryTypes: Set<NSPasteboard.PasteboardType> = [
            .png, .tiff, .pdf,
            NSPasteboard.PasteboardType("public.jpeg"),
            NSPasteboard.PasteboardType("public.heic")
        ]
        let hasPlainText = types.contains(.string) || types.contains(.URL)
        let hasImage = !imageOrBinaryTypes.isDisjoint(with: types)
        let hasFileURL = types.contains(.fileURL)

        if hasImage && !types.contains(.string) {
            return nil
        }
        if hasFileURL && !types.contains(.string) {
            return nil
        }
        guard hasPlainText else { return nil }

        if let stringVal = pasteboard.string(forType: .string),
           !stringVal.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            return stringVal
        }
        if let urlVal = pasteboard.string(forType: .URL),
           !urlVal.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            return urlVal
        }
        return nil
    }
}
