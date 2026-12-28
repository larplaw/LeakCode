package dev.leakcode.core.provider

import dev.leakcode.core.recovery.Classifier
import dev.leakcode.core.recovery.Wall
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/**
 * OpenAI-compatible chat-completions adapter.
 *
 * Works against any base URL that speaks `POST {baseUrl}/chat/completions` with
 * SSE streaming. That is OpenRouter, Groq, Together, DeepSeek, Cerebras, and
 * most self-hosted gateways.
 */
class OpenAiCompatAdapter(
    override val id: String,
    override val defaultBaseUrl: String,
    private val client: OkHttpClient,
    override val curatedModels: List<ModelInfo>,
) : ProviderAdapter {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    override fun classify(status: Int, headers: Map<String, String>, body: String?): Wall =
        Classifier.classify(status, headers, body)

    override suspend fun probe(config: ProviderConfig, apiKey: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url(config.endpoint("/models"))
                .applyAuth(config, apiKey)
                .get()
                .build()
            client.newCall(request).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    override suspend fun verify(config: ProviderConfig, apiKey: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val body = buildJsonObject {
                put("model", config.modelId)
                put("max_tokens", 1)
                put("stream", false)
                putJsonArray("messages") {
                    addJsonObject {
                        put("role", "user")
                        put("content", "ping")
                    }
                }
            }.toString()
            val request = Request.Builder()
                .url(config.endpoint("/chat/completions"))
                .applyAuth(config, apiKey)
                .header("Content-Type", "application/json")
                .post(body.toRequestBody(JSON_MEDIA))
                .build()
            client.newCall(request).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    /**
     * Real one-token completion proof. Mirrors ZappCode's provider probe and
     * does not depend on `GET /models`, which keyless gateways may refuse.
     * Returns null when proven, otherwise the classified wall.
     */
    override suspend fun prove(config: ProviderConfig, apiKey: String): Wall? = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("model", config.modelId)
            put("max_tokens", 1)
            put("stream", false)
            putJsonArray("messages") {
                addJsonObject {
                    put("role", "user")
                    put("content", "ping")
                }
            }
        }.toString()
        val request = Request.Builder()
            .url(config.endpoint("/chat/completions"))
            .applyAuth(config, apiKey)
            .header("Content-Type", "application/json")
            .post(body.toRequestBody(JSON_MEDIA))
            .build()
        try {
            client.newCall(request).execute().use { resp ->
                if (resp.isSuccessful) {
                    null
                } else {
                    val text = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
                    val wall = classify(resp.code, resp.headers.toMap(), text)
                    if (wall is Wall.Down) {
                        val snippet = text.trim().replace('\n', ' ').take(160)
                        wall.copy(
                            detail = if (snippet.isEmpty()) "HTTP ${resp.code}" else "HTTP ${resp.code}: $snippet",
                        )
                    } else {
                        wall
                    }
                }
            }
        } catch (t: Throwable) {
            Wall.Down(0, causeDetail(t))
        }
    }

    /** Keyless endpoints must never receive an Authorization header. */
    private fun Request.Builder.applyAuth(config: ProviderConfig, apiKey: String): Request.Builder {
        if (shouldAuthorize(config.baseUrl, apiKey)) {
            header("Authorization", "Bearer ${apiKey.trim()}")
        }
        return this
    }

    override fun send(
        config: ProviderConfig,
        apiKey: String,
        messages: List<ChatMessage>,
    ): Flow<ProviderEvent> = channelFlow<ProviderEvent> {
        val payload = buildJsonObject {
            put("model", config.modelId)
            put("stream", true)
            putJsonArray("messages") {
                for (m in messages) {
                    addJsonObject {
                        put("role", m.role.wire())
                        put("content", m.content)
                    }
                }
            }
        }.toString()

        val request = Request.Builder()
            .url(config.endpoint("/chat/completions"))
            .applyAuth(config, apiKey)
            .header("Content-Type", "application/json")
            .header("Accept", "text/event-stream")
            .post(payload.toRequestBody(JSON_MEDIA))
            .build()
        val call = client.newCall(request)

        val producer = launch(Dispatchers.IO) {
            try {
                call.execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val text = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
                        val wall = classify(resp.code, resp.headers.toMap(), text)
                        val detailed = if (wall is Wall.Down) {
                            val snippet = text.trim().replace('\n', ' ').take(160)
                            wall.copy(detail = if (snippet.isEmpty()) "HTTP ${resp.code}" else "HTTP ${resp.code}: $snippet")
                        } else {
                            wall
                        }
                        send(ProviderEvent.Failed(detailed))
                        return@use
                    }

                    val contentType = resp.header("Content-Type").orEmpty().lowercase()
                    val responseHeaders = resp.headers.toMap()
                    val isJson = contentType.contains("application/json") && !contentType.contains("event-stream")
                    if (isJson) {
                        val text = resp.body?.string().orEmpty()
                        val obj = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
                        val err = obj?.let { errorWall(it, responseHeaders, text) }
                        if (err != null) {
                            if (isActive) send(ProviderEvent.Failed(err))
                            return@use
                        }
                        val choice = (obj?.get("choices") as? kotlinx.serialization.json.JsonArray)
                            ?.firstOrNull() as? JsonObject
                        val message = choice?.get("message") as? JsonObject
                        val content = message?.get("content")?.jsonPrimitive?.contentOrNull.orEmpty()
                        val reasoning = message?.get("reasoning_content")?.jsonPrimitive?.contentOrNull
                            ?: message?.get("reasoning")?.jsonPrimitive?.contentOrNull
                        if (!reasoning.isNullOrEmpty()) send(ProviderEvent.Thinking(reasoning))
                        val finish = choice?.get("finish_reason")?.jsonPrimitive?.contentOrNull
                        if (!content.isNullOrEmpty()) {
                            send(ProviderEvent.Delta(content))
                            if (!finish.isNullOrBlank()) send(ProviderEvent.FinishReason(finish))
                            if (isActive) send(ProviderEvent.Done)
                        } else if (isActive) {
                            send(ProviderEvent.Failed(Wall.Down(0, "empty response")))
                        }
                        return@use
                    }

                    val source = resp.body?.source()
                    if (source == null) {
                        send(ProviderEvent.Failed(Wall.Down(0, "response had no body")))
                        return@use
                    }

                    var sawContent = false
                    var lastFinish: String? = null
                    var eventName = ""
                    var streamFailure: Wall? = null
                    try {
                        while (true) {
                            val line = source.readUtf8Line() ?: break
                            if (line.isBlank()) {
                                eventName = ""
                                continue
                            }
                            if (line.startsWith(":")) continue
                            if (line.startsWith("event:")) {
                                eventName = line.removePrefix("event:").trim()
                                continue
                            }
                            val data = when {
                                line.startsWith("data:") -> line.removePrefix("data:").trim()
                                line.startsWith("{") -> line.trim()
                                else -> continue
                            }
                            if (data == "[DONE]") break

                            val obj = runCatching { json.parseToJsonElement(data).jsonObject }.getOrNull()
                            if (obj == null) {
                                if (eventName.equals("error", ignoreCase = true)) {
                                    streamFailure = errorTextWall(data, responseHeaders)
                                    break
                                }
                                continue
                            }
                            val err = errorWall(
                                obj = obj,
                                headers = responseHeaders,
                                raw = data,
                                force = eventName.equals("error", ignoreCase = true),
                            )
                            if (err != null) {
                                streamFailure = err
                                break
                            }
                            val choice = (obj["choices"] as? kotlinx.serialization.json.JsonArray)
                                ?.firstOrNull() as? JsonObject ?: continue
                            val delta = choice["delta"] as? JsonObject
                            if (delta != null) {
                                delta["reasoning_content"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() }?.let {
                                    send(ProviderEvent.Thinking(it))
                                }
                                delta["reasoning"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() }?.let {
                                    send(ProviderEvent.Thinking(it))
                                }
                                delta["content"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() }?.let {
                                    sawContent = true
                                    send(ProviderEvent.Delta(it))
                                }
                            }
                            val finish = choice["finish_reason"]?.jsonPrimitive?.contentOrNull
                            if (!finish.isNullOrBlank() && finish != lastFinish) {
                                lastFinish = finish
                                send(ProviderEvent.FinishReason(finish))
                            }
                        }
                    } catch (t: Throwable) {
                        // Stream died mid-answer: report the cause instead of pretending success.
                        if (isActive) {
                            send(ProviderEvent.Failed(Wall.Down(0, "stream interrupted: ${causeDetail(t)}")))
                        }
                        return@use
                    }

                    if (isActive) {
                        val failure = streamFailure
                        if (failure != null) {
                            send(ProviderEvent.Failed(failure))
                        } else if (!sawContent) {
                            send(ProviderEvent.Failed(Wall.Down(0, "empty response stream")))
                        } else {
                            send(ProviderEvent.Done)
                        }
                    }
                }
            } catch (t: Throwable) {
                // Transport failure or collector cancellation (call.cancel).
                if (isActive) {
                    send(ProviderEvent.Failed(Wall.Down(0, causeDetail(t))))
                }
            }
        }
        try {
            producer.join()
        } finally {
            // Cancelling the flow (Stop button) cancels the in-flight HTTP call,
            // unblocking SSE reads immediately instead of waiting for readTimeout.
            call.cancel()
        }
    }

    private fun causeDetail(t: Throwable): String {
        val msg = t.message?.takeIf { it.isNotBlank() }
        return msg ?: t.javaClass.simpleName
    }

    private fun stringField(obj: JsonObject, key: String): String? {
        val el = obj[key] ?: return null
        if (el is JsonNull) return null
        return (el as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
    }

    /**
     * Classifies an error returned with HTTP 200 (non-stream JSON error or an
     * SSE `error` event). Gateways often send a quota/limit error inside a 200
     * stream instead of a 429, so ignoring it reports a misleading empty stream.
     */
    private fun errorWall(
        obj: JsonObject,
        headers: Map<String, String>,
        raw: String,
        force: Boolean = false,
    ): Wall? {
        val type = stringField(obj, "type")
        val errField = obj["error"]
            ?: if (force || type.equals("error", ignoreCase = true)) obj else return null
        if (errField is JsonNull) {
            return if (force) errorTextWall(raw, headers) else null
        }
        val errObj = errField as? JsonObject
        val message = if (errObj != null) {
            listOfNotNull(
                stringField(errObj, "type"),
                stringField(errObj, "code"),
                stringField(errObj, "message"),
            ).distinct().joinToString(": ")
        } else {
            (errField as? JsonPrimitive)?.contentOrNull.orEmpty()
        }.ifBlank { raw.trim().take(160) }
        val status = listOfNotNull(
            errObj?.let { stringField(it, "code") ?: stringField(it, "status") },
            stringField(obj, "code"),
            stringField(obj, "status"),
        ).firstNotNullOfOrNull { text -> text.toIntOrNull()?.takeIf { it in 100..599 } } ?: 0
        val wall = Classifier.classify(status, headers, raw.ifBlank { message })
        return when (wall) {
            is Wall.Down -> wall.copy(detail = if (status > 0) "HTTP $status: $message" else message)
            else -> wall
        }
    }

    private fun errorTextWall(raw: String, headers: Map<String, String>): Wall {
        val wall = Classifier.classify(0, headers, raw)
        return if (wall is Wall.Down) wall.copy(detail = raw.trim().take(160)) else wall
    }

    private fun ProviderConfig.endpoint(path: String): String = baseUrl.trimEnd('/') + path

    private fun Role.wire(): String = when (this) {
        Role.SYSTEM -> "system"
        Role.USER -> "user"
        Role.ASSISTANT -> "assistant"
    }

    private fun okhttp3.Headers.toMap(): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (i in 0 until size) out[name(i)] = value(i)
        return out
    }

    companion object {
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

        /** Default curated entries; the Providers screen may extend these. */
        val PRESETS: Map<String, Pair<String, List<ModelInfo>>> = mapOf(
            "openrouter" to ("https://openrouter.ai/api/v1" to listOf(
                ModelInfo("meta-llama/llama-3.3-70b-instruct:free", "Llama 3.3 70B (free)", 131_072),
            )),
            "groq" to ("https://api.groq.com/openai/v1" to listOf(
                ModelInfo("llama-3.3-70b-versatile", "Llama 3.3 70B", 131_072),
                ModelInfo("llama-3.1-8b-instant", "Llama 3.1 8B", 131_072),
            )),
            "deepseek" to ("https://api.deepseek.com/v1" to listOf(
                ModelInfo("deepseek-chat", "DeepSeek Chat", 65_536),
            )),
            "cerebras" to ("https://api.cerebras.ai/v1" to listOf(
                ModelInfo("llama-3.3-70b", "Llama 3.3 70B", 65_536),
            )),
            "together" to ("https://api.together.xyz/v1" to listOf(
                ModelInfo("meta-llama/Llama-3.3-70B-Instruct-Turbo", "Llama 3.3 70B Turbo", 131_072),
            )),
        )

        /** Conservative window for a user-typed model id (BLUEPRINT §12.2). */
        const val CUSTOM_MODEL_CONTEXT_WINDOW = 128_000

        /** Only send a bearer token to non-free endpoints with a non-blank key. */
        fun shouldAuthorize(baseUrl: String, apiKey: String): Boolean =
            !FreeModels.isFreeBase(baseUrl) && apiKey.isNotBlank()

        /** Curated model list for an endpoint: built-in free catalog or a BYOK preset. */
        fun curatedModelsFor(baseUrl: String): List<ModelInfo> {
            if (FreeModels.isFreeBase(baseUrl)) return FreeModels.all
            val clean = baseUrl.trim().trimEnd('/')
            return PRESETS.values.firstOrNull { it.first.trimEnd('/') == clean }?.second.orEmpty()
        }

        /** Context window from the free catalog, a curated preset, or the conservative custom default. */
        fun contextWindowFor(baseUrl: String, modelId: String): Int {
            if (FreeModels.isFreeBase(baseUrl)) return FreeModels.contextWindow(modelId)
            return curatedModelsFor(baseUrl).firstOrNull { it.id == modelId.trim() }?.contextWindow
                ?: CUSTOM_MODEL_CONTEXT_WINDOW
        }
    }
}
