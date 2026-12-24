package dev.leakcode.core.egress

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EgressModelsTest {

    @Test fun `egress mode normalizes and round-trips all four modes`() {
        val custom = EgressMode(
            mode = " CUSTOM ",
            warpScope = "TUN",
            customProxy = " 10.0.0.1:1080 ",
            customType = "HTTP",
        ).normalized()
        assertEquals(EgressMode.MODE_CUSTOM, custom.mode)
        assertEquals(EgressMode.SCOPE_TUN, custom.warpScope)
        assertEquals("10.0.0.1:1080", custom.customProxy)
        assertEquals(EgressMode.TYPE_HTTP, custom.customType)

        val encoded = EgressMode.encode(custom)
        assertTrue(encoded.contains("\"mode\":\"custom\""))
        assertTrue(encoded.contains("\"warp_scope\":\"tun\""))
        assertTrue(encoded.contains("\"custom_proxy\":\"10.0.0.1:1080\""))
        assertTrue(encoded.contains("\"custom_type\":\"http\""))
        assertEquals(custom, EgressMode.decode(encoded))

        for (mode in listOf("warp", "tor", "custom", "clean")) {
            assertEquals(mode, EgressMode(mode = mode).normalized().mode)
        }
        assertEquals(EgressMode.MODE_WARP, EgressMode(mode = "bogus").normalized().mode)
        assertEquals(EgressMode.SCOPE_ISOLATED, EgressMode(warpScope = "global").normalized().warpScope)
        assertEquals(EgressMode.TYPE_SOCKS5, EgressMode(customType = "socks4").normalized().customType)
    }

    @Test fun `egress mode decode tolerates defaults and rejects garbage`() {
        val minimal = EgressMode.decode("""{"mode":"tor"}""")
        assertNotNull(minimal)
        assertEquals(EgressMode.MODE_TOR, minimal.mode)
        assertEquals(EgressMode.SCOPE_ISOLATED, minimal.warpScope)
        assertEquals(EgressMode.TYPE_SOCKS5, minimal.customType)

        val bogus = EgressMode.decode("""{"mode":"nope","warp_scope":"nope"}""")
        assertNotNull(bogus)
        assertEquals(EgressMode.MODE_WARP, bogus.mode)
        assertEquals(EgressMode.SCOPE_ISOLATED, bogus.warpScope)
        assertNull(EgressMode.decode("not json"))
        assertNull(EgressMode.decode(""))
    }

    @Test fun `lane status parses the live status document`() {
        val status = LaneStatusParser.parse(
            """
            {
              "ok": true,
              "edge": "app",
              "mode": "custom",
              "warp_scope": "isolated",
              "custom_proxy": "127.0.0.1:9",
              "custom_type": "socks5",
              "strict": false,
              "active_tunnels": 9,
              "stream_resets_5m": 3,
              "errors_5m": 0,
              "fallbacks_5m": 5,
              "last_error": "carried bytes then Broken pipe",
              "future_field": 42
            }
            """.trimIndent(),
        )
        assertNotNull(status)
        assertTrue(status.ok)
        assertEquals("app", status.edge)
        assertEquals("custom", status.mode)
        assertEquals("isolated", status.warpScope)
        assertEquals("127.0.0.1:9", status.customProxy)
        assertEquals("socks5", status.customType)
        assertEquals(9, status.activeTunnels)
        assertEquals(3, status.streamResets5m)
        assertEquals(0, status.errors5m)
        assertEquals(5, status.fallbacks5m)
        assertEquals("carried bytes then Broken pipe", status.lastError)
        assertFalse(status.strict)

        assertNull(LaneStatusParser.parse("upstream error"))
        val error = LaneStatusParser.parse("""{"ok":false,"error":"listening"}""")
        assertNotNull(error)
        assertFalse(error.ok)
        assertEquals("listening", error.error)
    }

    @Test fun `termux relay command wraps scripts in base64`() {
        val script = "echo 'hello world'\nls \$HOME\n"
        val command = TermuxScripts.relayCommand(script)
        assertTrue(command.startsWith("echo "))
        assertTrue(command.endsWith(" | base64 -d | sh"))

        val payload = command.removePrefix("echo ").removeSuffix(" | base64 -d | sh")
        val decoded = java.util.Base64.getDecoder().decode(payload).toString(Charsets.UTF_8)
        assertEquals(script, decoded)
    }

    @Test fun `termux scripts carry the lane setup and mode contract`() {
        val deploy = TermuxScripts.deployScript(payloadPort = 12345)
        assertTrue(deploy.contains("http://127.0.0.1:12345/zapp_lane"))
        assertTrue(deploy.contains(TermuxScripts.LANE_SIZE.toString()))
        assertTrue(deploy.contains("chmod 700"))
        assertTrue(deploy.contains("pkill -f zapp_lane"))
        assertTrue(deploy.contains("setsid"))

        val mode = TermuxScripts.modeScript(
            EgressMode(
                mode = EgressMode.MODE_CUSTOM,
                warpScope = EgressMode.SCOPE_ISOLATED,
                customProxy = "10.1.2.3:9050",
                customType = EgressMode.TYPE_HTTP,
            ),
        )
        assertTrue(mode.contains(".zapp/lane/egress_mode.json"))
        assertTrue(mode.contains("\"custom_proxy\":\"10.1.2.3:9050\""))
        assertTrue(mode.contains("lane: custom/isolated"))

        val enable = TermuxScripts.enableExternalAppsScript()
        assertTrue(enable.contains("allow-external-apps=true"))
        assertTrue(enable.contains("termux-reload-settings"))

        val clear = TermuxScripts.clearLockoutScript()
        assertTrue(clear.contains("keeper.pause"))
        assertTrue(clear.contains("fallback.flag"))

        val restart = TermuxScripts.forceRestartScript()
        assertTrue(restart.contains("pkill -f zapp_lane"))
        assertTrue(restart.contains("up.sh"))
    }
}
