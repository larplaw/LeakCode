package dev.leakcode.core.rotator

import dev.leakcode.core.egress.EgressMode
import dev.leakcode.core.egress.LaneBridge
import dev.leakcode.core.egress.WarpFailure
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * ZappCode-style exit rotator.
 *
 * Provider requests go through the Termux lane proxy at 127.0.0.1:41988, which
 * runs as a different uid so Android routes its sockets through LeakCode's
 * WireGuard tunnel (the VPN app's own uid is always excluded from its tun).
 *
 * Rotation order follows ZappCode: a fresh Cloudflare WARP identity first,
 * then the configured custom SOCKS/HTTP proxy, then Tor, then a clean direct
 * exit. Every candidate must prove a new address through the same routed
 * client the provider adapter uses before it is committed.
 */
class LaneRotator(
    base: OkHttpClient,
    private val bridge: LaneBridge,
    lanePort: Int = DEFAULT_LANE_PORT,
    private val traceUrl: String = Rotator.TRACE_URL,
    private val tracer: (suspend (OkHttpClient) -> Egress?)? = null,
    /** Diagnostic sink wired to the opt-in debug log; no-op by default. */
    private val log: (String, String) -> Unit = { _, _ -> },
    /** Called if a rotation stays blocked past the watchdog interval. */
    private val onHang: (() -> Unit)? = null,
    /**
     * Hard cap for one trace/probe call. Provider calls keep the long base
     * read timeout, but a dead exit must never hold the rotation mutex for
     * minutes while it waits for a trace response.
     */
    private val probeTimeoutMs: Long = DEFAULT_PROBE_TIMEOUT_MS,
) : Rotator {

    private val baseClient: OkHttpClient = base
    private val laneEndpoint = ProxyEndpoint("http://127.0.0.1:$lanePort", "127.0.0.1", lanePort)
    private val laneProxy: Proxy = laneEndpoint.toJavaProxy()
    private val laneClient: OkHttpClient = base.newBuilder()
        .proxy(laneProxy)
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .build()
    private val current = AtomicReference(Route.DIRECT)
    private val burned = BurnedSet()
    private val rotateMutex = Mutex()

    /**
     * Round-robin cursor for a custom proxy pool, mirroring openhop's
     * `custom_proxy_index.txt` without adding a persisted file: the lane reads
     * one custom_proxy per egress_mode.json write, so the app cycles the list
     * itself and advances only when the ladder reaches custom mode.
     */
    private var customCursor = 0

    /** Fresh Cloudflare WARP identity is tried first while true. */
    @Volatile
    var freshWarpEnabled: Boolean = true

    override val route: Route get() = current.get()

    /** Every provider request uses this client, so a committed route takes effect immediately. */
    override val client: OkHttpClient = base.newBuilder()
        .proxySelector(RotatingProxySelector { current.get() })
        .build()

    /**
     * Trace/probe client on the same route as [client] but with a bounded
     * call timeout, so an exit that accepts TCP and never forwards cannot
     * stall rotation for the provider client's 120 s read timeout.
     */
    private val probeClient: OkHttpClient = client.newBuilder()
        .connectTimeout(probeTimeoutMs, TimeUnit.MILLISECONDS)
        .readTimeout(probeTimeoutMs, TimeUnit.MILLISECONDS)
        .writeTimeout(probeTimeoutMs, TimeUnit.MILLISECONDS)
        .callTimeout(probeTimeoutMs, TimeUnit.MILLISECONDS)
        .build()

    override fun clearBurned() = burned.clear()

    override fun restoreDirect() = apply(Route.DIRECT)

    /**
     * Send provider calls through the lane proxy when it answers. Called when
     * unlimited mode is enabled or after the lane is started.
     */
    suspend fun activateLane(): Egress? {
        log("rotate.activate.wait", "")
        return rotateMutex.withLock {
            log("rotate.activate.locked", "")
            withContext(Dispatchers.IO) {
                evictPools()
                val started = System.currentTimeMillis()
                log("rotate.activate.trace.start", "")
                val egress = traceOn(laneClient)
                log(
                    "rotate.activate.trace.result",
                    "ip=${egress?.ip ?: "-"} elapsedMs=${System.currentTimeMillis() - started}",
                )
                if (egress == null) return@withContext null
                apply(Route(RouteKind.PROXY, laneEndpoint, egress))
                log("rotate.activate.result", "ok=true ip=${egress.ip}")
                egress
            }
        }
    }

    override suspend fun currentEgress(): Egress? = trace(probeClient)

    override suspend fun rotate(attempts: Int): RotateResult = coroutineScope {
        val mode = attempts.coerceIn(1, 60)
        log("rotate.wait", "attempts=$mode")
        val watchdog = if (onHang != null) launch {
            delay(15_000)
            log("rotate.watchdog", "still running after 15000ms attempts=$mode")
            runCatching { onHang() }
        } else null
        try {
            val result = rotateMutex.withLock {
                log("rotate.locked", "attempts=$mode")
                withContext(Dispatchers.IO) { rotateLocked(mode) }
            }
            log(
                "rotate.unlock",
                "ok=${result.ok} ip=${result.ip ?: "-"} proxy=${result.proxy ?: "-"} tried=${result.tried} " +
                    "failure=${result.failure} message=${result.message}",
            )
            result
        } finally {
            watchdog?.cancel()
        }
    }

    private suspend fun rotateLocked(attempts: Int): RotateResult {
        val previous = current.get()
        log("rotate.ensureLane.start", "previousMode=${previous.kind}")
        val start = bridge.ensureLane()
        log("rotate.ensureLane.result", "ok=${start.ok} failure=${start.failure} message=${start.message}")
        if (!start.ok) {
            restoreDirect()
            return RotateResult(
                ok = false,
                tried = 0,
                message = start.message.ifBlank { "lane is not reachable; start the lane in Settings > Engine & recovery." },
                failure = RotateFailure.LANE_UNAVAILABLE,
            )
        }

        // The exit that earned the wall is never tried again.
        evictPools()
        log("rotate.traceOld.start", "hasPreviousEgress=${previous.egress != null}")
        val oldEgress = traceOn(laneClient) ?: previous.egress
        log("rotate.traceOld.result", "ip=${oldEgress?.ip ?: "-"}")
        oldEgress?.let { burned.burn(it, System.currentTimeMillis()) }

        // Route the shared adapter client through the lane for every probe.
        apply(Route(RouteKind.PROXY, laneEndpoint, previous.egress))

        var tried = 0
        val failures = mutableListOf<String>()
        var consentBlocked = false

        // 1. Fresh WARP registration + WireGuard tunnel + warp mode.
        if (freshWarpEnabled) {
            tried++
            log("rotate.warp.start", "oldIp=${oldEgress?.ip ?: "-"}")
            val warp = bridge.rotateWarp(oldEgress?.ip) {
                evictPools()
                trace(probeClient)
            }
            log(
                "rotate.warp.result",
                "ok=${warp.ok} ip=${warp.ip ?: "-"} failure=${warp.failure ?: "-"} message=${warp.message}",
            )
            if (warp.ok && !warp.ip.isNullOrBlank() && warp.ip != oldEgress?.ip) {
                val ip = warp.ip
                val egress = trace(probeClient)?.takeIf { it.ip == ip }
                    ?: Egress(ip, true, null, TraceParser.bucketKey(ip), TraceParser.familyKey(ip))
                apply(Route(RouteKind.PROXY, laneEndpoint, egress))
                return RotateResult(
                    ok = true,
                    ip = ip,
                    proxy = "warp",
                    tried = tried,
                    message = warp.message.ifBlank { "fresh WARP exit $ip" },
                )
            }
            if (warp.failure == WarpFailure.CONSENT) consentBlocked = true
            if (warp.message.isNotBlank()) failures += "warp: ${warp.message}"
            else if (warp.failure != null) failures += "warp: ${warp.failure.name.lowercase()}"
        }

        // 2. Lane mode ladder: custom round-robin (if any), Tor, clean/direct.
        // openhop switches to Tor after a run of spent WARP exits and cycles a
        // custom pool round-robin; the bundled lane accepts one custom proxy per
        // egress_mode.json write, so the pool rotation lives here.
        val customPool = bridge.customModes()
        val customModes = if (customPool.isEmpty()) {
            emptyList()
        } else {
            val startIndex = customCursor % customPool.size
            customCursor = (startIndex + 1) % customPool.size
            List(customPool.size) { offset -> customPool[(startIndex + offset) % customPool.size] }
        }
        val modes = buildList {
            addAll(customModes)
            add(EgressMode(mode = EgressMode.MODE_TOR, warpScope = EgressMode.SCOPE_ISOLATED))
            add(EgressMode(mode = EgressMode.MODE_CLEAN, warpScope = EgressMode.SCOPE_ISOLATED))
        }
        for (mode in modes) {
            if (tried >= attempts) break
            tried++
            val label = if (mode.mode == EgressMode.MODE_CUSTOM) "custom ${mode.customProxy}" else mode.mode
            log("rotate.mode.start", "mode=$label tried=$tried/$attempts")
            if (!bridge.applyMode(mode)) {
                log("rotate.mode.result", "mode=$label applied=false")
                failures += "$label: could not apply lane mode"
                continue
            }
            // Lane reads egress_mode.json per connection; drop keep-alive sockets.
            evictPools()
            delay(350)
            log("rotate.mode.trace", "mode=$label")
            val egress = trace(probeClient)
            log("rotate.mode.result", "mode=$label ip=${egress?.ip ?: "-"}")
            if (egress == null || egress.ip.isBlank()) {
                failures += "$label: no exit"
                continue
            }
            val now = System.currentTimeMillis()
            if (burned.isBurned(egress, now)) {
                failures += "$label: ${egress.ip} was already burned"
                continue
            }
            // The trace above already went through the shared adapter client
            // (RotatingProxySelector -> lane proxy); committing only records
            // the proven exit, so a lane-side circuit roll does not fail the hop.
            apply(Route(RouteKind.PROXY, laneEndpoint, egress))
            return RotateResult(
                ok = true,
                ip = egress.ip,
                proxy = "lane:${mode.mode}",
                tried = tried,
                message = "new exit ${egress.ip} via $label",
            )
        }

        restoreDirect()
        log("rotate.fail", "tried=$tried failures=${failures.joinToString("; ")}")
        return RotateResult(
            ok = false,
            tried = tried,
            message = failures.joinToString("; ").ifBlank { "No clean exit after $tried tries" },
            failure = if (consentBlocked) RotateFailure.VPN_CONSENT else RotateFailure.NO_CLEAN_EXIT,
        )
    }

    private fun apply(route: Route) {
        current.set(route)
        evictPools()
    }

    private fun evictPools() {
        client.connectionPool.evictAll()
        probeClient.connectionPool.evictAll()
        baseClient.connectionPool.evictAll()
        laneClient.connectionPool.evictAll()
    }

    private suspend fun trace(target: OkHttpClient): Egress? =
        tracer?.invoke(target) ?: traceOn(target)

    /** One trace request through [target]. Never throws. */
    suspend fun traceOn(target: OkHttpClient): Egress? = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder().url(traceUrl).get().build()
            target.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                TraceParser.parse(resp.body?.string().orEmpty())
            }
        }.getOrNull()
    }

    companion object {
        const val DEFAULT_LANE_PORT = 41988
        const val DEFAULT_PROBE_TIMEOUT_MS = 5_000L
    }
}
