package dev.leakcode.core.provider

import dev.leakcode.core.recovery.Wall
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import java.util.concurrent.TimeUnit

class OpenAiCompatAdapterTest {

    private lateinit var server: MockWebServer
    private lateinit var adapter: OpenAiCompatAdapter
    private lateinit var config: ProviderConfig

    @BeforeTest
    fun setUp() {
        server = MockWebServer()
        server.start()
        val base = server.url("/v1").toString().trimEnd('/')
        adapter = OpenAiCompatAdapter(
            id = "test",
            defaultBaseUrl = base,
            client = OkHttpClient(),
            curatedModels = emptyList(),
        )
        config = ProviderConfig(
            id = "test",
            baseUrl = base,
            modelId = "m",
            contextWindow = 128_000,
            keyAlias = "alias",
        )
    }

    @AfterTest
    fun tearDown() {
        server.shutdown()
    }

    private val hello = listOf(ChatMessage(Role.USER, "hello"))

    @Test fun `streams deltas and finishes on DONE`() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody(
                    "data: {\"choices\":[{\"delta\":{\"content\":\"Hel\"}}]}\n\n" +
                        "data: {\"choices\":[{\"delta\":{\"content\":\"lo\"}}]}\n\n" +
                        "data: [DONE]\n\n",
                ),
        )

        val events = adapter.send(config, "key", hello).toList()
        assertEquals(
            listOf(ProviderEvent.Delta("Hel"), ProviderEvent.Delta("lo"), ProviderEvent.Done),
            events,
        )
    }

    @Test fun `reasoning_content arrives as Thinking`() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    "data: {\"choices\":[{\"delta\":{\"reasoning_content\":\"hmm\"}}]}\n\n" +
                        "data: {\"choices\":[{\"delta\":{\"content\":\"ok\"}}]}\n\n" +
                        "data: [DONE]\n\n",
                ),
        )

        val events = adapter.send(config, "key", hello).toList()
        assertEquals(
            listOf(
                ProviderEvent.Thinking("hmm"),
                ProviderEvent.Delta("ok"),
                ProviderEvent.Done,
            ),
            events,
        )
    }

    @Test fun `non-stream json response yields delta finish reason and done`() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json; charset=utf-8")
                .setBody(
                    """{"choices":[{"message":{"content":"Hi","reasoning_content":"think"},"finish_reason":"length"}]}""",
                ),
        )

        val events = adapter.send(config, "key", hello).toList()
        assertEquals(
            listOf(
                ProviderEvent.Thinking("think"),
                ProviderEvent.Delta("Hi"),
                ProviderEvent.FinishReason("length"),
                ProviderEvent.Done,
            ),
            events,
        )
    }

    @Test fun `empty non-stream json response is a failed response`() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"choices":[{"message":{"content":""},"finish_reason":"stop"}]}"""),
        )

        val events = adapter.send(config, "key", hello).toList()
        assertEquals(
            listOf<ProviderEvent>(ProviderEvent.Failed(dev.leakcode.core.recovery.Wall.Down(0, "empty response"))),
            events,
        )
    }

    @Test fun `sse finish reason is emitted once and length is preserved`() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody(
                    "data: {\"choices\":[{\"delta\":{\"content\":\"x\"},\"finish_reason\":\"length\"}]}\n\n" +
                        "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"length\"}]}\n\n" +
                        "data: [DONE]\n\n",
                ),
        )

        val events = adapter.send(config, "key", hello).toList()
        assertEquals(
            listOf(
                ProviderEvent.Delta("x"),
                ProviderEvent.FinishReason("length"),
                ProviderEvent.Done,
            ),
            events,
        )
    }

    @Test fun `429 with Retry-After becomes a Clock wall`() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(429)
                .setHeader("Retry-After", "30")
                .setBody("""{"error":"rate limited"}"""),
        )

        val events = adapter.send(config, "key", hello).toList()
        assertEquals(listOf<ProviderEvent>(ProviderEvent.Failed(Wall.Clock(30_000L))), events)
    }

    @Test fun `empty stream is a dead route, not a success`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody("data: [DONE]\n\n"))

        val events = adapter.send(config, "key", hello).toList()
        assertEquals(listOf<ProviderEvent>(ProviderEvent.Failed(Wall.Down(0, "empty response stream"))), events)
    }

    @Test fun `sse error event with free usage limit becomes Clock using retry-after header`() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setHeader("Retry-After", "45")
                .setBody(
                    "event: error\n" +
                        "data: {\"type\":\"error\",\"error\":{\"type\":\"FreeUsageLimitError\",\"message\":\"Free usage limit reached.\"}}\n\n",
                ),
        )

        val events = adapter.send(config, "", hello).toList()
        assertEquals(listOf<ProviderEvent>(ProviderEvent.Failed(Wall.Clock(45_000L))), events)
    }

    @Test fun `sse data error object is classified instead of empty stream`() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody(
                    "data: {\"error\":{\"code\":429,\"type\":\"rate_limit_error\",\"message\":\"slow down\"}}\n\n" +
                        "data: [DONE]\n\n",
                ),
        )

        val events = adapter.send(config, "", hello).toList()
        assertEquals(listOf<ProviderEvent>(ProviderEvent.Failed(Wall.Clock(60_000L))), events)
    }

    @Test fun `sse error event with server failure keeps detail`() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody(
                    "data: {\"error\":{\"code\":500,\"type\":\"server_error\",\"message\":\"upstream down\"}}\n\n",
                ),
        )

        val events = adapter.send(config, "", hello).toList()
        val failed = events.single() as ProviderEvent.Failed
        assertEquals(500, (failed.wall as Wall.Down).status)
        assertTrue(failed.wall.detail.orEmpty().contains("upstream down"))
    }

    @Test fun `non-stream json error on 200 is classified`() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setHeader("Retry-After", "30")
                .setBody("""{"type":"error","error":{"type":"FreeUsageLimitError","message":"Free usage limit reached."}}"""),
        )

        val events = adapter.send(config, "", hello).toList()
        assertEquals(listOf<ProviderEvent>(ProviderEvent.Failed(Wall.Clock(30_000L))), events)
    }

    @Test fun `sse plain text error event is classified`() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody("event: error\ndata: FreeUsageLimitError: free usage limit reached\n\n"),
        )

        val events = adapter.send(config, "", hello).toList()
        assertEquals(listOf<ProviderEvent>(ProviderEvent.Failed(Wall.Clock(60_000L))), events)
    }

    @Test fun `401 becomes Unauthorized`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"bad key"}"""))

        val events = adapter.send(config, "key", hello).toList()
        assertEquals(listOf<ProviderEvent>(ProviderEvent.Failed(Wall.Unauthorized)), events)
    }

    @Test fun `probe hits the models endpoint`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"data":[]}"""))
        val ok = adapter.probe(config, "key")
        assertEquals(true, ok)
        assertEquals("/v1/models", server.takeRequest().path)
    }

    @Test fun `blank key omits Authorization on send`() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("data: {\"choices\":[{\"delta\":{\"content\":\"ok\"}}]}\n\ndata: [DONE]\n\n"),
        )
        val events = adapter.send(config, "   ", hello).toList()
        assertEquals(listOf(ProviderEvent.Delta("ok"), ProviderEvent.Done), events)
        val sent = server.takeRequest()
        assertEquals("/v1/chat/completions", sent.path)
        assertNull(sent.getHeader("Authorization"))
    }

    @Test fun `prove posts a one-token completion and classifies quota walls`() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(429)
                .setHeader("Retry-After", "45")
                .setBody("""{"type":"error","error":{"type":"FreeUsageLimitError","message":"Free usage limit reached."}}"""),
        )
        val wall = adapter.prove(config, "")
        assertEquals(Wall.Clock(45_000L), wall)
        val sent = server.takeRequest()
        assertEquals("POST", sent.method)
        assertEquals("/v1/chat/completions", sent.path)
        assertNull(sent.getHeader("Authorization"))
    }

    @Test fun `prove succeeds on any 2xx`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"choices":[]}"""))
        assertNull(adapter.prove(config, "key"))
        assertEquals("Bearer key", server.takeRequest().getHeader("Authorization"))
    }

    @Test fun `cancelling collection aborts a slow stream promptly`() = runBlocking {
        val body = buildString {
            repeat(200) { i ->
                append("data: {\"choices\":[{\"delta\":{\"content\":\"chunk$i\"}}]}\n\n")
            }
            append("data: [DONE]\n\n")
        }
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody(body)
                .throttleBody(64, 100, TimeUnit.MILLISECONDS),
        )
        val first = CompletableDeferred<Unit>()
        val job = launch(Dispatchers.IO) {
            adapter.send(config, "key", hello).collect { event ->
                if (event is ProviderEvent.Delta) first.complete(Unit)
            }
        }
        withTimeout(5_000) { first.await() }
        val started = System.nanoTime()
        withTimeout(3_000) { job.cancelAndJoin() }
        val elapsedMs = (System.nanoTime() - started) / 1_000_000
        assertTrue(elapsedMs < 2_500, "cancel took ${elapsedMs}ms")
    }

    @Test fun `free endpoint never receives a key`() {
        assertEquals(false, OpenAiCompatAdapter.shouldAuthorize(FreeModels.BASE_URL, "sk-test"))
        assertEquals(false, OpenAiCompatAdapter.shouldAuthorize(FreeModels.BASE_URL + "/", "sk-test"))
        assertEquals(false, OpenAiCompatAdapter.shouldAuthorize("https://api.openai.com/v1", " "))
        assertEquals(true, OpenAiCompatAdapter.shouldAuthorize("https://api.openai.com/v1", "sk-test"))
    }
}
