package dev.klip.android.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import dev.klip.android.KlipApplication
import dev.klip.android.MainActivity
import dev.klip.android.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class KlipSyncService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var statusJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(
            NOTIFICATION_ID,
            buildNotification("Auto-sync is on · Waiting for Mac"),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )

        val app = application as KlipApplication
        app.localHttpServer.start()
        app.udpDiscovery.start()
        app.peerSyncClient.start()
        app.clipboardMonitor.start()

        statusJob = serviceScope.launch {
            app.peerSyncClient.connectedPeerNames.collect { peers ->
                val text = if (peers.isEmpty()) {
                    "Auto-sync is on · Waiting for Mac"
                } else {
                    "Auto-sync is on · ${peers.joinToString(", ")} connected"
                }
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.notify(NOTIFICATION_ID, buildNotification(text))
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onDestroy() {
        statusJob?.cancel()
        serviceScope.cancel()
        val app = application as KlipApplication
        app.clipboardMonitor.stop()
        app.peerSyncClient.stop()
        app.udpDiscovery.stop()
        app.localHttpServer.stop()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Klip Background Sync",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Keeps local clipboard sync active with your Mac"
            setShowBadge(false)
        }
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(contentText: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Klip")
            .setContentText(contentText)
            .setSmallIcon(R.drawable.ic_klip_tile)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openIntent)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "klip_sync_channel"
        private const val NOTIFICATION_ID = 1001

        fun start(context: Context) {
            val intent = Intent(context, KlipSyncService::class.java)
            context.startForegroundService(intent)
        }
    }
}
