package dev.leakcode.core.egress

import dev.leakcode.core.rotator.Egress

/** Why a fresh-WARP attempt failed. */
enum class WarpFailure { CONSENT, KEYGEN, REGISTER, MODE, TUNNEL, PROOF }

/** Outcome of one fresh-WARP rotation attempt. */
data class WarpRotateResult(
    val ok: Boolean,
    val ip: String? = null,
    val message: String = "",
    val failure: WarpFailure? = null,
)

/** Why the lane could not be started. */
enum class LaneStartFailure {
    NONE,
    COMPANION_UNAVAILABLE,
    TERMUX_NOT_INSTALLED,
    TERMUX_PERMISSION,
    PAYLOAD,
    START_TIMEOUT,
    UNKNOWN,
}

/** Result of ensuring the lane process is running, with an actionable message on failure. */
data class LaneStartResult(
    val ok: Boolean,
    val failure: LaneStartFailure = if (ok) LaneStartFailure.NONE else LaneStartFailure.UNKNOWN,
    val message: String = "",
) {
    companion object {
        val RUNNING = LaneStartResult(true)
        fun failed(failure: LaneStartFailure, message: String) = LaneStartResult(false, failure, message)
    }
}

/**
 * Android-side bridge used by [dev.leakcode.core.rotator.LaneRotator].
 * Everything Termux, Shizuku-free, VPN, or file-system specific lives behind
 * this interface so the rotation logic itself stays pure JVM and testable.
 */
interface LaneBridge {
    /** Read `GET /__zapp/status` from the Termux lane, or null when it is down. */
    suspend fun status(): LaneStatus?

    /** Make sure the lane binary is running on 127.0.0.1:41988. */
    suspend fun ensureLane(): LaneStartResult

    /** Write egress_mode.json through Termux; true when the lane accepted it. */
    suspend fun applyMode(mode: EgressMode): Boolean

    /** Optional custom SOCKS/HTTP proxy from settings, if configured. */
    fun customMode(): EgressMode?

    /**
     * Every configured custom proxy, in order. The lane accepts one proxy per
     * egress_mode.json write, so the rotator cycles this list round-robin.
     */
    fun customModes(): List<EgressMode> = listOfNotNull(customMode())

    /**
     * Register a fresh Cloudflare WARP identity, bring up the WireGuard tunnel
     * (Termux included), write warp mode, then call [probe] until it reports a
     * new exit. On success the new identity is persisted and the old one is
     * retired; on failure the previous tunnel is restored.
     */
    suspend fun rotateWarp(oldIp: String?, probe: suspend () -> Egress?): WarpRotateResult

    /** Delete lane pause/fallback flags in Termux. */
    suspend fun clearLockout()
}
