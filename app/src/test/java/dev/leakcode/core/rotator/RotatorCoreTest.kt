package dev.leakcode.core.rotator

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RotatorCoreTest {

    // ---- trace parsing ----

    @Test fun `trace parses ip warp colo`() {
        val e = TraceParser.parse(
            """
            fl=123f
            h=www.cloudflare.com
            ip=2606:4700:110:abcd:1111:2222:3333:4444
            warp=on
            colo=MNL
            """.trimIndent(),
        )
        assertNotNull(e)
        assertEquals("2606:4700:110:abcd:1111:2222:3333:4444", e.ip)
        assertTrue(e.warp)
        assertEquals("MNL", e.colo)
        assertEquals("2606:4700:110:abcd", e.bucket)
        assertEquals("2606:4700:110", e.family)
    }

    @Test fun `trace without ip returns null`() {
        assertNull(TraceParser.parse("warp=off\ncolo=SIN"))
    }

    // ---- bucket and family keys ----

    @Test fun `ipv6 compression expands before slicing`() {
        assertEquals("2606:4700:110:0", TraceParser.bucketKey("2606:4700:110::1"))
        assertEquals("2606:4700:110", TraceParser.familyKey("2606:4700:110::1"))
        assertEquals("2a09:bac5:0:0", TraceParser.bucketKey("2A09:BAC5::1:0:0:1"))
    }

    @Test fun `ipv4 keys use 24 and 16`() {
        assertEquals("104.28.220.0/24", TraceParser.bucketKey("104.28.220.31"))
        assertEquals("104.28.0.0/16", TraceParser.familyKey("104.28.220.31"))
    }

    // ---- proxy list normalisation ----

    @Test fun `normalize accepts bare and scheme forms and strips auth`() {
        assertEquals("http://1.2.3.4:8080", ProxyFeed.normalize("1.2.3.4:8080"))
        assertEquals("http://1.2.3.4:8080", ProxyFeed.normalize("http://user:pass@1.2.3.4:8080/"))
        assertEquals("http://1.2.3.4:8080", ProxyFeed.normalize("HTTP://1.2.3.4:8080"))
        assertNull(ProxyFeed.normalize("socks5://1.2.3.4:1080"))
        assertNull(ProxyFeed.normalize("1.2.3.4"))
        assertNull(ProxyFeed.normalize("1.2.3.4:0"))
        assertNull(ProxyFeed.normalize(""))
    }

    @Test fun `parse dedupes and honors the cap`() {
        val text = "1.1.1.1:80\nhttp://1.1.1.1:80\n2.2.2.2:80\nbad\n3.3.3.3:81\n"
        assertEquals(listOf("http://1.1.1.1:80", "http://2.2.2.2:80", "http://3.3.3.3:81"), ProxyFeed.parse(text))
        assertEquals(2, ProxyFeed.parse(text, limit = 2).size)
    }

    // ---- burned set ----

    @Test fun `burned set retires bucket and family`() {
        val set = BurnedSet()
        val now = 1_000_000L
        val spent = Egress("2606:4700:110:aaaa::1", true, "MNL", "2606:4700:110:aaaa", "2606:4700:110")
        set.burn(spent, now)

        val sameBucket = Egress("2606:4700:110:aaaa::2", true, "MNL", "2606:4700:110:aaaa", "2606:4700:110")
        val sameFamily = Egress("2606:4700:110:bbbb::1", true, "MNL", "2606:4700:110:bbbb", "2606:4700:110")
        val fresh = Egress("2606:4700:120:cccc::1", true, "SIN", "2606:4700:120:cccc", "2606:4700:120")

        assertTrue(set.isBurned(sameBucket, now))
        assertTrue(set.isBurned(sameFamily, now))
        assertFalse(set.isBurned(fresh, now))
        assertEquals(1, set.size(now))
        assertFalse(set.isBurned(fresh, now + 86_400_001L))
        assertEquals(0, set.size(now + 86_400_001L))
    }

    @Test fun `burned set is capped at max`() {
        val set = BurnedSet(max = 2)
        val now = 1_000L
        for (i in 1..4) {
            set.burn(Egress("1.2.$i.1", false, null, "1.2.$i.0/24", "1.2.0.0/16"), now + i)
        }
        assertEquals(2, set.size(now + 10))
    }
}
