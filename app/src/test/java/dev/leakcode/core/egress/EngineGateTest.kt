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

    private fun ready(
        termuxInstalled: Boolean = true,
        termuxPermission: Boolean = true,
        laneOk: Boolean = true,
        shizukuReady: Boolean = true,
        protectApplied: Boolean = true,
        vpnConsent: Boolean = true,
        needsVpn: Boolean = true,
    ): Boolean = EngineGate.engineReady(
        termuxInstalled = termuxInstalled,
        termuxPermission = termuxPermission,
        laneOk = laneOk,
        shizukuReady = shizukuReady,
        protectApplied = protectApplied,
        vpnConsent = vpnConsent,
        needsVpn = needsVpn,
    )
}
