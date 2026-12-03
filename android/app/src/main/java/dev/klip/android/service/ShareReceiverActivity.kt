package dev.klip.android.service

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import dev.klip.android.KlipApplication

class ShareReceiverActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (intent?.action == Intent.ACTION_SEND) {
            val app = application as KlipApplication
            when {
                intent.type == "text/plain" -> {
                    val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
                    if (!sharedText.isNullOrBlank()) {
                        KlipSyncService.start(this)
                        app.clipboardMonitor.captureManualText(sharedText)
                        Toast.makeText(this, "Synced to Klip", Toast.LENGTH_SHORT).show()
                    }
                }
                intent.type?.startsWith("image/") == true -> {
                    @Suppress("DEPRECATION")
                    val imageUri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                    if (imageUri != null) {
                        KlipSyncService.start(this)
                        val entry = app.clipboardMonitor.captureSharedImage(imageUri)
                        Toast.makeText(
                            this,
                            if (entry != null) "Image synced to Klip" else "Image too large or skipped",
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            }
        }
        finish()
    }
}
