package dev.leakcode.core.recovery

import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Turns a raw provider failure into a [Wall]. Order of checks is load-bearing;
 * each early branch prevents a specific failure mode (BLUEPRINT §6.3).
 */
object Classifier {

    private const val DEFAULT_CLOCK_MS = 60_000L

    private val CONTEXT = Regex(
        """context[ _-]?(length|window)|too (long|large)|maximum context|prompt is too long|input length|reduce the length""",
        RegexOption.IGNORE_CASE,
    )

    private val REFUSAL = Regex(
        """content[ _-]?polic|safety[ _-]?(polic|filter|block)|usage polic|violat|not allowed to|i can'?t help with|refus""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * ZappCode's QuotaWall text signatures. Providers sometimes send metering
     * walls as 400/401/402/403/500 with these bodies instead of 429; they are
     * address/account quota walls and should rotate/recover, not stop as auth.
     */
    private val QUOTA = Regex(
        """free usage limit reached|workspace usage limit reached|spend limit for this model|usage limit reached|freeusagelimiterror|budgetlimiterror|gousagelimiterror|quota exceeded|insufficient_quota|requires more credits|settings/credits""",
        RegexOption.IGNORE_CASE,
    )

    private val RETRY_MS_BODY = Regex(""""retry_after_ms"\s*:\s*(\d+)""")
    private val RETRY_S_BODY = Regex(""""retry_after"\s*:\s*(\d+(?:\.\d+)?)""")
    private val RETRY_DELAY = Regex("""retryDelay"\s*:\s*"(\d+(?:\.\d+)?)s"""")

    /**
     * @param status HTTP status, or 0 for transport failures (reset, empty stream).
     * @param headers response headers, lower-cased keys.
     * @param body response body, if any.
     */
    fun classify(
        status: Int,
        headers: Map<String, String> = emptyMap(),
        body: String? = null,
    ): Wall {
        val text = body.orEmpty()

        // 1. Quota walls win over the status code: a metered account can arrive
        // as 400/401/402/403/500 with a quota error body.
        if (QUOTA.containsMatchIn(text)) {
            return Wall.Clock(parseRetryAfterMs(headers, text) ?: DEFAULT_CLOCK_MS)
        }

        // 2. Auth: retrying a bad key burns nothing but hides the real problem.
        if (status == 401 || status == 403) return Wall.Unauthorized

        // 2. A refusal is never a rate limit, even if the status is 429.
        if (REFUSAL.containsMatchIn(text) && !CONTEXT.containsMatchIn(text)) {
            return Wall.Policy(text.take(200))
        }

        // 3. Size before clock: a too-large request must be compacted, not waited on.
        if (status == 413 || CONTEXT.containsMatchIn(text)) return Wall.Size

        // 4. Metering.
        if (status == 429) {
            return Wall.Clock(parseRetryAfterMs(headers, text) ?: DEFAULT_CLOCK_MS)
        }

        // 5. Transport / server side.
        if (status == 0 || status >= 500) return Wall.Down(status)

        return Wall.Fatal()
    }

    /** Header first, then body fields, then provider quirks, then null (caller defaults). */
    fun parseRetryAfterMs(headers: Map<String, String>, body: String): Long? {
        val raw = headers.entries
            .firstOrNull { it.key.equals("retry-after", ignoreCase = true) }
            ?.value?.trim()
            ?: headers.entries
                .firstOrNull { it.key.equals("x-ratelimit-reset", ignoreCase = true) }
                ?.value?.trim()

        if (raw != null) {
            raw.toLongOrNull()?.let { seconds -> if (seconds >= 0) return seconds * 1000L }
            // HTTP-date form
            runCatching {
                val date = ZonedDateTime.parse(raw, DateTimeFormatter.RFC_1123_DATE_TIME)
                val delta = date.toInstant().toEpochMilli() - System.currentTimeMillis()
                if (delta > 0) return delta
            }
        }

        RETRY_MS_BODY.find(body)?.groupValues?.get(1)?.toLongOrNull()?.let { return it }
        RETRY_S_BODY.find(body)?.groupValues?.get(1)?.toDoubleOrNull()?.let { return (it * 1000).toLong() }
        RETRY_DELAY.find(body)?.groupValues?.get(1)?.toDoubleOrNull()?.let { return (it * 1000).toLong() }

        return null
    }

    /** Human countdown for the hold card: "12:40". */
    fun formatRemaining(ms: Long): String {
        val total = (ms.coerceAtLeast(0) + 999) / 1000
        return String.format(Locale.US, "%d:%02d", total / 60, total % 60)
    }
}
