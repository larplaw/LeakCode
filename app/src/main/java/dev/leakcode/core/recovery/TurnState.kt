package dev.leakcode.core.recovery

/**
 * Immutable snapshot of one turn's recovery-relevant state.
 *
 * Everything the engine needs is here; the engine itself holds no per-turn state,
 * which is what makes it testable and what makes process-death recovery (M2) a
 * matter of persisting this record rather than rebuilding in-memory timers.
 */
data class TurnState(
    val sessionId: String,
    /** Provider ids in the user's failover order. */
    val providerOrder: List<String>,
    val activeProviderId: String? = null,
    /** ms epoch; 0 when not held. Written at classification time (R2). */
    val wakeAt: Long = 0L,
    /** Which provider the hold belongs to. A hold never applies to another account. */
    val wakeProviderId: String? = null,
    val attempts: Int = 0,
    val failovers: Int = 0,
    val compactions: Int = 0,
    /** Exit rotations spent on this turn (ZappCode caps free-wall hops at two). */
    val rotations: Int = 0,
    /** Estimated context usage as a fraction of the active provider's window. */
    val contextRatio: Double = 0.0,
    /** True when the engine started this turn (resume, post-compaction retry). */
    val startedByEngine: Boolean = false,
) {
    fun held(providerId: String, until: Long): TurnState =
        copy(wakeAt = until, wakeProviderId = providerId)

    fun movedTo(providerId: String): TurnState =
        copy(activeProviderId = providerId, wakeAt = 0L, wakeProviderId = null, failovers = failovers + 1)

    fun compacted(): TurnState = copy(compactions = compactions + 1)

    fun rotated(): TurnState = copy(rotations = rotations + 1)

    fun clearedHold(): TurnState = copy(wakeAt = 0L, wakeProviderId = null)
}
