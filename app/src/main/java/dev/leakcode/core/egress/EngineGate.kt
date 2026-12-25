package dev.leakcode.core.egress

/**
 * Pure first-run gate logic. LeakCode pairs Termux (embedded install,
 * RUN_COMMAND permission, external-apps property, running lane) and Shizuku
 * (permission, Protect applied) before chat is unlocked, mirroring ZappCode's
 * engine-first onboarding. WARP VPN consent is additionally required only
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
        shizukuReady: Boolean,
        protectApplied: Boolean,
        vpnConsent: Boolean,
        needsVpn: Boolean,
        companionAvailable: Boolean = false,
    ): Boolean = lanePairingReady(termuxInstalled, termuxPermission, companionAvailable) &&
        laneOk &&
        shizukuReady &&
        protectApplied &&
        (!needsVpn || vpnConsent)
}
