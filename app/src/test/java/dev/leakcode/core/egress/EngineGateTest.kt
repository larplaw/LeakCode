package dev.leakcode.core.egress

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineGateTest {
    @Test
    fun needsVpnOnlyForActiveWarpRotation() {
        assertTrue(EngineGate.needsVpn(true, true, EgressMode.MODE_WARP))
        assertFalse(EngineGate.needsVpn(true, true, EgressMode.MODE_TOR))
        assertFalse(EngineGate.needsVpn(true, false, EgressMode.MODE_WARP))
        assertFalse(EngineGate.needsVpn(false, true, EgressMode.MODE_WARP))
    }

    @Test
    fun engineReadyRequiresLanePairingAndLaneStatus() {
        assertTrue(ready())
        assertFalse(ready(termuxInstalled = false))
        assertFalse(ready(termuxPermission = false))
        assertFalse(ready(laneOk = false))
    }

    @Test
    fun engineReadyDoesNotRequireShizukuOrProtect() {
        // Shizuku and Protect are intentionally absent from the engine gate:
        // chat always works without them and they stay best-effort.
        assertTrue(ready())
    }

    @Test
    fun vpnConsentRequiredOnlyWhenNeeded() {
        assertFalse(ready(vpnConsent = false, needsVpn = true))
        assertTrue(ready(vpnConsent = false, needsVpn = false))
        assertTrue(ready(vpnConsent = true, needsVpn = true))
    }

    @Test
    fun `companion lane can replace termux pairing`() {
        val companion = EngineGate.engineReady(
            termuxInstalled = false,
            termuxPermission = false,
            laneOk = true,
            vpnConsent = true,
            needsVpn = true,
            companionAvailable = true,
        )
        assertTrue(companion)
        assertFalse(
            EngineGate.engineReady(
                termuxInstalled = false,
                termuxPermission = false,
                laneOk = false,
                vpnConsent = true,
                needsVpn = true,
                companionAvailable = true,
            ),
        )
        assertFalse(
            EngineGate.engineReady(
                termuxInstalled = false,
                termuxPermission = false,
                laneOk = true,
                vpnConsent = true,
                needsVpn = true,
                companionAvailable = false,
            ),
        )
    }

    private fun ready(
        termuxInstalled: Boolean = true,
        termuxPermission: Boolean = true,
        laneOk: Boolean = true,
        vpnConsent: Boolean = true,
        needsVpn: Boolean = true,
        companionAvailable: Boolean = false,
    ): Boolean = EngineGate.engineReady(
        termuxInstalled = termuxInstalled,
        termuxPermission = termuxPermission,
        laneOk = laneOk,
        vpnConsent = vpnConsent,
        needsVpn = needsVpn,
        companionAvailable = companionAvailable,
    )
}
