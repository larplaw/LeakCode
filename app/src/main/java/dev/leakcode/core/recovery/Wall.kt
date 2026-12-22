package dev.leakcode.core.recovery

/**
 * Why a turn stopped. Everything the recovery engine does is a reaction to one of these.
 *
 * This taxonomy is the whole design: a naive client treats every failure as "retry",
 * which is how you get retry storms and red errors. Classify first, act second.
 */
sealed interface Wall {

    /**
     * Provider metering: a stated window. Scoped to the account that earned it
     * (providerId + modelId + keyAlias), never global.
     */
    data class Clock(val retryAfterMs: Long) : Wall

    /** The request did not fit the context window. Fix by compacting, not by waiting. */
    data object Size : Wall

    /** Transport failure or 5xx. Retryable on another provider of the user's. */
    data class Down(val status: Int, val detail: String? = null) : Wall

    /** 401 / 403. Retrying burns the token. Stop and ask the user. */
    data object Unauthorized : Wall

    /** Model refused the request. Never auto-retried. */
    data class Policy(val message: String) : Wall

    /** Anything unclassified. Surface it; do not loop. */
    data class Fatal(val cause: Throwable? = null) : Wall

    companion object {
        /**
         * A stated window longer than this is a clock, not a provider problem:
         * failing over into a second long wall multiplies the wait instead of
         * shortening it, so we hold on the account that earned it.
         */
        const val CLOCK_HOLD_THRESHOLD_MS: Long = 15 * 60_000L
    }
}
