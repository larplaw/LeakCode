package dev.leakcode.core.egress

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CustomProxyPoolTest {

    @Test fun `splits on comma newline and semicolon and preserves order`() {
        val pool = CustomProxyPool.parse(" 10.0.0.1:1080, 10.0.0.2:1080\n10.0.0.3:8080;10.0.0.4:1080 ", "http")
        assertEquals(
            listOf("10.0.0.1:1080", "10.0.0.2:1080", "10.0.0.3:8080", "10.0.0.4:1080"),
            pool.map { it.customProxy },
        )
        assertTrue(pool.all { it.mode == EgressMode.MODE_CUSTOM })
        assertTrue(pool.all { it.warpScope == EgressMode.SCOPE_ISOLATED })
        assertTrue(pool.all { it.customType == EgressMode.TYPE_HTTP })
    }

    @Test fun `drops blanks and duplicates and normalizes type`() {
        val pool = CustomProxyPool.parse(" , 10.0.0.1:1080 ;; 10.0.0.1:1080\n\n10.0.0.2:1080 ", "socks4")
        assertEquals(listOf("10.0.0.1:1080", "10.0.0.2:1080"), pool.map { it.customProxy })
        assertTrue(pool.all { it.customType == EgressMode.TYPE_SOCKS5 })
        assertTrue(CustomProxyPool.parse("  ,;\n ", "http").isEmpty())
    }
}
