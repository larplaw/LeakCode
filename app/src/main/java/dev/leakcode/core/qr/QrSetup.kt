package dev.leakcode.core.qr

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Base64

/** A portable provider setup without any secret material. */
@Serializable
data class QrProvider(
    val name: String = "",
    val baseUrl: String = "",
    val modelId: String = "",
)

@Serializable
private data class QrProviderList(
    val v: Int = 2,
    val providers: List<QrProvider> = emptyList(),
)

/**
 * LeakCode setup QR payloads. They carry only provider name, endpoint and
 * model id, never API keys. Import accepts versioned payloads, the compact
 * single-provider URI, and plain JSON objects or arrays with the same fields.
 */
object QrSetup {
    const val SETUP_PREFIX = "leakcode://setup?data="
    const val PROVIDER_PREFIX = "leakcode://provider?"
    const val MAX_PROVIDERS = 20
    const val MAX_NAME = 80
    const val MAX_URL = 2048
    const val MAX_MODEL = 200

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun encodeProviders(providers: List<QrProvider>): String {
        val clean = providers.mapNotNull(::sanitize).take(MAX_PROVIDERS)
        val payload = json.encodeToString(QrProviderList.serializer(), QrProviderList(providers = clean))
        val encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(payload.toByteArray(Charsets.UTF_8))
        return SETUP_PREFIX + encoded
    }

    fun encodeSingle(provider: QrProvider): String? {
        val clean = sanitize(provider) ?: return null
        return PROVIDER_PREFIX +
            "name=" + enc(clean.name) +
            "&base=" + enc(clean.baseUrl) +
            "&model=" + enc(clean.modelId)
    }

    fun decodeProviders(raw: String): List<QrProvider> {
        val text = raw.trim()
        if (text.isEmpty()) return emptyList()
        return when {
            text.startsWith("leakcode://setup") -> decodeSetup(text)
            text.startsWith("leakcode://provider") -> listOfNotNull(decodeSingleUri(text))
            text.startsWith("{") || text.startsWith("[") -> decodeJson(text)
            else -> emptyList()
        }.distinctBy { it.baseUrl.trimEnd('/') + "|" + it.modelId }
            .take(MAX_PROVIDERS)
    }

    private fun decodeSetup(text: String): List<QrProvider> {
        val query = parseQuery(text.substringAfter('?', ""))
        val data = query["data"]?.takeIf { it.isNotBlank() } ?: return emptyList()
        if (data.length > 16_000) return emptyList()
        val bytes = runCatching { Base64.getUrlDecoder().decode(pad(data)) }.getOrNull()
            ?: runCatching { Base64.getDecoder().decode(pad(data)) }.getOrNull()
            ?: return emptyList()
        return decodeJson(String(bytes, Charsets.UTF_8))
    }

    private fun decodeSingleUri(text: String): QrProvider? {
        val query = parseQuery(text.substringAfter('?', ""))
        val base = query["base"] ?: query["baseUrl"] ?: query["base_url"] ?: query["url"] ?: return null
        val model = query["model"] ?: query["modelId"] ?: query["model_id"] ?: return null
        val name = query["name"].orEmpty()
        return sanitize(QrProvider(name = name, baseUrl = base, modelId = model))
    }

    private fun decodeJson(text: String): List<QrProvider> {
        val root = runCatching { json.parseToJsonElement(text) }.getOrNull() ?: return emptyList()
        val array = when (root) {
            is JsonArray -> root
            is JsonObject -> (root["providers"] as? JsonArray) ?: JsonArray(listOf(root))
            else -> JsonArray(emptyList())
        }
        return array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            sanitize(
                QrProvider(
                    name = obj.text("name").orEmpty(),
                    baseUrl = obj.text("baseUrl") ?: obj.text("base_url") ?: obj.text("base") ?: "",
                    modelId = obj.text("modelId") ?: obj.text("model_id") ?: obj.text("model") ?: "",
                ),
            )
        }
    }

    private fun JsonObject.text(key: String): String? =
        runCatching { (this[key] as? JsonPrimitive)?.contentOrNull }.getOrNull()

    private fun sanitize(provider: QrProvider): QrProvider? {
        val base = provider.baseUrl.trim()
        val model = provider.modelId.trim()
        if (!(base.startsWith("https://") || base.startsWith("http://"))) return null
        if (base.length > MAX_URL || model.isBlank() || model.length > MAX_MODEL) return null
        val name = provider.name.trim().take(MAX_NAME)
        return QrProvider(name = name, baseUrl = base, modelId = model)
    }

    private fun parseQuery(raw: String): Map<String, String> {
        if (raw.isBlank()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        for (part in raw.split('&')) {
            if (part.isEmpty()) continue
            val key = dec(part.substringBefore('='))
            val value = dec(part.substringAfter('=', ""))
            out[key] = value
        }
        return out
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")
    private fun dec(value: String): String = runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)

    private fun pad(value: String): String {
        val remainder = value.length % 4
        return if (remainder == 0) value else value + "=".repeat(4 - remainder)
    }
}
