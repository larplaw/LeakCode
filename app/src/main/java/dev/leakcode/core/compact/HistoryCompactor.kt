package dev.leakcode.core.compact

import dev.leakcode.core.provider.ChatMessage

/**
 * Deterministic sliding-window compaction: drops the oldest messages while
 * keeping the newest contiguous suffix. It first tries to land under
 * [targetRatio] of the model window so the retry doesn't immediately hit the
 * 85% threshold again; if even that is impossible, it keeps the newest message
 * when that strictly reduces the estimate. A single oversized message cannot
 * be compacted further.
 */
class HistoryCompactor(
    private val estimator: TokenEstimator = TokenEstimator(),
    private val targetRatio: Double = 0.6,
) {
    fun compact(history: List<ChatMessage>, contextWindow: Int): List<ChatMessage>? {
        if (history.size <= 1) return null
        val budget = (contextWindow.coerceAtLeast(1) * targetRatio).toInt().coerceAtLeast(1)
        val full = estimator.estimate(history)

        for (start in 1 until history.size) {
            val candidate = history.subList(start, history.size)
            if (estimator.estimate(candidate) <= budget) return candidate.toList()
        }

        val newest = listOf(history.last())
        return if (estimator.estimate(newest) < full) newest else null
    }
}
