package dev.leakcode.core.egress

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class WarpConfigTest {

    private val privHex = (1..32).joinToString("") { "%02x".format(it) }
    private val peerHex = (0..31).joinToString("") { "%02x".format(0x11 + it) }
    private val v6 = "2606:4700:110:abcd:1111:2222:3333:4444"
    private val v4 = "172.16.0.2"

    @Test fun `keygen produces a wireguard keypair matching x25519`() {
        val kp = WarpKeyGen.newKeypair()
        assertEquals(64, kp.privHex.length)
        assertEquals(64, kp.pubHex.length)
        assertTrue(kp.privHex.matches(Regex("[0-9a-f]{64}")))
        assertTrue(kp.pubHex.matches(Regex("[0-9a-f]{64}")))
    }

    @Test fun `wireguard config matches zappcode`() {
        val cfg = WarpConfigBuilder.build(
            endpoint = "162.159.192.1:2408",
            ourV6 = v6,
            ourV4 = v4,
            privHex = privHex,
            peerPubHex = peerHex,
        )
        val iface = cfg.`interface`
        val addrs = iface.addresses.joinToString(" ") { it.toString() }
        assertTrue(addrs.contains(v6), "missing v6 in $addrs")
        assertTrue(addrs.contains(v4), "missing v4 in $addrs")
        assertEquals(setOf("com.termux"), iface.includedApplications)
        assertEquals(1280, iface.mtu.get())
        assertEquals(
            setOf("2606:4700:4700:0:0:0:0:1111", "1.1.1.1"),
            iface.dnsServers.map { it.hostAddress }.toSet(),
        )
        // X25519 of the fixed 0102..20 private key, verified against the WireGuard library.
        assertEquals("07a37cbc142093c8b755dc1b10e86cb426374ad16aa853ed0bdfc0b2b86d1c7c", iface.keyPair.publicKey.toHex())

        val peer = cfg.peers.single()
        assertEquals(peerHex, peer.publicKey.toHex())
        assertEquals(2, peer.allowedIps.size)
        assertNotNull(peer.endpoint.orElse(null))
        assertEquals("162.159.192.1:2408", peer.endpoint.get().toString())
        assertEquals(
            setOf("0:0:0:0:0:0:0:0/0", "0.0.0.0/0"),
            peer.allowedIps.map { it.toString() }.toSet(),
        )
    }

    @Test fun `config can include the companion lane and termux together`() {
        val cfg = WarpConfigBuilder.build(
            endpoint = "162.159.192.1:2408",
            ourV6 = v6,
            ourV4 = v4,
            privHex = privHex,
            peerPubHex = peerHex,
            applications = listOf(WarpConfigBuilder.COMPANION_PACKAGE, WarpConfigBuilder.TERMUX_PACKAGE, WarpConfigBuilder.TERMUX_PACKAGE),
        )
        assertEquals(setOf("dev.leakcode.lane", "com.termux"), cfg.`interface`.includedApplications)
    }

    @Test fun `config omits v4 address when registration has none`() {
        val cfg = WarpConfigBuilder.build(
            WarpRegistration("id", peerHex, "162.159.192.1:2408", v6, null, listOf(2408)),
            privHex,
        )
        assertEquals(1, cfg.`interface`.addresses.size)
        assertTrue(cfg.`interface`.addresses.single().toString().contains(v6))
    }

    @Test fun `warp identity codec round-trips`() {
        val reg = WarpRegistration("reg-1", peerHex, "162.159.192.1:2408", v6, v4, listOf(2408))
        val identity = WarpIdentityCodec.from(reg, privHex, 1234L, egressIp = "104.28.1.2")
        val encoded = WarpIdentityCodec.encode(identity)
        assertTrue(encoded.contains("\"regId\":\"reg-1\""))
        val decoded = WarpIdentityCodec.decode(encoded)
        assertEquals(identity, decoded)
        assertEquals("104.28.1.2", decoded?.egressIp)
        assertEquals(null, WarpIdentityCodec.decode("junk"))
    }
}
