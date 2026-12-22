package dev.leakcode.core.recovery

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RecoveryEngineTest {

    private var now = 1_000_000L
    private val keyOf: (String) -> String = { "$it|model|key" }

    private fun engine(pool: HealthPool = HealthPool(), records: MutableList<ClockRecord> = mutableListOf()) =
        RecoveryEngine(
            health = pool,
            clock = { now },
            recordClock = { records += it },
        )

    private fun turn(
        order: List<String> = listOf("a", "b", "c"),
        active: String = "a",
        wakeAt: Long = 0L,
        wakeProvider: String? = null,
        compactions: Int = 0,
        contextRatio: Double = 0.0,
        failovers: Int = 0,
    ) = TurnState(
        sessionId = "s1",
        providerOrder = order,
        activeProviderId = active,
        wakeAt = wakeAt,
        wakeProviderId = wakeProvider,
        compactions = compactions,
        contextRatio = contextRatio,
        failovers = failovers,
    )

    // ---- R1 / hold ----

    @Test fun `no send into a known wall`() {
        val d = engine().onTurnStart(turn(wakeAt = now + 10_000, wakeProvider = "a"), keyOf)
        assertEquals(Decision.Hold("a", now + 10_000, "clock"), d)
    }

    @Test fun `a hold on one account does not block another`() {
        val d = engine().onTurnStart(turn(active = "b", wakeAt = now + 10_000, wakeProvider = "a"), keyOf)
        assertIs<Decision.Proceed>(d)
    }

    // ---- R2: clock recorded before anything acts ----

    @Test fun `long clock is held and recorded on the account that earned it`() {
        val records = mutableListOf<ClockRecord>()
        val d = engine(records = records).onFailure(turn(), Wall.Clock(40 * 60_000L), keyOf)
        assertEquals(Decision.Hold("a", now + 40 * 60_000L, "clock"), d)
        assertEquals(1, records.size)
        assertEquals("a", records.single().providerId)
        assertEquals(now + 40 * 60_000L, records.single().until)
    }

    @Test fun `short clock fails over instead of waiting`() {
        val d = engine().onFailure(turn(), Wall.Clock(30_000L), keyOf)
        assertEquals(Decision.Failover("b", "a"), d)
    }

    @Test fun `short clock with nowhere to go holds instead of failing`() {
        val d = engine().onFailure(turn(order = listOf("a")), Wall.Clock(30_000L), keyOf)
        assertIs<Decision.Hold>(d)
    }

    // ---- size ----

    @Test fun `size compacts once then fails loudly (R5)`() {
        val e = engine()
        assertIs<Decision.CompactThenRetry>(e.onFailure(turn(), Wall.Size, keyOf))
        assertIs<Decision.Failed>(e.onFailure(turn(compactions = 1), Wall.Size, keyOf))
    }

    @Test fun `over-budget context compacts before sending`() {
        val d = engine().onTurnStart(turn(contextRatio = 0.90), keyOf)
        assertIs<Decision.CompactThenRetry>(d)
    }

    @Test fun `failover target stays pinned through compaction`() {
        val d = engine().onFailoverApplied(
            turn(active = "b", failovers = 1, contextRatio = 0.95),
            "b",
            keyOf,
        )
        assertEquals(Decision.CompactThenRetry("s1", providerId = "b"), d)
    }

    // ---- terminal walls ----

    @Test fun `unauthorized and policy block, never retry`() {
        val e = engine()
        assertEquals(Decision.Blocked(BlockReason.NeedsAuth), e.onFailure(turn(), Wall.Unauthorized, keyOf))
        assertEquals(Decision.Blocked(BlockReason.PolicyRefusal), e.onFailure(turn(), Wall.Policy("no"), keyOf))
    }

    @Test fun `no providers is a block, not a failure`() {
        val d = engine().onTurnStart(turn(order = emptyList()), keyOf)
        assertEquals(Decision.Blocked(BlockReason.NoProviders), d)
    }

    // ---- failover / R6 ----

    @Test fun `down fails over and stops when providers are exhausted`() {
        val e = engine()
        val first = e.onFailure(turn(), Wall.Down(503), keyOf)
        assertEquals(Decision.Failover("b", "a"), first)
        val second = e.onFailure(turn(active = "b", failovers = 1), Wall.Down(503), keyOf)
        assertEquals(Decision.Failover("c", "b"), second)
        val last = e.onFailure(turn(active = "c", failovers = 2), Wall.Down(503), keyOf)
        assertIs<Decision.Failed>(last)
    }

    // ---- R3: user taps are never gated ----

    @Test fun `user send during a hold goes out immediately`() {
        val d = engine().onUserSend(turn(wakeAt = now + 600_000, wakeProvider = "a"), keyOf)
        assertIs<Decision.Proceed>(d)
    }

    // ---- health pool + breaker ----

    @Test fun `proven provider is preferred over a higher-priority parked one`() {
        val pool = HealthPool()
        pool.markProven("b", keyOf("b"), now)
        val sel = pool.best(listOf("a", "b"), now, keyOf)
        assertEquals(Selection("b", needsProof = false), sel)
    }

    @Test fun `proof is invalidated when the key or model changes (R8)`() {
        val pool = HealthPool()
        pool.markProven("a", keyOf("a"), now)
        val sel = pool.best(listOf("a"), now) { "a|other-model|key" }
        assertEquals(Selection("a", needsProof = true), sel)
    }

    @Test fun `three strikes cool a provider down and it is skipped`() {
        val pool = HealthPool()
        repeat(3) { pool.markFailure("a", now) }
        assertTrue(pool.isCooling("a", now))
        assertEquals(Selection("b", needsProof = true), pool.best(listOf("a", "b"), now, keyOf))
    }

    @Test fun `hold remaining is null when not held`() {
        val e = engine()
        assertNull(e.holdRemaining(turn(), now))
        assertEquals(5_000L, e.holdRemaining(turn(wakeAt = now + 5_000, wakeProvider = "a"), now))
    }
}
