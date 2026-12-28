package dev.leakcode.core.recovery

/**
 * Human-readable wall summaries shared by the hold card and auto-resume
 * status line. Keeping this pure makes the wording testable without Android.
 */
object RecoveryText {

    /** Short classified reason for a wall, including HTTP / stream detail. */
    fun wallSummary(wall: Wall?): String = when (wall) {
        null -> "No providers configured"
        is Wall.Clock -> {
            val wait = Classifier.formatRemaining(wall.retryAfterMs)
            if (wall.retryAfterMs > 0) "Usage limit (wait $wait)" else "Usage limit"
        }
        Wall.Size -> "Context too large for this model"
        is Wall.Down -> when {
            !wall.detail.isNullOrBlank() -> {
                val detail = wall.detail.trim()
                if (wall.status > 0 && !detail.contains("HTTP ${wall.status}")) {
                    "Provider unavailable (HTTP ${wall.status}): $detail"
                } else {
                    detail
                }
            }
            wall.status > 0 -> "Provider unavailable (HTTP ${wall.status})"
            else -> "Connection failed"
        }
        Wall.Unauthorized -> "Authentication rejected (401/403)"
        is Wall.Policy -> "Request refused by the provider"
        is Wall.Fatal -> "Unexpected error"
    }

    /** Status line shown while an auto-resume backoff is counting down. */
    fun autoResumeStatus(
        wall: Wall?,
        attempt: Int,
        max: Int,
        seconds: Long,
        free: Boolean = false,
    ): String {
        val what = if (free && wall is Wall.Clock) {
            "Free usage limit reached"
        } else {
            wallSummary(wall)
        }
        return "$what - recovering in ${seconds}s (attempt $attempt/$max)…"
    }
}
