package dev.leakcode.lane

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.util.Log
import org.json.JSONObject
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors

/**
 * Runs the embedded zapp_lane binary inside LeakCode's companion package.
 * LeakCode starts it through the signature-protected DRIVE permission, writes
 * egress_mode.json into the companion's private HOME, and the WARP WireGuard
 * tunnel includes this package (Termux remains the fallback).
 */
class LaneService : Service() {
    companion object {
        const val ACTION_START = "dev.leakcode.lane.START"
        const val ACTION_APPLY = "dev.leakcode.lane.APPLY"
        const val ACTION_CLEAR = "dev.leakcode.lane.CLEAR"
        const val ACTION_STOP = "dev.leakcode.lane.STOP"
        const val EXTRA_PORT = "port"
        const val EXTRA_MODE = "mode"
        const val EXTRA_WARP_SCOPE = "warp_scope"
        const val EXTRA_CUSTOM_PROXY = "custom_proxy"
        const val EXTRA_CUSTOM_TYPE = "custom_type"
        const val DEFAULT_PORT = 41988
        private const val CHANNEL = "leakcode-lane"
        private const val NOTIF_ID = 41
        private const val TAG = "LeakLane"
        private const val BIN_NAME = "libzapplane.so"
        private const val PREFS = "lane_service"
        private const val KEY_PORT = "port"
    }

    private val io = Executors.newSingleThreadExecutor()
    @Volatile private var proc: Process? = null
    @Volatile private var port: Int = DEFAULT_PORT

    private val laneDir: File get() = File(File(filesDir, "home"), ".zapp/lane")
    private val logFile: File get() = File(filesDir, "lane.log")

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        port = getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_PORT, DEFAULT_PORT)
        val manager = getSystemService(NotificationManager::class.java)
        manager?.createNotificationChannel(
            NotificationChannel(CHANNEL, "LeakCode lane", NotificationManager.IMPORTANCE_LOW),
        )
    }

    private fun notification(): Notification =
        Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_lane_stat)
            .setContentTitle("LeakCode lane")
            .setContentText("127.0.0.1:$port")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_STOP) {
            stopLane("stop requested")
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent != null) {
            port = intent.getIntExtra(EXTRA_PORT, port)
            getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_PORT, port).apply()
        }
        startForeground(NOTIF_ID, notification())
        when (action) {
            ACTION_APPLY -> {
                writeConfig(intent)
                startLane()
                pokeSoon()
            }
            ACTION_CLEAR -> clearLockout()
            else -> startLane()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        stopLane("service destroyed")
        io.shutdownNow()
        super.onDestroy()
    }

    private fun startLane() {
        val running = proc
        if (running != null && running.isAlive) return
        val bin = File(applicationInfo.nativeLibraryDir, BIN_NAME)
        if (!bin.isFile) {
            Log.e(TAG, "missing binary: ${bin.absolutePath}")
            return
        }
        // A lane already answering on the port may belong to the service's
        // previous process or to the Termux fallback. Never start a competing
        // listener; APPLY still rewrites this package's config so the next
        // clean start picks it up.
        if (laneAnswers()) {
            Log.i(TAG, "lane already answering on 127.0.0.1:$port")
            return
        }
        val home = File(filesDir, "home").apply { mkdirs() }
        laneDir.mkdirs()
        try {
            val builder = ProcessBuilder(bin.absolutePath, port.toString())
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.appendTo(logFile))
            builder.environment()["HOME"] = home.absolutePath
            builder.environment()["TMPDIR"] = cacheDir.absolutePath
            proc = builder.start()
            Log.i(TAG, "lane exec ok port=$port home=${home.absolutePath}")
        } catch (t: Throwable) {
            proc = null
            Log.e(TAG, "exec failed: ${t.javaClass.simpleName}: ${t.message}")
        }
    }

    private fun stopLane(reason: String) {
        val process = proc ?: return
        Log.i(TAG, "lane stop ($reason)")
        runCatching { process.destroy() }
        runCatching { process.waitFor(2, java.util.concurrent.TimeUnit.SECONDS) }
        runCatching { process.destroyForcibly() }
        proc = null
    }

    private fun writeConfig(intent: Intent?) {
        val mode = intent?.getStringExtra(EXTRA_MODE)
            ?.trim()?.lowercase()?.takeIf { it in setOf("warp", "tor", "custom", "clean") } ?: "warp"
        val scope = intent?.getStringExtra(EXTRA_WARP_SCOPE)
            ?.trim()?.lowercase()?.takeIf { it in setOf("isolated", "tun") } ?: "isolated"
        val proxy = intent?.getStringExtra(EXTRA_CUSTOM_PROXY)?.trim().orEmpty()
        val type = if (intent?.getStringExtra(EXTRA_CUSTOM_TYPE)?.trim()
                ?.equals("http", ignoreCase = true) == true
        ) "http" else "socks5"
        val json = JSONObject()
            .put("mode", mode)
            .put("warp_scope", scope)
            .put("custom_proxy", proxy)
            .put("custom_type", type)
            .toString()
        laneDir.mkdirs()
        val target = File(laneDir, "egress_mode.json")
        val tmp = File(laneDir, "egress_mode.json.tmp")
        tmp.writeText(json)
        if (!tmp.renameTo(target)) {
            target.delete()
            tmp.renameTo(target)
        }
    }

    private fun clearLockout() {
        listOf("keeper.pause", "fallback.flag", "strict_proxy.flag").forEach {
            runCatching { File(laneDir, it).delete() }
        }
    }

    private fun laneAnswers(): Boolean = runCatching {
        Socket().use { socket ->
            socket.connect(InetSocketAddress("127.0.0.1", port), 400)
            socket.soTimeout = 800
            socket.getOutputStream().write(
                "GET /__zapp/status HTTP/1.0\r\nHost: 127.0.0.1\r\nConnection: close\r\n\r\n"
                    .toByteArray(Charsets.US_ASCII),
            )
            socket.getOutputStream().flush()
            val buf = ByteArray(1024)
            var total = 0
            while (total < buf.size) {
                val n = socket.getInputStream().read(buf, total, buf.size - total)
                if (n <= 0) break
                total += n
            }
            val text = String(buf, 0, total, Charsets.UTF_8)
            text.contains("200") && text.contains("\"ok\":true")
        }
    }.getOrDefault(false)

    private fun pokeSoon() {
        io.execute {
            repeat(4) { attempt ->
                runCatching {
                    Socket().use { socket ->
                        socket.connect(InetSocketAddress("127.0.0.1", port), 500)
                        socket.soTimeout = 500
                        val out = socket.getOutputStream()
                        out.write(
                            "CONNECT 127.0.0.1:1 HTTP/1.1\r\nHost: 127.0.0.1:1\r\n\r\n"
                                .toByteArray(Charsets.US_ASCII),
                        )
                        out.flush()
                        runCatching { socket.getInputStream().read(ByteArray(64)) }
                    }
                }
                if (attempt < 3) {
                    try {
                        Thread.sleep(250)
                    } catch (_: InterruptedException) {
                        return@execute
                    }
                }
            }
        }
    }
}
