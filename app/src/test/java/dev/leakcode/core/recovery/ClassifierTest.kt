package dev.leakcode.core.recovery

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class ClassifierTest {

    @Test fun `401 and 403 are unauthorized, never retried`() {
        assertEquals(Wall.Unauthorized, Classifier.classify(401))
        assertEquals(Wall.Unauthorized, Classifier.classify(403, body = """{"error":"quota"}"""))
    }

    @Test fun `retry-after header wins over body`() {
        val wall = Classifier.classify(
            status = 429,
            headers = mapOf("Retry-After" to "120"),
            body = """{"retry_after": 5}""",
        )
        assertEquals(Wall.Clock(120_000L), wall)
    }

    @Test fun `body retry_after_ms is honoured`() {
        val wall = Classifier.classify(429, body = """{"error":{"retry_after_ms":4500}}""")
        assertEquals(Wall.Clock(4_500L), wall)
    }

    @Test fun `429 with no stated window defaults to 60s`() {
        assertEquals(Wall.Clock(60_000L), Classifier.classify(429))
    }

    @Test fun `context errors are a size wall, not a clock`() {
        assertEquals(Wall.Size, Classifier.classify(400, body = "maximum context length exceeded"))
        assertEquals(Wall.Size, Classifier.classify(413))
    }

    @Test fun `refusal is policy even under 429`() {
        val wall = Classifier.classify(429, body = "blocked by content policy")
        assertIs<Wall.Policy>(wall)
    }

    @Test fun `transport and 5xx are down`() {
        assertEquals(Wall.Down(0), Classifier.classify(0))
        assertEquals(Wall.Down(503), Classifier.classify(503))
    }

    @Test fun `quota bodies classify as clock even off 429`() {
        val free = Classifier.classify(401, body = """{"error":{"type":"FreeUsageLimitError","message":"Free usage limit reached."}}""")
        assertEquals(Wall.Clock(60_000L), free)
        val credits = Classifier.classify(402, body = """{"error":"insufficient_quota"}""")
        assertEquals(Wall.Clock(60_000L), credits)
        val go = Classifier.classify(403, body = """{"error":{"type":"GoUsageLimitError"}}""")
        assertEquals(Wall.Clock(60_000L), go)
    }

    @Test fun `unknown status is fatal`() {
        assertIs<Wall.Fatal>(Classifier.classify(418))
    }
}
