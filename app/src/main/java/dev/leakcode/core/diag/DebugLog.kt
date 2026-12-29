package dev.leakcode.core.diag

import android.content.Context
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Opt-in diagnostic log used for on-device verification when adb/logcat is not
 * available. Writes timestamped lines to the app's external media directory
 * (`Android/media/dev.leakcode/leakcode-debug.log`), which is readable from
 * Termux on the same device, and mirrors them to logcat tag `LeakCode`.
 *
 * Gated by `UiPrefs.debugLog` so normal builds stay quiet.
 */
object DebugLog {
    const val TAG = "LeakCode"
    const val FILE_NAME = "leakcode-debug.log"
    private const val MAX_DETAIL = 700

    @Synchronized
    fun append(context: Context, event: String, detail: String = "") {
        val clean = detail.replace('\n', ' ').replace('\r', ' ').take(MAX_DETAIL)
        val line = "${timestamp()} $event${if (clean.isBlank()) "" else " $clean"}"
        runCatching { Log.i(TAG, line.take(3500)) }
        runCatching {
            val out = file(context)
            out.parentFile?.let { if (!it.exists()) it.mkdirs() }
            out.appendText(line + "\n")
        }
    }

    /**
     * Dumps stacks for coroutine/blocking threads when a rotation stays stuck.
     * Kept as one line per thread so Termux can tail it easily.
     */
    fun dumpThreads(context: Context, reason: String) {
        val traces = runCatching { Thread.getAllStackTraces() }.getOrNull() ?: return
        val interesting = traces.entries.filter { (thread, _) ->
            val name = thread.name.lowercase(Locale.ROOT)
            thread == Thread.currentThread() ||
                name.contains("main") ||
                name.contains("defaultdispatcher") ||
                name.contains("okhttp") ||
                name.contains("wireguard") ||
                name.contains("gobackend") ||
                name.contains("leakwarp")
        }
        append(context, "diag.threads", "reason=$reason count=${interesting.size} total=${traces.size}")
        for ((thread, stack) in interesting) {
            val frames = stack.take(14).joinToString(" <- ") { frame ->
                val where = frame.fileName?.let { "$it:${frame.lineNumber}" } ?: "unknown"
                "${frame.className}.${frame.methodName}($where)"
            }
            append(
                context,
                "diag.thread",
                "name=${thread.name} state=${thread.state} daemon=${thread.isDaemon} stack=$frames",
            )
        }
    }

    /** Resolved log file. Uses external media storage first so Termux can read it. */
    fun file(context: Context): File {
        val dir = context.getExternalMediaDirs()?.firstOrNull()
            ?: File(context.filesDir, "debug")
        return File(dir, FILE_NAME)
    }

    private fun timestamp(): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", Locale.US).format(Date())
}
