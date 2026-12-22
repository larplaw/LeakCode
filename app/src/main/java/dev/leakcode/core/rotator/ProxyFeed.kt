package dev.leakcode.core.rotator

/**
 * Public proxy-list sources and the line normaliser, ported from
 * `opencode-infinite/plugin/sidecar/src/rotate.rs` (MIT, jeko / Richard-NDC / S1lent).
 */
object ProxyFeed {

    val LISTS: List<String> = listOf(
        "https://api.proxyscrape.com/v4/free-proxy-list/get?request=display_proxies&protocol=http&proxy_format=protocolipport&format=text",
        "https://raw.githubusercontent.com/TheSpeedX/PROXY-List/master/http.txt",
        "https://raw.githubusercontent.com/monosans/proxy-list/main/proxies/http.txt",
        "https://raw.githubusercontent.com/proxifly/free-proxy-list/main/proxies/protocols/https/data.txt",
        "https://raw.githubusercontent.com/vakhov/fresh-proxy-list/master/https.txt",
    )

    const val CANDIDATE_CAP: Int = 400
    const val MAX_LIST_BYTES: Int = 2_000_000

    /** Accepts `host:port`, `http://host:port`, optional `user:pass@`; drops credentials. */
    fun normalize(raw: String): String? {
        val text = raw.trim()
        if (text.isEmpty() || text.length > 200) return null
        val withScheme = if (text.contains("://")) text else "http://$text"
        if (!withScheme.lowercase().startsWith("http://")) return null
        val rest = withScheme.removePrefix("http://")
        val afterAuth = rest.substringAfterLast('@', rest)
        val authority = afterAuth.substringBefore('/')
        val colon = authority.lastIndexOf(':')
        if (colon <= 0) return null
        val host = authority.substring(0, colon)
        val port = authority.substring(colon + 1).toIntOrNull() ?: return null
        if (host.isEmpty() || port !in 1..65535) return null
        if (host.any { it.isWhitespace() }) return null
        return "http://$authority"
    }

    /** Extracts unique normalised proxies from one list body, up to [limit]. */
    fun parse(text: String, limit: Int = CANDIDATE_CAP): List<String> {
        val out = LinkedHashSet<String>()
        for (line in text.lineSequence()) {
            val proxy = normalize(line) ?: continue
            out += proxy
            if (out.size >= limit) break
        }
        return out.toList()
    }
}
