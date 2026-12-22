package dev.leakcode.core.provider

/**
 * Built-in LeakCode Free catalog: OpenAI-compatible OpenCode inference models
 * whose published input/output cost is zero. They need no user API key.
 *
 * Catalog snapshot derived from the public models.dev directory for the
 * `opencode` provider, ordered newest first. The endpoint is address-metered:
 * a free-window wall is a Clock wall and the exit rotator can replace the
 * address, matching ZappCode's free-model / WARP hop topology.
 */
object FreeModels {
    const val BASE_URL: String = "https://opencode.ai/inference/openai/v1"
    const val DEFAULT_MODEL: String = "deepseek-v4.1-flash-free"

    /** Retired ids ZappCode maps forward to the current default free model. */
    private val RETIRED: Map<String, String> = mapOf(
        "glm-5.3-flash-free" to DEFAULT_MODEL,
        "crouton-alpha-free" to DEFAULT_MODEL,
        "minimax-m3.1-flash-free" to DEFAULT_MODEL,
    )

    val all: List<ModelInfo> = listOf(
        ModelInfo("deepseek-v4.1-flash-free", "DeepSeek V4.1 Flash 1214 Free", 200000),
        ModelInfo("muse-ember-1.1-free", "Muse Ember 1.1 Free", 1048576),
        ModelInfo("tinsel-alpha-free", "Tinsel Alpha Free", 1048576),
        ModelInfo("subq-savant-1.4-free", "SubQ Savant 1.4 Free", 4194304),
        ModelInfo("flint-v1.1-free", "Flint 1.1 Free", 262144),
        ModelInfo("seaglass-alpha-free", "Seaglass Alpha Free", 1048576),
        ModelInfo("tidepool-alpha-free", "Tidepool Alpha Free", 1048576),
        ModelInfo("qwen4-max-free", "Qwen4 Max Free", 1000000),
        ModelInfo("hy4-flash-free", "Hy4 flash Free", 1048576),
        ModelInfo("iceman-free", "Iceman Free", 262144),
        ModelInfo("inkling-2-small-free", "Inkling 2 Small Free", 1048576),
        ModelInfo("pulse-alpha-free", "Pulse Alpha Free", 1048576),
        ModelInfo("longcat-2.5-free", "LongCat 2.5 Free", 1000000),
        ModelInfo("flint-40b-free", "Flint 40B Free", 262144),
        ModelInfo("nemotron-3.5-super-vl-free", "Nemotron 3.5 Super VL Free", 1048576),
        ModelInfo("ll-alpha-free", "LL Alpha Free", 262144),
        ModelInfo("cat-jam-free", "Cat Jam Free", 1048576),
        ModelInfo("exo-free", "Exo Free", 1048576),
        ModelInfo("beam-free", "Beam Free", 1048576),
        ModelInfo("fledge-alpha-free", "Fledge Alpha Free", 1048576),
        ModelInfo("ling-3.1-flash-free", "Ling 3.1 Flash Free", 262144),
        ModelInfo("longcat-2.5-preview-free", "LongCat 2.5 Preview Free", 1000000),
        ModelInfo("space-bunny-free", "Space Bunny Free", 1048576),
        ModelInfo("mimo-v2.6-flash-free", "MiMo-V2.6-Flash Free", 200000),
        ModelInfo("step-5-preview-free", "Step 5 Preview Free", 1000000),
        ModelInfo("muse-spark-1.3-contributor-free", "Muse Spark 1.3 Free", 1048576),
        ModelInfo("ling-3.0-flash-fin-free", "Ling 3.0 Flash Fin Free", 262144),
        ModelInfo("x-preview-f-free", "Ox Alpha Free (Unlimited)", 1000000),
        ModelInfo("nemotron-3.5-lightning-free", "Nemotron 3.5 Lightning Free", 262144),
        ModelInfo("ling-3.0-tiny-free", "Ling-3.0-tiny Free", 262144),
        ModelInfo("muse-spark-1.2-contributor-free", "Muse Spark 1.2 Free", 1048576),
        ModelInfo("deepseek-v4-flash-free", "DeepSeek V4 Flash Free", 200000),
        ModelInfo("ling-3.0-flash-free", "Ling-3.0-flash Free", 262144),
        ModelInfo("laguna-s-2.1-free", "Laguna S 2.1 Free", 256000),
        ModelInfo("hy3-free", "Hy3 Free", 190000),
        ModelInfo("longcat-2.0-free", "LongCat-2.0 Free", 1000000),
        ModelInfo("north-mini-code-free", "North Mini Code Free", 256000),
        ModelInfo("nemotron-3-ultra-free", "Nemotron 3 Ultra Free", 1000000),
        ModelInfo("minimax-m3-free", "MiniMax-M3 Free", 200000),
        ModelInfo("ring-2.6-1t-free", "Ring 2.6 1T Free", 262000),
        ModelInfo("ling-2.6-flash-free", "Ling 2.6 Flash Free", 262100),
        ModelInfo("mimo-v2.5-free", "MiMo V2.5 Free", 200000),
        ModelInfo("hy3-preview-free", "Hy3 preview Free", 256000),
        ModelInfo("qwen3.6-plus-free", "Qwen3.6 Plus Free", 262144),
        ModelInfo("mimo-v2-pro-free", "MiMo V2 Pro Free", 1048576),
        ModelInfo("mimo-v2-omni-free", "MiMo V2 Omni Free", 262144),
        ModelInfo("nemotron-3-super-free", "Nemotron 3 Super Free", 204800),
        ModelInfo("minimax-m2.5-free", "MiniMax-M2.5 Free", 204800),
        ModelInfo("glm-5-free", "GLM-5 Free", 202752),
        ModelInfo("trinity-large-preview-free", "Trinity Large Preview", 131072),
        ModelInfo("kimi-k2.5-free", "Kimi K2.5 Free", 262144),
        ModelInfo("minimax-m2.1-free", "MiniMax-M2.1 Free", 204800),
        ModelInfo("glm-4.7-free", "GLM-4.7 Free", 202752),
        ModelInfo("mimo-v2-flash-free", "MiMo V2 Flash Free", 262144),
        ModelInfo("big-pickle", "Big Pickle", 200000),
        ModelInfo("grok-code", "Grok Code Fast 1", 256000),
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
