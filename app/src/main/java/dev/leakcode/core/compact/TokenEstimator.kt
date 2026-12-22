package dev.leakcode.core.compact

import dev.leakcode.core.provider.ChatMessage
import kotlin.math.ceil

/**
 * Cheap context-size estimate used for the 85% compaction pre-check.
 *
 * chars / 3.6 with a 10% pad, per BLUEPRINT §6.8. A provider-specific tokenizer
 * can replace this without touching the recovery engine.
 */
class TokenEstimator(
    private val charsPerToken: Double = 3.6,
    private val pad: Double = 0.10,
) {
    fun estimate(messages: List<ChatMessage>): Int {
        if (messages.isEmpty()) return 0
        val chars = messages.sumOf { it.content.length + 4 }
        return ceil(chars / charsPerToken * (1.0 + pad)).toInt()
    }
}
