package dev.leakcode.core.egress

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.VpnService
import android.util.Log
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger

/** A named WireGuard tunnel; GoBackend keys the running state by this object. */
private class NamedTunnel(private val tunnelName: String) : Tunnel {
    override fun getName(): String = tunnelName
    override fun onStateChange(state: Tunnel.State) = Unit
}

/**
 * Owns the app's WireGuard WARP tunnel through WireGuard's GoBackend. The
 * tunnel config includes only the lane UID(s): the same-signature companion
 * package when installed, and Termux as the embedded fallback. LeakCode's own
 * sockets stay direct (Android always excludes the VPN app's uid from its own
 * tun).
 */
class WarpController(context: Context) {
    private val appContext = context.applicationContext
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val backend: GoBackend by lazy { GoBackend(appContext) }
    private val seq = AtomicInteger(0)

    @Volatile
    private var activeTunnel: Tunnel? = null

    @Volatile
    var identity: WarpIdentity? = loadIdentity()
        private set

    private fun loadIdentity(): WarpIdentity? =
        prefs.getString(KEY_IDENTITY, null)?.let { WarpIdentityCodec.decode(it) }

    fun saveIdentity(next: WarpIdentity) {
        identity = next
        prefs.edit().putString(KEY_IDENTITY, WarpIdentityCodec.encode(next)).apply()
    }

    fun clearIdentity() {
        identity = null
        prefs.edit().remove(KEY_IDENTITY).apply()
    }

    /** VpnService.prepare returns null once the user has granted VPN consent. */
    fun hasConsent(): Boolean = runCatching { VpnService.prepare(appContext) == null }.getOrDefault(false)

    fun consentIntent(): Intent? = runCatching { VpnService.prepare(appContext) }.getOrNull()

    fun isUp(): Boolean = activeTunnel != null

    /** Companion lane UID when installed, plus installed Termux for the fallback. */
    private fun laneApplications(): List<String> = buildList {
        if (CompanionLane.installed(appContext)) add(CompanionLane.PACKAGE)
        if (TermuxRelay.installed(appContext)) add(WarpConfigBuilder.TERMUX_PACKAGE)
        if (isEmpty()) add(WarpConfigBuilder.TERMUX_PACKAGE)
    }

    /** Brings up [next], replacing any active tunnel. Returns true when WireGuard reports UP. */
    suspend fun bringUp(next: WarpIdentity): Boolean = withContext(Dispatchers.IO) {
        val config = try {
            WarpConfigBuilder.build(next, laneApplications())
        } catch (t: Throwable) {
            Log.w(TAG, "WARP config build failed: $t")
            return@withContext false
        }
        val tunnel = NamedTunnel("leakwarp" + seq.incrementAndGet())
        val previous = activeTunnel
        activeTunnel = tunnel
        if (previous != null) {
            runCatching { backend.setState(previous, Tunnel.State.DOWN, null) }
        }
        try {
            val state = backend.setState(tunnel, Tunnel.State.UP, config)
            if (state != Tunnel.State.UP) {
                Log.w(TAG, "WARP tunnel state $state")
                activeTunnel = null
                return@withContext false
            }
            true
        } catch (t: Throwable) {
            Log.w(TAG, "WARP tunnel UP failed: ${t.javaClass.simpleName}: ${t.message}")
            activeTunnel = null
            false
        }
    }

    suspend fun bringDown() = withContext(Dispatchers.IO) {
        val tunnel = activeTunnel
        activeTunnel = null
        if (tunnel != null) runCatching { backend.setState(tunnel, Tunnel.State.DOWN, null) }
    }

    companion object {
        private const val TAG = "LeakCode"
        private const val PREFS_NAME = "leakcode_warp"
        private const val KEY_IDENTITY = "warp_identity"
    }
}
