package dev.klip.android.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.klip.android.data.KlipSettings
import dev.klip.android.ui.theme.KlipColors

@Composable
fun SettingsScreen(
    settings: KlipSettings,
    hasReadLogsPermission: Boolean,
    isAccessibilityEnabled: Boolean,
    currentVersion: String,
    isCheckingUpdates: Boolean,
    updateStatusMessage: String?,
    onCheckForUpdates: () -> Unit,
    onToggleAutoSync: (Boolean) -> Unit,
    onToggleSyncImages: (Boolean) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onSaveTokenAndName: (token: String, deviceName: String) -> Unit,
    onCopyAdbCommand: (String) -> Unit,
    onClearHistory: () -> Unit,
) {
    var tokenInput by remember(settings.sharedToken) { mutableStateOf(settings.sharedToken) }
    var nameInput by remember(settings.deviceName) { mutableStateOf(settings.deviceName) }
    val adbCommand = "adb shell pm grant dev.klip.android android.permission.READ_LOGS"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(KlipColors.Background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
    ) {
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "Settings",
            color = KlipColors.TextPrimary,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Klip, zero-cloud local clipboard sync.",
            color = KlipColors.TextSecondary,
            fontSize = 14.sp,
        )

        Spacer(modifier = Modifier.height(16.dp))

        // Auto-sync Toggle
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = KlipColors.SurfaceCard,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, KlipColors.BorderSubtle),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Automatic sync",
                        color = KlipColors.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Sync plain text & URLs with your Mac",
                        color = KlipColors.TextSecondary,
                        fontSize = 13.sp,
                    )
                }
                Switch(
                    checked = settings.autoSyncEnabled,
                    onCheckedChange = onToggleAutoSync,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = KlipColors.TextOnMint,
                        checkedTrackColor = KlipColors.Mint,
                        uncheckedThumbColor = KlipColors.TextSecondary,
                        uncheckedTrackColor = KlipColors.SurfaceCardElevated,
                    ),
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Sync Screenshots & Images Toggle
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = KlipColors.SurfaceCard,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, KlipColors.BorderSubtle),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Sync screenshots & images",
                        color = KlipColors.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Sync copied screenshots and images up to 5 MB",
                        color = KlipColors.TextSecondary,
                        fontSize = 13.sp,
                    )
                }
                Switch(
                    checked = settings.syncImagesEnabled,
                    onCheckedChange = onToggleSyncImages,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = KlipColors.TextOnMint,
                        checkedTrackColor = KlipColors.Mint,
                        uncheckedThumbColor = KlipColors.TextSecondary,
                        uncheckedTrackColor = KlipColors.SurfaceCardElevated,
                    ),
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Shared Auth Token & Device Name
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = KlipColors.SurfaceCard,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, KlipColors.BorderSubtle),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Shared Auth Token (X-Klip-Token)",
                    color = KlipColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Must match your Mac app for UDP 5051 discovery and HTTP 5050 sync.",
                    color = KlipColors.TextSecondary,
                    fontSize = 13.sp,
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = tokenInput,
                    onValueChange = { tokenInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = KlipColors.Background,
                        unfocusedContainerColor = KlipColors.Background,
                        focusedBorderColor = KlipColors.Mint,
                        unfocusedBorderColor = KlipColors.BorderSubtle,
                        focusedTextColor = KlipColors.TextPrimary,
                        unfocusedTextColor = KlipColors.TextPrimary,
                        cursorColor = KlipColors.Mint,
                    ),
                )

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "Device name",
                    color = KlipColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = KlipColors.Background,
                        unfocusedContainerColor = KlipColors.Background,
                        focusedBorderColor = KlipColors.Mint,
                        unfocusedBorderColor = KlipColors.BorderSubtle,
                        focusedTextColor = KlipColors.TextPrimary,
                        unfocusedTextColor = KlipColors.TextPrimary,
                        cursorColor = KlipColors.Mint,
                    ),
                )

                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = { onSaveTokenAndName(tokenInput, nameInput) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = KlipColors.Mint,
                        contentColor = KlipColors.TextOnMint,
                    ),
                ) {
                    Text("Save identity & token", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // History Retention
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = KlipColors.SurfaceCard,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, KlipColors.BorderSubtle),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "History retention",
                    color = KlipColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "8 hours (rolling) · Auto-purges entries older than 28,800s.",
                    color = KlipColors.TextSecondary,
                    fontSize = 13.sp,
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onClearHistory,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, KlipColors.BorderSubtle),
                ) {
                    Text("Clear 8-hour history", color = KlipColors.TextPrimary)
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Background Clipboard Access (ADB READ_LOGS + Zero-ADB fallbacks)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = KlipColors.SurfaceCard,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, KlipColors.BorderSubtle),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Background Phone → Mac",
                        color = KlipColors.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    val modeBadge = when {
                        isAccessibilityEnabled -> "Auto-capture active"
                        hasReadLogsPermission -> "READ_LOGS granted"
                        else -> "Zero-ADB setup"
                    }
                    Text(
                        text = modeBadge,
                        color = if (isAccessibilityEnabled || hasReadLogsPermission) KlipColors.Mint else KlipColors.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Enable Klip Auto-Capture in Accessibility Settings for zero-ADB background Phone → Mac sync (window content reading is disabled), or use the Quick Settings Tile / Share Sheet:",
                    color = KlipColors.TextSecondary,
                    fontSize = 13.sp,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onOpenAccessibilitySettings,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = KlipColors.Mint,
                        contentColor = KlipColors.TextOnMint,
                    ),
                ) {
                    Text(
                        if (isAccessibilityEnabled) "Accessibility Settings (Enabled)" else "Enable in Accessibility Settings",
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = KlipColors.Background,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, KlipColors.BorderSubtle),
                ) {
                    Text(
                        text = adbCommand,
                        color = KlipColors.Mint,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(10.dp),
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { onCopyAdbCommand(adbCommand) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, KlipColors.BorderMint),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = KlipColors.SurfaceSelected,
                        contentColor = KlipColors.Mint,
                    ),
                ) {
                    Text("Copy ADB command")
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Software Updates
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = KlipColors.SurfaceCard,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, KlipColors.BorderSubtle),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Software updates",
                    color = KlipColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = updateStatusMessage ?: "Current version: v$currentVersion",
                    color = KlipColors.TextSecondary,
                    fontSize = 13.sp,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onCheckForUpdates,
                    enabled = !isCheckingUpdates,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = KlipColors.Mint,
                        contentColor = KlipColors.TextOnMint,
                    ),
                ) {
                    Text(
                        if (isCheckingUpdates) "Checking..." else "Check for updates",
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}
