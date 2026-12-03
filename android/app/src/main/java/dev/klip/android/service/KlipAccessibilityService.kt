package dev.klip.android.service

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import dev.klip.android.KlipApplication

/**
 * Optional zero-ADB background clipboard trigger.
 * Configured with android:canRetrieveWindowContent="false" so Klip never inspects screen content.
 */
class KlipAccessibilityService : AccessibilityService() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastCaptureMs: Long = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val now = System.currentTimeMillis()
        if ((now - lastCaptureMs) < DEBOUNCE_MS) return
        lastCaptureMs = now

        mainHandler.postDelayed({
            val app = application as? KlipApplication ?: return@postDelayed
            app.clipboardMonitor.captureCurrentClipboard()
        }, 120L)
    }

    override fun onInterrupt() {
        // No-op
    }

    companion object {
        private const val DEBOUNCE_MS = 600L

        fun isEnabled(context: Context): Boolean {
            val expected = ComponentName(context, KlipAccessibilityService::class.java).flattenToString()
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ) ?: return false
            return enabledServices.split(':').any { it.equals(expected, ignoreCase = true) }
        }
    }
}
