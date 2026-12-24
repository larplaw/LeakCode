package dev.leakcode.core.egress

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.core.content.ContextCompat

/**
 * Sends shell scripts to the embedded Termux app through its documented
 * RUN_COMMAND service. Requires Termux installed, the runtime
 * `com.termux.permission.RUN_COMMAND` grant, and `allow-external-apps=true`
 * in ~/.termux/termux.properties (the "enable external apps" helper below).
 */
object TermuxRelay {
    private const val TAG = "LeakCode"
    const val PACKAGE = "com.termux"
    const val RUN_COMMAND_SERVICE = "com.termux.app.RunCommandService"
    const val ACTION_RUN_COMMAND = "com.termux.RUN_COMMAND"
    const val EXTRA_PATH = "com.termux.RUN_COMMAND_PATH"
    const val EXTRA_ARGUMENTS = "com.termux.RUN_COMMAND_ARGUMENTS"
    const val EXTRA_BACKGROUND = "com.termux.RUN_COMMAND_BACKGROUND"
    const val EXTRA_SESSION_ACTION = "com.termux.RUN_COMMAND_SESSION_ACTION"

    fun installed(ctx: Context): Boolean = runCatching {
        ctx.packageManager.getApplicationInfo(PACKAGE, 0)
    }.isSuccess

    fun permissionGranted(ctx: Context): Boolean = runCatching {
        ContextCompat.checkSelfPermission(ctx, TermuxScripts.RUN_COMMAND_PERMISSION) ==
            PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    /** Launch Termux so the user can paste the enable command on first setup. */
    fun openTermux(ctx: Context): Boolean = runCatching {
        val intent = ctx.packageManager.getLaunchIntentForPackage(PACKAGE)
            ?: Intent().setClassName(PACKAGE, "com.termux.app.TermuxActivity")
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(intent)
        true
    }.getOrDefault(false)

    /**
     * Copies the one-time allow-external-apps command to the clipboard and
     * opens Termux. RUN_COMMAND cannot work until that property is set, so this
     * first step has to be pasted by the user.
     */
    fun copyEnableCommand(ctx: Context): Boolean = runCatching {
        val clipboard = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("Termux setup", TermuxScripts.ENABLE_EXTERNAL_APPS))
        Toast.makeText(ctx.applicationContext, "Copied. Paste it in Termux, press enter, then come back.", Toast.LENGTH_LONG).show()
        true
    }.getOrDefault(false)

    /** Runs a raw shell script through Termux, base64-wrapped to survive argument limits. */
    fun runScript(ctx: Context, script: String, background: Boolean = true): Boolean {
        if (!installed(ctx) || !permissionGranted(ctx)) return false
        return runEncoded(ctx, TermuxScripts.relayCommand(script), background)
    }

    /** Runs a pre-encoded `echo ... | base64 -d | sh` command in Termux. */
    fun runEncoded(ctx: Context, fullCommand: String, background: Boolean = true): Boolean = runCatching {
        val intent = Intent(ACTION_RUN_COMMAND).setClassName(PACKAGE, RUN_COMMAND_SERVICE)
            .putExtra(EXTRA_PATH, TermuxScripts.TERMUX_SH)
            .putExtra(EXTRA_ARGUMENTS, arrayOf("-c", fullCommand))
            .putExtra(EXTRA_BACKGROUND, background)
            .putExtra(EXTRA_SESSION_ACTION, "0")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ctx.startForegroundService(intent)
        } else {
            ctx.startService(intent)
        }
        true
    }.onFailure { Log.w(TAG, "termux relay failed: $it") }.getOrDefault(false)
}
