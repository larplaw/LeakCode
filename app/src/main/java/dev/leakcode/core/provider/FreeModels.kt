package dev.leakcode.core.provider

/**
 * Built-in LeakCode Free catalog: OpenAI-compatible OpenCode inference models
 * whose published input/output cost is zero. They need no user API key.
 *
 * Catalog snapshot from the live `/models` endpoint for the `opencode`
 * provider (zero-priced entries). The endpoint is address-metered: a free
 * usage wall is a Clock wall and the exit rotator can replace the address.
 */
object FreeModels {
    const val BASE_URL: String = "https://opencode.ai/inference/openai/v1"
    const val DEFAULT_MODEL: String = "deepseek-v4.1-flash-free"

    /**
     * Retired ids from older catalog snapshots, mapped forward to the current
     * default free model so saved profiles and favorites keep working instead
     * of sending a model id the endpoint no longer serves.
     */
    private val RETIRED: Map<String, String> = listOf(
        "glm-5.3-flash-free",
        "crouton-alpha-free",
        "minimax-m3.1-flash-free",
        "tinsel-alpha-free",
        "subq-savant-1.4-free",
        "seaglass-alpha-free",
        "tidepool-alpha-free",
        "qwen4-max-free",
        "inkling-2-small-free",
        "pulse-alpha-free",
        "longcat-2.5-free",
        "flint-40b-free",
        "ll-alpha-free",
        "cat-jam-free",
        "exo-free",
        "beam-free",
        "fledge-alpha-free",
        "ling-3.1-flash-free",
        "longcat-2.5-preview-free",
        "space-bunny-free",
        "step-5-preview-free",
        "muse-spark-1.3-contributor-free",
        "ling-3.0-flash-fin-free",
        "x-preview-f-free",
        "ling-3.0-tiny-free",
        "muse-spark-1.2-contributor-free",
        "deepseek-v4-flash-free",
        "ling-3.0-flash-free",
        "laguna-s-2.1-free",
        "hy3-free",
        "longcat-2.0-free",
        "north-mini-code-free",
        "nemotron-3-ultra-free",
        "minimax-m3-free",
        "ring-2.6-1t-free",
        "ling-2.6-flash-free",
        "mimo-v2.5-free",
        "hy3-preview-free",
        "qwen3.6-plus-free",
        "mimo-v2-pro-free",
        "mimo-v2-omni-free",
        "nemotron-3-super-free",
        "minimax-m2.5-free",
        "glm-5-free",
        "trinity-large-preview-free",
        "kimi-k2.5-free",
        "minimax-m2.1-free",
        "glm-4.7-free",
        "mimo-v2-flash-free",
        "grok-code",
    ).associateWith { DEFAULT_MODEL }

    val all: List<ModelInfo> = listOf(
        ModelInfo("big-pickle", "Big Pickle", 200000),
        ModelInfo("mimo-v2.6-flash-free", "MiMo-V2.6-Flash Free", 200000),
        ModelInfo("deepseek-v4.1-flash-free", "DeepSeek V4.1 Flash 1214 Free", 200000),
        ModelInfo("iceman-free", "Iceman Free", 262144),
        ModelInfo("nemotron-3.5-super-vl-free", "Nemotron 3.5 Super VL Free", 1048576),
        ModelInfo("jev-1.13-free", "Jev 1.13 Free", 64000),
        ModelInfo("nemotron-3.5-lightning-free", "Nemotron 3.5 Lightning Free", 262144),
        ModelInfo("hy4-flash-free", "Hy4.1 flash Free", 1048576),
        ModelInfo("muse-ember-1.1-free", "Muse Ember 1.1 Free", 1048576),
        ModelInfo("flint-v1.1-free", "Flint 1.1 Free", 262144),
    )

    private val byId: Map<String, ModelInfo> = all.associateBy { it.id }

    /** True for the built-in keyless OpenCode inference endpoint. */
    fun isFreeBase(baseUrl: String): Boolean = baseUrl.trim().trimEnd('/') == BASE_URL

    /** Maps retired ids to their replacement; trims any custom input. */
    fun canonical(id: String): String {
        val clean = id.trim()
        return RETIRED[clean] ?: clean
    }

    fun find(id: String): ModelInfo? = byId[canonical(id)]

    fun contextWindow(id: String): Int = find(id)?.contextWindow ?: 128_000

    fun label(id: String): String = find(id)?.label ?: canonical(id)
}
