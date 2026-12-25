package dev.leakcode.core.update

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {
    @Test
    fun `version comparison follows numeric dotted order`() {
        assertTrue(UpdateChecker.isNewer("2.0.0", "1.1.0"))
        assertTrue(UpdateChecker.isNewer("v2.0.1", "2.0.0-rc1"))
        assertTrue(UpdateChecker.isNewer("2.0.10", "2.0.9"))
        assertFalse(UpdateChecker.isNewer("2.0.0", "2.0.0"))
        assertFalse(UpdateChecker.isNewer("1.9.9", "2.0.0"))
        assertEquals(0, UpdateChecker.compareVersions("v2.0", "2.0.0"))
    }

    @Test
    fun `parseRelease reads tag, notes and apk asset`() {
        val body = """
            {
              "tag_name": "v2.0.0",
              "html_url": "https://github.com/larplaw/LeakCode/releases/tag/v2.0.0",
              "body": "V2 notes",
              "published_at": "2026-12-25T00:00:00Z",
              "assets": [
                {"name": "notes.txt", "browser_download_url": "https://example.invalid/notes.txt"},
                {"name": "LeakCode-v2.0.0.apk", "browser_download_url": "https://example.invalid/LeakCode-v2.0.0.apk"}
              ]
            }
        """.trimIndent()
        val info = UpdateChecker.parseRelease(body, "1.1.0")
        assertNotNull(info)
        assertEquals("2.0.0", info!!.latestVersion)
        assertEquals("1.1.0", info.currentVersion)
        assertEquals("V2 notes", info.notes)
        assertEquals("https://github.com/larplaw/LeakCode/releases/tag/v2.0.0", info.releaseUrl)
        assertEquals("https://example.invalid/LeakCode-v2.0.0.apk", info.apkUrl)
        assertFalse(UpdateChecker.parseRelease("not json", "1.1.0") != null)
        assertFalse(UpdateChecker.parseRelease("{}", "1.1.0") != null)
    }

    @Test
    fun `check reports a newer release over http`() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"tag_name":"v2.0.0","html_url":"https://github.com/larplaw/LeakCode/releases/tag/v2.0.0","body":"notes","assets":[]}""",
            ),
        )
        server.start()
        try {
            val result = UpdateChecker.check(OkHttpClient(), "1.1.0", server.url("/latest").toString())
            assertTrue(result is UpdateCheckResult.UpdateAvailable)
            val info = (result as UpdateCheckResult.UpdateAvailable).info
            assertEquals("2.0.0", info.latestVersion)
            assertEquals(1, server.requestCount)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `check reports up to date and failures cleanly`() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"tag_name":"v2.0.0","html_url":"https://github.com/larplaw/LeakCode/releases/tag/v2.0.0","body":"notes"}""",
            ),
        )
        server.enqueue(MockResponse().setResponseCode(500).setBody("boom"))
        server.start()
        try {
            val client = OkHttpClient()
            val current = UpdateChecker.check(client, "2.0.0", server.url("/latest").toString())
            assertTrue(current is UpdateCheckResult.UpToDate)
            val failed = UpdateChecker.check(client, "2.0.0", server.url("/latest").toString())
            assertTrue(failed is UpdateCheckResult.Failure)
            assertTrue((failed as UpdateCheckResult.Failure).message.contains("500"))
        } finally {
            server.shutdown()
        }
    }
}
