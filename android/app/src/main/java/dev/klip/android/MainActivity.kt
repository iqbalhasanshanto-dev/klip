package dev.klip.android

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import dev.klip.android.data.ClipboardFilter
import dev.klip.android.service.KlipSyncService
import dev.klip.android.ui.KlipApp
import dev.klip.android.ui.theme.KlipTheme

class MainActivity : ComponentActivity() {
    private var pendingTilePush = false

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        pendingTilePush = intent?.action == ACTION_PUSH_CLIPBOARD

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        KlipSyncService.start(this)
        val app = application as KlipApplication
        app.historyStore.purgeExpired()
        app.updateManager.checkIfNeeded()

        setContent {
            KlipTheme {
                KlipApp(
                    app = app,
                    onReadCurrentClipboardText = {
                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        ClipboardFilter.extractPlainText(cm.primaryClip)
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == ACTION_PUSH_CLIPBOARD) {
            pendingTilePush = true
        }
    }

    override fun onResume() {
        super.onResume()
        val app = application as KlipApplication
        app.historyStore.purgeExpired()
        app.clipboardMonitor.refreshLogcatWatcher()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return

        val app = application as KlipApplication
        app.historyStore.purgeExpired()
        val captured = app.clipboardMonitor.captureCurrentClipboard()

        if (pendingTilePush) {
            pendingTilePush = false
            Toast.makeText(
                this,
                if (captured) "Clipboard pushed to Mac" else "No text or image on clipboard",
                Toast.LENGTH_SHORT,
            ).show()
            moveTaskToBack(true)
        }
    }

    companion object {
        const val ACTION_PUSH_CLIPBOARD = "dev.klip.android.action.PUSH_CLIPBOARD"

        fun createPushClipboardIntent(context: Context): Intent {
            return Intent(context, MainActivity::class.java).apply {
                action = ACTION_PUSH_CLIPBOARD
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
        }
    }
}
