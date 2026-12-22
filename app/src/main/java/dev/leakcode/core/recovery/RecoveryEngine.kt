package dev.leakcode.core.recovery

/**
 * Pure decision engine. No network, no I/O, no timers.
 *
 * The runner persists the returned decision (and for Clock walls, records the
 * window *before* acting on it) — see BLUEPRINT §6.4 invariants R1–R8.
 */
class RecoveryEngine(
    val health: HealthPool,
    private val config: RecoveryConfig = RecoveryConfig(),
    private val clock: () -> Long = System::currentTimeMillis,
    /** R2 hook: called with a Clock wall before any decision is returned. */
    private val recordClock: (ClockRecord) -> Unit = {},
) {

    /**
     * Called before every send. Enforces R1 (no send into a known wall) and
     * decides whether the context must be compacted first.
     */
    fun onTurnStart(turn: TurnState, keyOf: (String) -> String): Decision {
        val now = clock()

        // R1: never send into a wall we already know about.
        if (turn.wakeAt > now && turn.wakeProviderId == turn.activeProviderId) {
            return Decision.Hold(
                providerId = turn.activeProviderId ?: "",
                until = turn.wakeAt,
                reason = "clock",
            )
        }

        // Size is resolved before sending, not after being refused.
        if (turn.contextRatio >= config.compactAtRatio && turn.compactions < config.maxCompactionsPerTurn) {
            return Decision.CompactThenRetry(turn.sessionId)
        }

        val selection = health.best(turn.providerOrder, now, keyOf)
            ?: return Decision.Blocked(BlockReason.NoProviders)

        return Decision.Proceed(selection.providerId, selection.needsProof)
    }

    /** Called when a send fails with an already-classified [wall]. */
    fun onFailure(turn: TurnState, wall: Wall, keyOf: (String) -> String): Decision {
        val now = clock()
        val current = turn.activeProviderId

        return when (wall) {
            Wall.Unauthorized -> Decision.Blocked(BlockReason.NeedsAuth)

            is Wall.Policy -> Decision.Blocked(BlockReason.PolicyRefusal)

            Wall.Size -> {
                if (turn.compactions < config.maxCompactionsPerTurn) {
                    Decision.CompactThenRetry(turn.sessionId)
                } else {
                    Decision.Failed(wall)
                }
            }

            is Wall.Clock -> {
                // R2: record the window before anything can act on it.
                val until = now + wall.retryAfterMs
                current?.let { recordClock(ClockRecord(it, until, now)) }

                // R9: a metered exit is replaced before any waiting. Free-tier walls
                // are bound to the address, so a fresh exit is the shortest road.
                if (current != null && turn.rotations < config.maxRotationsPerTurn) {
                    return Decision.Rotate(current, wall)
                }
                clockDecision(turn, wall, until, now, keyOf)
            }

            is Wall.Down -> {
                current?.let { health.markFailure(it, now) }
                val next = nextProvider(turn, now, keyOf)
                if (next != null && turn.failovers < maxFailovers(turn)) {
                    Decision.Failover(next, current)
                } else {
                    Decision.Failed(wall)
                }
            }

            is Wall.Fatal -> Decision.Failed(wall)
        }
    }

    /**
     * Called by the runner after it has applied a Failover decision, so the
     * target provider is honoured even though it may still be PARKED (one strike
     * does not cool a provider down). Re-checks hold and size for the target.
     */
    fun onFailoverApplied(turn: TurnState, providerId: String, keyOf: (String) -> String): Decision {
        val now = clock()
        if (turn.wakeAt > now && turn.wakeProviderId == providerId) {
            return Decision.Hold(providerId, turn.wakeAt, "clock")
        }
        if (turn.contextRatio >= config.compactAtRatio && turn.compactions < config.maxCompactionsPerTurn) {
            return Decision.CompactThenRetry(turn.sessionId, providerId)
        }
        return Decision.Proceed(providerId, needsProof = health.needsProof(providerId, now, keyOf(providerId)))
    }

    /**
     * R3: a human message during a hold goes out immediately and cancels the
     * pending resume. The engine expresses that as a plain Proceed on the
     * active provider with the hold cleared by the caller.
     */
    fun onUserSend(turn: TurnState, keyOf: (String) -> String): Decision {
        val cleared = turn.clearedHold()
        return onTurnStart(cleared, keyOf)
    }

    /**
     * Called when [Decision.Rotate] could not bring up a fresh exit. The window
     * was already recorded at classification time, so this only picks the
     * fallback: hold, failover, or surface the wall.
     */
    fun onRotateFailed(turn: TurnState, wall: Wall.Clock, keyOf: (String) -> String): Decision {
        val now = clock()
        return clockDecision(turn, wall, now + wall.retryAfterMs, now, keyOf)
    }

    private fun clockDecision(
        turn: TurnState,
        wall: Wall.Clock,
        until: Long,
        now: Long,
        keyOf: (String) -> String,
    ): Decision {
        val current = turn.activeProviderId
        val next = nextProvider(turn, now, keyOf)
        return when {
            // A long stated window is a clock: wait it out on this account.
            wall.retryAfterMs > Wall.CLOCK_HOLD_THRESHOLD_MS ->
                Decision.Hold(current ?: "", until, "clock")

            // Short window and somewhere else to go: failover wins.
            next != null -> Decision.Failover(next, current)

            // Short window, nowhere else to go: hold.
            current != null -> Decision.Hold(current, until, "clock")

            else -> Decision.Failed(wall)
        }
    }

    /** Remaining hold for the UI card, or null when not held. */
    fun holdRemaining(turn: TurnState, now: Long = clock()): Long? =
        if (turn.wakeAt > now && turn.wakeProviderId == turn.activeProviderId) turn.wakeAt - now else null

    private fun maxFailovers(turn: TurnState): Int =
        if (config.maxFailovers > 0) config.maxFailovers else (turn.providerOrder.size - 1).coerceAtLeast(0)

    private fun nextProvider(turn: TurnState, now: Long, keyOf: (String) -> String): String? {
        if (turn.failovers >= maxFailovers(turn)) return null
        val start = turn.providerOrder.indexOf(turn.activeProviderId)
        val ordered = if (start < 0) turn.providerOrder else
            turn.providerOrder.drop(start + 1) + turn.providerOrder.take(start)

        for (id in ordered) {
            if (id == turn.activeProviderId) continue
            val h = health.healthOf(id)
            if (h.state == HealthState.COOLING && now < h.coolingUntil) continue
            if (h.state == HealthState.PROBING) continue
            // A provider holding an open window for its own scope is not a candidate.
            if (turn.wakeAt > now && turn.wakeProviderId == id) continue
            return id
        }
        return null
    }
}

data class ClockRecord(
    val providerId: String,
    val until: Long,
    val seenAt: Long,
)

data class RecoveryConfig(
    /** Compact before sending once the context reaches this fraction of the window. */
    val compactAtRatio: Double = 0.85,
    /** R5: at most one compaction per turn. */
    val maxCompactionsPerTurn: Int = 1,
    /** R6: 0 means "one fewer than the number of configured providers". */
    val maxFailovers: Int = 0,
    /** R9: exit rotations allowed per turn on a Clock wall. 0 disables rotation. */
    val maxRotationsPerTurn: Int = 0,
)
