package dev.leakcode.core.recovery

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RecoverySupportTest {

    @Test fun `wall core mirrors zappcode constants and ladder`() {
        assertEquals(2, WallCore.FREE_WALL_HOPS_MAX)
        assertEquals(5, WallCore.FAILED_HOPS_MAX)
        assertEquals(5_000L, WallCore.FALLBACK_WINDOW_MS)
        assertEquals(75_000L, WallCore.COOLDOWN_MS)
        assertEquals(120_000L, WallCore.BACKOFF_MS)
        assertEquals(180_000L, WallCore.REWALL_MS)
        assertEquals(120_000L, WallCore.ROTATION_RETRY_MS)
        assertEquals(300_000L, WallCore.FREE_WALL_PAUSE_CAP_MS)

        assertEquals(15_000L, WallCore.freeWallLadderMs(0))
        assertEquals(30_000L, WallCore.freeWallLadderMs(1))
        assertEquals(60_000L, WallCore.freeWallLadderMs(2))
        assertEquals(120_000L, WallCore.freeWallLadderMs(3))
        assertEquals(240_000L, WallCore.freeWallLadderMs(4))
        assertEquals(240_000L, WallCore.freeWallLadderMs(9))
        assertEquals(15_000L, WallCore.freeWallLadderMs(-1))

        assertEquals(75_000L, WallCore.rotationWaitMs("warp", 0))
        assertEquals(120_000L, WallCore.rotationWaitMs("warp", 1))
        assertEquals(0L, WallCore.rotationWaitMs("tor"))
        assertEquals(0L, WallCore.rotationWaitMs("custom"))
        assertEquals(0L, WallCore.rotationWaitMs("clean"))
    }

    @Test fun `lockout store keeps the five opencode unlimited keys`() {
        assertEquals(
            linkedSetOf("free-limit", "go-upsell", "free_usage_limit", "usage_limit", "quota_exceeded"),
            LockoutStore.KEYS,
        )
    }

    @Test fun `lockout classifier matches free limit and usage walls`() {
        assertEquals(
            "free-limit",
            LockoutStore.lockoutKeyFor(429, """{"error":{"type":"FreeUsageLimitError"}}"""),
        )
        assertEquals("free-limit", LockoutStore.lockoutKeyFor(200, "Free usage limit reached"))
        assertEquals("go-upsell", LockoutStore.lockoutKeyFor(429, "GoUsageLimitError"))
        assertEquals("go-upsell", LockoutStore.lockoutKeyFor(402, "go usage limit reached"))
        assertEquals("usage_limit", LockoutStore.lockoutKeyFor(429, "slow down"))
        assertEquals("usage_limit", LockoutStore.lockoutKeyFor(400, "quota exceeded"))
        assertEquals("usage_limit", LockoutStore.lockoutKeyFor(200, "usage limit"))
        assertNull(LockoutStore.lockoutKeyFor(200, "all good"))
        assertNull(LockoutStore.lockoutKeyFor(500, "server error"))
        assertEquals("usage_limit", LockoutStore.lockoutKeyFor(429, null))
        assertEquals("usage_limit", LockoutStore.lockoutKeyFor(429, ""))
    }

    @Test fun `clearAll clears active keys health windows and invokes callback`() {
        val pool = HealthPool()
        val now = 10_000L
        pool.markProven("a", "a|m|k", now)
        assertFalse(pool.needsProof("a", now, "a|m|k"))
        repeat(3) { pool.markFailure("b", now + it) }
        assertTrue(pool.isCooling("b", now + 10))

        var callbacks = 0
        val store = LockoutStore(pool) { callbacks++ }
        store.record(" Free-Limit ")
        store.record("usage_limit")
        assertEquals(setOf("free-limit", "usage_limit"), store.activeKeys())

        val cleared = store.clearAll()
        assertEquals(2, cleared)
        assertTrue(store.activeKeys().isEmpty())
        assertEquals(1, callbacks)
        assertTrue(pool.needsProof("a", now, "a|m|k"))
        assertFalse(pool.isCooling("b", now + 10))
        assertEquals(HealthState.PARKED, pool.healthOf("b").state)
    }

    @Test fun `lockout store ignores blank keys and can clear twice`() {
        val pool = HealthPool()
        val store = LockoutStore(pool)
        store.record("   ")
        assertTrue(store.activeKeys().isEmpty())
        assertEquals(0, store.clearAll())
        assertEquals(0, store.clearAll())
    }

    @Test fun `health pool reset restores default parked state`() {
        val pool = HealthPool()
        pool.markProven("a", "key", 1_000L)
        pool.markFailure("b", 1_000L)
        pool.reset()
        assertEquals(ProviderHealth(), pool.healthOf("a"))
        assertEquals(ProviderHealth(), pool.healthOf("b"))
    }
}
