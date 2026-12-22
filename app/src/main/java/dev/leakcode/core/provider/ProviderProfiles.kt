package dev.leakcode.core.provider

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

/**
 * One configured provider account. [apiKey] is serialized only into
 * Keystore-backed EncryptedSharedPreferences, never into plain files or logs.
 */
@Serializable
data class ProviderProfile(
    val id: String,
    val name: String,
    val baseUrl: String,
    val modelId: String,
    val apiKey: String = "",
)

/**
 * Pure helpers for the ordered provider list: index 0 is the primary provider
 * used for new chat sends; the rest are failover candidates in priority order.
 */
object ProviderProfiles {
    const val CUSTOM_FALLBACK_MODEL = "gpt-4o-mini"
    const val FREE_ID = "builtin-free"

    private const val LEGACY_OPENAI_BASE = "https://api.openai.com/v1"
    private const val LEGACY_OPENAI_MODEL = "gpt-4o-mini"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    val FREE_DEFAULT = ProviderProfile(
        id = FREE_ID,
        name = "Free",
        baseUrl = FreeModels.BASE_URL,
        modelId = FreeModels.DEFAULT_MODEL,
        apiKey = "",
    )

    fun encode(providers: List<ProviderProfile>): String =
        json.encodeToString(sanitize(providers))

    fun decode(raw: String?): List<ProviderProfile> {
        if (raw.isNullOrBlank()) return listOf(FREE_DEFAULT)
        val parsed = runCatching { json.decodeFromString<List<ProviderProfile>>(raw) }.getOrNull()
            ?: return listOf(FREE_DEFAULT)
        return sanitize(parsed)
    }

    /**
     * Migrates pre-multi-provider single-provider prefs. The old blank-key
     * OpenAI default becomes the built-in keyless Free provider, matching the
     * migration ZappCode-style zero-config onboarding relies on.
     */
    fun migrateLegacy(baseUrl: String?, modelId: String?, apiKey: String?): List<ProviderProfile> {
        if (baseUrl == null && modelId == null && apiKey.isNullOrBlank()) return listOf(FREE_DEFAULT)
        val legacyOpenAi = baseUrl == LEGACY_OPENAI_BASE &&
            modelId == LEGACY_OPENAI_MODEL &&
            apiKey.isNullOrBlank()
        if (legacyOpenAi) return listOf(FREE_DEFAULT)
        val base = baseUrl?.trim().orEmpty().ifEmpty { FreeModels.BASE_URL }
        return sanitize(
            listOf(
                ProviderProfile(
                    id = "primary",
                    name = nameFor(base, "Primary"),
                    baseUrl = base,
                    modelId = modelId.orEmpty(),
                    apiKey = apiKey.orEmpty(),
                ),
            ),
        )
    }

    fun newProfile(name: String, baseUrl: String, modelId: String, apiKey: String): ProviderProfile =
        normalize(
            ProviderProfile(
                id = "p-" + UUID.randomUUID().toString().take(8),
                name = name,
                baseUrl = baseUrl,
                modelId = modelId,
                apiKey = apiKey,
            ),
        )

    /**
     * Trims fields, canonicalizes Free model ids, forces the keyless Free
     * endpoint to carry no key, and fills missing names/models.
     */
    fun normalize(profile: ProviderProfile): ProviderProfile {
        val base = profile.baseUrl.trim().trimEnd('/').ifEmpty { FreeModels.BASE_URL }
        val free = FreeModels.isFreeBase(base)
        val curated = OpenAiCompatAdapter.curatedModelsFor(base)
        val rawModel = profile.modelId.trim()
        val canonical = if (free) FreeModels.canonical(rawModel) else rawModel
        val model = canonical.ifEmpty {
            curated.firstOrNull()?.id ?: CUSTOM_FALLBACK_MODEL
        }
        return profile.copy(
            name = profile.name.trim().ifEmpty { nameFor(base, "Provider") },
            baseUrl = base,
            modelId = model,
            apiKey = if (free) "" else profile.apiKey.trim(),
        )
    }

    /** Normalizes, fills blank ids, de-duplicates ids, and guarantees a Free fallback. */
    fun sanitize(providers: List<ProviderProfile>): List<ProviderProfile> {
        val seen = mutableSetOf<String>()
        val out = mutableListOf<ProviderProfile>()
        providers.forEachIndexed { index, profile ->
            val id = profile.id.trim().ifEmpty { "p-${index + 1}" }
            if (seen.add(id)) out += normalize(profile.copy(id = id))
        }
        if (out.isEmpty()) out += FREE_DEFAULT
        return out
    }

    /** Adds [profile] at the end of the failover order after normalization. */
    fun add(providers: List<ProviderProfile>, profile: ProviderProfile): List<ProviderProfile> =
        sanitize(providers + normalize(profile))

    /** Replaces the profile with the same id; unknown ids leave the list unchanged. */
    fun replace(providers: List<ProviderProfile>, profile: ProviderProfile): List<ProviderProfile> =
        if (providers.none { it.id == profile.id }) {
            sanitize(providers)
        } else {
            sanitize(providers.map { if (it.id == profile.id) normalize(profile) else it })
        }

    /** Removes a profile; the last remaining provider cannot be removed. */
    fun remove(providers: List<ProviderProfile>, id: String): List<ProviderProfile> =
        if (providers.size <= 1) sanitize(providers) else sanitize(providers.filterNot { it.id == id })

    /** Moves a profile by [delta] positions (-1 toward primary, +1 toward failover). */
    fun move(providers: List<ProviderProfile>, id: String, delta: Int): List<ProviderProfile> {
        val list = providers.toMutableList()
        val index = list.indexOfFirst { it.id == id }
        if (index < 0) return sanitize(list)
        val target = (index + delta).coerceIn(list.indices)
        if (target == index) return sanitize(list)
        val moved = list.removeAt(index)
        list.add(target, moved)
        return sanitize(list)
    }

    /**
     * Applies a model pick to the ordered profile list. Selecting a model for
     * an endpoint that already has a profile promotes that profile to primary
     * with its saved key intact; a new endpoint gets a new primary profile and
     * the previous primary becomes its failover. Free endpoints always end up
     * keyless with canonical model ids.
     */
    fun selectModel(
        providers: List<ProviderProfile>,
        baseUrl: String,
        modelId: String,
    ): List<ProviderProfile> {
        val list = sanitize(providers)
        val base = baseUrl.trim().trimEnd('/').ifEmpty { FreeModels.BASE_URL }
        val free = FreeModels.isFreeBase(base)
        val model = if (free) FreeModels.canonical(modelId) else modelId.trim()
        val index = list.indexOfFirst { it.baseUrl.trimEnd('/') == base }
        if (index >= 0) {
            val existing = list[index]
            val updated = normalize(
                existing.copy(
                    baseUrl = base,
                    modelId = model,
                    apiKey = if (free) "" else existing.apiKey,
                ),
            )
            return sanitize(listOf(updated) + list.filterIndexed { i, _ -> i != index })
        }
        val created = newProfile(
            name = nameFor(base, "Provider"),
            baseUrl = base,
            modelId = model,
            apiKey = "",
        )
        return sanitize(listOf(created) + list)
    }

    /** Human label derived from a preset base URL, or [fallback] for custom URLs. */
    fun nameFor(baseUrl: String, fallback: String = "Provider"): String {
        if (FreeModels.isFreeBase(baseUrl)) return "Free"
        val clean = baseUrl.trim().trimEnd('/')
        val preset = OpenAiCompatAdapter.PRESETS.entries.firstOrNull { it.value.first.trimEnd('/') == clean }
        return preset?.key?.replaceFirstChar { it.uppercase() } ?: fallback
    }

    /**
     * R8 proof-scope stamp: changes when the endpoint or key changes so a
     * stale proof cannot survive an edit. Hashes the material; never stores
     * the key itself in health state.
     */
    fun proofStamp(profile: ProviderProfile): String {
        val material = profile.baseUrl.trim().trimEnd('/') + "|" + profile.apiKey.trim()
        return profile.id + ":" + Integer.toHexString(material.hashCode())
    }
}
