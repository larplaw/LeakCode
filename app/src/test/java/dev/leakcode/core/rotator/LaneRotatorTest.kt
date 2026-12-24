package dev.leakcode.core.rotator

import dev.leakcode.core.egress.EgressMode
import dev.leakcode.core.egress.LaneBridge
import dev.leakcode.core.egress.LaneStatus
import dev.leakcode.core.egress.WarpRotateResult
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import java.net.InetAddress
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
        var laneUp: Boolean = true
        var custom: EgressMode? = null
        var warpOk: Boolean = true
        val applied = mutableListOf<String>()
        var cleared = 0

        override suspend fun status(): LaneStatus = LaneStatus(ok = laneUp, mode = mode)
        override suspend fun ensureLane(): Boolean = laneUp
        override suspend fun applyMode(mode: EgressMode): Boolean {
            applied += mode.mode
            this.mode = mode.mode
            return true
        }
        override fun customMode(): EgressMode? = custom
        override suspend fun rotateWarp(oldIp: String?, probe: suspend () -> Egress?): WarpRotateResult {
            if (!warpOk) return WarpRotateResult(false, message = "warp rejected")
            mode = "warp"
            val egress = probe() ?: return WarpRotateResult(false, message = "no probe")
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
        assertTrue(bridge.applied.isEmpty())
        assertEquals(RouteKind.DIRECT, rotator.route.kind)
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
}
