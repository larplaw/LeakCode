package dev.leakcode.core.egress

/**
 * Parses the custom proxy setting into the ordered pool the rotator cycles.
 *
 * Entries may be separated by comma, newline or semicolon. Duplicates and blank
 * entries are dropped so a repeated paste does not waste rotation attempts.
 */
object CustomProxyPool {

    fun parse(raw: String, type: String): List<EgressMode> = raw
        .split(',', '\n', ';')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        .map { proxy ->
            EgressMode(
                mode = EgressMode.MODE_CUSTOM,
                warpScope = EgressMode.SCOPE_ISOLATED,
                customProxy = proxy,
                customType = type,
            ).normalized()
        }
}
