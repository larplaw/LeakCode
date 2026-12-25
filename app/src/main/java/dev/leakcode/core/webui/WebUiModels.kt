package dev.leakcode.core.webui

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Read-only snapshot served by the loopback WebUI. It never contains API
 * keys, provider credentials, WARP private keys or chat secrets beyond the
 * active transcript the user opens the dashboard to view.
 */
@Serializable
data class WebUiSession(
    val id: String,
    val title: String,
    val updatedAt: Long,
    val active: Boolean,
)

@Serializable
data class WebUiMessage(
    val id: Long,
    val role: String,
    val text: String,
)

@Serializable
data class WebUiConnection(
    val laneOk: Boolean = false,
    val laneMode: String = "",
    val laneScope: String = "",
    val exitIp: String? = null,
    val warpTunnelUp: Boolean = false,
    val vpnConsent: Boolean = false,
    val termuxInstalled: Boolean = false,
    val termuxPermission: Boolean = false,
    val companionInstalled: Boolean = false,
    val companionAvailable: Boolean = false,
    val shizuku: String = "",
    val shizukuState: String = "",
    val protectApplied: Boolean = false,
    val engineReady: Boolean = false,
    val message: String = "",
)

@Serializable
data class WebUiUnlimited(
    val master: Boolean = true,
    val autoContinue: Boolean = true,
    val autoResume: Boolean = true,
    val rotateOnLimit: Boolean = true,
    val freshWarp: Boolean = true,
    val shield: Boolean = true,
    val egressMode: String = "warp",
    val customProxy: String = "",
    val customType: String = "socks5",
)

@Serializable
data class WebUiProvider(
    val name: String,
    val baseUrl: String,
    val modelId: String,
    val primary: Boolean,
)

@Serializable
data class WebUiGuard(
    val strikes: Int = 0,
    val repairs: Int = 0,
    val lastDecision: String = "none",
)

@Serializable
data class WebUiSnapshot(
    val app: String = "LeakCode",
    val version: String = "",
    val generatedAt: Long = 0L,
    val status: String? = null,
    val busy: Boolean = false,
    val activeSessionId: String = "",
    val sessions: List<WebUiSession> = emptyList(),
    val messages: List<WebUiMessage> = emptyList(),
    val connection: WebUiConnection = WebUiConnection(),
    val unlimited: WebUiUnlimited = WebUiUnlimited(),
    val providers: List<WebUiProvider> = emptyList(),
    val guard: WebUiGuard = WebUiGuard(),
)

/** Network-independent actions the dashboard may ask the app to perform. */
interface WebUiHub {
    fun snapshot(): WebUiSnapshot
    fun send(text: String)
    fun newChat()
    fun selectSession(id: String)
    fun rotateNow()
    fun clearLockout()
    fun refresh()
}

/** Runtime state shown in Settings and updated by [WebUiService]. */
data class WebUiState(
    val running: Boolean = false,
    val port: Int = WebUiRuntime.DEFAULT_PORT,
    val token: String = "",
    val url: String = "",
    val error: String? = null,
)

object WebUiRuntime {
    const val DEFAULT_PORT = 41990
    const val TOKEN_HEADER = "X-LeakCode-Token"
    const val PATH_PREFIX = "/__leak/"
    const val TOKEN_QUERY = "token"

    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Volatile
    var hub: WebUiHub? = null

    @Volatile
    var token: String = ""

    @Volatile
    var port: Int = DEFAULT_PORT

    private val _state = MutableStateFlow(WebUiState())
    val state: StateFlow<WebUiState> = _state.asStateFlow()

    fun publish(next: WebUiState) {
        _state.value = next
    }

    fun url(token: String = this.token, port: Int = this.port): String =
        if (token.isBlank()) "http://127.0.0.1:$port/" else "http://127.0.0.1:$port/?token=$token"

    fun snapshotJson(snapshot: WebUiSnapshot): String =
        json.encodeToString(WebUiSnapshot.serializer(), snapshot)
}
