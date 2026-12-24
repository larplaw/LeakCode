package dev.leakcode.core.egress

import dev.leakcode.core.rotator.Egress

/** Outcome of one fresh-WARP rotation attempt. */
data class WarpRotateResult(
    val ok: Boolean,
    val ip: String? = null,
    val message: String = "",
)

/**
 * Android-side bridge used by [dev.leakcode.core.rotator.LaneRotator].
 * Everything Termux, Shizuku-free, VPN, or file-system specific lives behind
 * this interface so the rotation logic itself stays pure JVM and testable.
 */
interface LaneBridge {
    /** Read `GET /__zapp/status` from the Termux lane, or null when it is down. */
    suspend fun status(): LaneStatus?

    /** Make sure the lane binary is running on 127.0.0.1:41988. */
    suspend fun ensureLane(): Boolean

    /** Write egress_mode.json through Termux; true when the lane accepted it. */
    suspend fun applyMode(mode: EgressMode): Boolean

    /** Optional custom SOCKS/HTTP proxy from settings, if configured. */
    fun customMode(): EgressMode?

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
