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
    fun engineReadyRequiresBothPairingsAndLane() {
        assertTrue(ready())
        assertFalse(ready(termuxInstalled = false))
        assertFalse(ready(termuxPermission = false))
        assertFalse(ready(laneOk = false))
        assertFalse(ready(shizukuReady = false))
        assertFalse(ready(protectApplied = false))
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
            shizukuReady = true,
            protectApplied = true,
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
                shizukuReady = true,
                protectApplied = true,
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
                shizukuReady = true,
                protectApplied = true,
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
        shizukuReady: Boolean = true,
        protectApplied: Boolean = true,
        vpnConsent: Boolean = true,
        needsVpn: Boolean = true,
        companionAvailable: Boolean = false,
    ): Boolean = EngineGate.engineReady(
        termuxInstalled = termuxInstalled,
        termuxPermission = termuxPermission,
        laneOk = laneOk,
        shizukuReady = shizukuReady,
        protectApplied = protectApplied,
        vpnConsent = vpnConsent,
        needsVpn = needsVpn,
        companionAvailable = companionAvailable,
    )
}
