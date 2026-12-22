package dev.leakcode.core.recovery

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class RotatorRecoveryTest {

    private var now = 1_000_000L
    private val keyOf: (String) -> String = { "$it|model|key" }

    private fun engine(records: MutableList<ClockRecord> = mutableListOf()) = RecoveryEngine(
        health = HealthPool(),
        config = RecoveryConfig(maxRotationsPerTurn = 2),
        clock = { now },
        recordClock = { records += it },
    )

    private fun turn(rotations: Int = 0) = TurnState(
        sessionId = "s1",
        providerOrder = listOf("a", "b"),
        activeProviderId = "a",
        rotations = rotations,
    )

    @Test fun `clock wall asks for rotation before holding or failing over`() {
        val records = mutableListOf<ClockRecord>()
        val d = engine(records).onFailure(turn(), Wall.Clock(40 * 60_000L), keyOf)
        assertEquals(Decision.Rotate("a", Wall.Clock(40 * 60_000L)), d)
        // R2 still holds: the window was recorded at classification time.
        assertEquals(1, records.size)
        assertEquals("a", records.single().providerId)
    }

    @Test fun `rotation is bounded per turn`() {
        val d = engine().onFailure(turn(rotations = 2), Wall.Clock(40 * 60_000L), keyOf)
        assertEquals(Decision.Hold("a", now + 40 * 60_000L, "clock"), d)
    }

    @Test fun `short clock after rotation budget fails over`() {
        val d = engine().onFailure(turn(rotations = 2), Wall.Clock(30_000L), keyOf)
        assertIs<Decision.Failover>(d)
        assertEquals("b", d.providerId)
    }

    @Test fun `rotate failed falls back to hold on a long clock without double recording`() {
        val records = mutableListOf<ClockRecord>()
        val eng = engine(records)
        val wall = Wall.Clock(40 * 60_000L)
        eng.onFailure(turn(), wall, keyOf)
        val d = eng.onRotateFailed(turn(), wall, keyOf)
        assertEquals(Decision.Hold("a", now + 40 * 60_000L, "clock"), d)
        assertEquals(1, records.size)
    }

    @Test fun `rotation is disabled when budget is zero`() {
        val eng = RecoveryEngine(HealthPool(), RecoveryConfig(), clock = { now })
        val d = eng.onFailure(turn(), Wall.Clock(30_000L), keyOf)
        assertIs<Decision.Failover>(d)
        val long = eng.onFailure(turn(), Wall.Clock(40 * 60_000L), keyOf)
        assertIs<Decision.Hold>(long)
    }
}
