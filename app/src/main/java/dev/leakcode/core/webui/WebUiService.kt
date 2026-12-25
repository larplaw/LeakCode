package dev.leakcode.core.webui

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.content.ContextCompat
import dev.leakcode.MainActivity
import dev.leakcode.R

/**
 * Foreground service that hosts the loopback WebUI while the user browses the
 * local dashboard. The server only ever binds 127.0.0.1 and all state comes
 * from the in-process [WebUiRuntime.hub] installed by ChatViewModel.
 */
class WebUiService : Service() {
    private var server: WebUiServer? = null
    private var failure: String? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NotificationManager::class.java)
        manager?.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "LeakCode WebUI", NotificationManager.IMPORTANCE_LOW),
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIF_ID, notification())
        failure = null
        if (WebUiRuntime.hub == null) {
            fail("Open LeakCode before starting the WebUI.")
            return START_NOT_STICKY
        }
        if (WebUiRuntime.token.isBlank()) {
            fail("WebUI token is missing.")
            return START_NOT_STICKY
        }
        val html = runCatching { assets.open("webui.html").use { it.readBytes() } }.getOrNull()
        if (html == null || html.isEmpty()) {
            fail("WebUI page asset is missing.")
            return START_NOT_STICKY
        }
        server?.close()
        val next = WebUiServer(WebUiRuntime.port, WebUiRuntime.token, html) { WebUiRuntime.hub }
        val error = next.start()
        if (error != null) {
            fail("Could not bind 127.0.0.1:${WebUiRuntime.port} ($error)")
            return START_NOT_STICKY
        }
        server = next
        WebUiRuntime.publish(
            WebUiState(
                running = true,
                port = next.boundPort,
                token = WebUiRuntime.token,
                url = WebUiRuntime.url(WebUiRuntime.token, next.boundPort),
            ),
        )
        return START_STICKY
    }

    override fun onDestroy() {
        runCatching { server?.close() }
        server = null
        val previous = WebUiRuntime.state.value
        WebUiRuntime.publish(
            WebUiState(
                running = false,
                port = previous.port,
                token = WebUiRuntime.token,
                error = failure,
            ),
        )
        super.onDestroy()
    }

    private fun fail(message: String) {
        failure = message
        WebUiRuntime.publish(
            WebUiState(
                running = false,
                port = WebUiRuntime.port,
                token = WebUiRuntime.token,
                error = message,
            ),
        )
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun notification(): Notification {
        val open = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending = PendingIntent.getActivity(
            this,
            0,
            open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.notification_icon)
            .setContentTitle("LeakCode WebUI")
            .setContentText("Local dashboard on 127.0.0.1:${WebUiRuntime.port}")
            .setContentIntent(pending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "leakcode-webui"
        private const val NOTIF_ID = 42

        fun start(context: Context) {
            val intent = Intent(context, WebUiService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, WebUiService::class.java))
        }
    }
}
