package dev.klip.android.ui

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LaptopMac
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.klip.android.data.KlipSettings
import dev.klip.android.network.DiscoveredPeer
import dev.klip.android.ui.theme.KlipColors

@Composable
fun DevicesScreen(
    settings: KlipSettings,
    discoveredPeers: List<DiscoveredPeer>,
    connectedPeerNames: List<String>,
    onSaveStaticPeerIp: (String) -> Unit,
) {
    var staticIpInput by remember(settings.staticPeerIp) { mutableStateOf(settings.staticPeerIp) }
    val now = System.currentTimeMillis()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(KlipColors.Background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
    ) {
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "Devices",
            color = KlipColors.TextPrimary,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Your clipboard, connected.",
            color = KlipColors.TextSecondary,
            fontSize = 14.sp,
        )

        Spacer(modifier = Modifier.height(16.dp))

        // Status Banner Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = KlipColors.SurfaceSelected,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, KlipColors.BorderMint),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.Sync,
                        contentDescription = null,
                        tint = KlipColors.Mint,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = if (settings.autoSyncEnabled) "Auto-sync is on" else "Auto-sync is paused",
                        color = KlipColors.Mint,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (connectedPeerNames.isNotEmpty()) {
                        "Connected to ${connectedPeerNames.joinToString(", ")} on local network."
                    } else {
                        "Listening on UDP 5051 and HTTP 5050."
                    },
                    color = KlipColors.TextSecondary,
                    fontSize = 13.sp,
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Pairing Token Hint Card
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
                        text = "Pairing Token (X-Klip-Token)",
                        color = KlipColors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Enter the same code/token on your Mac in Settings to pair.",
                        color = KlipColors.TextSecondary,
                        fontSize = 12.sp,
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Surface(
                    color = KlipColors.SurfaceSelected,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, KlipColors.BorderMint),
                ) {
                    Text(
                        text = settings.sharedToken,
                        color = KlipColors.Mint,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // This Device Card
        DeviceCard(
            name = settings.deviceName,
            subtitle = "This device · Android",
            statusText = "HTTP :5050 · UDP :5051",
            isOnline = true,
            isMac = false,
        )

        // Discovered Peers
        for (peer in discoveredPeers) {
            Spacer(modifier = Modifier.height(12.dp))
            val online = peer.isOnline(now)
            DeviceCard(
                name = peer.deviceName,
                subtitle = "${if (online) "Connected" else "Offline"} · ${peer.ipAddress}:${peer.httpPort}",
                statusText = if (online) "Online" else "Last seen >15s ago",
                isOnline = online,
                isMac = peer.platform.equals("macos", ignoreCase = true),
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Static / Tailscale IP Override
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = KlipColors.SurfaceCard,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, KlipColors.BorderSubtle),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Static / Tailscale IP override",
                    color = KlipColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Optional. Use when UDP broadcast is blocked (e.g. Tailscale 100.x.y.z or isolated hotspot).",
                    color = KlipColors.TextSecondary,
                    fontSize = 13.sp,
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = staticIpInput,
                    onValueChange = { staticIpInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = {
                        Text("100.64.0.12 or 192.168.1.42:5050", color = KlipColors.TextSecondary)
                    },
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = { onSaveStaticPeerIp(staticIpInput) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = KlipColors.Mint,
                            contentColor = KlipColors.TextOnMint,
                        ),
                    ) {
                        Text("Save IP", fontWeight = FontWeight.SemiBold)
                    }
                    if (settings.staticPeerIp.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                staticIpInput = ""
                                onSaveStaticPeerIp("")
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, KlipColors.BorderSubtle),
                        ) {
                            Text("Clear", color = KlipColors.TextSecondary)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun DeviceCard(
    name: String,
    subtitle: String,
    statusText: String,
    isOnline: Boolean,
    isMac: Boolean,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = KlipColors.SurfaceCard,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, KlipColors.BorderSubtle),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (isMac) Icons.Outlined.LaptopMac else Icons.Outlined.PhoneAndroid,
                    contentDescription = null,
                    tint = KlipColors.TextSecondary,
                    modifier = Modifier.size(26.dp),
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column {
                    Text(
                        text = name,
                        color = KlipColors.TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = subtitle,
                        color = KlipColors.TextSecondary,
                        fontSize = 13.sp,
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (isOnline) KlipColors.Mint else KlipColors.TextSecondary),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = statusText,
                    color = if (isOnline) KlipColors.Mint else KlipColors.TextSecondary,
                    fontSize = 13.sp,
                )
            }
        }
    }
}
