package dev.leakcode.core.recovery

enum class HealthState {
    /** Configured, never probed. Free to add, costs a proof to use. */
    PARKED,
    /** A probe is in flight. Never chosen, never probed during a stream (R7). */
    PROBING,
    /** Probe + 1-token completion both passed, and the proof key still matches. */
    PROVEN,
    /** Failed. Skipped until coolingUntil. */
    COOLING,
}

/**
 * Health record for one provider account.
 *
 * [proofKey] is the (providerId|modelId|keyAlias) triple the proof was earned
 * under. Changing any of the three invalidates the proof without any extra
 * bookkeeping (R8).
 */
data class ProviderHealth(
    val state: HealthState = HealthState.PARKED,
    val provenUntil: Long = 0L,
    val proofKey: String? = null,
    val strikes: Int = 0,
    val lastFailureAt: Long = 0L,
    val coolingUntil: Long = 0L,
)

data class Selection(val providerId: String, val needsProof: Boolean)

/**
 * The legitimate analogue of a "warm reserve": a pool of providers that are
 * already known to work, so a turn does not pay the cost of finding out.
 *
 * Not thread-safe by design — the TurnRunner owns it on a single dispatcher.
 */
class HealthPool(
    private val breaker: Breaker = Breaker(),
    private val proofTtlMs: Long = 10 * 60_000L,
) {
    private val table = mutableMapOf<String, ProviderHealth>()

    fun healthOf(providerId: String): ProviderHealth = table[providerId] ?: ProviderHealth()

    /** Apply cooling expiry and proof TTL lazily so reads stay pure of time. */
    private fun fresh(providerId: String, now: Long, key: String?): ProviderHealth {
        var h = healthOf(providerId)
        if (h.state == HealthState.COOLING && now >= h.coolingUntil) {
            h = h.copy(state = HealthState.PARKED, coolingUntil = 0L)
        }
        if (h.state == HealthState.PROVEN && (h.provenUntil <= now || (key != null && h.proofKey != key))) {
            h = h.copy(state = HealthState.PARKED)
        }
        table[providerId] = h
        return h
    }

    /**
     * Highest-priority usable provider.
     *
     * Proven providers are preferred in priority order; if none is proven, the
     * highest-priority parked one is returned with needsProof = true.
     */
    fun best(order: List<String>, now: Long, keyOf: (String) -> String): Selection? {
        var fallback: String? = null
        for (id in order) {
            val h = fresh(id, now, keyOf(id))
            if (h.state == HealthState.COOLING || h.state == HealthState.PROBING) continue
            if (h.state == HealthState.PROVEN) return Selection(id, needsProof = false)
            if (fallback == null) fallback = id
        }
        return fallback?.let { Selection(it, needsProof = true) }
    }

    fun markProven(providerId: String, key: String, now: Long) {
        val h = breaker.onSuccess(healthOf(providerId))
        table[providerId] = h.copy(
            state = HealthState.PROVEN,
            proofKey = key,
            provenUntil = now + proofTtlMs,
            coolingUntil = 0L,
        )
    }

    fun markProbing(providerId: String) {
        table[providerId] = healthOf(providerId).copy(state = HealthState.PROBING)
    }

    @Synchronized
    fun markFailure(providerId: String, now: Long) {
        table[providerId] = breaker.strike(healthOf(providerId), now)
    }

    /**
     * Clear every cooling window, strike count and proof. Used by the
     * "OpenCode Unlimited" auto-resume path after a fresh exit is proven, so a
     * stale client-side lockout can never outlive the address that earned it.
     */
    @Synchronized
    fun reset() {
        table.clear()
    }

    fun isCooling(providerId: String, now: Long): Boolean =
        fresh(providerId, now, null).state == HealthState.COOLING

    /** True unless the provider has a fresh proof under [key] (R8). */
    fun needsProof(providerId: String, now: Long, key: String): Boolean =
        fresh(providerId, now, key).state != HealthState.PROVEN
}
