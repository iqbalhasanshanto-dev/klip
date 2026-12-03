package dev.klip.android.ui

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.LaptopMac
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.klip.android.R
import dev.klip.android.protocol.ClipEntry
import dev.klip.android.protocol.ClipKind
import dev.klip.android.ui.theme.KlipColors

enum class HistoryFilter(val label: String) {
    ALL("All"),
    TEXT("Text"),
    LINKS("Links"),
    IMAGES("Images"),
    COLORS("Colors"),
}

@Composable
fun HistoryScreen(
    entries: List<ClipEntry>,
    connectedPeers: List<String>,
    autoSyncEnabled: Boolean,
    onCopyEntry: (ClipEntry) -> Unit,
    onAddManualClip: (String) -> Unit,
    onPasteFromClipboard: () -> String?,
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf(HistoryFilter.ALL) }
    var showAddDialog by remember { mutableStateOf(false) }

    val filtered = remember(entries, searchQuery, selectedFilter) {
        entries.filter { entry ->
            val matchesFilter = when (selectedFilter) {
                HistoryFilter.ALL -> true
                HistoryFilter.TEXT -> entry.kind == ClipKind.TEXT
                HistoryFilter.LINKS -> entry.kind == ClipKind.LINK
                HistoryFilter.IMAGES -> entry.kind == ClipKind.IMAGE
                HistoryFilter.COLORS -> entry.kind == ClipKind.COLOR
            }
            val matchesSearch = searchQuery.isBlank() ||
                entry.text.contains(searchQuery, ignoreCase = true) ||
                entry.sourceDevice.contains(searchQuery, ignoreCase = true)
            matchesFilter && matchesSearch
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(KlipColors.Background)
            .padding(horizontal = 16.dp),
    ) {
        Spacer(modifier = Modifier.height(14.dp))

        // Top Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    modifier = Modifier.size(34.dp),
                    color = Color.Black,
                    shape = RoundedCornerShape(9.dp),
                    border = BorderStroke(1.dp, KlipColors.BorderSubtle),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_klip_logo),
                            contentDescription = "Klip logo",
                            tint = Color.Unspecified,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "Klip",
                    color = KlipColors.TextPrimary,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                )
            }

            Surface(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { showAddDialog = true },
                color = KlipColors.SurfaceCard,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, KlipColors.BorderSubtle),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = "Add manual clip",
                        tint = KlipColors.TextPrimary,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Status subtitle
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Outlined.Sync,
                contentDescription = null,
                tint = if (connectedPeers.isNotEmpty() && autoSyncEnabled) KlipColors.Mint else KlipColors.TextSecondary,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            val statusText = when {
                !autoSyncEnabled -> "Auto-sync paused"
                connectedPeers.isNotEmpty() -> "Auto-sync on · ${connectedPeers.first()} connected"
                else -> "Offline · Waiting for Mac"
            }
            Text(
                text = statusText,
                color = if (connectedPeers.isNotEmpty() && autoSyncEnabled) KlipColors.Mint else KlipColors.TextSecondary,
                fontSize = 13.sp,
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Search Bar
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = {
                Text(
                    text = "Search your clipboard...",
                    color = KlipColors.TextSecondary,
                    fontSize = 14.sp,
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = null,
                    tint = KlipColors.TextSecondary,
                )
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = KlipColors.SurfaceCard,
                unfocusedContainerColor = KlipColors.SurfaceCard,
                focusedBorderColor = KlipColors.BorderMint,
                unfocusedBorderColor = KlipColors.BorderSubtle,
                focusedTextColor = KlipColors.TextPrimary,
                unfocusedTextColor = KlipColors.TextPrimary,
                cursorColor = KlipColors.Mint,
            ),
        )

        Spacer(modifier = Modifier.height(12.dp))

        // Filter Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HistoryFilter.entries.forEach { filter ->
                val selected = filter == selectedFilter
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { selectedFilter = filter },
                    color = if (selected) KlipColors.Mint else KlipColors.SurfaceCard,
                    shape = RoundedCornerShape(12.dp),
                    border = if (selected) null else BorderStroke(1.dp, KlipColors.BorderSubtle),
                ) {
                    Text(
                        text = filter.label,
                        color = if (selected) KlipColors.TextOnMint else KlipColors.TextSecondary,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Section Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (searchQuery.isBlank()) "Last 8 hours" else "Search results",
                color = KlipColors.TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "${filtered.size} ${if (filtered.size == 1) "clip" else "clips"}",
                color = KlipColors.TextSecondary,
                fontSize = 13.sp,
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (filtered.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "No clips yet",
                        color = KlipColors.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Copy text on your Mac or tap + to add one.",
                        color = KlipColors.TextSecondary,
                        fontSize = 13.sp,
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                itemsIndexed(filtered, key = { _, item -> item.id }) { index, entry ->
                    ClipCard(
                        entry = entry,
                        isHighlighted = index == 0 && searchQuery.isBlank(),
                        onCopy = { onCopyEntry(entry) },
                    )
                }
            }
        }
    }

    if (showAddDialog) {
        ManualClipDialog(
            onDismiss = { showAddDialog = false },
            onPasteFromClipboard = onPasteFromClipboard,
            onSave = { text ->
                onAddManualClip(text)
                showAddDialog = false
            },
        )
    }
}

@Composable
private fun ClipCard(
    entry: ClipEntry,
    isHighlighted: Boolean,
    onCopy: () -> Unit,
) {
    val containerColor = if (isHighlighted) KlipColors.SurfaceSelected else KlipColors.SurfaceCard
    val borderColor = if (isHighlighted) KlipColors.BorderMint else KlipColors.BorderSubtle

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { onCopy() },
        color = containerColor,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, borderColor),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val (icon, label) = when (entry.kind) {
                        ClipKind.TEXT -> Icons.Outlined.TextFields to "TEXT"
                        ClipKind.LINK -> Icons.Outlined.Link to "LINK"
                        ClipKind.IMAGE -> Icons.Outlined.Image to "IMAGE"
                        ClipKind.COLOR -> Icons.Outlined.GridView to "COLOR"
                    }
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (isHighlighted) KlipColors.Mint else KlipColors.TextSecondary,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = label,
                        color = if (isHighlighted) KlipColors.Mint else KlipColors.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.6.sp,
                    )
                }

                Surface(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onCopy() },
                    color = if (isHighlighted) KlipColors.MintMuted else KlipColors.SurfaceCardElevated,
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.ContentCopy,
                            contentDescription = "Copy clip",
                            tint = if (isHighlighted) KlipColors.Mint else KlipColors.TextSecondary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (entry.isImage && !entry.imageBase64.isNullOrBlank()) {
                    val bitmap = remember(entry.hash) {
                        runCatching {
                            val bytes = Base64.decode(entry.imageBase64, Base64.DEFAULT)
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                        }.getOrNull()
                    }
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap,
                            contentDescription = "Synced image",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(130.dp)
                                .clip(RoundedCornerShape(10.dp)),
                        )
                    } else {
                        Text(
                            text = "Image",
                            color = KlipColors.TextPrimary,
                            fontSize = 15.sp,
                        )
                    }
                } else {
                    Text(
                        text = entry.text.trim(),
                        color = KlipColors.TextPrimary,
                        fontSize = 15.sp,
                        lineHeight = 21.sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )

                    if (entry.kind == ClipKind.COLOR) {
                        val parsedColor = remember(entry.text) {
                            runCatching {
                                Color(android.graphics.Color.parseColor(entry.text.trim()))
                            }.getOrNull()
                        }
                        if (parsedColor != null) {
                            Spacer(modifier = Modifier.width(12.dp))
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(parsedColor),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val isMac = entry.sourceDevice.contains("Mac", ignoreCase = true)
                    Icon(
                        imageVector = if (isMac) Icons.Outlined.LaptopMac else Icons.Outlined.PhoneAndroid,
                        contentDescription = null,
                        tint = KlipColors.TextSecondary,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = entry.sourceDevice,
                        color = KlipColors.TextSecondary,
                        fontSize = 12.sp,
                    )
                }
                Text(
                    text = formatRelativeTime(entry.createdAt),
                    color = KlipColors.TextSecondary,
                    fontSize = 12.sp,
                )
            }
        }
    }
}

@Composable
private fun ManualClipDialog(
    onDismiss: () -> Unit,
    onPasteFromClipboard: () -> String?,
    onSave: (String) -> Unit,
) {
    var text by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = KlipColors.SurfaceCard,
        titleContentColor = KlipColors.TextPrimary,
        textContentColor = KlipColors.TextPrimary,
        title = {
            Text(
                text = "Add a clip",
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
            )
        },
        text = {
            Column {
                Text(
                    text = "Saved clips sync to your Mac automatically.",
                    color = KlipColors.TextSecondary,
                    fontSize = 13.sp,
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(130.dp),
                    placeholder = {
                        Text("Enter text or URL...", color = KlipColors.TextSecondary)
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
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        val pasted = onPasteFromClipboard()
                        if (!pasted.isNullOrBlank()) {
                            text = pasted
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, KlipColors.BorderMint),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = KlipColors.SurfaceSelected,
                        contentColor = KlipColors.Mint,
                    ),
                ) {
                    Text("Paste from clipboard")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { if (text.isNotBlank()) onSave(text) },
                enabled = text.isNotBlank(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = KlipColors.Mint,
                    contentColor = KlipColors.TextOnMint,
                ),
            ) {
                Text("Save & sync clip", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = KlipColors.TextSecondary)
            }
        },
    )
}

private fun formatRelativeTime(createdAtMs: Long): String {
    val diffSec = ((System.currentTimeMillis() - createdAtMs) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 45 -> "Just now"
        diffSec < 3600 -> "${diffSec / 60} min ago"
        else -> "${diffSec / 3600} hr ago"
    }
}
