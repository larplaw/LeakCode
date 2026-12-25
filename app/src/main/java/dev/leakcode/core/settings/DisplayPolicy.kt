package dev.leakcode.core.settings

/** Pure display preference rules for AMOLED and UI-scale settings. */
object DisplayPolicy {
    const val MIN_SCALE = 0.85f
    const val MAX_SCALE = 1.2f
    const val DEFAULT_SCALE = 1.0f
    val SCALES: List<Float> = listOf(0.85f, 0.9f, 1.0f, 1.1f, 1.2f)

    /** Clamps a requested scale and snaps it to 0.05 steps. */
    fun normalizeScale(scale: Float): Float {
        if (!scale.isFinite()) return DEFAULT_SCALE
        val clamped = scale.coerceIn(MIN_SCALE, MAX_SCALE)
        return (Math.round(clamped * 20f) / 20f).coerceIn(MIN_SCALE, MAX_SCALE)
    }
}
