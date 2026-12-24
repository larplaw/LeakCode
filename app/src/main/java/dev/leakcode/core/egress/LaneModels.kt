package dev.leakcode.core.egress

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Base64
import java.util.Locale

/** `$HOME/.zapp/lane/egress_mode.json` - read by the Termux lane per connection. */
@Serializable
data class EgressMode(
    @SerialName("mode") val mode: String = MODE_WARP,
    @SerialName("warp_scope") val warpScope: String = SCOPE_ISOLATED,
    @SerialName("custom_proxy") val customProxy: String = "",
    @SerialName("custom_type") val customType: String = TYPE_SOCKS5,
) {
    fun normalized(): EgressMode = EgressMode(
        mode = mode.trim().lowercase(Locale.ROOT).takeIf { it in MODES } ?: MODE_WARP,
        warpScope = warpScope.trim().lowercase(Locale.ROOT).takeIf { it in SCOPES } ?: SCOPE_ISOLATED,
        customProxy = customProxy.trim(),
        customType = if (customType.trim().equals(TYPE_HTTP, ignoreCase = true)) TYPE_HTTP else TYPE_SOCKS5,
    )

    companion object {
        const val MODE_WARP = "warp"
        const val MODE_TOR = "tor"
        const val MODE_CUSTOM = "custom"
        const val MODE_CLEAN = "clean"
        const val SCOPE_ISOLATED = "isolated"
        const val SCOPE_TUN = "tun"
        const val TYPE_SOCKS5 = "socks5"
        const val TYPE_HTTP = "http"
        val MODES = setOf(MODE_WARP, MODE_TOR, MODE_CUSTOM, MODE_CLEAN)
        val SCOPES = setOf(SCOPE_ISOLATED, SCOPE_TUN)

        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        fun encode(mode: EgressMode): String = json.encodeToString(mode.normalized())
        fun decode(text: String): EgressMode? =
            runCatching { json.decodeFromString<EgressMode>(text).normalized() }.getOrNull()
    }
}

/** Lane status document from `GET http://127.0.0.1:41988/__zapp/status`. */
@Serializable
data class LaneStatus(
    @SerialName("ok") val ok: Boolean = false,
    @SerialName("error") val error: String? = null,
    @SerialName("edge") val edge: String? = null,
    @SerialName("mode") val mode: String? = null,
    @SerialName("warp_scope") val warpScope: String? = null,
    @SerialName("custom_proxy") val customProxy: String? = null,
    @SerialName("custom_type") val customType: String? = null,
    @SerialName("custom_pool_count") val customPoolCount: Int = 0,
    @SerialName("custom_current_node") val customCurrentNode: String? = null,
    @SerialName("strict") val strict: Boolean = false,
    @SerialName("active_tunnels") val activeTunnels: Int = 0,
    @SerialName("stream_resets_5m") val streamResets5m: Int = 0,
    @SerialName("errors_5m") val errors5m: Int = 0,
    @SerialName("fallbacks_5m") val fallbacks5m: Int = 5,
    @SerialName("last_error") val lastError: String? = null,
)

object LaneStatusParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parse(text: String): LaneStatus? =
        runCatching { json.decodeFromString<LaneStatus>(text) }.getOrNull()
}

/**
 * Termux shell scripts. The lane binary is fetched over the app's loopback
 * payload server (Termux runs as a different uid and can reach 127.0.0.1),
 * checked for its exact size, staged to `$BIN.new`, then atomically renamed.
 * The old binary is never deleted before its replacement is proven.
 */
object TermuxScripts {
    const val LANE_PORT = 41988
    const val LANE_SIZE = 420120
    const val TERMUX_PKG = "com.termux"
    const val TERMUX_SERVICE = "com.termux.app.RunCommandService"
    const val TERMUX_SH = "/data/data/com.termux/files/usr/bin/sh"
    const val RUN_COMMAND_PERMISSION = "com.termux.permission.RUN_COMMAND"
    const val STATUS_PATH = "/__zapp/status"

    private fun sh(raw: String): String = raw.trimIndent().replace('§', '$')

    val ENABLE_EXTERNAL_APPS: String = sh(
        """
        mkdir -p ~/.termux; touch ~/.termux/termux.properties; grep -qx allow-external-apps=true ~/.termux/termux.properties 2>/dev/null || echo allow-external-apps=true >> ~/.termux/termux.properties; echo 'LeakCode: Termux will now accept commands from LeakCode'; termux-reload-settings
        """,
    )

    fun relayCommand(script: String): String {
        val b64 = Base64.getEncoder().encodeToString(script.toByteArray(Charsets.UTF_8))
        return "echo $b64 | base64 -d | sh"
    }

    fun deployScript(
        payloadPort: Int,
        lanePort: Int = LANE_PORT,
        laneSize: Int = LANE_SIZE,
    ): String = sh(
        """
        mkdir -p §HOME/.zapp/lane 2>/dev/null
        printf '%s\n%s\n' $laneSize http://127.0.0.1:$payloadPort/zapp_lane > §HOME/.zapp/lane/want
        cat > §HOME/.zapp/lane/up.sh <<'ZAPPUP'
        #!/data/data/com.termux/files/usr/bin/sh
        BIN=§HOME/zapp_lane
        LOG=§HOME/zapp_proxy.log
        LK=§HOME/.zapp/lane/lock
        WANT=§(sed -n 1p §HOME/.zapp/lane/want 2>/dev/null)
        URL=§(sed -n 2p §HOME/.zapp/lane/want 2>/dev/null)
        [ -n "§WANT" ] || WANT=$laneSize
        [ -n "§URL" ] || URL=http://127.0.0.1:$payloadPort/zapp_lane
        up() { curl -s --max-time 6 --noproxy '*' -o /dev/null http://127.0.0.1:$lanePort/__zapp/status; }
        fetch() {
          rm -f "§2"
          curl -fsSL --max-time 40 --noproxy '*' -o "§2" "§1" 2>/dev/null && [ -s "§2" ] && return 0
          busybox wget -q -O "§2" "§1" 2>/dev/null && [ -s "§2" ] && return 0
          rm -f "§2"
          return 1
        }
        HAVE=§(stat -c %s "§BIN" 2>/dev/null || echo 0)
        up && [ "§HAVE" = "§WANT" ] && exit 0
        mkdir -p §HOME/.zapp/lane 2>/dev/null
        if ! mkdir "§LK" 2>/dev/null; then
          NOW=§(date +%s)
          MT=§(stat -c %Y "§LK" 2>/dev/null || echo 0)
          if [ §((NOW - MT)) -gt 180 ]; then
            rmdir "§LK" 2>/dev/null
            mkdir "§LK" 2>/dev/null || exit 0
          else
            exit 0
          fi
        fi
        trap 'rmdir "§LK" 2>/dev/null' EXIT
        HAVE=§(stat -c %s "§BIN" 2>/dev/null || echo 0)
        chmod 700 "§BIN" 2>/dev/null
        if [ "§HAVE" = "§WANT" ]; then
          up && exit 0
          sleep 2
          up && exit 0
          sleep 2
          up && exit 0
          pkill -f zapp_lane 2>/dev/null
          sleep 1
          setsid "§BIN" $lanePort >>"§LOG" 2>&1 </dev/null &
          sleep 2
          up && exit 0
        fi
        echo "lane is §HAVE B, want §WANT B - replacing §(date +%T)" >>"§LOG"
        TMP="§BIN.new"
        t=0
        GOT=0
        while [ §t -lt 5 ]; do
          t=§((t+1))
          fetch "§URL" "§TMP"
          GOT=§(stat -c %s "§TMP" 2>/dev/null || echo 0)
          [ "§GOT" = "§WANT" ] && break
          echo "lane download wrong (§GOT B) attempt §t - discarding §(date +%T)" >>"§LOG"
          sleep 3
        done
        if [ "§GOT" != "§WANT" ]; then
          rm -f "§TMP"
          echo "lane download gave up at §GOT B §(date +%T)" >>"§LOG"
          exit 3
        fi
        chmod 700 "§TMP" 2>/dev/null
        pkill -f zapp_lane 2>/dev/null
        sleep 1
        mv -f "§TMP" "§BIN"
        setsid "§BIN" $lanePort >>"§LOG" 2>&1 </dev/null &
        sleep 2
        up
        ZAPPUP
        chmod 700 §HOME/.zapp/lane/up.sh 2>/dev/null
        sh §HOME/.zapp/lane/up.sh
        """,
    )

    fun modeScript(mode: EgressMode, lanePort: Int = LANE_PORT): String {
        val body = EgressMode.encode(mode)
        val wanted = mode.normalized()
        return sh(
            """
            mkdir -p §HOME/.zapp/lane 2>/dev/null
            cat > §HOME/.zapp/lane/egress_mode.json.tmp <<'ZAPPEOF'
            $body
            ZAPPEOF
            mv §HOME/.zapp/lane/egress_mode.json.tmp §HOME/.zapp/lane/egress_mode.json
            echo "lane: ${wanted.mode}/${wanted.warpScope}"
            """,
        )
    }

    fun forceRestartScript(lanePort: Int = LANE_PORT): String = sh(
        """
        pkill -f zapp_lane 2>/dev/null
        sleep 1
        if [ -x §HOME/.zapp/lane/up.sh ]; then sh §HOME/.zapp/lane/up.sh; fi
        """,
    )

    fun clearLockoutScript(): String = sh(
        """
        rm -f §HOME/.zapp/lane/keeper.pause §HOME/.zapp/lane/fallback.flag §HOME/.zapp/lane/strict_proxy.flag 2>/dev/null
        """,
    )

    fun enableExternalAppsScript(): String = ENABLE_EXTERNAL_APPS
}
