package dev.leakcode.core.rotator

import dev.leakcode.core.egress.EgressMode
import dev.leakcode.core.egress.LaneBridge
import dev.leakcode.core.egress.LaneStartFailure
import dev.leakcode.core.egress.LaneStartResult
import dev.leakcode.core.egress.LaneStatus
import dev.leakcode.core.egress.WarpFailure
import dev.leakcode.core.egress.WarpRotateResult
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import java.net.InetAddress
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class LaneRotatorTest {

    private lateinit var server: MockWebServer
    private lateinit var traceUrl: String

    private class FakeBridge : LaneBridge {
        var mode: String = "old"
        var customProxy: String = ""
        var laneUp: Boolean = true
        var laneStartFailure: LaneStartFailure = LaneStartFailure.TERMUX_NOT_INSTALLED
        var laneStartMessage: String =
            "lane is not reachable: install the Lane companion or Termux, then start the lane in Settings > Engine & recovery."
        var custom: EgressMode? = null
        var customPool: List<EgressMode> = emptyList()
        var warpOk: Boolean = true
        var warpFailure: WarpFailure? = null
        var warpMessage: String? = null
        val applied = mutableListOf<String>()
        val appliedProxies = mutableListOf<String>()
        var cleared = 0

        override suspend fun status(): LaneStatus = LaneStatus(ok = laneUp, mode = mode)
        override suspend fun ensureLane(): LaneStartResult =
            if (laneUp) LaneStartResult.RUNNING
            else LaneStartResult.failed(laneStartFailure, laneStartMessage)

        override suspend fun applyMode(mode: EgressMode): Boolean {
            applied += mode.mode
            this.mode = mode.mode
            if (mode.mode == EgressMode.MODE_CUSTOM) {
                customProxy = mode.customProxy
                appliedProxies += mode.customProxy
            }
            return true
        }

        override fun customMode(): EgressMode? = custom
        override fun customModes(): List<EgressMode> = customPool.ifEmpty { listOfNotNull(custom) }

        override suspend fun rotateWarp(oldIp: String?, probe: suspend () -> Egress?): WarpRotateResult {
            if (!warpOk) {
                return WarpRotateResult(
                    ok = false,
                    message = warpMessage ?: "warp rejected",
                    failure = warpFailure,
                )
            }
            mode = "warp"
            val egress = probe() ?: return WarpRotateResult(false, message = "no probe", failure = WarpFailure.PROOF)
            return WarpRotateResult(true, ip = egress.ip, message = "fresh WARP $egress.ip")
        }

        override suspend fun clearLockout() {
            cleared++
        }
    }

    @BeforeTest
    fun setUp() {
        server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        traceUrl = "http://trace.test/cdn-cgi/trace"
    }

    @AfterTest
    fun tearDown() {
        server.shutdown()
    }

    private fun installDispatcher(bridge: FakeBridge, ipForMode: (String) -> String) {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val ip = ipForMode(bridge.mode)
                return MockResponse()
                    .setResponseCode(200)
                    .setBody("fl=test\nh=trace.test\nip=$ip\nwarp=on\ncolo=MNL\n")
            }
        }
    }

    private fun rotator(bridge: FakeBridge): LaneRotator = LaneRotator(
        base = OkHttpClient(),
        bridge = bridge,
        lanePort = server.port,
        traceUrl = traceUrl,
    )

    @Test fun `fresh warp rotation commits the new exit through the lane proxy`() = runBlocking {
        val bridge = FakeBridge()
        installDispatcher(bridge) { mode ->
            when (mode) {
                "old" -> "104.28.10.1"
                "warp" -> "104.28.20.2"
                else -> "104.28.30.3"
            }
        }
        val rotator = rotator(bridge)
        val result = rotator.rotate()
        assertTrue(result.ok)
        assertEquals("104.28.20.2", result.ip)
        assertEquals("warp", result.proxy)
        assertTrue(bridge.applied.isEmpty(), "warp path should not rewrite a lane mode")
        assertEquals(RouteKind.PROXY, rotator.route.kind)
        assertEquals("104.28.20.2", rotator.route.egress?.ip)
        assertEquals(server.port, rotator.route.proxy?.port)
    }

    @Test fun `warp failure falls through custom tor clean and skips burned exits`() = runBlocking {
        val bridge = FakeBridge().apply {
            warpOk = false
            custom = EgressMode(
                mode = EgressMode.MODE_CUSTOM,
                customProxy = "127.0.0.1:1080",
                customType = EgressMode.TYPE_SOCKS5,
            )
        }
        installDispatcher(bridge) { mode ->
            when (mode) {
                "old" -> "104.28.10.1"
                "custom" -> "104.28.10.1" // same burned address
                "tor" -> "104.29.40.4"
                else -> "104.30.50.5"
            }
        }
        val rotator = rotator(bridge)
        val result = rotator.rotate()
        assertTrue(result.ok)
        assertEquals("104.29.40.4", result.ip)
        assertEquals("lane:tor", result.proxy)
        assertEquals(listOf("custom", "tor"), bridge.applied)
        assertEquals(RouteKind.PROXY, rotator.route.kind)
        assertEquals("104.29.40.4", rotator.route.egress?.ip)
    }

    @Test fun `all burned modes restore direct and report failure`() = runBlocking {
        val bridge = FakeBridge().apply { warpOk = false }
        installDispatcher(bridge) { _ -> "104.28.10.1" }
        val rotator = rotator(bridge)
        val result = rotator.rotate()
        assertFalse(result.ok)
        assertEquals(3, result.tried)
        assertEquals(listOf("tor", "clean"), bridge.applied)
        assertEquals(RotateFailure.NO_CLEAN_EXIT, result.failure)
        assertEquals(RouteKind.DIRECT, rotator.route.kind)
    }

    @Test fun `unreachable lane fails rotation without applying modes`() = runBlocking {
        val bridge = FakeBridge().apply { laneUp = false }
        installDispatcher(bridge) { _ -> "104.28.10.1" }
        val rotator = rotator(bridge)
        val result = rotator.rotate()
        assertFalse(result.ok)
        assertEquals(0, result.tried)
        assertTrue(result.message.contains("lane is not reachable"))
        assertTrue(result.message.contains("Settings > Engine & recovery"))
        assertEquals(RotateFailure.LANE_UNAVAILABLE, result.failure)
        assertTrue(bridge.applied.isEmpty())
        assertEquals(RouteKind.DIRECT, rotator.route.kind)
    }

    @Test fun `missing warp consent stays distinct when later modes also fail`() = runBlocking {
        val consent = "VPN consent is required for a fresh WARP identity; allow WARP VPN in Settings > Engine & recovery"
        val bridge = FakeBridge().apply {
            warpOk = false
            warpFailure = WarpFailure.CONSENT
            warpMessage = consent
        }
        installDispatcher(bridge) { _ -> "104.28.10.1" }
        val rotator = rotator(bridge)
        val result = rotator.rotate()
        assertFalse(result.ok)
        assertEquals(RotateFailure.VPN_CONSENT, result.failure)
        assertTrue(result.message.contains(consent))
        assertTrue(result.message.contains("tor"), "later mode failures must not overwrite the WARP reason")
        assertEquals("Allow WARP VPN in Settings > Engine & recovery, or turn off Fresh WARP identity, then retry.",
            RotationGuidance.action(result.failure))
        assertTrue(RotationGuidance.action(RotateFailure.LANE_UNAVAILABLE) != RotationGuidance.action(RotateFailure.VPN_CONSENT))
    }

    @Test fun `custom proxy pool cycles round-robin across rotations`() = runBlocking {
        val pool = listOf(
            EgressMode(mode = EgressMode.MODE_CUSTOM, customProxy = "10.0.0.1:1080"),
            EgressMode(mode = EgressMode.MODE_CUSTOM, customProxy = "10.0.0.2:1080"),
        )
        val bridge = FakeBridge().apply {
            warpOk = false
            customPool = pool
        }
        installDispatcher(bridge) { mode ->
            when (mode) {
                "custom" -> if (bridge.customProxy == "10.0.0.1:1080") "104.29.1.1" else "104.30.2.2"
                else -> "104.28.10.1"
            }
        }
        val rotator = rotator(bridge)
        val first = rotator.rotate()
        assertTrue(first.ok)
        assertEquals("104.29.1.1", first.ip)
        assertEquals("lane:custom", first.proxy)
        assertEquals(listOf("10.0.0.1:1080"), bridge.appliedProxies)

        val second = rotator.rotate()
        assertTrue(second.ok)
        assertEquals("104.30.2.2", second.ip)
        assertEquals("lane:custom", second.proxy)
        assertEquals(listOf("10.0.0.1:1080", "10.0.0.2:1080"), bridge.appliedProxies)
        assertNotNull(rotator.route.egress)
        Unit
    }

    @Test fun `fresh warp can be disabled and clearBurned lets an exit return`() = runBlocking {
        val bridge = FakeBridge().apply {
            warpOk = false
            custom = EgressMode(mode = EgressMode.MODE_CUSTOM, customProxy = "10.0.0.9:1080")
        }
        installDispatcher(bridge) { mode ->
            when (mode) {
                "old" -> "104.28.10.1"
                "custom" -> "104.29.60.6"
                else -> "104.30.70.7"
            }
        }
        val rotator = rotator(bridge)
        rotator.freshWarpEnabled = false
        val first = rotator.rotate(attempts = 1)
        assertTrue(first.ok)
        assertEquals("104.29.60.6", first.ip)
        assertEquals("lane:custom", first.proxy)
        assertTrue(bridge.applied.contains("custom"))
        assertNotNull(rotator.route.egress)
        rotator.clearBurned()
        rotator.restoreDirect()
        assertEquals(RouteKind.DIRECT, rotator.route.kind)
    }

    @Test fun `silent warp probe is bounded and rotation falls through to a working mode`() = runBlocking {
        val bridge = FakeBridge()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (bridge.mode) {
                "warp" -> MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE)
                "old" -> MockResponse()
                    .setResponseCode(200)
                    .setBody("fl=test\nh=trace.test\nip=104.28.10.1\nwarp=on\ncolo=MNL\n")
                else -> MockResponse()
                    .setResponseCode(200)
                    .setBody("fl=test\nh=trace.test\nip=104.28.30.3\nwarp=on\ncolo=MNL\n")
            }
        }
        val base = OkHttpClient.Builder()
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
        val rotator = LaneRotator(
            base = base,
            bridge = bridge,
            lanePort = server.port,
            traceUrl = traceUrl,
            probeTimeoutMs = 500,
        )
        val started = System.currentTimeMillis()
        val result = rotator.rotate()
        val elapsed = System.currentTimeMillis() - started
        assertTrue(result.ok, "rotation should fall through after the silent probe: ${result.message}")
        assertEquals("lane:tor", result.proxy)
        assertEquals("104.28.30.3", result.ip)
        assertTrue(elapsed < 5_000, "silent warp probe must not block on the base read timeout (took ${elapsed}ms)")
    }
}
