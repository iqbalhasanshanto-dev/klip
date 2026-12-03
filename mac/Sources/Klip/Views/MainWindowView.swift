import SwiftUI

private enum SidebarSection: Hashable {
    case allClips
    case devices
    case settings
}

private enum ClipFilter: String, CaseIterable {
    case all = "All"
    case text = "Text"
    case links = "Links"
    case images = "Images"
    case colors = "Colors"
}

public struct MainWindowView: View {
    @Bindable var coordinator: KlipCoordinator

    @State private var selectedSection: SidebarSection = .allClips
    @State private var selectedFilter: ClipFilter = .all
    @State private var searchText = ""
    @State private var selectedEntryId: String?
    @State private var showNewClipSheet = false
    @State private var newClipText = ""
    @State private var staticProbeStatus: String?

    public init(coordinator: KlipCoordinator) {
        self.coordinator = coordinator
    }

    private var filteredEntries: [ClipEntry] {
        let base = coordinator.historyStore.entries.filter { entry in
            switch selectedFilter {
            case .all: return true
            case .text: return entry.kind == .text
            case .links: return entry.kind == .link
            case .images: return entry.kind == .image
            case .colors: return entry.kind == .color
            }
        }
        let query = searchText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !query.isEmpty else { return base }
        return base.filter {
            $0.text.localizedCaseInsensitiveContains(query) ||
            $0.sourceDevice.localizedCaseInsensitiveContains(query)
        }
    }

    private var selectedEntry: ClipEntry? {
        if let selectedEntryId,
           let match = filteredEntries.first(where: { $0.id == selectedEntryId }) {
            return match
        }
        return filteredEntries.first
    }

    public var body: some View {
        HStack(spacing: 0) {
            sidebarView
            Divider().overlay(KlipTheme.border)
            VStack(spacing: 0) {
                topBarView
                if let release = coordinator.updateManager.availableRelease {
                    updateBannerView(release)
                }
                Divider().overlay(KlipTheme.border)
                mainContentArea
                Divider().overlay(KlipTheme.border)
                bottomShortcutBar
            }
            .background(KlipTheme.canvas)
        }
        .frame(minWidth: 960, minHeight: 620)
        .background(KlipTheme.canvas)
        .preferredColorScheme(.dark)
        .onAppear {
            coordinator.onUIOpened()
            selectedEntryId = coordinator.historyStore.entries.first?.id
        }
        .sheet(isPresented: $showNewClipSheet) {
            newClipSheet
        }
    }

    // MARK: - Sidebar
    private var sidebarView: some View {
        VStack(alignment: .leading, spacing: 18) {
            HStack(spacing: 10) {
                klipLogoBadge
                VStack(alignment: .leading, spacing: 2) {
                    Text("Klip")
                        .font(.system(size: 17, weight: .bold))
                        .foregroundStyle(KlipTheme.textPrimary)
                    Text("A little less copying.")
                        .font(.system(size: 11))
                        .foregroundStyle(KlipTheme.textMuted)
                }
            }
            .padding(.horizontal, 10)
            .padding(.top, 16)

            VStack(spacing: 4) {
                sidebarRow(
                    title: "All clips",
                    icon: "clipboard",
                    badge: "\(coordinator.historyStore.entries.count)",
                    isSelected: selectedSection == .allClips
                ) {
                    selectedSection = .allClips
                }

                sidebarRow(
                    title: "Devices",
                    icon: "laptopcomputer.and.iphone",
                    badge: "\(coordinator.activePeers.count)",
                    isSelected: selectedSection == .devices
                ) {
                    selectedSection = .devices
                }
            }

            Divider().overlay(KlipTheme.border)

            VStack(alignment: .leading, spacing: 10) {
                Text("YOUR DEVICES")
                    .font(.system(size: 10, weight: .semibold))
                    .foregroundStyle(KlipTheme.textMuted)

                deviceStatusRow(
                    name: coordinator.settings.deviceName,
                    subtitle: "This device",
                    icon: "laptopcomputer",
                    isOnline: true
                )

                ForEach(coordinator.peers) { peer in
                    deviceStatusRow(
                        name: peer.deviceName,
                        subtitle: peer.isOnline() ? "Connected" : "Offline",
                        icon: peer.platform == "android" ? "iphone" : "laptopcomputer",
                        isOnline: peer.isOnline()
                    )
                }
            }
            .padding(.horizontal, 10)

            Spacer()

            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 6) {
                    Image(systemName: "arrow.triangle.2.circlepath")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundStyle(KlipTheme.mint)
                    Text(coordinator.settings.autoSyncEnabled ? "Auto-sync is on" : "Auto-sync paused")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundStyle(KlipTheme.mint)
                }
                Text("Copy on either device. Done.")
                    .font(.system(size: 11))
                    .foregroundStyle(KlipTheme.textSecondary)
            }
            .padding(12)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(KlipTheme.mintSubtle)
            .clipShape(RoundedRectangle(cornerRadius: 10))
            .overlay(RoundedRectangle(cornerRadius: 10).stroke(KlipTheme.mintBorder.opacity(0.4), lineWidth: 1))

            sidebarRow(
                title: "Settings",
                icon: "gearshape",
                badge: nil,
                isSelected: selectedSection == .settings
            ) {
                selectedSection = .settings
            }

            Text("Klip v\(coordinator.updateManager.currentVersion)")
                .font(.system(size: 11))
                .foregroundStyle(KlipTheme.textMuted)
                .padding(.horizontal, 10)
                .padding(.bottom, 12)
        }
        .padding(.horizontal, 14)
        .frame(width: 220)
        .background(KlipTheme.sidebar)
    }

    @ViewBuilder
    private var klipLogoBadge: some View {
        if let url = Bundle.main.url(forResource: "KlipMark", withExtension: "png")
            ?? Bundle.module.url(forResource: "KlipMark", withExtension: "png"),
           let nsImage = NSImage(contentsOf: url) {
            Image(nsImage: nsImage)
                .resizable()
                .interpolation(.high)
                .frame(width: 34, height: 34)
                .clipShape(RoundedRectangle(cornerRadius: 8))
        } else {
            RoundedRectangle(cornerRadius: 8)
                .fill(Color.black)
                .frame(width: 34, height: 34)
                .overlay(
                    Text("K")
                        .font(.system(size: 16, weight: .heavy))
                        .foregroundStyle(.white)
                )
        }
    }

    private func sidebarRow(title: String, icon: String, badge: String?, isSelected: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 10) {
                Image(systemName: icon)
                    .font(.system(size: 13))
                    .frame(width: 18, alignment: .center)
                    .foregroundStyle(isSelected ? KlipTheme.mint : KlipTheme.textSecondary)
                Text(title)
                    .font(.system(size: 13, weight: isSelected ? .semibold : .regular))
                    .foregroundStyle(isSelected ? KlipTheme.mint : KlipTheme.textPrimary)
                Spacer()
                if let badge {
                    Text(badge)
                        .font(.system(size: 11, weight: .medium))
                        .foregroundStyle(isSelected ? KlipTheme.mint : KlipTheme.textMuted)
                }
            }
            .padding(.horizontal, 10)
            .padding(.vertical, 8)
            .background(isSelected ? KlipTheme.mintSubtle : Color.clear)
            .clipShape(RoundedRectangle(cornerRadius: 8))
        }
        .buttonStyle(.plain)
    }

    private func deviceStatusRow(name: String, subtitle: String, icon: String, isOnline: Bool) -> some View {
        HStack(spacing: 10) {
            Image(systemName: icon)
                .font(.system(size: 13))
                .frame(width: 18, alignment: .center)
                .foregroundStyle(KlipTheme.textSecondary)
            VStack(alignment: .leading, spacing: 1) {
                Text(name)
                    .font(.system(size: 12, weight: .medium))
                    .foregroundStyle(KlipTheme.textPrimary)
                    .lineLimit(1)
                Text(subtitle)
                    .font(.system(size: 10))
                    .foregroundStyle(KlipTheme.textMuted)
            }
            Spacer()
            Circle()
                .fill(isOnline ? KlipTheme.mint : Color.gray.opacity(0.5))
                .frame(width: 6, height: 6)
        }
    }

    // MARK: - Top Bar
    private var topBarView: some View {
        HStack(spacing: 12) {
            HStack(spacing: 8) {
                Image(systemName: "magnifyingglass")
                    .foregroundStyle(KlipTheme.textMuted)
                TextField("Search your clipboard...", text: $searchText)
                    .textFieldStyle(.plain)
                    .font(.system(size: 13))
                    .foregroundStyle(KlipTheme.textPrimary)
                Text("⌘ K")
                    .font(.system(size: 11, weight: .medium))
                    .foregroundStyle(KlipTheme.textMuted)
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 7)
            .background(KlipTheme.card)
            .clipShape(RoundedRectangle(cornerRadius: 8))
            .overlay(RoundedRectangle(cornerRadius: 8).stroke(KlipTheme.border, lineWidth: 1))

            Spacer()

            HStack(spacing: 6) {
                Image(systemName: "arrow.triangle.2.circlepath")
                    .foregroundStyle(coordinator.settings.autoSyncEnabled ? KlipTheme.mint : KlipTheme.textMuted)
                Text(coordinator.settings.autoSyncEnabled ? "Auto-sync is on" : "Auto-sync paused")
                    .font(.system(size: 12, weight: .medium))
                    .foregroundStyle(KlipTheme.textSecondary)
            }

            Button {
                newClipText = ""
                showNewClipSheet = true
            } label: {
                HStack(spacing: 4) {
                    Image(systemName: "plus")
                    Text("New")
                }
                .font(.system(size: 12, weight: .medium))
                .foregroundStyle(KlipTheme.textPrimary)
                .padding(.horizontal, 12)
                .padding(.vertical, 6)
                .background(KlipTheme.cardElevated)
                .clipShape(RoundedRectangle(cornerRadius: 8))
                .overlay(RoundedRectangle(cornerRadius: 8).stroke(KlipTheme.border, lineWidth: 1))
            }
            .buttonStyle(.plain)
        }
        .padding(.horizontal, 20)
        .padding(.vertical, 12)
    }

    // MARK: - Main Content
    @ViewBuilder
    private var mainContentArea: some View {
        switch selectedSection {
        case .allClips:
            clipsWorkspaceView
        case .devices:
            devicesView
        case .settings:
            settingsView
        }
    }

    private var clipsWorkspaceView: some View {
        HStack(spacing: 0) {
            VStack(alignment: .leading, spacing: 14) {
                VStack(alignment: .leading, spacing: 4) {
                    Text("All clips")
                        .font(.system(size: 24, weight: .bold))
                        .foregroundStyle(KlipTheme.textPrimary)
                    Text("8-hour rolling history · Copy on your Mac or Galaxy to sync automatically.")
                        .font(.system(size: 12))
                        .foregroundStyle(KlipTheme.textSecondary)
                }

                HStack(spacing: 8) {
                    ForEach(ClipFilter.allCases, id: \.self) { filter in
                        Button {
                            selectedFilter = filter
                        } label: {
                            Text(filter.rawValue)
                                .font(.system(size: 12, weight: .medium))
                                .foregroundStyle(selectedFilter == filter ? KlipTheme.textOnMint : KlipTheme.textSecondary)
                                .padding(.horizontal, 12)
                                .padding(.vertical, 6)
                                .background(selectedFilter == filter ? KlipTheme.mint : KlipTheme.card)
                                .clipShape(RoundedRectangle(cornerRadius: 8))
                        }
                        .buttonStyle(.plain)
                    }
                    Spacer()
                    if !coordinator.historyStore.entries.isEmpty {
                        Button("Clear all") {
                            coordinator.historyStore.clearAll()
                            selectedEntryId = nil
                        }
                        .buttonStyle(.plain)
                        .font(.system(size: 11, weight: .medium))
                        .foregroundStyle(KlipTheme.textSecondary)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 4)
                        .background(KlipTheme.card)
                        .clipShape(RoundedRectangle(cornerRadius: 6))
                    }
                    Text("Newest first")
                        .font(.system(size: 11))
                        .foregroundStyle(KlipTheme.textMuted)
                }

                if filteredEntries.isEmpty {
                    VStack(spacing: 8) {
                        Image(systemName: "clipboard")
                            .font(.system(size: 28))
                            .foregroundStyle(KlipTheme.textMuted)
                        Text("No clipboard entries yet")
                            .font(.system(size: 14, weight: .medium))
                            .foregroundStyle(KlipTheme.textSecondary)
                        Text("Entries older than 8 hours are automatically purged.")
                            .font(.system(size: 12))
                            .foregroundStyle(KlipTheme.textMuted)
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else {
                    ScrollView {
                        LazyVGrid(columns: [GridItem(.flexible(), spacing: 12), GridItem(.flexible(), spacing: 12)], spacing: 12) {
                            ForEach(filteredEntries) { entry in
                                clipCardView(entry)
                            }
                        }
                        .padding(.bottom, 16)
                    }
                }
            }
            .padding(20)
            .frame(maxWidth: .infinity, maxHeight: .infinity)

            Divider().overlay(KlipTheme.border)
            inspectorView
        }
    }

    private func clipCardView(_ entry: ClipEntry) -> some View {
        let isSelected = selectedEntry?.id == entry.id
        return Button {
            selectedEntryId = entry.id
            coordinator.copyEntryToClipboard(entry)
        } label: {
            VStack(alignment: .leading, spacing: 8) {
                HStack {
                    Label(entry.kind.label, systemImage: iconForKind(entry.kind))
                        .font(.system(size: 10, weight: .semibold))
                        .foregroundStyle(isSelected ? KlipTheme.mint : KlipTheme.textSecondary)
                    Spacer()
                    if coordinator.lastCopiedId == entry.id {
                        Text("Copied")
                            .font(.system(size: 10, weight: .semibold))
                            .foregroundStyle(KlipTheme.mint)
                    }
                }

                HStack(alignment: .top, spacing: 10) {
                    if entry.isImage,
                       let b64 = entry.imageBase64,
                       let imgData = Data(base64Encoded: b64),
                       let nsImage = NSImage(data: imgData) {
                        Image(nsImage: nsImage)
                            .resizable()
                            .aspectRatio(contentMode: .fill)
                            .frame(maxWidth: .infinity)
                            .frame(height: 68)
                            .clipped()
                            .clipShape(RoundedRectangle(cornerRadius: 8))
                    } else {
                        VStack(alignment: .leading, spacing: 4) {
                            Text(entry.displayTitle)
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundStyle(KlipTheme.textPrimary)
                                .lineLimit(2)
                                .multilineTextAlignment(.leading)

                            if !entry.displaySubtitle.isEmpty {
                                Text(entry.displaySubtitle)
                                    .font(.system(size: 11))
                                    .foregroundStyle(KlipTheme.textSecondary)
                                    .lineLimit(2)
                                    .multilineTextAlignment(.leading)
                            }
                        }
                        Spacer(minLength: 0)
                        if entry.kind == .color, let swatch = Color(hexString: entry.text) {
                            RoundedRectangle(cornerRadius: 6)
                                .fill(swatch)
                                .frame(width: 32, height: 32)
                                .overlay(RoundedRectangle(cornerRadius: 6).stroke(KlipTheme.border, lineWidth: 1))
                        }
                    }
                }

                Spacer(minLength: 4)

                HStack {
                    Text(entry.sourceDevice)
                        .font(.system(size: 10))
                        .foregroundStyle(KlipTheme.textMuted)
                    Spacer()
                    Text(entry.relativeTimeString())
                        .font(.system(size: 10))
                        .foregroundStyle(KlipTheme.textMuted)
                }
            }
            .padding(14)
            .frame(maxWidth: .infinity, minHeight: 120, alignment: .topLeading)
            .background(isSelected ? KlipTheme.mintSubtle : KlipTheme.card)
            .clipShape(RoundedRectangle(cornerRadius: 12))
            .overlay(
                RoundedRectangle(cornerRadius: 12)
                    .stroke(isSelected ? KlipTheme.mintBorder : KlipTheme.border, lineWidth: 1)
            )
        }
        .buttonStyle(.plain)
    }

    private var inspectorView: some View {
        VStack(alignment: .leading, spacing: 16) {
            Text("CLIP DETAILS")
                .font(.system(size: 10, weight: .semibold))
                .foregroundStyle(KlipTheme.textMuted)

            if let entry = selectedEntry {
                if entry.isImage,
                   let b64 = entry.imageBase64,
                   let imgData = Data(base64Encoded: b64),
                   let nsImage = NSImage(data: imgData) {
                    Image(nsImage: nsImage)
                        .resizable()
                        .aspectRatio(contentMode: .fit)
                        .frame(maxWidth: .infinity, minHeight: 160, maxHeight: 260)
                        .padding(8)
                        .background(KlipTheme.card)
                        .clipShape(RoundedRectangle(cornerRadius: 12))
                        .overlay(RoundedRectangle(cornerRadius: 12).stroke(KlipTheme.border, lineWidth: 1))
                } else {
                    ScrollView {
                        Text(entry.text)
                            .font(.system(size: 14, weight: .medium))
                            .foregroundStyle(KlipTheme.textPrimary)
                            .textSelection(.enabled)
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }
                    .padding(16)
                    .frame(maxWidth: .infinity, minHeight: 180, maxHeight: 260, alignment: .topLeading)
                    .background(KlipTheme.card)
                    .clipShape(RoundedRectangle(cornerRadius: 12))
                    .overlay(RoundedRectangle(cornerRadius: 12).stroke(KlipTheme.border, lineWidth: 1))
                }

                VStack(spacing: 10) {
                    metadataRow("Device", value: entry.sourceDevice)
                    metadataRow("Added", value: entry.formattedTime)
                    metadataRow("Size", value: "\(entry.characterCount) characters · \(entry.wordCount) words")
                    metadataRow("SHA-256", value: String(entry.hash.prefix(12)) + "…")
                }

                Spacer()

                Button {
                    coordinator.copyEntryToClipboard(entry)
                } label: {
                    Text(coordinator.lastCopiedId == entry.id ? "Copied to clipboard" : "Copy to clipboard")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(KlipTheme.textOnMint)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 11)
                        .background(KlipTheme.mint)
                        .clipShape(RoundedRectangle(cornerRadius: 10))
                }
                .buttonStyle(.plain)

                Button(role: .destructive) {
                    coordinator.historyStore.delete(id: entry.id)
                } label: {
                    Text("Delete entry")
                        .font(.system(size: 12))
                        .foregroundStyle(KlipTheme.textMuted)
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.plain)
            } else {
                Text("Select a clip to inspect its details.")
                    .font(.system(size: 12))
                    .foregroundStyle(KlipTheme.textMuted)
                Spacer()
            }
        }
        .padding(20)
        .frame(width: 300)
        .background(KlipTheme.canvas)
    }

    private func metadataRow(_ label: String, value: String) -> some View {
        HStack {
            Text(label)
                .font(.system(size: 12))
                .foregroundStyle(KlipTheme.textMuted)
            Spacer()
            Text(value)
                .font(.system(size: 12, weight: .medium))
                .foregroundStyle(KlipTheme.textSecondary)
        }
    }

    // MARK: - Devices View
    private var devicesView: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                VStack(alignment: .leading, spacing: 4) {
                    Text("Your devices")
                        .font(.system(size: 24, weight: .bold))
                        .foregroundStyle(KlipTheme.textPrimary)
                    Text("Automatic LAN discovery on UDP 5051 · Real-time sync on HTTP/SSE 5050.")
                        .font(.system(size: 12))
                        .foregroundStyle(KlipTheme.textSecondary)
                }

                LazyVGrid(columns: [GridItem(.flexible(), spacing: 14), GridItem(.flexible(), spacing: 14)], spacing: 14) {
                    deviceCard(
                        title: coordinator.settings.deviceName,
                        subtitle: "This device · macOS",
                        status: "Auto-sync enabled",
                        isOnline: true
                    )

                    ForEach(coordinator.peers) { peer in
                        let online = peer.isOnline()
                        deviceCard(
                            title: peer.deviceName,
                            subtitle: "\(peer.host):\(peer.httpPort) · \(peer.platform)",
                            status: online ? "Connected" : "Offline",
                            isOnline: online,
                            onRemove: online ? nil : {
                                coordinator.removePeer(deviceId: peer.deviceId)
                            }
                        )
                    }
                }

                VStack(alignment: .leading, spacing: 8) {
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Pairing Token (X-Klip-Token)")
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundStyle(KlipTheme.textPrimary)
                            Text("Both your Mac and Galaxy must use the same 6-digit code or token in Settings.")
                                .font(.system(size: 12))
                                .foregroundStyle(KlipTheme.textSecondary)
                        }
                        Spacer()
                        Text(coordinator.settings.sharedToken)
                            .font(.system(size: 15, weight: .bold, design: .monospaced))
                            .foregroundStyle(KlipTheme.mint)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 6)
                            .background(KlipTheme.mintSubtle)
                            .clipShape(RoundedRectangle(cornerRadius: 8))
                    }
                }
                .padding(16)
                .background(KlipTheme.card)
                .clipShape(RoundedRectangle(cornerRadius: 12))
                .overlay(RoundedRectangle(cornerRadius: 12).stroke(KlipTheme.border, lineWidth: 1))

                VStack(alignment: .leading, spacing: 10) {
                    Text("Optional Static / Tailscale IP Override")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(KlipTheme.textPrimary)
                    Text("Use this if your mobile hotspot or network blocks UDP broadcast discovery.")
                        .font(.system(size: 12))
                        .foregroundStyle(KlipTheme.textSecondary)

                    HStack(spacing: 10) {
                        TextField("Peer IP (e.g. 100.64.0.12 or 192.168.1.42)", text: $coordinator.settings.staticPeerIP)
                            .textFieldStyle(.plain)
                            .padding(9)
                            .background(KlipTheme.cardElevated)
                            .clipShape(RoundedRectangle(cornerRadius: 8))

                        Button("Connect") {
                            let ip = coordinator.settings.staticPeerIP
                            let port = coordinator.settings.staticPeerPort
                            Task {
                                if let peer = await coordinator.syncClient.probeStaticPeer(host: ip, port: port) {
                                    staticProbeStatus = "Connected to \(peer.deviceName)"
                                } else {
                                    staticProbeStatus = "Could not reach \(ip):\(port)"
                                }
                            }
                        }
                        .buttonStyle(.plain)
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundStyle(KlipTheme.textOnMint)
                        .padding(.horizontal, 14)
                        .padding(.vertical, 9)
                        .background(KlipTheme.mint)
                        .clipShape(RoundedRectangle(cornerRadius: 8))
                    }

                    if let staticProbeStatus {
                        Text(staticProbeStatus)
                            .font(.system(size: 11))
                            .foregroundStyle(KlipTheme.mint)
                    }
                }
                .padding(16)
                .background(KlipTheme.card)
                .clipShape(RoundedRectangle(cornerRadius: 12))
                .overlay(RoundedRectangle(cornerRadius: 12).stroke(KlipTheme.border, lineWidth: 1))
            }
            .padding(24)
        }
    }

    private func deviceCard(title: String, subtitle: String, status: String, isOnline: Bool, onRemove: (() -> Void)? = nil) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .top) {
                Text(title)
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(KlipTheme.textPrimary)
                Spacer()
                if let onRemove {
                    Button {
                        onRemove()
                    } label: {
                        Image(systemName: "xmark.circle")
                            .font(.system(size: 14))
                            .foregroundStyle(KlipTheme.textMuted)
                    }
                    .buttonStyle(.plain)
                    .help("Remove offline device")
                }
            }
            Text(subtitle)
                .font(.system(size: 12))
                .foregroundStyle(KlipTheme.textSecondary)
            HStack(spacing: 6) {
                Circle()
                    .fill(isOnline ? KlipTheme.mint : Color.gray)
                    .frame(width: 7, height: 7)
                Text(status)
                    .font(.system(size: 12, weight: .medium))
                    .foregroundStyle(isOnline ? KlipTheme.mint : KlipTheme.textMuted)
            }
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(KlipTheme.card)
        .clipShape(RoundedRectangle(cornerRadius: 12))
        .overlay(RoundedRectangle(cornerRadius: 12).stroke(KlipTheme.border, lineWidth: 1))
    }

    // MARK: - Settings View
    private var settingsView: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Text("Settings")
                    .font(.system(size: 24, weight: .bold))
                    .foregroundStyle(KlipTheme.textPrimary)

                settingCard {
                    Toggle(isOn: Binding(
                        get: { coordinator.settings.launchAtLogin },
                        set: { coordinator.settings.setLaunchAtLogin($0) }
                    )) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Launch at login")
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundStyle(KlipTheme.textPrimary)
                            Text(coordinator.settings.launchAtLoginStatus ?? "Keep automatic sync ready when your Mac starts.")
                                .font(.system(size: 12))
                                .foregroundStyle(KlipTheme.textSecondary)
                        }
                    }
                    .tint(KlipTheme.mint)
                }

                settingCard {
                    Toggle(isOn: $coordinator.settings.autoSyncEnabled) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Automatic clipboard sync")
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundStyle(KlipTheme.textPrimary)
                            Text("Sync plain text and URLs across paired devices on your local network.")
                                .font(.system(size: 12))
                                .foregroundStyle(KlipTheme.textSecondary)
                        }
                    }
                    .tint(KlipTheme.mint)
                }

                settingCard {
                    Toggle(isOn: $coordinator.settings.captureLocalClipboard) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Capture clipboard on this Mac")
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundStyle(KlipTheme.textPrimary)
                            Text("Watch NSPasteboard changes in the background.")
                                .font(.system(size: 12))
                                .foregroundStyle(KlipTheme.textSecondary)
                        }
                    }
                    .tint(KlipTheme.mint)
                }

                settingCard {
                    Toggle(isOn: $coordinator.settings.syncImagesEnabled) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Sync screenshots & images")
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundStyle(KlipTheme.textPrimary)
                            Text("Sync copied screenshots and images up to 5 MB across paired devices.")
                                .font(.system(size: 12))
                                .foregroundStyle(KlipTheme.textSecondary)
                        }
                    }
                    .tint(KlipTheme.mint)
                }

                settingCard {
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Shared Auth Token (X-Klip-Token)")
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundStyle(KlipTheme.textPrimary)
                            Text("Enter the same token on your Galaxy S24 Ultra to pair.")
                                .font(.system(size: 12))
                                .foregroundStyle(KlipTheme.textSecondary)
                        }
                        Spacer()
                        TextField("Token", text: $coordinator.settings.sharedToken)
                            .textFieldStyle(.plain)
                            .multilineTextAlignment(.trailing)
                            .font(.system(size: 13, weight: .semibold, design: .monospaced))
                            .foregroundStyle(KlipTheme.mint)
                            .frame(width: 140)
                            .padding(7)
                            .background(KlipTheme.cardElevated)
                            .clipShape(RoundedRectangle(cornerRadius: 6))

                        Button("Regenerate") {
                            coordinator.settings.regeneratePairingToken()
                        }
                        .buttonStyle(.plain)
                        .font(.system(size: 11, weight: .medium))
                        .foregroundStyle(KlipTheme.textSecondary)
                    }
                }

                settingCard {
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("History retention")
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundStyle(KlipTheme.textPrimary)
                            Text("Entries older than 8 hours (28,800s) are automatically purged.")
                                .font(.system(size: 12))
                                .foregroundStyle(KlipTheme.textSecondary)
                        }
                        Spacer()
                        Text("8 hours")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundStyle(KlipTheme.mint)
                    }
                }

                settingCard {
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Software updates")
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundStyle(KlipTheme.textPrimary)
                            Text(coordinator.updateManager.statusMessage ?? "Current version: v\(coordinator.updateManager.currentVersion)")
                                .font(.system(size: 12))
                                .foregroundStyle(KlipTheme.textSecondary)
                        }
                        Spacer()
                        Button(coordinator.updateManager.isChecking ? "Checking..." : "Check for updates") {
                            Task {
                                await coordinator.updateManager.checkForUpdates(manual: true)
                            }
                        }
                        .buttonStyle(.plain)
                        .disabled(coordinator.updateManager.isChecking)
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundStyle(KlipTheme.textOnMint)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 7)
                        .background(KlipTheme.mint)
                        .clipShape(RoundedRectangle(cornerRadius: 8))
                    }
                }

                settingCard {
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Clear clipboard history")
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundStyle(KlipTheme.textPrimary)
                            Text("Removes all local 8-hour entries on this Mac.")
                                .font(.system(size: 12))
                                .foregroundStyle(KlipTheme.textSecondary)
                        }
                        Spacer()
                        Button("Clear now") {
                            coordinator.historyStore.clearAll()
                        }
                        .buttonStyle(.plain)
                        .font(.system(size: 12, weight: .medium))
                        .foregroundStyle(Color.red.opacity(0.85))
                    }
                }
            }
            .padding(24)
        }
    }

    private func updateBannerView(_ release: ReleaseInfo) -> some View {
        HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 3) {
                Text("Update available · v\(release.version)")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(KlipTheme.mint)
                if !release.notes.isEmpty {
                    Text(release.notes)
                        .font(.system(size: 11))
                        .foregroundStyle(KlipTheme.textSecondary)
                        .lineLimit(2)
                }
            }
            Spacer()
            Button("Skip this version") {
                coordinator.updateManager.skipAvailableVersion()
            }
            .buttonStyle(.plain)
            .font(.system(size: 12, weight: .medium))
            .foregroundStyle(KlipTheme.textSecondary)
            .padding(.horizontal, 10)
            .padding(.vertical, 6)

            Button(coordinator.updateManager.isDownloading ? "Downloading..." : "Update") {
                Task {
                    await coordinator.updateManager.downloadAndRevealUpdate()
                }
            }
            .buttonStyle(.plain)
            .disabled(coordinator.updateManager.isDownloading)
            .font(.system(size: 12, weight: .semibold))
            .foregroundStyle(KlipTheme.textOnMint)
            .padding(.horizontal, 12)
            .padding(.vertical, 6)
            .background(KlipTheme.mint)
            .clipShape(RoundedRectangle(cornerRadius: 8))
        }
        .padding(.horizontal, 20)
        .padding(.vertical, 10)
        .background(KlipTheme.mintSubtle)
    }

    private func settingCard<Content: View>(@ViewBuilder content: () -> Content) -> some View {
        content()
            .padding(16)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(KlipTheme.card)
            .clipShape(RoundedRectangle(cornerRadius: 12))
            .overlay(RoundedRectangle(cornerRadius: 12).stroke(KlipTheme.border, lineWidth: 1))
    }

    // MARK: - Bottom Bar & New Clip Sheet
    private var bottomShortcutBar: some View {
        HStack(spacing: 16) {
            Text("Click any card to copy")
                .font(.system(size: 11))
                .foregroundStyle(KlipTheme.textMuted)
            Spacer()
            Text("Zero-cloud · Local network only")
                .font(.system(size: 11))
                .foregroundStyle(KlipTheme.textMuted)
        }
        .padding(.horizontal, 20)
        .padding(.vertical, 8)
        .background(KlipTheme.sidebar)
    }

    private var newClipSheet: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text("New manual clip")
                .font(.system(size: 16, weight: .bold))
                .foregroundStyle(KlipTheme.textPrimary)

            TextEditor(text: $newClipText)
                .font(.system(size: 13))
                .scrollContentBackground(.hidden)
                .padding(8)
                .frame(height: 140)
                .background(KlipTheme.card)
                .clipShape(RoundedRectangle(cornerRadius: 8))
                .overlay(RoundedRectangle(cornerRadius: 8).stroke(KlipTheme.border, lineWidth: 1))

            HStack {
                Spacer()
                Button("Cancel") {
                    showNewClipSheet = false
                }
                .buttonStyle(.plain)
                .foregroundStyle(KlipTheme.textSecondary)

                Button("Copy & Sync") {
                    coordinator.addManualClip(newClipText)
                    showNewClipSheet = false
                }
                .buttonStyle(.plain)
                .font(.system(size: 12, weight: .semibold))
                .foregroundStyle(KlipTheme.textOnMint)
                .padding(.horizontal, 14)
                .padding(.vertical, 7)
                .background(KlipTheme.mint)
                .clipShape(RoundedRectangle(cornerRadius: 8))
            }
        }
        .padding(20)
        .frame(width: 420)
        .background(KlipTheme.canvas)
    }

    private func iconForKind(_ kind: ClipKind) -> String {
        switch kind {
        case .text: return "textformat"
        case .link: return "link"
        case .color: return "paintpalette"
        case .image: return "photo"
        }
    }
}
