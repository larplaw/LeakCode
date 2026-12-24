package dev.leakcode.core.recovery

/**
 * ZappCode's wall pacing constants (guard/WallCore). Free-tier walls are
 * address-scoped, so a fresh exit is tried first and a growing ladder paces the
 * retries that follow when every exit is still metered.
 */
object WallCore {
    const val FREE_WALL_HOPS_MAX = 2
    const val FAILED_HOPS_MAX = 5
    const val FALLBACK_WINDOW_MS = 5_000L
    const val COOLDOWN_MS = 75_000L
    const val BACKOFF_MS = 120_000L
    const val REWALL_MS = 180_000L
    const val ROTATION_RETRY_MS = 120_000L
    const val FREE_WALL_PAUSE_CAP_MS = 300_000L

    /** Rungs after 0, 1, 2, 3, 4+ failed attempts, mirroring WallCore. */
    val FREE_WALL_LADDER_MS: LongArray = longArrayOf(15_000L, 30_000L, 60_000L, 120_000L, 240_000L)

    fun freeWallLadderMs(rungsTaken: Int): Long {
        if (rungsTaken <= 0) return FREE_WALL_LADDER_MS[0].coerceAtMost(FREE_WALL_PAUSE_CAP_MS)
        val rung = rungsTaken.coerceAtMost(FREE_WALL_LADDER_MS.size - 1)
        return FREE_WALL_LADDER_MS[rung].coerceAtMost(FREE_WALL_PAUSE_CAP_MS)
    }

    /**
     * How long to let a fresh WARP identity settle after a hop. Tor and custom
     * SOCKS exits have no WireGuard handshake, so they need no wait; clean is
     * direct and likewise immediate. A repeated WARP failure backs off.
     */
    fun rotationWaitMs(mode: String, failedHops: Int = 0): Long = when (mode.trim().lowercase()) {
        "warp" -> if (failedHops > 0) maxOf(COOLDOWN_MS, BACKOFF_MS) else COOLDOWN_MS
        "tor", "custom" -> 0L
        else -> 0L
    }
}

/**
 * Client-side lockout mirror for OpenCode Unlimited. LeakCode does not talk to
 * the desktop OpenCode UI, so its equivalent lockouts are provider health
 * windows, local turn state and the Termux lane's pause/fallback flag files.
 * The canonical keys from auto_resume.py are kept so the semantics match.
 */
class LockoutStore(
    private val health: HealthPool,
    private val onClear: () -> Unit = {},
) {
    private val active = LinkedHashSet<String>()

    @Synchronized
    fun record(key: String) {
        if (key.isNotBlank()) active += key.trim().lowercase()
    }

    @Synchronized
    fun activeKeys(): Set<String> = active.toSet()

    /** Clears every recorded lockout plus provider cooling/proof windows. */
    @Synchronized
    fun clearAll(): Int {
        val cleared = active.size
        active.clear()
        health.reset()
        onClear()
        return cleared
    }

    companion object {
        /** The exact client-side state keys OpenCode Unlimited deletes on resume. */
        val KEYS: Set<String> = linkedSetOf(
            "free-limit",
            "go-upsell",
            "free_usage_limit",
            "usage_limit",
            "quota_exceeded",
        )

        fun lockoutKeyFor(status: Int, body: String?): String? {
            val text = body.orEmpty().lowercase()
            return when {
                text.contains("freeusagelimiterror") || text.contains("free usage limit") -> "free-limit"
                text.contains("gousagelimiterror") || text.contains("go usage limit") -> "go-upsell"
                text.contains("quota") || text.contains("usage limit") || status == 429 -> "usage_limit"
                else -> null
            }
        }
    }
}
