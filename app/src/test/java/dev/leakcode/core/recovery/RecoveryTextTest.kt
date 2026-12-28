package dev.leakcode.core.recovery

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RecoveryTextTest {

    @Test fun `free clock wall is reported as free usage limit with wait`() {
        val wall = Wall.Clock(45_000L)
        assertEquals("Usage limit (wait 0:45)", RecoveryText.wallSummary(wall))
        assertEquals(
            "Free usage limit reached - recovering in 15s (attempt 1/3)…",
            RecoveryText.autoResumeStatus(wall, attempt = 1, max = 3, seconds = 15, free = true),
        )
        assertEquals(
            "Usage limit (wait 0:45) - recovering in 15s (attempt 1/3)…",
            RecoveryText.autoResumeStatus(wall, attempt = 1, max = 3, seconds = 15, free = false),
        )
    }

    @Test fun `down wall includes status and detail without duplicating HTTP prefix`() {
        assertEquals(
            "Provider unavailable (HTTP 503): upstream busy",
            RecoveryText.wallSummary(Wall.Down(503, "upstream busy")),
        )
        assertEquals(
            "HTTP 503: upstream busy",
            RecoveryText.wallSummary(Wall.Down(503, "HTTP 503: upstream busy")),
        )
        assertEquals("Provider unavailable (HTTP 502)", RecoveryText.wallSummary(Wall.Down(502)))
        assertEquals("empty response stream", RecoveryText.wallSummary(Wall.Down(0, "empty response stream")))
        assertEquals("Connection failed", RecoveryText.wallSummary(Wall.Down(0)))
    }

    @Test fun `other walls map to stable summaries`() {
        assertEquals("Context too large for this model", RecoveryText.wallSummary(Wall.Size))
        assertEquals("Authentication rejected (401/403)", RecoveryText.wallSummary(Wall.Unauthorized))
        assertEquals("Request refused by the provider", RecoveryText.wallSummary(Wall.Policy("no")))
        assertEquals("Unexpected error", RecoveryText.wallSummary(Wall.Fatal()))
        assertEquals("No providers configured", RecoveryText.wallSummary(null))
    }

    @Test fun `auto resume status for non-clock wall names the classified reason`() {
        val text = RecoveryText.autoResumeStatus(Wall.Down(500, "HTTP 500: boom"), 2, 3, 30, free = true)
        assertTrue(text.startsWith("Provider unavailable (HTTP 500): boom"))
        assertTrue(text.contains("recovering in 30s (attempt 2/3)"))
    }
}
