package dev.leakcode.core.provider

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FreeModelsTest {

    @Test fun `catalog is populated with unique ids and positive windows`() {
        assertTrue(FreeModels.all.size >= 8, "expected the live built-in free catalog")
        assertEquals(FreeModels.all.size, FreeModels.all.map { it.id }.toSet().size)
        assertTrue(FreeModels.all.all { it.id.isNotBlank() && it.label.isNotBlank() && it.contextWindow > 0 })
        assertTrue(FreeModels.all.any { it.id == FreeModels.DEFAULT_MODEL })
        assertTrue(FreeModels.all.any { it.id == "jev-1.13-free" })
    }

    @Test fun `default model and windows resolve from the catalog`() {
        assertEquals("deepseek-v4.1-flash-free", FreeModels.DEFAULT_MODEL)
        assertEquals(200_000, FreeModels.contextWindow("deepseek-v4.1-flash-free"))
        assertEquals(1_048_576, FreeModels.contextWindow("muse-ember-1.1-free"))
        assertEquals(64_000, FreeModels.contextWindow("jev-1.13-free"))
        assertEquals(262_144, FreeModels.contextWindow("flint-v1.1-free"))
        assertNotNull(FreeModels.find("big-pickle"))
        assertNull(FreeModels.find("definitely-not-a-model"))
    }

    @Test fun `retired ids forward to the default free model`() {
        for (old in listOf(
            "glm-5.3-flash-free",
            "crouton-alpha-free",
            "minimax-m3.1-flash-free",
            "subq-savant-1.4-free",
            "qwen4-max-free",
            "grok-code",
        )) {
            assertEquals(FreeModels.DEFAULT_MODEL, FreeModels.canonical(old))
            assertEquals(FreeModels.DEFAULT_MODEL, FreeModels.find(old)?.id)
            assertEquals(FreeModels.contextWindow(FreeModels.DEFAULT_MODEL), FreeModels.contextWindow(old))
        }
        assertEquals("custom-model", FreeModels.canonical(" custom-model "))
    }

    @Test fun `unknown ids keep conservative fallback window and label`() {
        assertEquals(128_000, FreeModels.contextWindow("unknown-model"))
        assertEquals("unknown-model", FreeModels.label("unknown-model"))
    }

    @Test fun `free base detection ignores outside whitespace and trailing slash`() {
        assertTrue(FreeModels.isFreeBase(FreeModels.BASE_URL))
        assertTrue(FreeModels.isFreeBase("  ${FreeModels.BASE_URL}/ "))
        assertTrue(!FreeModels.isFreeBase("https://api.openai.com/v1"))
        assertTrue(!FreeModels.isFreeBase("https://opencode.ai/inference/openai/v2"))
    }

    @Test fun `adapter catalog and context lookup follow endpoint`() {
        assertEquals(FreeModels.all, OpenAiCompatAdapter.curatedModelsFor(FreeModels.BASE_URL))
        assertEquals(200_000, OpenAiCompatAdapter.contextWindowFor(FreeModels.BASE_URL, "deepseek-v4.1-flash-free"))
        val groq = OpenAiCompatAdapter.PRESETS.getValue("groq").first
        assertEquals(131_072, OpenAiCompatAdapter.contextWindowFor(groq, "llama-3.3-70b-versatile"))
        assertEquals(128_000, OpenAiCompatAdapter.contextWindowFor(groq, "my-custom-model"))
        assertEquals(128_000, OpenAiCompatAdapter.contextWindowFor("https://example.test/v1", "m"))
    }
}
