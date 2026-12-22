package dev.leakcode.core.provider

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ProviderProfilesTest {

    private val groqBase = OpenAiCompatAdapter.PRESETS.getValue("groq").first
    private val groqModel = OpenAiCompatAdapter.PRESETS.getValue("groq").second.first().id

    private fun profile(
        id: String = "p1",
        name: String = "Friendly",
        baseUrl: String = groqBase,
        modelId: String = groqModel,
        apiKey: String = "secret",
    ) = ProviderProfile(id, name, baseUrl, modelId, apiKey)

    @Test fun `fresh installs and blank legacy OpenAI default migrate to keyless Free`() {
        assertEquals(listOf(ProviderProfiles.FREE_DEFAULT), ProviderProfiles.migrateLegacy(null, null, null))
        assertEquals(listOf(ProviderProfiles.FREE_DEFAULT), ProviderProfiles.migrateLegacy(null, null, ""))
        assertEquals(
            listOf(ProviderProfiles.FREE_DEFAULT),
            ProviderProfiles.migrateLegacy("https://api.openai.com/v1", "gpt-4o-mini", "  "),
        )
    }

    @Test fun `legacy custom provider is preserved in the profile list`() {
        val migrated = ProviderProfiles.migrateLegacy(groqBase, groqModel, " key-1 ")
        assertEquals(1, migrated.size)
        val only = migrated.single()
        assertEquals("primary", only.id)
        assertEquals("Groq", only.name)
        assertEquals(groqBase, only.baseUrl)
        assertEquals(groqModel, only.modelId)
        assertEquals("key-1", only.apiKey)
    }

    @Test fun `legacy Free endpoint canonicalizes model and drops a stored key`() {
        val migrated = ProviderProfiles.migrateLegacy(FreeModels.BASE_URL, "glm-5.3-flash-free", "stale-key")
        val only = migrated.single()
        assertEquals("Free", only.name)
        assertEquals(FreeModels.DEFAULT_MODEL, only.modelId)
        assertEquals("", only.apiKey)
    }

    @Test fun `legacy OpenAI default with a real key stays a BYOK provider`() {
        val migrated = ProviderProfiles.migrateLegacy("https://api.openai.com/v1", "gpt-4o-mini", "sk-real")
        val only = migrated.single()
        assertEquals("https://api.openai.com/v1", only.baseUrl)
        assertEquals("gpt-4o-mini", only.modelId)
        assertEquals("sk-real", only.apiKey)
        assertEquals("Primary", only.name)
    }

    @Test fun `normalize trims fields, fills curated models, and enforces keyless Free`() {
        val preset = ProviderProfiles.normalize(
            profile(baseUrl = " $groqBase ", modelId = " ", apiKey = " k "),
        )
        assertEquals(groqBase, preset.baseUrl)
        assertEquals(groqModel, preset.modelId)
        assertEquals("k", preset.apiKey)

        val free = ProviderProfiles.normalize(
            profile(
                name = "  ",
                baseUrl = " ${FreeModels.BASE_URL}/ ",
                modelId = "minimax-m3.1-flash-free",
                apiKey = "should-be-dropped",
            ),
        )
        assertEquals("Free", free.name)
        assertEquals(FreeModels.BASE_URL, free.baseUrl)
        assertEquals(FreeModels.DEFAULT_MODEL, free.modelId)
        assertEquals("", free.apiKey)
        assertTrue(FreeModels.isFreeBase(free.baseUrl))

        val custom = ProviderProfiles.normalize(
            profile(name = " Local ", baseUrl = " http://localhost:11434/v1 ", modelId = "", apiKey = "") ,
        )
        assertEquals("Local", custom.name)
        assertEquals("http://localhost:11434/v1", custom.baseUrl)
        assertEquals(ProviderProfiles.CUSTOM_FALLBACK_MODEL, custom.modelId)
        assertEquals("", custom.apiKey)
    }

    @Test fun `encode and decode preserve order and keys, corrupt data falls back to Free`() {
        val first = ProviderProfiles.FREE_DEFAULT
        val second = profile(id = "p2", name = "Groq backup", apiKey = "k2")
        val encoded = ProviderProfiles.encode(listOf(first, second))
        val decoded = ProviderProfiles.decode(encoded)
        assertEquals(listOf(first, ProviderProfiles.normalize(second)), decoded)

        assertEquals(listOf(ProviderProfiles.FREE_DEFAULT), ProviderProfiles.decode(null))
        assertEquals(listOf(ProviderProfiles.FREE_DEFAULT), ProviderProfiles.decode("{broken"))
        // A decoded list is sanitized, never empty.
        assertEquals(listOf(ProviderProfiles.FREE_DEFAULT), ProviderProfiles.decode("[]"))
    }

    @Test fun `list operations keep primary first, normalize additions, and always keep one`() {
        val primary = ProviderProfiles.FREE_DEFAULT
        val added = ProviderProfiles.newProfile("Groq", groqBase, groqModel, " gk ")
        val list = ProviderProfiles.add(listOf(primary), added)
        assertEquals(listOf(primary.id, added.id), list.map { it.id })
        assertEquals("gk", list[1].apiKey)
        assertEquals("Groq", list[1].name)

        val freeAdded = ProviderProfiles.add(
            list,
            ProviderProfile("p-free", "Free backup", FreeModels.BASE_URL, "crouton-alpha-free", "leak"),
        )
        assertEquals(3, freeAdded.size)
        val freeBackup = freeAdded.last()
        assertEquals(FreeModels.DEFAULT_MODEL, freeBackup.modelId)
        assertEquals("", freeBackup.apiKey)

        val updated = ProviderProfiles.replace(list, list[1].copy(name = "Groq 2", apiKey = "gk2"))
        assertEquals("Groq 2", updated[1].name)
        assertEquals("gk2", updated[1].apiKey)
        assertEquals(list, ProviderProfiles.replace(list, profile(id = "missing")))

        assertEquals(listOf(primary.id), ProviderProfiles.remove(listOf(primary), primary.id).map { it.id })
        assertEquals(listOf(primary.id), ProviderProfiles.remove(list, added.id).map { it.id })
    }

    @Test fun `move reorders by delta and clamps at the ends`() {
        val a = ProviderProfiles.FREE_DEFAULT
        val b = ProviderProfiles.newProfile("B", groqBase, groqModel, "b")
        val c = ProviderProfiles.newProfile("C", "https://api.deepseek.com/v1", "deepseek-chat", "c")
        val list = listOf(a, b, c)

        assertEquals(listOf(b.id, a.id, c.id), ProviderProfiles.move(list, b.id, -1).map { it.id })
        assertEquals(listOf(a.id, b.id, c.id), ProviderProfiles.move(list, c.id, 5).map { it.id })
        assertEquals(listOf(a.id, b.id, c.id), ProviderProfiles.move(list, a.id, -3).map { it.id })
        assertEquals(listOf(b.id, c.id, a.id), ProviderProfiles.move(list, a.id, 1).map { it.id })
        assertEquals(list, ProviderProfiles.move(list, "missing", 1))
    }

    @Test fun `sanitize drops duplicate ids, fills blank ids, and guarantees a Free default`() {
        assertEquals(listOf(ProviderProfiles.FREE_DEFAULT), ProviderProfiles.sanitize(emptyList()))

        val dupA = profile(id = "dup", apiKey = "one")
        val dupB = profile(id = "dup", apiKey = "two")
        val blank = profile(id = " ", apiKey = "three")
        val result = ProviderProfiles.sanitize(listOf(dupA, dupB, blank))
        assertEquals(2, result.size)
        assertEquals("dup", result[0].id)
        assertEquals("one", result[0].apiKey)
        assertEquals("p-3", result[1].id)
        assertEquals("three", result[1].apiKey)
    }

    @Test fun `selectModel promotes matching profiles and preserves saved failover keys`() {
        val free = ProviderProfiles.FREE_DEFAULT
        val groq = ProviderProfiles.newProfile("Groq", groqBase, "llama-3.1-8b-instant", "gk")
        val list = ProviderProfiles.sanitize(listOf(free, groq))

        // Another model on the primary endpoint updates it in place and keeps its key.
        val same = ProviderProfiles.selectModel(list, groqBase, "llama-3.3-70b-versatile")
        assertEquals(listOf(groq.id, free.id), same.map { it.id })
        assertEquals("llama-3.3-70b-versatile", same[0].modelId)
        assertEquals("gk", same[0].apiKey)

        // Selecting Free promotes the existing Free profile; keyed Groq stays as failover.
        val back = ProviderProfiles.selectModel(same, "${FreeModels.BASE_URL}/", "muse-ember-1.1-free")
        assertEquals(listOf(free.id, groq.id), back.map { it.id })
        assertEquals("muse-ember-1.1-free", back[0].modelId)
        assertEquals("", back[0].apiKey)
        assertEquals("gk", back[1].apiKey)

        // An unknown BYOK endpoint becomes a new keyless primary above the old list.
        val deepseekBase = OpenAiCompatAdapter.PRESETS.getValue("deepseek").first
        val added = ProviderProfiles.selectModel(back, deepseekBase, "deepseek-chat")
        assertEquals(3, added.size)
        assertEquals(deepseekBase, added[0].baseUrl)
        assertEquals("Deepseek", added[0].name)
        assertEquals("", added[0].apiKey)
        assertEquals(free.id, added[1].id)
        assertEquals(groq.id, added[2].id)

        // Free without a matching profile still canonicalizes and keeps the old provider as failover.
        val retired = ProviderProfiles.selectModel(listOf(groq), FreeModels.BASE_URL, "glm-5.3-flash-free")
        assertEquals(listOf("Free", "Groq"), retired.map { it.name })
        assertEquals(FreeModels.DEFAULT_MODEL, retired[0].modelId)
        assertEquals("", retired[0].apiKey)
        assertEquals(groq.id, retired[1].id)
        assertEquals("gk", retired[1].apiKey)
    }

    @Test fun `name lookup and proof stamps track endpoint, key, and profile id`() {
        assertEquals("Free", ProviderProfiles.nameFor(FreeModels.BASE_URL))
        assertEquals("Free", ProviderProfiles.nameFor("${FreeModels.BASE_URL}/"))
        assertEquals("Groq", ProviderProfiles.nameFor(groqBase))
        assertEquals("My endpoint", ProviderProfiles.nameFor("https://example.test/v1", "My endpoint"))

        val base = profile(apiKey = "k1")
        val same = ProviderProfiles.proofStamp(base)
        assertEquals(same, ProviderProfiles.proofStamp(base.copy(name = "Renamed", modelId = groqModel)))
        assertNotEquals(same, ProviderProfiles.proofStamp(base.copy(apiKey = "k2")))
        assertNotEquals(same, ProviderProfiles.proofStamp(base.copy(baseUrl = "https://api.deepseek.com/v1")))
        assertNotEquals(same, ProviderProfiles.proofStamp(base.copy(id = "p2")))
    }
}
