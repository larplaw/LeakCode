package dev.leakcode.core.egress

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/**
 * Client for the separately installed, same-signature LeakCode Lane
 * companion (`dev.leakcode.lane`). It runs `libzapplane.so` in its own UID
 * foreground service so the WireGuard WARP tunnel can include the lane
 * process while excluding LeakCode's own UID. The service is protected by the
 * signature permission `dev.leakcode.lane.permission.DRIVE`.
 */
object CompanionLane {
    const val PACKAGE = "dev.leakcode.lane"
    const val SERVICE = "dev.leakcode.lane.LaneService"
    const val PERMISSION = "dev.leakcode.lane.permission.DRIVE"
    const val MIN_VERSION_CODE = 3L
    const val ACTION_START = "dev.leakcode.lane.START"
    const val ACTION_APPLY = "dev.leakcode.lane.APPLY"
    const val ACTION_CLEAR = "dev.leakcode.lane.CLEAR"
    const val ACTION_STOP = "dev.leakcode.lane.STOP"
    const val EXTRA_PORT = "port"
    const val EXTRA_MODE = "mode"
    const val EXTRA_WARP_SCOPE = "warp_scope"
    const val EXTRA_CUSTOM_PROXY = "custom_proxy"
    const val EXTRA_CUSTOM_TYPE = "custom_type"

    fun installed(ctx: Context): Boolean = runCatching {
        @Suppress("DEPRECATION")
        val info = ctx.packageManager.getPackageInfo(PACKAGE, 0)
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
        code >= MIN_VERSION_CODE
    }.getOrDefault(false)

    fun permissionGranted(ctx: Context): Boolean = runCatching {
        ContextCompat.checkSelfPermission(ctx, PERMISSION) == PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    fun available(ctx: Context): Boolean = installed(ctx) && permissionGranted(ctx)

    private fun serviceIntent(ctx: Context, action: String, port: Int): Intent =
        Intent().setClassName(PACKAGE, SERVICE).setAction(action).putExtra(EXTRA_PORT, port)

    private fun launchForeground(ctx: Context, intent: Intent): Boolean = runCatching {
        ContextCompat.startForegroundService(ctx, intent)
        true
    }.getOrDefault(false)

    fun start(ctx: Context, port: Int): Boolean {
        if (!available(ctx)) return false
        return launchForeground(ctx, serviceIntent(ctx, ACTION_START, port))
    }

    fun applyMode(ctx: Context, port: Int, mode: EgressMode): Boolean {
        if (!available(ctx)) return false
        val clean = mode.normalized()
        val intent = serviceIntent(ctx, ACTION_APPLY, port)
            .putExtra(EXTRA_MODE, clean.mode)
            .putExtra(EXTRA_WARP_SCOPE, clean.warpScope)
            .putExtra(EXTRA_CUSTOM_PROXY, clean.customProxy)
            .putExtra(EXTRA_CUSTOM_TYPE, clean.customType)
        return launchForeground(ctx, intent)
    }

    fun clearLockout(ctx: Context, port: Int): Boolean {
        if (!available(ctx)) return false
        return launchForeground(ctx, serviceIntent(ctx, ACTION_CLEAR, port))
    }

    fun stop(ctx: Context, port: Int): Boolean {
        if (!installed(ctx)) return false
        return runCatching {
            ctx.startService(serviceIntent(ctx, ACTION_STOP, port))
            true
        }.getOrDefault(false)
    }
}
