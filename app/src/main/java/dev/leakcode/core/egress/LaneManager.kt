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
    private val customProvider: () -> List<EgressMode> = { emptyList() },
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

    override suspend fun ensureLane(): LaneStartResult {
        if (status()?.ok == true) return LaneStartResult.RUNNING
        // Prefer the companion lane: it runs under its own UID, so the WARP
        // tunnel can include it without relying on Termux.
        if (CompanionLane.available(appContext) &&
            CompanionLane.start(appContext, TermuxScripts.LANE_PORT) &&
            awaitLane(20, 250)
        ) {
            return LaneStartResult.RUNNING
        }
        if (!TermuxRelay.installed(appContext)) {
            val message = if (CompanionLane.installed(appContext)) {
                "lane is not reachable: the lane companion is installed but not ready; " +
                    "reinstall LeakCode and its companion, or install Termux, then start the lane in Settings > Engine & recovery."
            } else {
                "lane is not reachable: install the Lane companion or Termux, " +
                    "then start the lane in Settings > Engine & recovery."
            }
            return LaneStartResult.failed(LaneStartFailure.TERMUX_NOT_INSTALLED, message)
        }
        if (!TermuxRelay.permissionGranted(appContext)) {
            return LaneStartResult.failed(
                LaneStartFailure.TERMUX_PERMISSION,
                "lane is not reachable: allow Termux to run commands in Settings > Engine & recovery, then retry.",
            )
        }
        val lane = AssetStager.laneBytes(appContext)
            ?: return LaneStartResult.failed(
                LaneStartFailure.PAYLOAD,
                "lane is not reachable: the lane binary is missing from this build.",
            )
        val payload = PayloadServer.start(mapOf("zapp_lane" to lane))
            ?: return LaneStartResult.failed(
                LaneStartFailure.PAYLOAD,
                "lane is not reachable: could not serve the lane binary to Termux; retry.",
            )
        try {
            val script = TermuxScripts.deployScript(
                payloadPort = payload.port,
                lanePort = TermuxScripts.LANE_PORT,
                laneSize = TermuxScripts.LANE_SIZE,
            )
            if (!TermuxRelay.runScript(appContext, script)) {
                return LaneStartResult.failed(
                    LaneStartFailure.TERMUX_PERMISSION,
                    "lane is not reachable: Termux did not accept the run command; open Termux once, then retry.",
                )
            }
            return if (awaitLane(50, 500)) {
                LaneStartResult.RUNNING
            } else {
                LaneStartResult.failed(
                    LaneStartFailure.START_TIMEOUT,
                    "lane is not reachable: it did not answer on 127.0.0.1:41988 after starting; check Termux and retry.",
                )
            }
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
                // A real host target is required: the lane ignores CONNECT to
                // loopback test ports (127.0.0.1:1) without reloading its mode.
                out.write("CONNECT example.com:443 HTTP/1.1\r\nHost: example.com:443\r\n\r\n".toByteArray(Charsets.US_ASCII))
                out.flush()
                runCatching { socket.getInputStream().read(ByteArray(64)) }
            }
        }
    }

    override fun customMode(): EgressMode? = customModes().firstOrNull()

    override fun customModes(): List<EgressMode> = customProvider()
        .filter { it.mode == EgressMode.MODE_CUSTOM && it.customProxy.isNotBlank() }
        .map { it.normalized() }

    override suspend fun rotateWarp(oldIp: String?, probe: suspend () -> Egress?): WarpRotateResult {
        if (!warp.hasConsent()) {
            return WarpRotateResult(
                ok = false,
                message = "VPN consent is required for a fresh WARP identity; allow WARP VPN in Settings > Engine & recovery",
                failure = WarpFailure.CONSENT,
            )
        }
        val previousMode = currentMode()
        val oldIdentity = warp.identity
        val keys = try {
            WarpKeyGen.newKeypair()
        } catch (t: Throwable) {
            return WarpRotateResult(
                ok = false,
                message = "could not generate WARP key: ${t.message}",
                failure = WarpFailure.KEYGEN,
            )
        }
        val reg = try {
            CloudflareRegister.register(keys.pubHex, directClient)
        } catch (t: Throwable) {
            return WarpRotateResult(
                ok = false,
                message = "WARP register failed: ${t.message}",
                failure = WarpFailure.REGISTER,
            )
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
            return WarpRotateResult(
                ok = false,
                message = "could not switch lane to warp mode",
                failure = WarpFailure.MODE,
            )
        }
        if (!warp.bringUp(identity)) {
            rollback(restoreTunnel = previousMode == null || previousMode.mode == EgressMode.MODE_WARP)
            return WarpRotateResult(
                ok = false,
                message = "WireGuard tunnel did not come up",
                failure = WarpFailure.TUNNEL,
            )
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
            return WarpRotateResult(
                ok = false,
                message = "fresh WARP identity did not prove a new exit",
                failure = WarpFailure.PROOF,
            )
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
