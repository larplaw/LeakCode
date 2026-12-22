package dev.leakcode.core.provider

import dev.leakcode.core.recovery.Wall
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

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

    @Test fun `free endpoint never receives a key`() {
        assertEquals(false, OpenAiCompatAdapter.shouldAuthorize(FreeModels.BASE_URL, "sk-test"))
        assertEquals(false, OpenAiCompatAdapter.shouldAuthorize(FreeModels.BASE_URL + "/", "sk-test"))
        assertEquals(false, OpenAiCompatAdapter.shouldAuthorize("https://api.openai.com/v1", " "))
        assertEquals(true, OpenAiCompatAdapter.shouldAuthorize("https://api.openai.com/v1", "sk-test"))
    }
}
