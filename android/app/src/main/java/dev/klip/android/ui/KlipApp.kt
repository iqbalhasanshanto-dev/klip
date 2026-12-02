package dev.klip.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Assignment
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.klip.android.KlipApplication
import dev.klip.android.ui.theme.KlipColors
import kotlinx.coroutines.launch

enum class KlipTab(val label: String, val icon: ImageVector) {
    HISTORY("History", Icons.Outlined.Assignment),
    DEVICES("Devices", Icons.Outlined.Devices),
    SETTINGS("Settings", Icons.Outlined.Settings),
}

@Composable
fun KlipApp(
    app: KlipApplication,
    onReadCurrentClipboardText: () -> String?,
) {
    var selectedTab by remember { mutableStateOf(KlipTab.HISTORY) }
    val entries by app.historyStore.entries.collectAsStateWithLifecycle()
    val settings by app.preferences.settings.collectAsStateWithLifecycle()
    val discoveredPeers by app.udpDiscovery.peers.collectAsStateWithLifecycle()
    val connectedPeers by app.peerSyncClient.connectedPeerNames.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    fun showToastMessage(msg: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg)
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(KlipColors.Background),
        containerColor = KlipColors.Background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            NavigationBar(
                containerColor = KlipColors.Background,
                tonalElevation = 0.dp,
            ) {
                KlipTab.entries.forEach { tab ->
                    val selected = tab == selectedTab
                    NavigationBarItem(
                        selected = selected,
                        onClick = { selectedTab = tab },
                        icon = {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                            )
                        },
                        label = {
                            Text(
                                text = tab.label,
                                fontSize = 11.sp,
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = KlipColors.Mint,
                            selectedTextColor = KlipColors.Mint,
                            indicatorColor = KlipColors.MintMuted,
                            unselectedIconColor = KlipColors.TextSecondary,
                            unselectedTextColor = KlipColors.TextSecondary,
                        ),
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when (selectedTab) {
                KlipTab.HISTORY -> HistoryScreen(
                    entries = entries,
                    connectedPeers = connectedPeers,
                    autoSyncEnabled = settings.autoSyncEnabled,
                    onCopyEntry = { entry ->
                        app.clipboardMonitor.copyEntryToClipboardAndSync(entry)
                        showToastMessage("Copied & synced")
                    },
                    onAddManualClip = { text ->
                        app.clipboardMonitor.captureManualText(text)
                        showToastMessage("Saved & synced")
                    },
                    onPasteFromClipboard = onReadCurrentClipboardText,
                )

                KlipTab.DEVICES -> DevicesScreen(
                    settings = settings,
                    discoveredPeers = discoveredPeers,
                    connectedPeerNames = connectedPeers,
                    onSaveStaticPeerIp = { ip ->
                        app.preferences.updateStaticPeerIp(ip)
                        showToastMessage(if (ip.isBlank()) "Static IP cleared" else "Static IP saved")
                    },
                )

                KlipTab.SETTINGS -> SettingsScreen(
                    settings = settings,
                    hasReadLogsPermission = app.clipboardMonitor.hasReadLogsPermission(),
                    onToggleAutoSync = { enabled ->
                        app.preferences.updateAutoSyncEnabled(enabled)
                    },
                    onSaveTokenAndName = { token, name ->
                        app.preferences.updateSharedToken(token)
                        app.preferences.updateDeviceName(name)
                        showToastMessage("Token & device name saved")
                    },
                    onCopyAdbCommand = { cmd ->
                        app.clipboardMonitor.captureManualText(cmd)
                        showToastMessage("ADB command copied")
                    },
                    onClearHistory = {
                        app.historyStore.clearAll()
                        showToastMessage("History cleared")
                    },
                )
            }
        }
    }
}
