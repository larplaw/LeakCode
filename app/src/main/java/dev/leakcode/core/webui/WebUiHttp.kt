package dev.leakcode.core.webui

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.URLDecoder
import java.util.Locale

data class WebUiRequest(
    val method: String,
    val path: String,
    val query: Map<String, String> = emptyMap(),
    val headers: Map<String, String> = emptyMap(),
    val body: String = "",
)

data class WebUiResponse(
    val status: Int,
    val reason: String,
    val contentType: String = "",
    val body: ByteArray = ByteArray(0),
    val headers: Map<String, String> = emptyMap(),
)

@Serializable
private data class WebUiAck(
    val ok: Boolean,
    val error: String? = null,
    val message: String? = null,
)

/**
 * Minimal HTTP/1.1 loopback protocol for the local WebUI. Pure JVM code so the
 * parser, token gate and routes are covered by ordinary unit tests.
 */
object WebUiHttp {
    const val MAX_HEADER_BYTES = 16 * 1024
    const val MAX_BODY_BYTES = 64 * 1024
    const val MAX_MESSAGE_CHARS = 8_000

    private const val HTML_CSP =
        "default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; " +
            "connect-src 'self'; img-src data:; base-uri 'none'; form-action 'none'"

    fun readRequest(input: InputStream): WebUiRequest? {
        val out = ByteArrayOutputStream()
        var prev1 = 0
        var prev2 = 0
        var prev3 = 0
        while (out.size() <= MAX_HEADER_BYTES) {
            val b = input.read()
            if (b < 0) return null
            out.write(b)
            if (prev3 == '\r'.code && prev2 == '\n'.code && prev1 == '\r'.code && b == '\n'.code) break
            prev3 = prev2
            prev2 = prev1
            prev1 = b
        }
        if (out.size() > MAX_HEADER_BYTES) return null
        val head = out.toString(Charsets.ISO_8859_1.name())
        val lines = head.split("\r\n").filter { it.isNotEmpty() }
        if (lines.isEmpty()) return null
        val requestLine = lines.first().split(" ")
        if (requestLine.size < 2) return null
        val method = requestLine[0].uppercase(Locale.ROOT)
        val target = requestLine[1]
        if (!target.startsWith("/")) return null
        val headers = LinkedHashMap<String, String>()
        for (line in lines.drop(1)) {
            val idx = line.indexOf(':')
            if (idx <= 0) continue
            val key = line.substring(0, idx).trim().lowercase(Locale.ROOT)
            val value = line.substring(idx + 1).trim()
            headers[key] = value
        }
        val length = headers["content-length"]?.toIntOrNull() ?: 0
        if (length < 0 || length > MAX_BODY_BYTES) return null
        if (headers["transfer-encoding"]?.contains("chunked", ignoreCase = true) == true) return null
        val bytes = ByteArray(length)
        var read = 0
        while (read < length) {
            val n = input.read(bytes, read, length - read)
            if (n < 0) return null
            read += n
        }
        val rawPath = target.substringBefore('?')
        val query = parseQuery(target.substringAfter('?', ""))
        return WebUiRequest(
            method = method,
            path = rawPath,
            query = query,
            headers = headers,
            body = if (length == 0) "" else String(bytes, Charsets.UTF_8),
        )
    }

    fun parseQuery(raw: String): Map<String, String> {
        if (raw.isBlank()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        for (part in raw.split('&')) {
            if (part.isEmpty()) continue
            val key = decode(part.substringBefore('='))
            val value = decode(part.substringAfter('=', ""))
            out[key] = value
        }
        return out
    }

    private fun decode(value: String): String =
        runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)

    fun writeResponse(output: OutputStream, response: WebUiResponse) {
        val head = buildString {
            append("HTTP/1.1 ").append(response.status).append(' ').append(response.reason).append("\r\n")
            if (response.contentType.isNotBlank()) {
                append("Content-Type: ").append(response.contentType).append("\r\n")
            }
            append("Content-Length: ").append(response.body.size).append("\r\n")
            append("Cache-Control: no-store\r\n")
            append("X-Content-Type-Options: nosniff\r\n")
            append("Referrer-Policy: no-referrer\r\n")
            for ((name, value) in response.headers) {
                if (name.any { it == '\r' || it == '\n' } || value.any { it == '\r' || it == '\n' }) continue
                append(name).append(": ").append(value).append("\r\n")
            }
            append("Connection: close\r\n\r\n")
        }
        output.write(head.toByteArray(Charsets.ISO_8859_1))
        if (response.body.isNotEmpty()) output.write(response.body)
        output.flush()
    }

    fun route(request: WebUiRequest, token: String, html: ByteArray, hub: WebUiHub?): WebUiResponse {
        val path = request.path
        if (request.method == "GET" && (path == "/" || path == "/index.html")) {
            if (html.isEmpty()) return text(503, "Service Unavailable", "WebUI asset unavailable")
            return WebUiResponse(
                status = 200,
                reason = "OK",
                contentType = "text/html; charset=utf-8",
                body = html,
                headers = mapOf("Content-Security-Policy" to HTML_CSP),
            )
        }
        if (request.method == "GET" && path == "/favicon.ico") {
            return WebUiResponse(status = 204, reason = "No Content")
        }
        if (request.method == "GET" && path == "/health") {
            return json(200, "OK", WebUiAck(ok = true, message = "LeakCode local WebUI"))
        }

        val api = normalizeApiPath(path) ?: return notFound()
        if (!authorized(request, token)) return unauthorized()

        when (api) {
            "state" -> {
                if (request.method != "GET") return methodNotAllowed()
                val snapshot = hub?.snapshot() ?: return json(
                    503,
                    "Service Unavailable",
                    WebUiAck(ok = false, error = "LeakCode is not ready yet"),
                )
                return WebUiResponse(
                    status = 200,
                    reason = "OK",
                    contentType = "application/json; charset=utf-8",
                    body = WebUiRuntime.snapshotJson(snapshot).toByteArray(Charsets.UTF_8),
                )
            }
            "send" -> {
                if (request.method != "POST") return methodNotAllowed()
                val text = parseTextField(request, "text")
                    ?: return json(400, "Bad Request", WebUiAck(ok = false, error = "Missing text"))
                if (text.isBlank()) return json(400, "Bad Request", WebUiAck(ok = false, error = "Empty message"))
                if (text.length > MAX_MESSAGE_CHARS) {
                    return json(413, "Payload Too Large", WebUiAck(ok = false, error = "Message too long"))
                }
                val activeHub = hub ?: return unavailable()
                activeHub.send(text)
                return json(200, "OK", WebUiAck(ok = true))
            }
            "new" -> {
                if (request.method != "POST") return methodNotAllowed()
                val activeHub = hub ?: return unavailable()
                activeHub.newChat()
                return json(200, "OK", WebUiAck(ok = true))
            }
            "select" -> {
                if (request.method != "POST") return methodNotAllowed()
                val id = parseTextField(request, "id")
                    ?: return json(400, "Bad Request", WebUiAck(ok = false, error = "Missing session id"))
                if (id.isBlank() || id.length > 128) {
                    return json(400, "Bad Request", WebUiAck(ok = false, error = "Invalid session id"))
                }
                val activeHub = hub ?: return unavailable()
                activeHub.selectSession(id)
                return json(200, "OK", WebUiAck(ok = true))
            }
            "rotate" -> {
                if (request.method != "POST") return methodNotAllowed()
                val activeHub = hub ?: return unavailable()
                activeHub.rotateNow()
                return json(200, "OK", WebUiAck(ok = true))
            }
            "clear-lockout" -> {
                if (request.method != "POST") return methodNotAllowed()
                val activeHub = hub ?: return unavailable()
                activeHub.clearLockout()
                return json(200, "OK", WebUiAck(ok = true))
            }
            "refresh" -> {
                if (request.method != "POST") return methodNotAllowed()
                val activeHub = hub ?: return unavailable()
                activeHub.refresh()
                return json(200, "OK", WebUiAck(ok = true))
            }
            else -> return notFound()
        }
    }

    private fun normalizeApiPath(path: String): String? = when {
        path.startsWith("/api/") -> path.removePrefix("/api/").trim('/').takeIf { it.isNotEmpty() }
        path.startsWith(WebUiRuntime.PATH_PREFIX) ->
            path.removePrefix(WebUiRuntime.PATH_PREFIX).trim('/').takeIf { it.isNotEmpty() }
        else -> null
    }

    private fun authorized(request: WebUiRequest, expected: String): Boolean {
        if (expected.isBlank()) return false
        val offered = request.headers[WebUiRuntime.TOKEN_HEADER.lowercase(Locale.ROOT)]
            ?: request.query[WebUiRuntime.TOKEN_QUERY]
            ?: request.headers["authorization"]?.removePrefix("Bearer ")?.trim()
            ?: return false
        return constantTimeEquals(offered, expected)
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        val left = a.toByteArray(Charsets.UTF_8)
        val right = b.toByteArray(Charsets.UTF_8)
        if (left.size != right.size) return false
        var diff = 0
        for (i in left.indices) diff = diff or (left[i].toInt() xor right[i].toInt())
        return diff == 0
    }

    private fun parseTextField(request: WebUiRequest, field: String): String? {
        if (request.body.length > MAX_BODY_BYTES) return null
        val root = runCatching {
            WebUiRuntime.json.parseToJsonElement(request.body) as? JsonObject
        }.getOrNull() ?: return null
        return runCatching { root[field]?.jsonPrimitive?.contentOrNull }.getOrNull()
    }

    private fun json(status: Int, reason: String, ack: WebUiAck): WebUiResponse = WebUiResponse(
        status = status,
        reason = reason,
        contentType = "application/json; charset=utf-8",
        body = WebUiRuntime.json.encodeToString(WebUiAck.serializer(), ack).toByteArray(Charsets.UTF_8),
    )

    private fun text(status: Int, reason: String, body: String): WebUiResponse = WebUiResponse(
        status = status,
        reason = reason,
        contentType = "text/plain; charset=utf-8",
        body = body.toByteArray(Charsets.UTF_8),
    )

    private fun unavailable(): WebUiResponse =
        json(503, "Service Unavailable", WebUiAck(ok = false, error = "LeakCode is not ready yet"))

    private fun unauthorized(): WebUiResponse =
        json(401, "Unauthorized", WebUiAck(ok = false, error = "Token required"))

    private fun notFound(): WebUiResponse =
        json(404, "Not Found", WebUiAck(ok = false, error = "Unknown route"))

    private fun methodNotAllowed(): WebUiResponse =
        json(405, "Method Not Allowed", WebUiAck(ok = false, error = "Method not allowed"))
}
