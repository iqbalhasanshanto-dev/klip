package dev.klip.android

import android.app.Application
import dev.klip.android.clipboard.ClipboardMonitor
import dev.klip.android.data.ClipboardHistoryStore
import dev.klip.android.data.KlipPreferences
import dev.klip.android.network.LocalHttpServer
import dev.klip.android.network.PeerSyncClient
import dev.klip.android.network.UdpDiscoveryManager
import dev.klip.android.update.UpdateManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File

class KlipApplication : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var preferences: KlipPreferences
        private set

    lateinit var historyStore: ClipboardHistoryStore
        private set

    lateinit var udpDiscovery: UdpDiscoveryManager
        private set

    lateinit var localHttpServer: LocalHttpServer
        private set

    lateinit var peerSyncClient: PeerSyncClient
        private set

    lateinit var clipboardMonitor: ClipboardMonitor
        private set

    lateinit var updateManager: UpdateManager
        private set

    override fun onCreate() {
        super.onCreate()
        preferences = KlipPreferences(this)
        historyStore = ClipboardHistoryStore(File(filesDir, "klip_history.json"))
        updateManager = UpdateManager(this, appScope)

        clipboardMonitor = ClipboardMonitor(
            context = this,
            store = historyStore,
            settingsProvider = { preferences.settings.value },
            onLocalClipCaptured = { entry ->
                localHttpServer.notifyLocalClip(entry)
                peerSyncClient.pushClipToPeers(entry)
            },
            scope = appScope,
        )

        udpDiscovery = UdpDiscoveryManager(
            context = this,
            settingsProvider = { preferences.settings.value },
            scope = appScope,
        )

        localHttpServer = LocalHttpServer(
            store = historyStore,
            settingsProvider = { preferences.settings.value },
            onRemoteClipReceived = { entry ->
                clipboardMonitor.writeRemoteClipToClipboard(entry)
            },
            scope = appScope,
        )

        peerSyncClient = PeerSyncClient(
            store = historyStore,
            settingsFlow = preferences.settings,
            discoveredPeersFlow = udpDiscovery.peers,
            onRemoteClipReceived = { entry ->
                clipboardMonitor.writeRemoteClipToClipboard(entry)
            },
            scope = appScope,
        )
    }
}
