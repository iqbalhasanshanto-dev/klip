import Foundation

public enum ClipKind: String, CaseIterable, Sendable {
    case text
    case link
    case color
    case image

    public var label: String {
        switch self {
        case .text: return "TEXT"
        case .link: return "LINK"
        case .color: return "COLOR"
        case .image: return "IMAGE"
        }
    }
}

public struct ClipEntry: Codable, Identifiable, Equatable, Hashable, Sendable {
    public let id: String
    public let text: String
    public let hash: String
    public var sourceDevice: String
    public var createdAt: Int64
    public var contentType: String?
    public var imageBase64: String?

    public init(
        id: String = UUID().uuidString.lowercased(),
        text: String,
        hash: String? = nil,
        sourceDevice: String,
        createdAt: Int64 = Int64(Date().timeIntervalSince1970 * 1000),
        contentType: String? = "text",
        imageBase64: String? = nil
    ) {
        self.id = id
        self.text = text
        self.contentType = contentType
        self.imageBase64 = imageBase64
        if contentType == "image", let b64 = imageBase64 {
            self.hash = hash ?? CryptoAuth.sha256Hex(b64)
        } else {
            self.hash = hash ?? CryptoAuth.sha256Hex(text)
        }
        self.sourceDevice = sourceDevice
        self.createdAt = createdAt
    }

    public var isImage: Bool {
        contentType == "image" && !(imageBase64 ?? "").isEmpty
    }

    public var expectedHash: String {
        if isImage, let b64 = imageBase64 {
            return CryptoAuth.sha256Hex(b64)
        }
        return CryptoAuth.sha256Hex(text)
    }

    public var kind: ClipKind {
        if isImage {
            return .image
        }
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        if Self.isValidHexColor(trimmed) {
            return .color
        }
        if Self.isURL(trimmed) {
            return .link
        }
        return .text
    }

    public var displayTitle: String {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        if let firstLine = trimmed.split(whereSeparator: \.isNewline).first {
            let line = String(firstLine)
            return line.count > 64 ? String(line.prefix(61)) + "..." : line
        }
        return trimmed
    }

    public var displaySubtitle: String {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        if kind == .link, let url = URL(string: trimmed), let host = url.host {
            return host
        }
        let lines = trimmed.split(whereSeparator: \.isNewline)
        if lines.count > 1 {
            return lines.dropFirst().joined(separator: " ")
        }
        return ""
    }

    public var characterCount: Int {
        text.count
    }

    public var wordCount: Int {
        text.split { $0.isWhitespace || $0.isNewline }.count
    }

    public func relativeTimeString(nowMs: Int64 = Int64(Date().timeIntervalSince1970 * 1000)) -> String {
        let diffSec = max(0, (nowMs - createdAt) / 1000)
        if diffSec < 15 { return "Just now" }
        if diffSec < 60 { return "\(diffSec)s ago" }
        let diffMin = diffSec / 60
        if diffMin < 60 { return "\(diffMin) min ago" }
        let diffHours = diffMin / 60
        return "\(diffHours)h ago"
    }

    public var formattedTime: String {
        let date = Date(timeIntervalSince1970: TimeInterval(createdAt) / 1000.0)
        let formatter = DateFormatter()
        formatter.timeStyle = .short
        formatter.dateStyle = .none
        return "Today at \(formatter.string(from: date))"
    }

    private static func isURL(_ value: String) -> Bool {
        guard !value.contains(where: \.isWhitespace),
              let url = URL(string: value),
              let scheme = url.scheme?.lowercased(),
              (scheme == "http" || scheme == "https"),
              url.host != nil else {
            return false
        }
        return true
    }

    private static func isValidHexColor(_ value: String) -> Bool {
        let pattern = #"^#([A-Fa-f0-9]{6}|[A-Fa-f0-9]{8})$"#
        return value.range(of: pattern, options: .regularExpression) != nil
    }
}
