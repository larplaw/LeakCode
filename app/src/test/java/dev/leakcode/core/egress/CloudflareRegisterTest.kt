package dev.leakcode.core.egress

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class CloudflareRegisterTest {

    private val sampleResponse = """
        {
          "id": "reg-12345678",
          "type": "c",
          "model": "PC",
          "config": {
            "interface": {
              "addresses": {
                "v4": "172.16.0.2",
                "v6": "2606:4700:110:abcd:1111:2222:3333:4444"
              }
            },
            "peers": [
              {
                "public_key": "bm9wZWhleHBlZXJwdWJsaWNrZXkxMjM0NTY3ODkwMTI=",
                "endpoint": {
                  "v4": "162.159.192.1:0",
                  "v6": "[2606:4700:d0::a29f:c001]:0",
                  "host": "engage.cloudflareclient.com:2408",
                  "ports": [500, 2408, 1701]
                }
              }
            ]
          }
        }
    """.trimIndent()

    @Test fun `tos is UTC with millisecond precision`() {
        assertEquals("1970-01-01T00:00:00.000Z", CloudflareRegister.tos(0L))
        assertEquals("2026-12-24T01:02:03.004Z", CloudflareRegister.tos(1798074123004L))
    }

    @Test fun `register body has the exact cloudflare fields`() {
        val pubHex = "000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f"
        val body = CloudflareRegister.registerBody(pubHex, "serial-1", "2026-12-24T00:00:00.000Z")
        assertTrue(body.contains("\"key\":\"${Base64.getEncoder().encodeToString(CloudflareRegister.pubKeyBytes(pubHex))}\""))
        assertTrue(body.contains("\"install_id\":\"\""))
        assertTrue(body.contains("\"fcm_token\":\"\""))
        assertTrue(body.contains("\"tos\":\"2026-12-24T00:00:00.000Z\""))
        assertTrue(body.contains("\"model\":\"PC\""))
        assertTrue(body.contains("\"serial_number\":\"serial-1\""))
        assertTrue(body.contains("\"locale\":\"en_US\""))
    }

    @Test fun `register response is parsed into a usable endpoint and addresses`() {
        val reg = CloudflareRegister.parseResponse(sampleResponse)
        assertEquals("reg-12345678", reg.regId)
        assertEquals(64, reg.peerPubHex.length)
        assertTrue(reg.peerPubHex.matches(Regex("[0-9a-f]{64}")))
        assertEquals("162.159.192.1:2408", reg.endpoint)
        assertEquals("2606:4700:110:abcd:1111:2222:3333:4444", reg.ourV6)
        assertEquals("172.16.0.2", reg.ourV4)
        assertEquals(listOf(500, 2408, 1701), reg.ports)
        assertEquals(2408, CloudflareRegister.preferredPort(reg.ports))
        assertEquals(500, CloudflareRegister.preferredPort(listOf(500, 1701)))
        assertEquals(2408, CloudflareRegister.preferredPort(emptyList()))
    }

    @Test fun `peer keys accept hex or base64 and reject bad lengths`() {
        val raw = ByteArray(32) { (it + 1).toByte() }
        val hex = raw.joinToString("") { "%02x".format(it) }
        val b64 = Base64.getEncoder().encodeToString(raw)
        assertEquals(hex, CloudflareRegister.normalizePeerKey(b64))
        assertEquals(hex, CloudflareRegister.normalizePeerKey(hex.uppercase()))
        assertFailsWith<IllegalArgumentException> {
            CloudflareRegister.normalizePeerKey(Base64.getEncoder().encodeToString(ByteArray(16)))
        }
    }

    @Test fun `register response rejects malformed payloads`() {
        assertFailsWith<IllegalStateException> { CloudflareRegister.parseResponse("not json") }
        assertFailsWith<IllegalStateException> { CloudflareRegister.parseResponse("""{"config":{}}""") }
        assertFailsWith<IllegalStateException> {
            CloudflareRegister.parseResponse("""{"id":"x","config":{"interface":{"addresses":{"v6":"a"}},"peers":[]}}""")
        }
    }

    @Test fun `register and delete hit the v0a2302 API with the expected methods`() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            val base = server.url("/").toString().trimEnd('/')
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody(sampleResponse),
            )
            server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
            val client = OkHttpClient()
            val pubHex = "000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f"

            val reg = CloudflareRegister.register(pubHex, client, apiBase = base, nowMs = 0L)
            assertEquals("reg-12345678", reg.regId)
            val post = server.takeRequest()
            assertEquals("POST", post.method)
            assertEquals("/v0a2302/reg", post.path)
            assertEquals(CloudflareRegister.USER_AGENT, post.getHeader("User-Agent"))
            val reqJson = post.body.readUtf8()
            assertTrue(reqJson.contains("\"model\":\"PC\""))
            assertTrue(reqJson.contains("\"tos\":\"1970-01-01T00:00:00.000Z\""))

            val deleted = CloudflareRegister.delete("reg-12345678", client, apiBase = base)
            assertTrue(deleted)
            val del = server.takeRequest()
            assertEquals("DELETE", del.method)
            assertEquals("/v0a2302/reg/reg-12345678", del.path)
            assertEquals(CloudflareRegister.USER_AGENT, del.getHeader("User-Agent"))
        } finally {
            server.shutdown()
        }
    }

    @Test fun `register surfaces http errors`() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(403).setBody("""{"error":"blocked"}"""))
            val err = assertFailsWith<IllegalStateException> {
                CloudflareRegister.register(
                    "00".repeat(32),
                    OkHttpClient(),
                    apiBase = server.url("/").toString(),
                    nowMs = 0L,
                )
            }
            assertNotNull(err.message)
            assertTrue(err.message!!.contains("HTTP 403"))
        } finally {
            server.shutdown()
        }
    }
}
