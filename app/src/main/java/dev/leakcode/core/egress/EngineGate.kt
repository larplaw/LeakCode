package dev.leakcode.core.egress

/**
 * Pure engine status logic. Chat and provider calls never wait for the lane:
 * when no lane is paired, turns use the direct route. The lane pairing is
 * optional and can be started later from setup or Settings. Shizuku Protect is
 * best-effort and never part of this gate. WARP VPN consent is required only
 * while WARP rotation is enabled.
 */
object EngineGate {
    fun needsVpn(master: Boolean, rotateOnLimit: Boolean, egressMode: String): Boolean =
        master && rotateOnLimit && egressMode.trim().equals(EgressMode.MODE_WARP, ignoreCase = true)

    fun lanePairingReady(
        termuxInstalled: Boolean,
        termuxPermission: Boolean,
        companionAvailable: Boolean,
    ): Boolean = companionAvailable || (termuxInstalled && termuxPermission)

    fun engineReady(
        termuxInstalled: Boolean,
        termuxPermission: Boolean,
        laneOk: Boolean,
        vpnConsent: Boolean,
        needsVpn: Boolean,
        companionAvailable: Boolean = false,
    ): Boolean = lanePairingReady(termuxInstalled, termuxPermission, companionAvailable) &&
        laneOk &&
        (!needsVpn || vpnConsent)
}
