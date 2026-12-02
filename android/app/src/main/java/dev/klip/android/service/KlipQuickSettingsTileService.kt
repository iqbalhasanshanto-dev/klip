package dev.klip.android.service

import android.app.PendingIntent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import dev.klip.android.KlipApplication
import dev.klip.android.MainActivity

class KlipQuickSettingsTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        val app = application as KlipApplication
        val peers = app.peerSyncClient.connectedPeerNames.value
        qsTile?.apply {
            state = Tile.STATE_ACTIVE
            label = "Push to Mac"
            subtitle = if (peers.isEmpty()) "Waiting for Mac" else peers.first()
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val app = application as KlipApplication
        val captured = app.clipboardMonitor.captureCurrentClipboard()
        if (captured) {
            Toast.makeText(this, "Clipboard pushed to Mac", Toast.LENGTH_SHORT).show()
            return
        }

        // Android 10+ blocks background ClipboardManager reads from services;
        // briefly bring Klip to foreground to read & push the clipboard with zero ADB.
        val pendingIntent = PendingIntent.getActivity(
            this,
            2001,
            MainActivity.createPushClipboardIntent(this),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        startActivityAndCollapse(pendingIntent)
    }
}
