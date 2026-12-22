package dev.leakcode.core.rotator

/**
 * Where a request actually left from, as reported by Cloudflare's trace endpoint
 * (`https://www.cloudflare.com/cdn-cgi/trace`).
 *
 * [bucket] is the /64 for IPv6 (the unit ZappCode's hop engine meters by; free
 * allowances are bound to it) and /24 for IPv4. [family] is the wider /48 or /16,
 * retired as a whole once refusals pile up on it.
 */
data class Egress(
    val ip: String,
    val warp: Boolean,
    val colo: String?,
    val bucket: String,
    val family: String,
)

object TraceParser {

    /** Parses `key=value` lines of a Cloudflare trace response. Returns null without an `ip=`. */
    fun parse(body: String): Egress? {
        var ip: String? = null
        var warp = false
        var colo: String? = null
        for (line in body.lineSequence()) {
            val t = line.trim()
            when {
                t.startsWith("ip=") -> ip = t.removePrefix("ip=").trim().takeIf { it.isNotEmpty() }
                t.startsWith("warp=") -> warp = t.removePrefix("warp=").trim() == "on"
                t.startsWith("colo=") -> colo = t.removePrefix("colo=").trim().takeIf { it.isNotEmpty() }
            }
        }
        val address = ip ?: return null
        return Egress(
            ip = address,
            warp = warp,
            colo = colo,
            bucket = bucketKey(address),
            family = familyKey(address),
        )
    }

    /** IPv6 /64 (first four hextets) or IPv4 /24. Falls back to the raw address. */
    fun bucketKey(ip: String): String {
        val v6 = v6Groups(ip)
        if (v6 != null) return v6.take(4).joinToString(":")
        val v4 = v4Octets(ip)
        if (v4 != null) return "${v4[0]}.${v4[1]}.${v4[2]}.0/24"
        return ip.trim().lowercase()
    }

    /** IPv6 /48 (first three hextets) or IPv4 /16. */
    fun familyKey(ip: String): String {
        val v6 = v6Groups(ip)
        if (v6 != null) return v6.take(3).joinToString(":")
        val v4 = v4Octets(ip)
        if (v4 != null) return "${v4[0]}.${v4[1]}.0.0/16"
        return ip.trim().lowercase()
    }

    private fun v4Octets(ip: String): List<Int>? {
        if (ip.count { it == '.' } != 3 || ip.contains(':')) return null
        val parts = ip.split('.')
        if (parts.size != 4) return null
        val octets = parts.map { it.toIntOrNull() ?: return null }
        return octets.takeIf { all -> all.all { it in 0..255 } }
    }

    /** Expands an IPv6 literal (with `::` compression) into eight 4-digit hextets, or null. */
    private fun v6Groups(ip: String): List<String>? {
        val raw = ip.trim().lowercase().substringBefore('%')
        if (!raw.contains(':')) return null
        val halves = raw.split("::")
        if (halves.size > 2) return null
        val head = halves[0].split(':').filter { it.isNotEmpty() }
        val tail = if (halves.size == 2) halves[1].split(':').filter { it.isNotEmpty() } else emptyList()
        val missing = 8 - head.size - tail.size
        if (missing < 0 || (halves.size == 1 && missing != 0)) return null
        val groups = head + List(missing) { "0" } + tail
        if (groups.size != 8) return null
        return groups.map { g ->
            if (g.length > 4) return null
            val value = g.toIntOrNull(16) ?: return null
            "%04x".format(value)
        }
    }
}
