package dev.leakcode.core.egress

import android.content.Context
import android.util.Log
import dev.leakcode.core.rotator.Egress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.util.concurrent.TimeUnit

/**
 * Android implementation of [LaneBridge]: prefers the same-signature
 * companion lane service (its own UID can ride WARP), falls back to the
 * embedded Termux payload, writes egress modes, registers fresh Cloudflare
 * WARP identities, and swaps the WireGuard tunnel through [WarpController].
 */
class LaneManager(
    context: Context,
    private val warp: WarpController,
    private val customProvider: () -> EgressMode? = { null },
) : LaneBridge {
    private val appContext = context.applicationContext
    private val directClient: OkHttpClient = OkHttpClient.Builder()
        .proxy(Proxy.NO_PROXY)
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .build()

    private val statusUrl = "http://127.0.0.1:${TermuxScripts.LANE_PORT}${TermuxScripts.STATUS_PATH}"

    override suspend fun status(): LaneStatus? = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder().url(statusUrl).get().build()
            directClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                LaneStatusParser.parse(resp.body?.string().orEmpty())
            }
        }.getOrNull()
    }

    override suspend fun ensureLane(): Boolean {
        if (status()?.ok == true) return true
        // Prefer the companion lane: it runs under its own UID, so the WARP
        // tunnel can include it without relying on Termux.
        if (CompanionLane.available(appContext) &&
            CompanionLane.start(appContext, TermuxScripts.LANE_PORT) &&
            awaitLane(20, 250)
        ) {
            return true
        }
        if (!TermuxRelay.installed(appContext)) return false
        if (!TermuxRelay.permissionGranted(appContext)) return false
        val lane = AssetStager.laneBytes(appContext) ?: return false
        val payload = PayloadServer.start(mapOf("zapp_lane" to lane)) ?: return false
        try {
            val script = TermuxScripts.deployScript(
                payloadPort = payload.port,
                lanePort = TermuxScripts.LANE_PORT,
                laneSize = TermuxScripts.LANE_SIZE,
            )
            if (!TermuxRelay.runScript(appContext, script)) return false
            return awaitLane(50, 500)
        } finally {
            payload.close()
        }
    }

    private suspend fun awaitLane(rounds: Int, intervalMs: Long): Boolean {
        repeat(rounds) {
            delay(intervalMs)
            if (status()?.ok == true) return true
        }
        return false
    }

    /**
     * Writes egress_mode.json through the companion lane when available, or
     * Termux otherwise, then pokes the lane to reload it. The lane only reads
     * the file when a proxy connection arrives (its status endpoint keeps
     * reporting the previously loaded mode), so a bare CONNECT to the lane
     * port is used as the reload poke. Wait until status reports the requested
     * mode/proxy.
     */
    override suspend fun applyMode(mode: EgressMode): Boolean {
        val wanted = mode.normalized()
        // Non-warp exits must not leak through the WARP tunnel, so take it
        // down before switching the lane away from warp mode.
        if (wanted.mode != EgressMode.MODE_WARP) {
            runCatching { warp.bringDown() }
        }
        if (CompanionLane.available(appContext) &&
            CompanionLane.applyMode(appContext, TermuxScripts.LANE_PORT, wanted) &&
            awaitMode(wanted, 25, 200)
        ) {
            return true
        }
        if (!TermuxRelay.permissionGranted(appContext)) return false
        if (!TermuxRelay.runScript(appContext, TermuxScripts.modeScript(wanted, TermuxScripts.LANE_PORT))) {
            return false
        }
        return awaitMode(wanted, 40, 200)
    }

    private suspend fun awaitMode(wanted: EgressMode, rounds: Int, intervalMs: Long): Boolean {
        repeat(rounds) { attempt ->
            if (attempt % 2 == 0) pokeLane()
            delay(intervalMs)
            val st = status()
            if (st?.ok == true && matchesMode(st, wanted)) return true
        }
        return false
    }

    /** The lane's currently loaded mode, when its status answers. */
    private suspend fun currentMode(): EgressMode? {
        val st = status() ?: return null
        val mode = st.mode?.trim()?.lowercase()?.takeIf { it in EgressMode.MODES } ?: return null
        return EgressMode(
            mode = mode,
            warpScope = st.warpScope.orEmpty(),
            customProxy = st.customProxy.orEmpty(),
            customType = st.customType.orEmpty(),
        ).normalized()
    }

    private fun matchesMode(st: LaneStatus, wanted: EgressMode): Boolean {
        if (!st.mode.equals(wanted.mode, ignoreCase = true)) return false
        if (wanted.mode != EgressMode.MODE_CUSTOM) return true
        return st.customProxy.orEmpty().trim() == wanted.customProxy &&
            st.customType.orEmpty().trim().equals(wanted.customType, ignoreCase = true)
    }

    /** Forces the lane to re-read egress_mode.json; the lane loads it per proxy connection. */
    private suspend fun pokeLane() = withContext(Dispatchers.IO) {
        runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress("127.0.0.1", TermuxScripts.LANE_PORT), 500)
                socket.soTimeout = 250
                val out = socket.getOutputStream()
                out.write("CONNECT 127.0.0.1:1 HTTP/1.1\r\nHost: 127.0.0.1:1\r\n\r\n".toByteArray(Charsets.US_ASCII))
                out.flush()
                runCatching { socket.getInputStream().read(ByteArray(64)) }
            }
        }
    }

    override fun customMode(): EgressMode? =
        customProvider()?.takeIf { it.mode == EgressMode.MODE_CUSTOM && it.customProxy.isNotBlank() }?.normalized()

    override suspend fun rotateWarp(oldIp: String?, probe: suspend () -> Egress?): WarpRotateResult {
        if (!warp.hasConsent()) {
            return WarpRotateResult(false, message = "VPN consent is required for a fresh WARP identity")
        }
        val previousMode = currentMode()
        val oldIdentity = warp.identity
        val keys = try {
            WarpKeyGen.newKeypair()
        } catch (t: Throwable) {
            return WarpRotateResult(false, message = "could not generate WARP key: ${t.message}")
        }
        val reg = try {
            CloudflareRegister.register(keys.pubHex, directClient)
        } catch (t: Throwable) {
            return WarpRotateResult(false, message = "WARP register failed: ${t.message}")
        }
        val identity = WarpIdentityCodec.from(reg, keys.privHex, System.currentTimeMillis())
        val warpMode = EgressMode(mode = EgressMode.MODE_WARP, warpScope = EgressMode.SCOPE_ISOLATED)

        suspend fun rollback(restoreTunnel: Boolean) {
            if (restoreTunnel && oldIdentity != null) {
                runCatching { warp.bringUp(oldIdentity) }
            } else {
                runCatching { warp.bringDown() }
            }
            previousMode?.let { runCatching { applyMode(it) } }
            runCatching { CloudflareRegister.delete(reg.regId, directClient) }
        }

        if (!applyMode(warpMode)) {
            previousMode?.let { runCatching { applyMode(it) } }
            runCatching { CloudflareRegister.delete(reg.regId, directClient) }
            return WarpRotateResult(false, message = "could not switch lane to warp mode")
        }
        if (!warp.bringUp(identity)) {
            rollback(restoreTunnel = previousMode == null || previousMode.mode == EgressMode.MODE_WARP)
            return WarpRotateResult(false, message = "WireGuard tunnel did not come up")
        }
        var proved: String? = null
        for (attempt in 0 until 12) {
            delay(if (attempt == 0) 900 else 600)
            val egress = probe()
            if (egress != null && egress.ip.isNotBlank() && egress.ip != oldIp) {
                proved = egress.ip
                break
            }
        }
        if (proved == null) {
            // Roll back so a failed rotation never strands the lane on a dead tunnel.
            rollback(restoreTunnel = previousMode == null || previousMode.mode == EgressMode.MODE_WARP)
            return WarpRotateResult(false, message = "fresh WARP identity did not prove a new exit")
        }
        warp.saveIdentity(identity.copy(egressIp = proved))
        if (oldIdentity != null && oldIdentity.regId != reg.regId) {
            Log.d(TAG, "retiring old WARP identity ${oldIdentity.regId.take(8)}")
            runCatching { CloudflareRegister.delete(oldIdentity.regId, directClient) }
        }
        return WarpRotateResult(
            ok = true,
            ip = proved,
            message = "fresh WARP identity ${reg.regId.take(8)} -> $proved",
        )
    }

    override suspend fun clearLockout() {
        runCatching { CompanionLane.clearLockout(appContext, TermuxScripts.LANE_PORT) }
        runCatching { TermuxRelay.runScript(appContext, TermuxScripts.clearLockoutScript()) }
    }

    companion object {
        private const val TAG = "LeakCode"
    }
}
