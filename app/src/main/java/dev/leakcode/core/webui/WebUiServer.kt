package dev.leakcode.core.webui

import java.io.Closeable
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Loopback-only HTTP server for the local WebUI. Binds 127.0.0.1 with a small
 * thread pool, caps request headers and bodies, and closes each connection
 * after one response. No external interface is ever bound.
 */
class WebUiServer(
    private val port: Int,
    private val token: String,
    private val html: ByteArray,
    private val hubProvider: () -> WebUiHub?,
) : Closeable {
    private val server = ServerSocket()
    private val pool = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "leakcode-webui-" + threadSeq.incrementAndGet()).apply { isDaemon = true }
    }
    private val active = AtomicInteger(0)

    @Volatile
    private var running = false

    private var acceptThread: Thread? = null

    val boundPort: Int
        get() = server.localPort

    /** Binds and starts accepting. Returns an error string on failure, null on success. */
    fun start(): String? {
        return try {
            server.reuseAddress = true
            server.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 16)
            running = true
            acceptThread = Thread({ acceptLoop() }, "leakcode-webui-accept").apply {
                isDaemon = true
                start()
            }
            null
        } catch (t: Throwable) {
            runCatching { server.close() }
            "${t.javaClass.simpleName}: ${t.message ?: "bind failed"}"
        }
    }

    private fun acceptLoop() {
        while (running) {
            val socket = try {
                server.accept()
            } catch (t: Throwable) {
                if (!running) break
                continue
            }
            if (active.incrementAndGet() > MAX_CONNECTIONS) {
                active.decrementAndGet()
                runCatching { socket.close() }
                continue
            }
            runCatching {
                pool.execute { handle(socket) }
            }.onFailure {
                active.decrementAndGet()
                runCatching { socket.close() }
            }
        }
    }

    private fun handle(socket: Socket) {
        try {
            socket.use { client ->
                client.soTimeout = 5_000
                val output = client.getOutputStream()
                val request = runCatching { WebUiHttp.readRequest(client.getInputStream()) }.getOrNull()
                val response = if (request == null) {
                    WebUiResponse(
                        status = 400,
                        reason = "Bad Request",
                        contentType = "application/json; charset=utf-8",
                        body = """{"ok":false,"error":"Malformed request"}""".toByteArray(Charsets.UTF_8),
                    )
                } else {
                    runCatching { WebUiHttp.route(request, token, html, hubProvider()) }
                        .getOrElse {
                            WebUiResponse(
                                status = 500,
                                reason = "Internal Server Error",
                                contentType = "application/json; charset=utf-8",
                                body = """{"ok":false,"error":"Internal error"}""".toByteArray(Charsets.UTF_8),
                            )
                        }
                }
                runCatching { WebUiHttp.writeResponse(output, response) }
            }
        } catch (_: Throwable) {
            // Client disconnects and timeouts are expected; never crash the accept loop.
        } finally {
            active.decrementAndGet()
        }
    }

    override fun close() {
        running = false
        runCatching { server.close() }
        runCatching { acceptThread?.interrupt() }
        pool.shutdownNow()
    }

    companion object {
        private const val MAX_CONNECTIONS = 24
        private val threadSeq = AtomicInteger(0)
    }
}
