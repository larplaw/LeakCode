package dev.leakcode.core.webui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class WebUiHttpTest {
    private val html = "<html><body>LeakCode</body></html>".toByteArray(Charsets.UTF_8)
    private val token = "0123456789abcdef0123456789abcdef0123456789abcdef"

    private class FakeHub : WebUiHub {
        val calls = mutableListOf<String>()
        override fun snapshot(): WebUiSnapshot = WebUiSnapshot(
            version = "2.0.0",
            activeSessionId = "s-1",
            messages = listOf(WebUiMessage(1, "user", "hello")),
        )
        override fun send(text: String) { calls += "send:$text" }
        override fun newChat() { calls += "new" }
        override fun selectSession(id: String) { calls += "select:$id" }
        override fun rotateNow() { calls += "rotate" }
        override fun clearLockout() { calls += "clear" }
        override fun refresh() { calls += "refresh" }
    }

    @Test
    fun `readRequest parses request line, query, headers and body`() {
        val raw = "POST /api/send?x=1 HTTP/1.1\r\n" +
            "Host: 127.0.0.1\r\n" +
            "X-LeakCode-Token: $token\r\n" +
            "Content-Length: 13\r\n\r\n" +
            "{\"text\":\"hi\"}"
        val request = WebUiHttp.readRequest(ByteArrayInputStream(raw.toByteArray(Charsets.ISO_8859_1)))
        assertNotNull(request)
        assertEquals("POST", request!!.method)
        assertEquals("/api/send", request.path)
        assertEquals("1", request.query["x"])
        assertEquals(token, request.headers["x-leakcode-token"])
        assertEquals("{\"text\":\"hi\"}", request.body)
    }

    @Test
    fun `readRequest rejects oversized body and non rooted targets`() {
        val tooBig = "POST /api/send HTTP/1.1\r\nContent-Length: 999999\r\n\r\n"
        assertNull(WebUiHttp.readRequest(ByteArrayInputStream(tooBig.toByteArray())))
        val relative = "GET api/state HTTP/1.1\r\n\r\n"
        assertNull(WebUiHttp.readRequest(ByteArrayInputStream(relative.toByteArray())))
        val chunked = "POST /api/send HTTP/1.1\r\nTransfer-Encoding: chunked\r\n\r\n"
        assertNull(WebUiHttp.readRequest(ByteArrayInputStream(chunked.toByteArray())))
    }

    @Test
    fun `html and health are served without token`() {
        val root = WebUiHttp.route(WebUiRequest("GET", "/"), token, html, null)
        assertEquals(200, root.status)
        assertEquals("text/html; charset=utf-8", root.contentType)
        assertTrue(root.headers["Content-Security-Policy"].orEmpty().contains("default-src 'none'"))
        val health = WebUiHttp.route(WebUiRequest("GET", "/health"), token, html, null)
        assertEquals(200, health.status)
        assertTrue(String(health.body, Charsets.UTF_8).contains("\"ok\":true"))
    }

    @Test
    fun `api requires the token via header query or bearer`() {
        val noToken = WebUiHttp.route(WebUiRequest("GET", "/api/state"), token, html, FakeHub())
        assertEquals(401, noToken.status)
        val wrong = WebUiHttp.route(
            WebUiRequest("GET", "/api/state", headers = mapOf("x-leakcode-token" to "wrong")),
            token,
            html,
            FakeHub(),
        )
        assertEquals(401, wrong.status)
        val query = WebUiHttp.route(WebUiRequest("GET", "/api/state", query = mapOf("token" to token)), token, html, FakeHub())
        assertEquals(200, query.status)
        val bearer = WebUiHttp.route(
            WebUiRequest("GET", "/__leak/state", headers = mapOf("authorization" to "Bearer $token")),
            token,
            html,
            FakeHub(),
        )
        assertEquals(200, bearer.status)
        assertTrue(String(bearer.body, Charsets.UTF_8).contains("\"version\":\"2.0.0\""))
    }

    @Test
    fun `state returns 503 when hub is missing`() {
        val response = WebUiHttp.route(
            WebUiRequest("GET", "/api/state", headers = mapOf("x-leakcode-token" to token)),
            token,
            html,
            null,
        )
        assertEquals(503, response.status)
        assertTrue(String(response.body, Charsets.UTF_8).contains("\"ok\":false"))
    }

    @Test
    fun `send validates the text field and invokes the hub`() {
        val hub = FakeHub()
        val headers = mapOf("x-leakcode-token" to token)
        val ok = WebUiHttp.route(
            WebUiRequest("POST", "/api/send", headers = headers, body = """{"text":"hello"}"""),
            token,
            html,
            hub,
        )
        assertEquals(200, ok.status)
        assertEquals(listOf("send:hello"), hub.calls)

        val missing = WebUiHttp.route(WebUiRequest("POST", "/api/send", headers = headers, body = "{}"), token, html, hub)
        assertEquals(400, missing.status)
        val blank = WebUiHttp.route(
            WebUiRequest("POST", "/api/send", headers = headers, body = """{"text":"   "}"""),
            token,
            html,
            hub,
        )
        assertEquals(400, blank.status)
        val tooLong = "x".repeat(WebUiHttp.MAX_MESSAGE_CHARS + 1)
        val large = WebUiHttp.route(
            WebUiRequest("POST", "/api/send", headers = headers, body = """{"text":"$tooLong"}"""),
            token,
            html,
            hub,
        )
        assertEquals(413, large.status)
        val wrongMethod = WebUiHttp.route(WebUiRequest("GET", "/api/send", headers = headers), token, html, hub)
        assertEquals(405, wrongMethod.status)
    }

    @Test
    fun `action routes call the matching hub method`() {
        val hub = FakeHub()
        val headers = mapOf("x-leakcode-token" to token)
        assertEquals(200, WebUiHttp.route(WebUiRequest("POST", "/api/new", headers = headers), token, html, hub).status)
        assertEquals(
            200,
            WebUiHttp.route(
                WebUiRequest("POST", "/api/select", headers = headers, body = """{"id":"s-2"}"""),
                token,
                html,
                hub,
            ).status,
        )
        assertEquals(200, WebUiHttp.route(WebUiRequest("POST", "/api/rotate", headers = headers), token, html, hub).status)
        assertEquals(200, WebUiHttp.route(WebUiRequest("POST", "/api/clear-lockout", headers = headers), token, html, hub).status)
        assertEquals(200, WebUiHttp.route(WebUiRequest("POST", "/api/refresh", headers = headers), token, html, hub).status)
        assertEquals(listOf("new", "select:s-2", "rotate", "clear", "refresh"), hub.calls)

        val blankId = WebUiHttp.route(
            WebUiRequest("POST", "/api/select", headers = headers, body = """{"id":"  "}"""),
            token,
            html,
            hub,
        )
        assertEquals(400, blankId.status)
    }

    @Test
    fun `unknown routes return not found`() {
        val headers = mapOf("x-leakcode-token" to token)
        assertEquals(404, WebUiHttp.route(WebUiRequest("GET", "/api/nope", headers = headers), token, html, FakeHub()).status)
        assertEquals(404, WebUiHttp.route(WebUiRequest("GET", "/other", headers = headers), token, html, FakeHub()).status)
        val favicon = WebUiHttp.route(WebUiRequest("GET", "/favicon.ico"), token, html, null)
        assertEquals(204, favicon.status)
    }

    @Test
    fun `writeResponse emits content length and strips header injection`() {
        val out = ByteArrayOutputStream()
        WebUiHttp.writeResponse(
            out,
            WebUiResponse(
                status = 200,
                reason = "OK",
                contentType = "application/json",
                body = "{}".toByteArray(),
                headers = mapOf("X-Test" to "ok", "X-Bad" to "a\r\nInjected: 1"),
            ),
        )
        val text = out.toString(Charsets.ISO_8859_1.name())
        assertTrue(text.startsWith("HTTP/1.1 200 OK\r\n"))
        assertTrue(text.contains("Content-Length: 2\r\n"))
        assertTrue(text.contains("X-Test: ok\r\n"))
        assertFalse(text.contains("Injected"))
        assertTrue(text.endsWith("\r\n\r\n{}"))
    }
}
