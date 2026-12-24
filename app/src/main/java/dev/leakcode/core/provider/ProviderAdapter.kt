package dev.leakcode.core.provider

import dev.leakcode.core.recovery.Wall
import kotlinx.coroutines.flow.Flow

/** One provider account the user configured. Keys live in Keystore, never here. */
data class ProviderConfig(
    val id: String,
    val baseUrl: String,
    val modelId: String,
    val contextWindow: Int,
    val keyAlias: String,
    /** True when the user typed a custom model id instead of picking a curated one. */
    val customModel: Boolean = false,
)

data class ModelInfo(
    val id: String,
    val label: String,
    val contextWindow: Int,
)

enum class Role { SYSTEM, USER, ASSISTANT }

data class ChatMessage(val role: Role, val content: String)

sealed interface ProviderEvent {
    data class Delta(val text: String) : ProviderEvent
    data class Thinking(val text: String) : ProviderEvent
    /** The provider stopped for a stated reason: "stop", "length", "content_filter", ... */
    data class FinishReason(val reason: String) : ProviderEvent
    data object Done : ProviderEvent
    /** The adapter owns classification; transport failures arrive as Wall.Down(0). */
    data class Failed(val wall: Wall) : ProviderEvent
}

/**
 * A provider adapter. One implementation per wire protocol, not per vendor:
 * OpenAI-compatible covers OpenRouter, Groq, Together, DeepSeek, Cerebras.
 */
interface ProviderAdapter {
    val id: String
    val defaultBaseUrl: String
    val curatedModels: List<ModelInfo>

    /** Cheap check (usually GET /models). Never called while a turn is streaming (R7). */
    suspend fun probe(config: ProviderConfig, apiKey: String): Boolean

    /** Expensive proof: a real 1-token completion. */
    suspend fun verify(config: ProviderConfig, apiKey: String): Boolean

    /**
     * Expensive proof: a real 1-token completion. Returns null when proven,
     * otherwise the classified wall (so proof failures trigger the same
     * rotation/hold/block decisions as a send failure).
     */
    suspend fun prove(config: ProviderConfig, apiKey: String): Wall? =
        if (probe(config, apiKey) && verify(config, apiKey)) null else Wall.Down(0)

    /** Map a non-2xx response to a Wall. Adapters override the default where needed. */
    fun classify(status: Int, headers: Map<String, String>, body: String?): Wall

    /**
     * Stream one turn. Never throws: errors are emitted as [ProviderEvent.Failed].
     * An empty stream with no content is a dead route -> Wall.Down(0).
     */
    fun send(config: ProviderConfig, apiKey: String, messages: List<ChatMessage>): Flow<ProviderEvent>
}
