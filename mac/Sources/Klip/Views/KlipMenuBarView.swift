import SwiftUI

public struct KlipMenuBarView: View {
    @Bindable var coordinator: KlipCoordinator
    @Environment(\.openWindow) private var openWindow
    @Environment(\.dismiss) private var dismiss
    @State private var searchText = ""

    public init(coordinator: KlipCoordinator) {
        self.coordinator = coordinator
    }

    private var filteredEntries: [ClipEntry] {
        let entries = coordinator.historyStore.entries
        let query = searchText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !query.isEmpty else { return Array(entries.prefix(12)) }
        return entries.filter {
            $0.text.localizedCaseInsensitiveContains(query) ||
            $0.sourceDevice.localizedCaseInsensitiveContains(query)
        }
    }

    public var body: some View {
        VStack(spacing: 0) {
            // Header
            HStack(spacing: 10) {
                Image(systemName: "doc.on.clipboard")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(KlipTheme.mint)

                Text("Klip")
                    .font(.system(size: 14, weight: .bold))
                    .foregroundStyle(KlipTheme.textPrimary)

                Spacer()

                HStack(spacing: 5) {
                    Circle()
                        .fill(coordinator.settings.autoSyncEnabled ? KlipTheme.mint : Color.gray)
                        .frame(width: 7, height: 7)
                    Text(syncStatusLabel)
                        .font(.system(size: 11, weight: .medium))
                        .foregroundStyle(KlipTheme.textSecondary)
                }
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 12)
            .background(KlipTheme.sidebar)

            // Quick search
            HStack(spacing: 8) {
                Image(systemName: "magnifyingglass")
                    .font(.system(size: 12))
                    .foregroundStyle(KlipTheme.textMuted)
                TextField("Search 8h clipboard...", text: $searchText)
                    .textFieldStyle(.plain)
                    .font(.system(size: 12))
                    .foregroundStyle(KlipTheme.textPrimary)
            }
            .padding(.horizontal, 10)
            .padding(.vertical, 7)
            .background(KlipTheme.card)
            .clipShape(RoundedRectangle(cornerRadius: 8))
            .overlay(RoundedRectangle(cornerRadius: 8).stroke(KlipTheme.border, lineWidth: 1))
            .padding(.horizontal, 12)
            .padding(.vertical, 8)

            Divider().overlay(KlipTheme.border)

            // Recent 8-hour clips
            if filteredEntries.isEmpty {
                VStack(spacing: 6) {
                    Text("No clips in the last 8 hours")
                        .font(.system(size: 12, weight: .medium))
                        .foregroundStyle(KlipTheme.textSecondary)
                    Text("Copy text or a URL on Mac or Galaxy to sync.")
                        .font(.system(size: 11))
                        .foregroundStyle(KlipTheme.textMuted)
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 36)
            } else {
                ScrollView {
                    LazyVStack(spacing: 6) {
                        ForEach(filteredEntries) { entry in
                            Button {
                                coordinator.copyEntryToClipboard(entry)
                            } label: {
                                VStack(alignment: .leading, spacing: 4) {
                                    HStack {
                                        Text(entry.kind.label)
                                            .font(.system(size: 9, weight: .semibold))
                                            .foregroundStyle(KlipTheme.mint)
                                        Spacer()
                                        if coordinator.lastCopiedId == entry.id {
                                            Text("Copied")
                                                .font(.system(size: 10, weight: .semibold))
                                                .foregroundStyle(KlipTheme.mint)
                                        } else {
                                            Text(entry.relativeTimeString())
                                                .font(.system(size: 10))
                                                .foregroundStyle(KlipTheme.textMuted)
                                        }
                                    }
                                    Text(entry.displayTitle)
                                        .font(.system(size: 12, weight: .medium))
                                        .foregroundStyle(KlipTheme.textPrimary)
                                        .lineLimit(2)
                                        .multilineTextAlignment(.leading)

                                    Text(entry.sourceDevice)
                                        .font(.system(size: 10))
                                        .foregroundStyle(KlipTheme.textMuted)
                                }
                                .padding(10)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .background(KlipTheme.card)
                                .clipShape(RoundedRectangle(cornerRadius: 8))
                                .overlay(
                                    RoundedRectangle(cornerRadius: 8)
                                        .stroke(
                                            coordinator.lastCopiedId == entry.id ? KlipTheme.mintBorder : KlipTheme.border,
                                            lineWidth: 1
                                        )
                                )
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(12)
                }
                .frame(maxHeight: 340)
            }

            Divider().overlay(KlipTheme.border)

            // Footer actions
            HStack {
                Button {
                    dismiss()
                    openWindow(id: "main")
                    NSApp.activate(ignoringOtherApps: true)
                    coordinator.onUIOpened()
                } label: {
                    Label("Open Klip", systemImage: "macwindow")
                        .font(.system(size: 12, weight: .medium))
                }
                .buttonStyle(.plain)
                .foregroundStyle(KlipTheme.mint)

                Spacer()

                Button("Quit") {
                    NSApp.terminate(nil)
                }
                .buttonStyle(.plain)
                .font(.system(size: 12))
                .foregroundStyle(KlipTheme.textMuted)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 10)
            .background(KlipTheme.sidebar)
        }
        .frame(width: 340)
        .background(KlipTheme.canvas)
        .onAppear {
            coordinator.onUIOpened()
        }
    }

    private var syncStatusLabel: String {
        if !coordinator.settings.autoSyncEnabled {
            return "Sync paused"
        }
        if let peer = coordinator.activePeers.first {
            return peer.deviceName
        }
        return "Listening"
    }
}
