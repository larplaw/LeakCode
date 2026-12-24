package dev.leakcode.core.shizuku

import android.content.Context
import android.os.IBinder
import android.util.Log
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader

/**
 * Runs privileged shell commands in the process Shizuku spawns under shell
 * uid. Must keep a public constructor taking Context; Shizuku instantiates it
 * reflectively.
 */
class UserServiceHost(private val appContext: Context) : IUserService.Stub() {
    override fun run(cmd: String): String {
        val command = cmd
        return try {
            val process = Runtime.getRuntime().exec(arrayOf("sh", "-c", command))
            val out = StringBuilder()
            val err = StringBuilder()
            val tOut = Thread { drain(process.inputStream, out) }.apply { isDaemon = true; start() }
            val tErr = Thread { drain(process.errorStream, err) }.apply { isDaemon = true; start() }
            val code = process.waitFor()
            tOut.join(4000)
            tErr.join(4000)
            val text = StringBuilder(out)
            if (err.isNotEmpty()) {
                if (text.isNotEmpty() && !text.endsWith("\n")) text.append('\n')
                text.append(err)
            }
            "$code\n$text"
        } catch (t: Throwable) {
            Log.w(TAG, "UserServiceHost.run failed", t)
            "-1\n${t.javaClass.simpleName}: ${t.message}"
        }
    }

    override fun destroy() = Unit

    override fun exit() {
        System.exit(0)
    }

    private fun drain(stream: InputStream, sink: StringBuilder) {
        runCatching {
            BufferedReader(InputStreamReader(stream)).use { reader ->
                val buffer = CharArray(8192)
                while (true) {
                    val n = reader.read(buffer)
                    if (n <= 0) break
                    if (sink.length < 200_000) sink.append(buffer, 0, n)
                }
            }
        }
    }

    private companion object {
        const val TAG = "LeakCode"
    }
}
