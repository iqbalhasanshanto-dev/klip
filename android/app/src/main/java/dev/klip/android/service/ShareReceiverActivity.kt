package dev.klip.android.service

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import dev.klip.android.KlipApplication

class ShareReceiverActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
            if (!sharedText.isNullOrBlank()) {
                val app = application as KlipApplication
                KlipSyncService.start(this)
                app.clipboardMonitor.captureManualText(sharedText)
                Toast.makeText(this, "Synced to Klip", Toast.LENGTH_SHORT).show()
            }
        }
        finish()
    }
}
