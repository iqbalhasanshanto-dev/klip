import AppKit
import SwiftUI

@main
struct KlipApp: App {
    @State private var coordinator = KlipCoordinator()

    init() {
        NSApplication.shared.setActivationPolicy(.accessory)
        coordinator.start()
    }

    var body: some Scene {
        MenuBarExtra("Klip", systemImage: "doc.on.clipboard") {
            KlipMenuBarView(coordinator: coordinator)
        }
        .menuBarExtraStyle(.window)

        Window("Klip", id: "main") {
            MainWindowView(coordinator: coordinator)
        }
        .windowStyle(.hiddenTitleBar)
        .defaultSize(width: 1080, height: 680)
    }
}
