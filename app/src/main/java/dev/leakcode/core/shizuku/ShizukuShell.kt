package dev.leakcode.core.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.os.Process
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * Shizuku privileged shell bridge. Mirrors ZappCode's Shell: binds a
 * UserServiceHost running under shell uid, runs commands through its binder
 * `run` method with a timeout, and falls back cleanly when Shizuku is missing,
 * stopped, or not granted.
 */
object ShizukuShell {
    private const val TAG = "LeakCode"
    const val PACKAGE = "moe.shizuku.privileged.api"
    private const val PERMISSION_REQUEST = 23193

    enum class State { NO_SHIZUKU, SERVER_DOWN, NO_PERMISSION, READY }

    data class ExecResult(val code: Int, val text: String)

    private val mutex = Mutex()

    @Volatile private var service: IUserService? = null
    @Volatile private var connecting = false
    @Volatile private var connectingSince = 0L
    @Volatile private var permissionListener: Shizuku.OnRequestPermissionResultListener? = null

    fun installed(ctx: Context): Boolean = runCatching {
        ctx.packageManager.getApplicationInfo(PACKAGE, 0)
    }.isSuccess

    fun alive(): Boolean = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    fun granted(): Boolean = alive() && runCatching {
        Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    fun state(ctx: Context): State = when {
        !installed(ctx) -> State.NO_SHIZUKU
        !alive() -> State.SERVER_DOWN
        !granted() -> State.NO_PERMISSION
        else -> State.READY
    }

    fun describe(ctx: Context): String = when (state(ctx)) {
        State.NO_SHIZUKU -> "Shizuku is not installed. Install it once to let LeakCode keep itself and Termux alive."
        State.SERVER_DOWN -> "Shizuku is installed but its server is not running. Start Shizuku, then come back."
        State.NO_PERMISSION -> "Shizuku is running. Tap Allow once to grant LeakCode shell access."
        State.READY -> "Shizuku is running and allowed. Protect can whitelist LeakCode and Termux."
    }

    fun openShizuku(ctx: Context): Boolean = runCatching {
        val intent = ctx.packageManager.getLaunchIntentForPackage(PACKAGE)
            ?: android.content.Intent().setClassName(PACKAGE, "moe.shizuku.privileged.api.MainActivity")
        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(intent)
        true
    }.onFailure { Log.w(TAG, "cannot open Shizuku: $it") }.getOrDefault(false)

    fun requestPermission(onResult: (Boolean) -> Unit) {
        if (!alive()) {
            onResult(false)
            return
        }
        val listener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == PERMISSION_REQUEST) {
                permissionListener?.let { runCatching { Shizuku.removeRequestPermissionResultListener(it) } }
                permissionListener = null
                onResult(grantResult == PackageManager.PERMISSION_GRANTED)
            }
        }
        permissionListener = listener
        runCatching {
            Shizuku.addRequestPermissionResultListener(listener)
            Shizuku.requestPermission(PERMISSION_REQUEST)
        }.onFailure {
            Log.w(TAG, "Shizuku permission request failed: $it")
            permissionListener = null
            runCatching { Shizuku.removeRequestPermissionResultListener(listener) }
            onResult(false)
        }
    }

    /** A command the user can run from adb or Termux if the Shizuku app cannot start its server. */
    fun startCommand(ctx: Context): String = runCatching {
        val info = ctx.packageManager.getApplicationInfo(PACKAGE, 0)
        val abi = if (Process.is64Bit()) "arm64" else "arm"
        "adb shell ${info.nativeLibraryDir}/libshizuku.so"
    }.getOrDefault("adb shell sh /data/data/com.termux/files/usr/bin/shizuku-start")

    fun ensureBound(ctx: Context) {
        if (service != null || !alive() || !granted()) return
        val now = System.currentTimeMillis()
        if (connecting && now - connectingSince < 5000) return
        connecting = true
        connectingSince = now
        val args = Shizuku.UserServiceArgs(ComponentName(ctx.packageName, UserServiceHost::class.java.name))
            .daemon(false)
            .processNameSuffix("leak_shell")
            .debuggable(false)
            .version(2)
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                service = runCatching { IUserService.Stub.asInterface(binder) }.getOrNull()
                connecting = false
                Log.d(TAG, "Shizuku user service connected")
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                service = null
                connecting = false
                Log.d(TAG, "Shizuku user service disconnected")
            }
        }
        runCatching { Shizuku.bindUserService(args, connection) }.onFailure {
            Log.w(TAG, "Shizuku bindUserService failed: $it")
            connecting = false
        }
    }

    suspend fun exec(ctx: Context, cmd: String, timeoutMs: Long = 60_000L): ExecResult = mutex.withLock {
        withContext(Dispatchers.IO) {
            ensureBound(ctx)
            var waited = 0L
            while (service == null && waited < 5000L) {
                delay(100)
                waited += 100
                ensureBound(ctx)
            }
            val svc = service ?: return@withContext ExecResult(-1, "Shizuku user service is not bound")
            val future = FutureTask { svc.run(cmd) }
            Thread(future, "leakcode-shell").apply {
                isDaemon = true
                start()
            }
            val raw = try {
                future.get(timeoutMs, TimeUnit.MILLISECONDS)
            } catch (e: TimeoutException) {
                future.cancel(true)
                return@withContext ExecResult(-1, "timed out after ${timeoutMs}ms")
            } catch (t: Throwable) {
                return@withContext ExecResult(-1, t.message ?: t.javaClass.simpleName)
            }
            parse(raw)
        }
    }

    internal fun parse(raw: String?): ExecResult {
        val text = raw.orEmpty()
        val nl = text.indexOf('\n')
        return if (nl <= 0) {
            ExecResult(text.trim().toIntOrNull() ?: -1, if (nl == 0) text.substring(1) else "")
        } else {
            ExecResult(text.substring(0, nl).trim().toIntOrNull() ?: -1, text.substring(nl + 1))
        }
    }
}
