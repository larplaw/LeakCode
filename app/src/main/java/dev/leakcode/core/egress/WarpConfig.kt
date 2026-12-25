package dev.leakcode.core.egress

import com.wireguard.config.Config
import com.wireguard.config.InetEndpoint
import com.wireguard.config.InetNetwork
import com.wireguard.config.Interface
import com.wireguard.config.Peer
import com.wireguard.crypto.Key
import com.wireguard.crypto.KeyPair
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.net.InetAddress
import java.security.SecureRandom
import java.util.Locale

data class WarpKeypair(val privHex: String, val pubHex: String)

object WarpKeyGen {
    /** 32 random bytes -> WireGuard key pair. Matches ZappCode's KeyGen. */
    fun newKeypair(): WarpKeypair {
        val priv = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val kp = KeyPair(Key.fromBytes(priv))
        return WarpKeypair(
            privHex = kp.privateKey.toHex().lowercase(Locale.ROOT),
            pubHex = kp.publicKey.toHex().lowercase(Locale.ROOT),
        )
    }
}

/** Persisted WARP identity plus its last proven egress. */
@Serializable
data class WarpIdentity(
    val regId: String,
    val privHex: String,
    val peerPubHex: String,
    val endpoint: String,
    val v6: String,
    val v4: String? = null,
    val ports: List<Int> = emptyList(),
    val egressIp: String? = null,
    val createdAtMs: Long = 0L,
)

object WarpIdentityCodec {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun encode(identity: WarpIdentity): String = json.encodeToString(identity)
    fun decode(text: String): WarpIdentity? = runCatching { json.decodeFromString<WarpIdentity>(text) }.getOrNull()

    fun from(reg: WarpRegistration, privHex: String, nowMs: Long, egressIp: String? = null): WarpIdentity =
        WarpIdentity(
            regId = reg.regId,
            privHex = privHex,
            peerPubHex = reg.peerPubHex,
            endpoint = reg.endpoint,
            v6 = reg.ourV6,
            v4 = reg.ourV4,
            ports = reg.ports,
            egressIp = egressIp,
            createdAtMs = nowMs,
        )
}

/** Builds the WireGuard config that routes only the installed lane UID(s) through fresh WARP. */
object WarpConfigBuilder {
    const val MTU = 1280
    const val DNS_V6 = "2606:4700:4700::1111"
    const val DNS_V4 = "1.1.1.1"
    const val TERMUX_PACKAGE = "com.termux"
    const val COMPANION_PACKAGE = "dev.leakcode.lane"

    fun build(
        identity: WarpIdentity,
        applications: List<String> = listOf(TERMUX_PACKAGE),
    ): Config = build(
        endpoint = identity.endpoint,
        ourV6 = identity.v6,
        ourV4 = identity.v4,
        privHex = identity.privHex,
        peerPubHex = identity.peerPubHex,
        applications = applications,
    )

    fun build(
        reg: WarpRegistration,
        privHex: String,
        applications: List<String> = listOf(TERMUX_PACKAGE),
    ): Config = build(
        endpoint = reg.endpoint,
        ourV6 = reg.ourV6,
        ourV4 = reg.ourV4,
        privHex = privHex,
        peerPubHex = reg.peerPubHex,
        applications = applications,
    )

    fun build(
        endpoint: String,
        ourV6: String,
        ourV4: String?,
        privHex: String,
        peerPubHex: String,
        applications: List<String> = listOf(TERMUX_PACKAGE),
    ): Config {
        val ifaceBuilder = Interface.Builder()
            .addAddress(InetNetwork.parse(cidr(ourV6, 128)))
            .addDnsServer(InetAddress.getByName(DNS_V6))
            .addDnsServer(InetAddress.getByName(DNS_V4))
            .setKeyPair(KeyPair(Key.fromBytes(CloudflareRegister.hexToBytes(privHex))))
            .setMtu(MTU)
        for (pkg in applications.distinct()) {
            ifaceBuilder.includeApplication(pkg)
        }
        if (!ourV4.isNullOrBlank()) {
            ifaceBuilder.addAddress(InetNetwork.parse(cidr(ourV4, 32)))
        }
        val iface = ifaceBuilder.build()

        val peer = Peer.Builder()
            .addAllowedIp(InetNetwork.parse("::/0"))
            .addAllowedIp(InetNetwork.parse("0.0.0.0/0"))
            .setEndpoint(InetEndpoint.parse(endpoint))
            .setPublicKey(Key.fromBytes(CloudflareRegister.hexToBytes(peerPubHex)))
            .build()

        return Config.Builder().setInterface(iface).addPeer(peer).build()
    }

    private fun cidr(address: String, defaultPrefix: Int): String {
        val clean = address.trim()
        return if (clean.contains('/')) clean else "$clean/$defaultPrefix"
    }
}
