package dev.leakcode.core.egress

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.Locale

/** A fresh Cloudflare WARP registration (keyless free-tier identity). */
data class WarpRegistration(
    val regId: String,
    val peerPubHex: String,
    val endpoint: String,
    val ourV6: String,
    val ourV4: String?,
    val ports: List<Int> = emptyList(),
)

/**
 * Cloudflare WARP registration client. Matches ZappCode's CloudflareRegister:
 * POST /v0a2302/reg with a WireGuard public key, parse the peer/config into a
 * usable endpoint + interface addresses, and DELETE the old registration when
 * an identity is retired.
 */
object CloudflareRegister {
    const val API = "https://api.cloudflareclient.com"
    const val VER = "v0a2302"
    const val DEFAULT_ENDPOINT = "engage.cloudflareclient.com:2408"
    const val USER_AGENT = "okhttp/3.12.1"
    private const val PREFERRED_PORT = 2408

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val THIS_PEER = Regex("^[0-9a-fA-F]{64}$")
    private val IPV4 = Regex("\\d+\\.\\d+\\.\\d+\\.\\d+")
    private val TOS = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    fun tos(nowMs: Long): String =
        ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(nowMs), ZoneOffset.UTC).format(TOS)

    fun registerBody(pubHex: String, serial: String, tos: String): String =
        buildJsonObject {
            put("key", Base64.getEncoder().encodeToString(pubKeyBytes(pubHex)))
            put("install_id", "")
            put("fcm_token", "")
            put("tos", tos)
            put("model", "PC")
            put("serial_number", serial)
            put("locale", "en_US")
        }.toString()

    suspend fun register(
        pubHex: String,
        client: OkHttpClient,
        apiBase: String = API,
        nowMs: Long = System.currentTimeMillis(),
    ): WarpRegistration = withContext(Dispatchers.IO) {
        val body = registerBody(pubHex, "zapp-$nowMs", tos(nowMs))
        val request = Request.Builder()
            .url("${apiBase.trimEnd('/')}/$VER/reg")
            .header("Content-Type", "application/json")
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .post(body.toRequestBody(JSON_MEDIA))
            .build()
        client.newCall(request).execute().use { resp ->
            val text = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
            if (!resp.isSuccessful) {
                throw IllegalStateException("register -> HTTP ${resp.code}: ${text.take(160)}")
            }
            parseResponse(text)
        }
    }

    suspend fun delete(
        regId: String,
        client: OkHttpClient,
        apiBase: String = API,
    ): Boolean = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("${apiBase.trimEnd('/')}/$VER/reg/$regId")
            .header("Content-Type", "application/json")
            .header("User-Agent", USER_AGENT)
            .delete()
            .build()
        runCatching {
            client.newCall(request).execute().use { it.isSuccessful || it.code == 404 }
        }.getOrDefault(false)
    }

    fun parseResponse(text: String): WarpRegistration {
        val root = (runCatching { json.parseToJsonElement(text) }.getOrNull() as? JsonObject)
            ?: throw IllegalStateException("register response is not JSON")
        val regId = root.str("id") ?: throw IllegalStateException("no id in register response")
        val cfg = root.obj("config") ?: throw IllegalStateException("no config in response")
        val peer = (cfg["peers"] as? JsonArray)?.firstOrNull() as? JsonObject
            ?: throw IllegalStateException("no peers[0]")
        val pub = peer.str("public_key") ?: peer.str("public_key_hex")
            ?: throw IllegalStateException("no peer public key")
        val peerPubHex = normalizePeerKey(pub)

        val endpoint = peer.obj("endpoint") ?: throw IllegalStateException("no endpoint")
        val v4Edge = endpoint.str("v4")?.substringBefore(":")?.takeIf { IPV4.matches(it) }
        val ports = (endpoint["ports"] as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.toIntOrNull() }
            ?.filter { it in 1..65535 }
            ?: emptyList()
        val port = preferredPort(ports)
        val host = endpoint.str("host")
        val edge = when {
            v4Edge != null -> "$v4Edge:$port"
            host != null && !host.endsWith(":0") -> host
            else -> DEFAULT_ENDPOINT
        }

        val address = cfg.obj("interface")?.obj("addresses")
            ?: throw IllegalStateException("no interface addresses")
        val v6 = address.str("v6") ?: throw IllegalStateException("no interface v6")
        val v4 = address.str("v4")
        return WarpRegistration(regId, peerPubHex, edge, v6, v4, ports)
    }

    fun preferredPort(ports: List<Int>): Int =
        if (ports.isEmpty() || ports.contains(PREFERRED_PORT)) PREFERRED_PORT else ports.first()

    fun normalizePeerKey(raw: String): String {
        val t = raw.trim()
        if (THIS_PEER.matches(t)) return t.lowercase(Locale.ROOT)
        val bytes = Base64.getDecoder().decode(t)
        if (bytes.size != 32) throw IllegalArgumentException("peer key decoded to ${bytes.size} bytes")
        return bytes.joinToString("") { String.format(Locale.ROOT, "%02x", it) }
    }

    fun pubKeyBytes(hex: String): ByteArray {
        val clean = hex.trim().lowercase(Locale.ROOT).removePrefix("0x")
        require(clean.length == 64) { "bad pub hex len ${clean.length}" }
        return hexToBytes(clean)
    }

    fun hexToBytes(hex: String): ByteArray {
        val clean = hex.trim().lowercase(Locale.ROOT).removePrefix("0x")
        require(clean.isNotEmpty() && clean.length % 2 == 0) { "bad hex length ${clean.length}" }
        return ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
}
