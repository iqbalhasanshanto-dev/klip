import Foundation
import Observation

@MainActor
@Observable
public final class ClipboardHistoryStore {
    public private(set) var entries: [ClipEntry] = []
    public let retentionMs: Int64
    private let storageURL: URL?

    public init(
        retentionMs: Int64 = KlipSettings.retentionMs,
        storageURL: URL? = ClipboardHistoryStore.defaultStorageURL()
    ) {
        self.retentionMs = retentionMs
        self.storageURL = storageURL
        loadFromDisk()
        purgeExpired()
    }

    @discardableResult
    public func purgeExpired(nowMs: Int64 = ClipboardHistoryStore.currentEpochMs()) -> Int {
        let beforeCount = entries.count
        entries.removeAll { (nowMs - $0.createdAt) > retentionMs }
        let removed = beforeCount - entries.count
        if removed > 0 {
            saveToDisk()
        }
        return removed
    }

    @discardableResult
    public func upsert(_ entry: ClipEntry, nowMs: Int64 = ClipboardHistoryStore.currentEpochMs()) -> (entry: ClipEntry, deduplicated: Bool) {
        purgeExpired(nowMs: nowMs)

        // Ignore entries already older than the 8-hour window
        if (nowMs - entry.createdAt) > retentionMs {
            return (entry, false)
        }

        if let existingIndex = entries.firstIndex(where: { $0.hash == entry.hash }) {
            var existing = entries.remove(at: existingIndex)
            if entry.createdAt >= existing.createdAt {
                existing.createdAt = entry.createdAt
                existing.sourceDevice = entry.sourceDevice
            }
            entries.insert(existing, at: 0)
            entries.sort { $0.createdAt > $1.createdAt }
            saveToDisk()
            return (existing, true)
        } else {
            entries.insert(entry, at: 0)
            entries.sort { $0.createdAt > $1.createdAt }
            saveToDisk()
            return (entry, false)
        }
    }

    public func delete(id: String) {
        entries.removeAll { $0.id == id }
        saveToDisk()
    }

    public func clearAll() {
        entries.removeAll()
        saveToDisk()
    }

    public func clips(since epochMs: Int64, nowMs: Int64 = ClipboardHistoryStore.currentEpochMs()) -> [ClipEntry] {
        purgeExpired(nowMs: nowMs)
        return entries
            .filter { $0.createdAt > epochMs }
            .sorted { $0.createdAt > $1.createdAt }
    }

    nonisolated public static func currentEpochMs() -> Int64 {
        Int64(Date().timeIntervalSince1970 * 1000)
    }

    nonisolated public static func defaultStorageURL() -> URL? {
        guard let appSupport = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first else {
            return nil
        }
        let dir = appSupport.appendingPathComponent("Klip", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir.appendingPathComponent("history.json")
    }

    private func loadFromDisk() {
        guard let url = storageURL,
              let data = try? Data(contentsOf: url),
              let decoded = try? JSONDecoder().decode([ClipEntry].self, from: data) else {
            return
        }
        entries = decoded.sorted { $0.createdAt > $1.createdAt }
    }

    private func saveToDisk() {
        guard let url = storageURL,
              let data = try? JSONEncoder().encode(entries) else {
            return
        }
        try? data.write(to: url, options: .atomic)
    }
}
