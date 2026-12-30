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
    /** Diagnostic sink wired to the opt-in debug log; no-op by default. */
    private val log: (String, String) -> Unit = { _, _ -> },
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
        val started = System.currentTimeMillis()
        log("lane.ensure.start", "port=${TermuxScripts.LANE_PORT}")
        if (status()?.ok == true) {
            log("lane.ensure.result", "ok=true via=already_running elapsedMs=${System.currentTimeMillis() - started}")
            return LaneStartResult.RUNNING
        }
        log("lane.ensure.status", "ok=false elapsedMs=${System.currentTimeMillis() - started}")
        // Prefer the companion lane: it runs under its own UID, so the WARP
        // tunnel can include it without relying on Termux.
        if (!CompanionLane.available(appContext)) {
            log("lane.ensure.companion", "available=false installed=${CompanionLane.installed(appContext)}")
        } else {
            val launchStart = System.currentTimeMillis()
            log("lane.ensure.companion.start", "port=${TermuxScripts.LANE_PORT}")
            val launched = CompanionLane.start(appContext, TermuxScripts.LANE_PORT)
            log("lane.ensure.companion.launched", "ok=$launched elapsedMs=${System.currentTimeMillis() - launchStart}")
            if (launched) {
                val awaitStart = System.currentTimeMillis()
                val up = awaitLane(20, 250)
                log("lane.ensure.companion.await", "ok=$up elapsedMs=${System.currentTimeMillis() - awaitStart}")
                if (up) {
                    log(
                        "lane.ensure.result",
                        "ok=true via=companion elapsedMs=${System.currentTimeMillis() - started}",
                    )
                    return LaneStartResult.RUNNING
                }
            }
        }
        if (!TermuxRelay.installed(appContext)) {
            val message = if (CompanionLane.installed(appContext)) {
                "lane is not reachable: the lane companion is installed but not ready; " +
                    "reinstall LeakCode and its companion, or install Termux, then start the lane in Settings > Engine & recovery."
            } else {
                "lane is not reachable: install the Lane companion or Termux, " +
                    "then start the lane in Settings > Engine & recovery."
            }
            log("lane.ensure.result", "ok=false reason=termux_not_installed elapsedMs=${System.currentTimeMillis() - started}")
            return LaneStartResult.failed(LaneStartFailure.TERMUX_NOT_INSTALLED, message)
        }
        if (!TermuxRelay.permissionGranted(appContext)) {
            log("lane.ensure.result", "ok=false reason=termux_permission elapsedMs=${System.currentTimeMillis() - started}")
            return LaneStartResult.failed(
                LaneStartFailure.TERMUX_PERMISSION,
                "lane is not reachable: allow Termux to run commands in Settings > Engine & recovery, then retry.",
            )
        }
        log("lane.ensure.termux", "installed=true permission=true elapsedMs=${System.currentTimeMillis() - started}")
        val lane = AssetStager.laneBytes(appContext)
        if (lane == null) {
            log("lane.ensure.result", "ok=false reason=payload_missing elapsedMs=${System.currentTimeMillis() - started}")
            return LaneStartResult.failed(
                LaneStartFailure.PAYLOAD,
                "lane is not reachable: the lane binary is missing from this build.",
            )
        }
        log("lane.ensure.asset", "bytes=${lane.size}")
        val payloadStart = System.currentTimeMillis()
        val payload = PayloadServer.start(mapOf("zapp_lane" to lane))
        if (payload == null) {
            log("lane.ensure.result", "ok=false reason=payload_server elapsedMs=${System.currentTimeMillis() - started}")
            return LaneStartResult.failed(
                LaneStartFailure.PAYLOAD,
                "lane is not reachable: could not serve the lane binary to Termux; retry.",
            )
        }
        log("lane.ensure.payload", "port=${payload.port} elapsedMs=${System.currentTimeMillis() - payloadStart}")
        try {
            val script = TermuxScripts.deployScript(
                payloadPort = payload.port,
                lanePort = TermuxScripts.LANE_PORT,
                laneSize = TermuxScripts.LANE_SIZE,
            )
            val runStart = System.currentTimeMillis()
            log("lane.ensure.runScript.start", "chars=${script.length}")
            val accepted = TermuxRelay.runScript(appContext, script)
            log("lane.ensure.runScript.result", "ok=$accepted elapsedMs=${System.currentTimeMillis() - runStart}")
            if (!accepted) {
                log("lane.ensure.result", "ok=false reason=run_script_failed elapsedMs=${System.currentTimeMillis() - started}")
                return LaneStartResult.failed(
                    LaneStartFailure.TERMUX_PERMISSION,
                    "lane is not reachable: Termux did not accept the run command; open Termux once, then retry.",
                )
            }
            val awaitStart = System.currentTimeMillis()
            val up = awaitLane(50, 500)
            log("lane.ensure.termux.await", "ok=$up elapsedMs=${System.currentTimeMillis() - awaitStart}")
            return if (up) {
                log("lane.ensure.result", "ok=true via=termux elapsedMs=${System.currentTimeMillis() - started}")
                LaneStartResult.RUNNING
            } else {
                log("lane.ensure.result", "ok=false reason=start_timeout elapsedMs=${System.currentTimeMillis() - started}")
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
        repeat(rounds) { round ->
            delay(intervalMs)
            val started = System.currentTimeMillis()
            val st = status()
            log(
                "lane.awaitLane.round",
                "round=${round + 1}/$rounds ok=${st?.ok} elapsedMs=${System.currentTimeMillis() - started}",
            )
            if (st?.ok == true) return true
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
        log("lane.applyMode.start", "mode=${wanted.mode} proxy=${wanted.customProxy} scope=${wanted.warpScope}")
        // Non-warp exits must not leak through the WARP tunnel, so take it
        // down before switching the lane away from warp mode.
        if (wanted.mode != EgressMode.MODE_WARP) {
            log("lane.applyMode.warpDown.start", "mode=${wanted.mode}")
            runCatching { warp.bringDown() }
            log("lane.applyMode.warpDown.end", "mode=${wanted.mode}")
        }
        if (CompanionLane.available(appContext)) {
            log("lane.applyMode.companion.start", "mode=${wanted.mode}")
            val applied = CompanionLane.applyMode(appContext, TermuxScripts.LANE_PORT, wanted)
            log("lane.applyMode.companion.apply", "ok=$applied mode=${wanted.mode}")
            if (applied && awaitMode(wanted, 25, 200)) {
                log("lane.applyMode.result", "ok=true via=companion mode=${wanted.mode}")
                return true
            }
        }
        if (!TermuxRelay.permissionGranted(appContext)) {
            log("lane.applyMode.result", "ok=false reason=no_termux_permission mode=${wanted.mode}")
            return false
        }
        log("lane.applyMode.termux.start", "mode=${wanted.mode}")
        if (!TermuxRelay.runScript(appContext, TermuxScripts.modeScript(wanted, TermuxScripts.LANE_PORT))) {
            log("lane.applyMode.result", "ok=false reason=run_script_failed mode=${wanted.mode}")
            return false
        }
        val ok = awaitMode(wanted, 40, 200)
        log("lane.applyMode.result", "ok=$ok via=termux mode=${wanted.mode}")
        return ok
    }

    private suspend fun awaitMode(wanted: EgressMode, rounds: Int, intervalMs: Long): Boolean {
        repeat(rounds) { attempt ->
            if (attempt % 2 == 0) {
                log("lane.awaitMode.poke.start", "mode=${wanted.mode} attempt=${attempt + 1}/$rounds")
                pokeLane()
                log("lane.awaitMode.poke.end", "mode=${wanted.mode} attempt=${attempt + 1}/$rounds")
            }
            delay(intervalMs)
            val st = status()
            val matched = st?.ok == true && matchesMode(st, wanted)
            log(
                "lane.awaitMode.attempt",
                "mode=${wanted.mode} attempt=${attempt + 1}/$rounds ok=${st?.ok} " +
                    "laneMode=${st?.mode ?: "-"} proxy=${st?.customProxy ?: "-"} matched=$matched",
            )
            if (matched) return true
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
        val started = System.currentTimeMillis()
        val result = runCatching {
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
        log(
            "lane.poke",
            "ok=${result.isSuccess} elapsedMs=${System.currentTimeMillis() - started} " +
                "error=${result.exceptionOrNull()?.javaClass?.simpleName ?: "-"}",
        )
    }

    override fun customMode(): EgressMode? = customModes().firstOrNull()

    override fun customModes(): List<EgressMode> = customProvider()
        .filter { it.mode == EgressMode.MODE_CUSTOM && it.customProxy.isNotBlank() }
        .map { it.normalized() }

    override suspend fun rotateWarp(oldIp: String?, probe: suspend () -> Egress?): WarpRotateResult {
        log("warp.rotate.start", "oldIp=${oldIp ?: "-"} consent=${warp.hasConsent()}")
        if (!warp.hasConsent()) {
            log("warp.rotate.consent", "ok=false")
            return WarpRotateResult(
                ok = false,
                message = "VPN consent is required for a fresh WARP identity; allow WARP VPN in Settings > Engine & recovery",
                failure = WarpFailure.CONSENT,
            )
        }
        val previousMode = currentMode()
        val oldIdentity = warp.identity
        log(
            "warp.rotate.identity",
            "previousMode=${previousMode?.mode ?: "-"} oldRegId=${oldIdentity?.regId?.take(8) ?: "-"}",
        )
        val keyStart = System.currentTimeMillis()
        log("warp.keygen.start", "")
        val keys = try {
            WarpKeyGen.newKeypair()
        } catch (t: Throwable) {
            log("warp.keygen.error", "error=${t.javaClass.simpleName}:${t.message}")
            return WarpRotateResult(
                ok = false,
                message = "could not generate WARP key: ${t.message}",
                failure = WarpFailure.KEYGEN,
            )
        }
        log("warp.keygen.end", "elapsedMs=${System.currentTimeMillis() - keyStart}")
        val regStart = System.currentTimeMillis()
        log("warp.register.start", "pubHexLen=${keys.pubHex.length}")
        val reg = try {
            CloudflareRegister.register(keys.pubHex, directClient)
        } catch (t: Throwable) {
            log(
                "warp.register.error",
                "elapsedMs=${System.currentTimeMillis() - regStart} " +
                    "error=${t.javaClass.simpleName}:${t.message}",
            )
            return WarpRotateResult(
                ok = false,
                message = "WARP register failed: ${t.message}",
                failure = WarpFailure.REGISTER,
            )
        }
        log(
            "warp.register.end",
            "elapsedMs=${System.currentTimeMillis() - regStart} regId=${reg.regId.take(8)}",
        )
        val identity = WarpIdentityCodec.from(reg, keys.privHex, System.currentTimeMillis())
        val warpMode = EgressMode(mode = EgressMode.MODE_WARP, warpScope = EgressMode.SCOPE_ISOLATED)

        suspend fun rollback(restoreTunnel: Boolean) {
            log("warp.rollback.start", "restoreTunnel=$restoreTunnel oldIdentity=${oldIdentity != null}")
            if (restoreTunnel && oldIdentity != null) {
                runCatching { warp.bringUp(oldIdentity) }
            } else {
                runCatching { warp.bringDown() }
            }
            previousMode?.let { runCatching { applyMode(it) } }
            runCatching { CloudflareRegister.delete(reg.regId, directClient) }
            log("warp.rollback.end", "restoreTunnel=$restoreTunnel")
        }

        val modeStart = System.currentTimeMillis()
        log("warp.applyMode.start", "")
        if (!applyMode(warpMode)) {
            log("warp.applyMode.end", "ok=false elapsedMs=${System.currentTimeMillis() - modeStart}")
            previousMode?.let { runCatching { applyMode(it) } }
            runCatching { CloudflareRegister.delete(reg.regId, directClient) }
            return WarpRotateResult(
                ok = false,
                message = "could not switch lane to warp mode",
                failure = WarpFailure.MODE,
            )
        }
        log("warp.applyMode.end", "ok=true elapsedMs=${System.currentTimeMillis() - modeStart}")
        val upStart = System.currentTimeMillis()
        log("warp.bringUp.start", "")
        val up = warp.bringUp(identity)
        log("warp.bringUp.end", "ok=$up elapsedMs=${System.currentTimeMillis() - upStart}")
        if (!up) {
            rollback(restoreTunnel = previousMode == null || previousMode.mode == EgressMode.MODE_WARP)
            return WarpRotateResult(
                ok = false,
                message = "WireGuard tunnel did not come up",
                failure = WarpFailure.TUNNEL,
            )
        }
        var proved: String? = null
        val probeDeadline = System.currentTimeMillis() + PROBE_BUDGET_MS
        for (attempt in 0 until 12) {
            val waitStart = System.currentTimeMillis()
            delay(if (attempt == 0) 900 else 600)
            if (System.currentTimeMillis() >= probeDeadline) {
                log("warp.probe.budget_exhausted", "attemptsDone=$attempt/12 oldIp=${oldIp ?: "-"}")
                break
            }
            log("warp.probe.start", "attempt=${attempt + 1}/12 oldIp=${oldIp ?: "-"}")
            val egress = probe()
            log(
                "warp.probe.result",
                "attempt=${attempt + 1}/12 ip=${egress?.ip ?: "-"} " +
                    "elapsedMs=${System.currentTimeMillis() - waitStart}",
            )
            if (egress != null && egress.ip.isNotBlank() && egress.ip != oldIp) {
                proved = egress.ip
                break
            }
        }
        if (proved == null) {
            // Roll back so a failed rotation never strands the lane on a dead tunnel.
            rollback(restoreTunnel = previousMode == null || previousMode.mode == EgressMode.MODE_WARP)
            log("warp.rotate.proof_failed", "oldIp=${oldIp ?: "-"}")
            return WarpRotateResult(
                ok = false,
                message = "fresh WARP identity did not prove a new exit",
                failure = WarpFailure.PROOF,
            )
        }
        warp.saveIdentity(identity.copy(egressIp = proved))
        if (oldIdentity != null && oldIdentity.regId != reg.regId) {
            Log.d(TAG, "retiring old WARP identity ${oldIdentity.regId.take(8)}")
            val delStart = System.currentTimeMillis()
            log("warp.retire.start", "oldRegId=${oldIdentity.regId.take(8)}")
            runCatching { CloudflareRegister.delete(oldIdentity.regId, directClient) }
            log("warp.retire.end", "elapsedMs=${System.currentTimeMillis() - delStart}")
        }
        log("warp.rotate.success", "ip=$proved regId=${reg.regId.take(8)}")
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

        /** Wall-clock cap for the probe phase; fast failures still get all 12 attempts. */
        private const val PROBE_BUDGET_MS = 10_000L
    }
}
