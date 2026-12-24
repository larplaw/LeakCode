package dev.leakcode.core.egress

import android.util.Log
import java.io.BufferedOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Loopback-only payload server used to hand runtime binaries to Termux.
 * Termux runs under a different uid, so it reaches 127.0.0.1 directly while the
 * payload stays inside LeakCode's process. Handles a small number of
 * connections for a short TTL and never binds a public interface.
 */
object PayloadServer {
    private const val TAG = "LeakCode"
    private const val MAX_CONNECTIONS = 8
    private const val DEFAULT_TTL_MS = 60_000L

    class Handle(val port: Int, private val socket: ServerSocket, private val alive: AtomicBoolean) {
        val done: Boolean get() = !alive.get()

        fun close() {
            alive.set(false)
            runCatching { socket.close() }
        }
    }

    fun start(payloads: Map<String, ByteArray>, ttlMs: Long = DEFAULT_TTL_MS): Handle? {
        if (payloads.isEmpty()) return null
        return try {
            val socket = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
            val alive = AtomicBoolean(true)
            val handle = Handle(socket.localPort, socket, alive)
            Thread({ serve(payloads, ttlMs, socket, alive) }, "leakcode-payload").apply {
                isDaemon = true
                start()
            }
            handle
        } catch (t: Throwable) {
            Log.w(TAG, "payload server: cannot bind loopback: $t")
            null
        }
    }

    private fun serve(
        payloads: Map<String, ByteArray>,
        ttlMs: Long,
        socket: ServerSocket,
        alive: AtomicBoolean,
    ) {
        val deadline = System.currentTimeMillis() + ttlMs
        val sent = HashSet<String>()
        var connections = 0
        try {
            socket.soTimeout = 1000
            while (alive.get() && System.currentTimeMillis() < deadline &&
                connections < MAX_CONNECTIONS && sent.size < payloads.size
            ) {
                val client = try {
                    socket.accept()
                } catch (_: SocketTimeoutException) {
                    continue
                } catch (_: IOException) {
                    break
                }
                connections++
                try {
                    answer(client, payloads)?.let { sent += it }
                } catch (t: Throwable) {
                    Log.w(TAG, "payload server: answer failed: $t")
                } finally {
                    runCatching { client.close() }
                }
            }
        } finally {
            alive.set(false)
            runCatching { socket.close() }
            Log.d(TAG, "payload server: closed after $connections connection(s), served ${sent.size}/${payloads.size}")
        }
    }

    private fun answer(client: Socket, payloads: Map<String, ByteArray>): String? {
        runCatching { client.soTimeout = 4000 }
        val reader = client.getInputStream().bufferedReader(Charsets.UTF_8)
        val requestLine = reader.readLine() ?: return null
        val parts = requestLine.split(' ')
        if (parts.size < 2) return null
        val method = parts[0].uppercase()
        val path = parts[1].substringBefore('?').trimStart('/')
        val out = BufferedOutputStream(client.getOutputStream())
        if (method != "GET" && method != "HEAD") {
            writeText(out, "HTTP/1.0 405 Method Not Allowed\r\nConnection: close\r\n\r\n")
            return null
        }
        val bytes = payloads[path]
        if (bytes == null) {
            writeText(out, "HTTP/1.0 404 Not Found\r\nConnection: close\r\n\r\n")
            return null
        }
        val header = "HTTP/1.0 200 OK\r\n" +
            "Content-Type: application/octet-stream\r\n" +
            "Content-Length: ${bytes.size}\r\n" +
            "Cache-Control: no-store\r\n" +
            "Connection: close\r\n\r\n"
        out.write(header.toByteArray(Charsets.UTF_8))
        if (method == "GET") out.write(bytes)
        out.flush()
        return path
    }

    private fun writeText(out: BufferedOutputStream, text: String) {
        out.write(text.toByteArray(Charsets.UTF_8))
        out.flush()
    }
}
