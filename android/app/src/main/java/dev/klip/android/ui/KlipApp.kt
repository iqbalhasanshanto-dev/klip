package dev.klip.android.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.klip.android.KlipApplication
import dev.klip.android.service.KlipAccessibilityService
import dev.klip.android.ui.theme.KlipColors
import dev.klip.android.update.AndroidReleaseInfo
import kotlinx.coroutines.launch

enum class KlipTab(val label: String, val icon: ImageVector) {
    HISTORY("History", Icons.AutoMirrored.Outlined.Assignment),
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
    val availableRelease by app.updateManager.availableRelease.collectAsStateWithLifecycle()
    val isCheckingUpdates by app.updateManager.isChecking.collectAsStateWithLifecycle()
    val downloadProgress by app.updateManager.downloadProgress.collectAsStateWithLifecycle()
    val updateStatusMessage by app.updateManager.statusMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var isAccessibilityEnabled by remember { mutableStateOf(KlipAccessibilityService.isEnabled(app)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isAccessibilityEnabled = KlipAccessibilityService.isEnabled(app)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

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
                    isAccessibilityEnabled = isAccessibilityEnabled,
                    currentVersion = app.updateManager.currentVersion,
                    isCheckingUpdates = isCheckingUpdates,
                    updateStatusMessage = updateStatusMessage,
                    onCheckForUpdates = { app.updateManager.checkForUpdates(manual = true) },
                    onToggleAutoSync = { enabled ->
                        app.preferences.updateAutoSyncEnabled(enabled)
                    },
                    onToggleSyncImages = { enabled ->
                        app.preferences.updateSyncImagesEnabled(enabled)
                    },
                    onOpenAccessibilitySettings = {
                        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        app.startActivity(intent)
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

    availableRelease?.let { release ->
        UpdateAvailableDialog(
            release = release,
            downloadProgress = downloadProgress,
            onUpdate = { app.updateManager.downloadAndInstallUpdate() },
            onSkip = { app.updateManager.skipAvailableVersion() },
        )
    }
}

@Composable
private fun UpdateAvailableDialog(
    release: AndroidReleaseInfo,
    downloadProgress: Float?,
    onUpdate: () -> Unit,
    onSkip: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onSkip,
        containerColor = KlipColors.SurfaceCard,
        titleContentColor = KlipColors.TextPrimary,
        textContentColor = KlipColors.TextPrimary,
        title = {
            Text(
                text = "Update available · v${release.version}",
                fontWeight = FontWeight.Bold,
                fontSize = 19.sp,
                color = KlipColors.Mint,
            )
        },
        text = {
            Column {
                Text(
                    text = release.notes.ifBlank { "A new version of Klip is ready to install." },
                    color = KlipColors.TextSecondary,
                    fontSize = 13.sp,
                )
                if (downloadProgress != null) {
                    Spacer(modifier = Modifier.height(14.dp))
                    LinearProgressIndicator(
                        progress = { downloadProgress },
                        modifier = Modifier.fillMaxWidth(),
                        color = KlipColors.Mint,
                        trackColor = KlipColors.SurfaceCardElevated,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onUpdate,
                enabled = downloadProgress == null,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = KlipColors.Mint,
                    contentColor = KlipColors.TextOnMint,
                ),
            ) {
                Text(if (downloadProgress == null) "Update" else "Downloading...", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onSkip, enabled = downloadProgress == null) {
                Text("Skip this version", color = KlipColors.TextSecondary)
            }
        },
    )
}
