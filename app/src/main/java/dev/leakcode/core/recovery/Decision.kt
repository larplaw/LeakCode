package dev.leakcode.core.recovery

/**
 * The only vocabulary the recovery engine has.
 *
 * Recovery may choose a provider, wait, compact, rotate the exit, or stop.
 * Adding a member here is a reviewable change to this file (see BLUEPRINT §6.1).
 */
sealed interface Decision {

    /** Send on [providerId]. [needsProof] means the health pool has no fresh proof for it. */
    data class Proceed(val providerId: String, val needsProof: Boolean = false) : Decision

    /** Do not send until [until] (ms epoch). Scoped to [providerId]. */
    data class Hold(val providerId: String, val until: Long, val reason: String) : Decision

    /**
     * Compact the session, then retry. When non-null, [providerId] is a failover
     * target that must stay pinned for the retry even if it is still PARKED.
     */
    data class CompactThenRetry(
        val sessionId: String,
        val providerId: String? = null,
    ) : Decision

    /** Move this turn to [providerId] (a different account / budget). */
    data class Failover(val providerId: String, val from: String?) : Decision

    /**
     * The provider metered [providerId]'s exit address. Burn that exit, bring up
     * a fresh one, and retry the same provider. Bounded per turn by
     * [RecoveryConfig.maxRotationsPerTurn]; if rotation fails the runner falls
     * back to [onRotateFailed] (hold or failover).
     */
    data class Rotate(val providerId: String, val wall: Wall.Clock) : Decision

    /** Needs the user. Never auto-retried. */
    data class Blocked(val reason: BlockReason) : Decision

    /** Terminal. Surface [wall] honestly. */
    data class Failed(val wall: Wall) : Decision
}

enum class BlockReason {
    NeedsAuth,
    PolicyRefusal,
    NoProviders,
}
