package dev.leakcode.core.qr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QrSetupTest {
    private val providers = listOf(
        QrProvider(name = "Local", baseUrl = "http://127.0.0.1:8080/v1", modelId = "qwen"),
        QrProvider(name = "DeepSeek", baseUrl = "https://api.deepseek.com/v1", modelId = "deepseek-chat"),
    )

    @Test
    fun `setup QR round-trips providers without any key material`() {
        val encoded = QrSetup.encodeProviders(providers)
        assertTrue(encoded.startsWith(QrSetup.SETUP_PREFIX))
        assertEquals(providers, QrSetup.decodeProviders(encoded))
        assertFalse(encoded.contains("apiKey", ignoreCase = true))
        assertFalse(encoded.contains("sk-", ignoreCase = true))
        val json = String(java.util.Base64.getUrlDecoder().decode(encoded.removePrefix(QrSetup.SETUP_PREFIX)))
        assertTrue(json.contains("\"name\":\"Local\""))
        assertTrue(json.contains("\"baseUrl\":\"http://127.0.0.1:8080/v1\""))
        assertTrue(json.contains("\"modelId\":\"qwen\""))
        assertFalse(json.contains("apiKey", ignoreCase = true))
    }

    @Test
    fun `single provider URI round-trips and tolerates alternate field names`() {
        val encoded = QrSetup.encodeSingle(providers[1])
        assertTrue(encoded!!.startsWith(QrSetup.PROVIDER_PREFIX))
        assertEquals(listOf(providers[1]), QrSetup.decodeProviders(encoded))
        val alt = "leakcode://provider?name=Alt&url=https%3A%2F%2Fexample.com%2Fv1&model_id=m1"
        assertEquals(
            listOf(QrProvider(name = "Alt", baseUrl = "https://example.com/v1", modelId = "m1")),
            QrSetup.decodeProviders(alt),
        )
        assertEquals(emptyList<QrProvider>(), QrSetup.decodeProviders("leakcode://provider?url=https://x"))
    }

    @Test
    fun `plain JSON objects and arrays import with validation`() {
        val array = """
            [
              {"name":"A","baseUrl":"https://a.example/v1","modelId":"m-a","apiKey":"sk-should-be-ignored"},
              {"name":"B","base_url":"http://127.0.0.1:9000/v1","model_id":"m-b"},
              {"name":"Bad","baseUrl":"ftp://example.com","modelId":"m-bad"},
              {"name":"NoModel","baseUrl":"https://c.example/v1","modelId":"  "}
            ]
        """.trimIndent()
        val decoded = QrSetup.decodeProviders(array)
        assertEquals(2, decoded.size)
        assertEquals("A", decoded[0].name)
        assertEquals("m-b", decoded[1].modelId)
        val single = """{"name":"Solo","baseUrl":"https://solo.example/v1","modelId":"solo-1"}"""
        assertEquals(1, QrSetup.decodeProviders(single).size)
        assertTrue(QrSetup.decodeProviders("leakcode://setup?data=%%%bad").isEmpty())
        assertTrue(QrSetup.decodeProviders("https://example.com/not-a-setup").isEmpty())
        assertTrue(QrSetup.decodeProviders("").isEmpty())
    }

    @Test
    fun `import caps the number of providers and removes duplicates`() {
        val many = (1..30).map { QrProvider(name = "P$it", baseUrl = "https://p$it.example/v1", modelId = "m$it") }
        val encoded = QrSetup.encodeProviders(many)
        val decoded = QrSetup.decodeProviders(encoded)
        assertEquals(QrSetup.MAX_PROVIDERS, decoded.size)

        // Duplicate JSON entries collapse to one by endpoint + model.
        val dupJson = """{"providers":[{"name":"A","baseUrl":"https://a.example/v1","modelId":"m"},{"name":"A2","baseUrl":"https://a.example/v1/","modelId":"m"}]}"""
        assertEquals(1, QrSetup.decodeProviders(dupJson).size)
    }
}
