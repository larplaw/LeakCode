package dev.leakcode.core.recovery

import kotlin.math.min
import kotlin.math.pow

/**
 * Per-provider circuit breaker.
 *
 * Exists so that "provider is down for an hour" becomes patience instead of a
 * retry storm that looks like abuse to the provider.
 */
class Breaker(
    private val strikesToOpen: Int = 3,
    private val strikeWindowMs: Long = 5 * 60_000L,
    private val baseBackoffMs: Long = 60_000L,
    private val maxBackoffMs: Long = 30 * 60_000L,
) {

    /** Record a failure. Returns the updated health, possibly moved to COOLING. */
    fun strike(h: ProviderHealth, now: Long): ProviderHealth {
        val inWindow = h.lastFailureAt > 0 && now - h.lastFailureAt <= strikeWindowMs
        val strikes = if (inWindow) h.strikes + 1 else 1
        val next = h.copy(strikes = strikes, lastFailureAt = now)
        return if (strikes >= strikesToOpen) {
            next.copy(state = HealthState.COOLING, coolingUntil = now + backoff(strikes))
        } else {
            next.copy(state = HealthState.PARKED)
        }
    }

    fun onSuccess(h: ProviderHealth): ProviderHealth =
        h.copy(strikes = 0, lastFailureAt = 0)

    fun backoff(strikes: Int): Long =
        min(baseBackoffMs * 2.0.pow((strikes - strikesToOpen).coerceAtLeast(0)), maxBackoffMs.toDouble()).toLong()
}
