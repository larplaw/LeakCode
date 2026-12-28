package dev.leakcode.core.rotator

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

enum class RouteKind { DIRECT, PROXY }

data class ProxyEndpoint(val url: String, val host: String, val port: Int) {
    fun toJavaProxy(): Proxy = Proxy(Proxy.Type.HTTP, InetSocketAddress(host, port))
}

/** The exit the proxy-aware OkHttp client currently sends through. */
data class Route(
    val kind: RouteKind,
    val proxy: ProxyEndpoint?,
    val egress: Egress?,
) {
    companion object {
        val DIRECT = Route(RouteKind.DIRECT, null, null)
    }
}

/** Typed reason a rotation failed, so the UI can offer the right next step. */
enum class RotateFailure {
    NONE,
    LANE_UNAVAILABLE,
    VPN_CONSENT,
    NO_CLEAN_EXIT,
}

data class RotateResult(
    val ok: Boolean,
    val ip: String? = null,
    val proxy: String? = null,
    val tried: Int = 0,
    val message: String = "",
    val failure: RotateFailure = RotateFailure.NONE,
)

/** Actionable, distinct guidance for each rotation failure kind. */
object RotationGuidance {
    fun action(failure: RotateFailure?): String = when (failure) {
        RotateFailure.LANE_UNAVAILABLE ->
            "Start the lane in Settings > Engine & recovery, then retry."
        RotateFailure.VPN_CONSENT ->
            "Allow WARP VPN in Settings > Engine & recovery, or turn off Fresh WARP identity, then retry."
        RotateFailure.NO_CLEAN_EXIT ->
            "No working exit was found; check your custom proxy or try again later."
        RotateFailure.NONE, null -> ""
    }
}

/**
 * Per-request egress selection. Read on every new connection, so committing a
 * new [Route] changes where the very next provider call leaves from, with no
 * reconfiguration of the adapter and no local proxy socket (the job the
 * opencode-infinite gate does with a loopback HTTP proxy).
 */
class RotatingProxySelector(private val route: () -> Route) : ProxySelector() {
    override fun select(uri: URI?): List<Proxy> {
        val p = route().proxy?.toJavaProxy() ?: Proxy.NO_PROXY
        return listOf(p)
    }

    override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: IOException?) = Unit
}

/**
 * Exits already spent, capped and aged out. A spent exit is skipped by IP, by
 * /64 (or /24) bucket and by /48 (or /16) family — the bucket rules come from
 * ZappCode's RotationEngine (`isBurned`, `isFamilyBurned`), the cap and TTL from
 * opencode-infinite's `state.rs` (200 entries).
 */
class BurnedSet(
    private val max: Int = 200,
    private val ttlMs: Long = 86_400_000L,
) {
    private data class Entry(val ip: String, val bucket: String, val family: String, val at: Long)

    private val entries = ArrayDeque<Entry>()

    @Synchronized
    fun isBurned(egress: Egress, now: Long): Boolean {
        prune(now)
        return entries.any {
            it.ip == egress.ip || it.bucket == egress.bucket || it.family == egress.family
        }
    }

    @Synchronized
    fun burn(egress: Egress, now: Long) {
        prune(now)
        entries.removeAll { it.bucket == egress.bucket }
        entries.addLast(Entry(egress.ip, egress.bucket, egress.family, now))
        while (entries.size > max) entries.removeFirst()
    }

    @Synchronized
    fun size(now: Long): Int {
        prune(now)
        return entries.size
    }

    @Synchronized
    fun clear() = entries.clear()

    private fun prune(now: Long) {
        while (entries.isNotEmpty() && now - entries.first().at > ttlMs) entries.removeFirst()
    }
}

interface Rotator {
    /** OkHttp client whose connections follow the current route. */
    val client: OkHttpClient

    /** Trace through the active route, or null when it does not answer. */
    suspend fun currentEgress(): Egress?

    /** Burn the current exit, find a fresh one, prove it through the routed client, commit. */
    suspend fun rotate(attempts: Int = DEFAULT_ATTEMPTS): RotateResult

    /** Forget every spent exit (used after a manual "start fresh"). */
    fun clearBurned()

    /** Drop a dead proxy route and fall back to the phone's direct connection. */
    fun restoreDirect() {}

    val route: Route

    companion object {
        const val DEFAULT_ATTEMPTS = 15
        const val BATCH = 24
        const val TRACE_URL = "https://www.cloudflare.com/cdn-cgi/trace"
    }
}

/**
 * Proxy-list exit rotator.
 *
 * Mirrors `opencode-infinite`'s `rotate.rs`: fetch lists, dedupe, cap at 400,
 * trace the direct exit, burn the exit that earned the wall, test candidates in
 * batches of 24, skip spent/direct/previous exits, commit, then prove the real
 * client path reports the same exit and restore the previous route on failure.
 */
class ProxyRotator(base: OkHttpClient) : Rotator {

    private val baseClient: OkHttpClient = base
    private val current = AtomicReference(Route.DIRECT)
    private val burned = BurnedSet()
    private val rotateMutex = Mutex()

    override val route: Route get() = current.get()

    /** Every provider request goes through this client. */
    override val client: OkHttpClient = base.newBuilder()
        .proxySelector(RotatingProxySelector { current.get() })
        .build()

    override fun clearBurned() = burned.clear()

    override fun restoreDirect() = apply(Route.DIRECT)

    override suspend fun currentEgress(): Egress? = traceWith(client)

    override suspend fun rotate(attempts: Int): RotateResult = rotateMutex.withLock {
        withContext(Dispatchers.IO) { rotateLocked(attempts.coerceIn(1, 60)) }
    }

    private suspend fun rotateLocked(attempts: Int): RotateResult {
        val candidates = collectCandidates()
        if (candidates.isEmpty()) {
            return RotateResult(ok = false, tried = 0, message = "no candidates from the public lists")
        }

        // What the phone's own exit answers; a "proxy" reporting this is not a proxy.
        val direct = traceWith(baseClient)
        val directIp = direct?.ip.orEmpty()

        val prev = current.get()
        val spent = prev.egress ?: direct
        if (spent != null) burned.burn(spent, System.currentTimeMillis())

        var tried = 0
        for (chunk in candidates.chunked(Rotator.BATCH)) {
            val results = coroutineScope {
                chunk.map { proxy ->
                    async(Dispatchers.IO) { proxy to traceVia(parseEndpoint(proxy)?.toJavaProxy()) }
                }.awaitAll()
            }
            for ((proxyUrl, egress) in results) {
                if (egress == null) continue
                tried++
                val now = System.currentTimeMillis()
                val endpoint = parseEndpoint(proxyUrl) ?: continue
                if (burned.isBurned(egress, now)) continue
                if (directIp.isNotEmpty() && egress.ip == directIp) continue
                if (prev.egress?.ip == egress.ip) continue
                if (egress.bucket == TraceParser.bucketKey(directIp)) continue

                val candidate = Route(RouteKind.PROXY, endpoint, egress)
                if (commit(candidate)) {
                    return RotateResult(
                        ok = true,
                        ip = egress.ip,
                        proxy = proxyUrl,
                        tried = tried,
                        message = "new exit ${egress.ip}",
                    )
                }
            }
            if (tried >= attempts) break
        }

        // The previous exit earned a wall or is dead; restore the direct path
        // instead of leaving the app pinned to a spent/broken proxy.
        restoreDirect()
        return RotateResult(
            ok = false,
            tried = tried,
            message = "no clean exit after $tried candidates",
        )
    }

    /**
     * Applies the route, evicts pooled connections pinned to the old exit, then
     * proves the routed client itself reports [candidate]'s IP. Falls back to
     * direct when the proof fails three times.
     */
    private suspend fun commit(candidate: Route): Boolean {
        apply(candidate)
        val expected = candidate.egress?.ip
        for (attempt in 0 until 3) {
            if (traceWith(client)?.ip == expected) return true
            delay(if (attempt == 0) 300 else 700)
        }
        restoreDirect()
        return false
    }

    private fun apply(route: Route) {
        current.set(route)
        // Keep-alive sockets stay on the old exit otherwise; drain both pools.
        client.connectionPool.evictAll()
        baseClient.connectionPool.evictAll()
    }

    /** Candidate trace through an explicit proxy with short timeouts; null on any failure. */
    private suspend fun traceVia(proxy: Proxy?): Egress? {
        if (proxy == null) return null
        val checker = baseClient.newBuilder()
            .proxy(proxy)
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.SECONDS)
            .build()
        return traceWith(checker)
    }

    /** One trace request through [client]. Never throws. */
    suspend fun traceWith(client: OkHttpClient): Egress? = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder().url(Rotator.TRACE_URL).get().build()
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                TraceParser.parse(resp.body?.string().orEmpty())
            }
        }.getOrNull()
    }

    private suspend fun collectCandidates(): List<String> {
        val seen = LinkedHashSet<String>()
        val fetcher = baseClient.newBuilder()
            .proxy(Proxy.NO_PROXY)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .build()
        for (url in ProxyFeed.LISTS) {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    val request = Request.Builder().url(url).get().build()
                    fetcher.newCall(request).execute().use { resp ->
                        if (!resp.isSuccessful) return@runCatching null
                        val body = resp.body?.string().orEmpty()
                        if (body.length > ProxyFeed.MAX_LIST_BYTES) null else body
                    }
                }.getOrNull()
            } ?: continue
            for (proxy in ProxyFeed.parse(text, ProxyFeed.CANDIDATE_CAP)) {
                seen += proxy
                if (seen.size >= ProxyFeed.CANDIDATE_CAP) break
            }
            if (seen.size >= ProxyFeed.CANDIDATE_CAP) break
        }
        return seen.toList()
    }

    private fun parseEndpoint(url: String): ProxyEndpoint? {
        val authority = url.removePrefix("http://").substringBefore('/')
        val colon = authority.lastIndexOf(':')
        if (colon <= 0) return null
        val port = authority.substring(colon + 1).toIntOrNull() ?: return null
        return ProxyEndpoint(url, authority.substring(0, colon), port)
    }
}
