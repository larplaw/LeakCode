package dev.leakcode.ui.chat

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dev.leakcode.core.agent.Compactor
import dev.leakcode.core.agent.InMemoryProviderDirectory
import dev.leakcode.core.agent.InMemoryTurnStore
import dev.leakcode.core.agent.TurnEvent
import dev.leakcode.core.agent.TurnRunner
import dev.leakcode.core.compact.HistoryCompactor
import dev.leakcode.core.diag.DebugLog
import dev.leakcode.core.egress.AssetStager
import dev.leakcode.core.egress.CompanionLane
import dev.leakcode.core.egress.CustomProxyPool
import dev.leakcode.core.egress.EngineGate
import dev.leakcode.core.egress.EgressMode
import dev.leakcode.core.egress.LaneManager
import dev.leakcode.core.egress.LaneStatus
import dev.leakcode.core.egress.TermuxRelay
import dev.leakcode.core.egress.TermuxScripts
import dev.leakcode.core.egress.WarpController
import dev.leakcode.core.provider.ChatMessage
import dev.leakcode.core.provider.FreeModels
import dev.leakcode.core.provider.OpenAiCompatAdapter
import dev.leakcode.core.provider.ProviderConfig
import dev.leakcode.core.provider.ProviderProfile
import dev.leakcode.core.provider.ProviderProfiles
import dev.leakcode.core.provider.Role
import dev.leakcode.core.qr.QrProvider
import dev.leakcode.core.qr.QrSetup
import dev.leakcode.core.recovery.BlockReason
import dev.leakcode.core.recovery.Classifier
import dev.leakcode.core.recovery.HealthPool
import dev.leakcode.core.recovery.LockoutStore
import dev.leakcode.core.recovery.RecoveryConfig
import dev.leakcode.core.recovery.RecoveryEngine
import dev.leakcode.core.recovery.RecoveryText
import dev.leakcode.core.recovery.Wall
import dev.leakcode.core.recovery.WallCore
import dev.leakcode.core.rotator.LaneRotator
import dev.leakcode.core.rotator.RotateFailure
import dev.leakcode.core.rotator.RotationGuidance
import dev.leakcode.core.session.ConversationStore
import dev.leakcode.core.session.SessionArchive
import dev.leakcode.core.session.StoredItem
import dev.leakcode.core.session.StoredSession
import dev.leakcode.core.shizuku.Protect
import dev.leakcode.core.shizuku.ShizukuShell
import dev.leakcode.core.update.UpdateCheckResult
import dev.leakcode.core.update.UpdateChecker
import dev.leakcode.core.update.UpdateInfo
import dev.leakcode.core.webui.WebUiConnection
import dev.leakcode.core.webui.WebUiGuard
import dev.leakcode.core.webui.WebUiHub
import dev.leakcode.core.webui.WebUiMessage
import dev.leakcode.core.webui.WebUiProvider
import dev.leakcode.core.webui.WebUiRuntime
import dev.leakcode.core.webui.WebUiService
import dev.leakcode.core.webui.WebUiSession
import dev.leakcode.core.webui.WebUiSnapshot
import dev.leakcode.core.webui.WebUiState
import dev.leakcode.core.webui.WebUiUnlimited
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import java.security.SecureRandom
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class ChatViewModel(private val app: Application) : AndroidViewModel(app) {

    enum class Kind { USER, ASSISTANT, THINKING, ERROR }

    data class Item(
        val id: Long,
        val kind: Kind,
        val text: String,
        /** Model that produced a reply; null until tracked or after reload. */
        val model: String? = null,
        /** Wall-clock duration of the reply; null when untracked. */
        val durationMs: Long? = null,
    )

    data class SessionSummary(
        val id: String,
        val title: String,
        val updatedAt: Long,
        val active: Boolean,
        val hasError: Boolean = false,
    )

    /** UI-only preferences added with the redesign; persisted locally. */
    data class UiPrefs(
        val layout: String = LAYOUT_TABS,
        val tabPosition: String = TAB_POSITION_TOP,
        val showThinking: Boolean = true,
        val showModelFooter: Boolean = true,
        val haptics: Boolean = true,
        val wrapCode: Boolean = true,
        val reduceMotion: Boolean = false,
        val glassEffect: Boolean = true,
        val enterToSend: Boolean = true,
        val fontSize: Int = 14,
        val debugLog: Boolean = false,
    )

    data class SearchHit(
        val sessionId: String,
        val sessionTitle: String,
        val item: Item,
    )

    data class ProviderForm(
        val baseUrl: String,
        val modelId: String,
        val apiKey: String,
    ) {
        val isFree: Boolean get() = FreeModels.isFreeBase(baseUrl)
        val contextWindow: Int get() = OpenAiCompatAdapter.contextWindowFor(baseUrl, modelId)
    }

    /** Holiday / effect switches from Settings. Holiday mode gates every effect. */
    data class UiSettings(
        val holiday: Boolean = true,
        val snow: Boolean = true,
        val lights: Boolean = true,
        val sounds: Boolean = true,
        val performanceMode: Boolean = false,
    )

    /** OpenCode Unlimited switches: one master plus granular recovery controls. */
    data class UnlimitedSettings(
        val master: Boolean = true,
        val autoContinue: Boolean = true,
        val autoResume: Boolean = true,
        val rotateOnLimit: Boolean = true,
        val freshWarp: Boolean = true,
        val shield: Boolean = true,
        val egressMode: String = EgressMode.MODE_WARP,
        val customProxy: String = "",
        val customType: String = EgressMode.TYPE_SOCKS5,
    )

    /** Display preferences: optional pure AMOLED black and a uniform UI scale. */
    data class DisplaySettings(
        val amoledBlack: Boolean = false,
        val uiScale: Float = 1.0f,
    )

    /** Local Access status and guard counters shown in Settings and the WebUI. */
    data class GuardStatus(
        val strikes: Int = 0,
        val repairs: Int = 0,
        val lastDecision: String = "none",
    )

    /** Local GitHub release check for LeakCode itself (no auto-install). */
    data class UpdateUiState(
        val checking: Boolean = false,
        val available: Boolean = false,
        val latestVersion: String = "",
        val releaseUrl: String = UpdateChecker.RELEASES_PAGE,
        val message: String = "Check GitHub for the latest signed LeakCode release.",
    )

    /** Live status of companion/Termux pairing, lane, WARP and Shizuku. */
    data class ConnectionStatus(
        val checked: Boolean = false,
        val busy: Boolean = false,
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
        val protectSummary: String = "",
        val engineReady: Boolean = false,
        val message: String = "",
    )

    /** Default Performance mode for low-RAM devices; the stored pref overrides it. */
    private val lowRamDevice: Boolean =
        (app.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true

    private val prefs = EncryptedSharedPreferences.create(
        app,
        "leakcode",
        MasterKey.Builder(app).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    private val conversationStore = ConversationStore(File(app.filesDir, "conversations.json"))
    private val persistence = Executors.newSingleThreadExecutor()

    private val _items = MutableStateFlow<List<Item>>(emptyList())
    val items: StateFlow<List<Item>> = _items.asStateFlow()

    private val _sessions = MutableStateFlow<List<SessionSummary>>(emptyList())
    val sessions: StateFlow<List<SessionSummary>> = _sessions.asStateFlow()

    private val _status = MutableStateFlow<String?>(null)
    val status: StateFlow<String?> = _status.asStateFlow()

    private val _providers = MutableStateFlow(loadProviders())
    val providers: StateFlow<List<ProviderProfile>> = _providers.asStateFlow()

    private val _form = MutableStateFlow(_providers.value.first().toForm())
    val form: StateFlow<ProviderForm> = _form.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<UiSettings> = _settings.asStateFlow()

    /** Milliseconds from send to first streamed token of the last turn. */
    private val _latencyMs = MutableStateFlow<Int?>(null)
    val latencyMs: StateFlow<Int?> = _latencyMs.asStateFlow()
    private var sendStartedAt = 0L

    private val _welcomeSeen = MutableStateFlow(prefs.getBoolean(KEY_WELCOME, false))
    val welcomeSeen: StateFlow<Boolean> = _welcomeSeen.asStateFlow()

    /** True once the user finishes first-run pairing with Termux and Shizuku. */
    private val _enginePaired = MutableStateFlow(prefs.getBoolean(KEY_ENGINE_PAIRED, false))
    val enginePaired: StateFlow<Boolean> = _enginePaired.asStateFlow()

    private val _recentSearches = MutableStateFlow(loadRecentSearches())
    val recentSearches: StateFlow<List<String>> = _recentSearches.asStateFlow()

    private val _favoriteModels = MutableStateFlow(loadFavoriteModels())
    val favoriteModels: StateFlow<List<String>> = _favoriteModels.asStateFlow()

    private var nextId = 1L
    private val mainHandler = Handler(Looper.getMainLooper())
    private val streamLock = Any()
    private val pendingStream = HashMap<Long, StringBuilder>()
    private var flushScheduled = false
    private val flushRunnable = Runnable { flushStream() }
    /** OpenCode Unlimited switches, persisted with the rest of the app settings. */
    private val _unlimited = MutableStateFlow(loadUnlimited())
    val unlimited: StateFlow<UnlimitedSettings> = _unlimited.asStateFlow()

    /** Termux / lane / WARP / Shizuku status for the Settings card. */
    private val _connection = MutableStateFlow(ConnectionStatus())
    val connection: StateFlow<ConnectionStatus> = _connection.asStateFlow()

    /** AMOLED / UI-scale preferences applied by MainActivity around the app. */
    private val _display = MutableStateFlow(loadDisplay())
    val display: StateFlow<DisplaySettings> = _display.asStateFlow()

    /** Redesign preferences: layout, tabs, code wrapping, glass, font size. */
    private val _uiPrefs = MutableStateFlow(loadUiPrefs())
    val uiPrefs: StateFlow<UiPrefs> = _uiPrefs.asStateFlow()

    /** Open session tabs, in strip order. Closing a tab never deletes a session. */
    private val _openTabs = MutableStateFlow<List<String>>(emptyList())
    val openTabs: StateFlow<List<String>> = _openTabs.asStateFlow()

    /** Session ids pinned to the top of the sessions drawer. */
    private val _pinnedSessions = MutableStateFlow(loadIdList(KEY_PINNED_SESSIONS))
    val pinnedSessions: StateFlow<List<String>> = _pinnedSessions.asStateFlow()

    /** Per-session composer drafts. */
    private val _drafts = MutableStateFlow<Map<String, String>>(emptyMap())
    val drafts: StateFlow<Map<String, String>> = _drafts.asStateFlow()

    /** Last five chosen model ids for the model sheet. */
    private val _recentModels = MutableStateFlow(loadIdList(KEY_RECENT_MODELS))
    val recentModels: StateFlow<List<String>> = _recentModels.asStateFlow()

    /** Model ids the user turned off in Settings > Models. */
    private val _disabledModels = MutableStateFlow(loadIdList(KEY_DISABLED_MODELS))
    val disabledModels: StateFlow<List<String>> = _disabledModels.asStateFlow()

    /** Local Access / recovery guard counters (no account or payment data). */
    private val _guard = MutableStateFlow(GuardStatus())
    val guard: StateFlow<GuardStatus> = _guard.asStateFlow()

    /** GitHub update checker state for LeakCode releases. */
    private val _update = MutableStateFlow(UpdateUiState())
    val update: StateFlow<UpdateUiState> = _update.asStateFlow()

    /** Local WebUI service status published by WebUiRuntime. */
    val webUi: StateFlow<WebUiState> = WebUiRuntime.state

    /** Result message for QR import/share actions. */
    private val _qrMessage = MutableStateFlow("")
    val qrMessage: StateFlow<String> = _qrMessage.asStateFlow()

    /** One-shot install intent (Termux APK, companion APK, or unknown-sources page). */
    private val _installEvent = MutableStateFlow<Intent?>(null)
    val installEvent: StateFlow<Intent?> = _installEvent.asStateFlow()

    /** One-shot Android VPN consent prompt for the embedded WARP tunnel. */
    private val _vpnConsentEvent = MutableStateFlow<Intent?>(null)
    val vpnConsentEvent: StateFlow<Intent?> = _vpnConsentEvent.asStateFlow()

    private val warp = WarpController(app) { e, d -> debugLog(e, d) }
    private val laneManager = LaneManager(
        context = app,
        warp = warp,
        customProvider = { customModesFromSettings() },
        log = { e, d -> debugLog(e, d) },
    )

    private val baseClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    /** Exit rotator; its [LaneRotator.client] carries every provider call. */
    private val rotator = LaneRotator(
        base = baseClient,
        bridge = laneManager,
        log = { e, d -> debugLog(e, d) },
        onHang = {
            if (_uiPrefs.value.debugLog) {
                DebugLog.dumpThreads(app, "rotation still running after 15000ms")
            }
        },
    )

    private val refreshRunning = AtomicBoolean(false)
    private val refreshPending = AtomicBoolean(false)

    private val _rotation = MutableStateFlow(prefs.getBoolean(KEY_ROTATE, true))
    val rotationEnabled: StateFlow<Boolean> = _rotation.asStateFlow()

    private val store = InMemoryTurnStore()
    private val pool = HealthPool()
    private val lockoutStore = LockoutStore(pool)
    private val engine = RecoveryEngine(
        health = pool,
        config = RecoveryConfig(maxRotationsPerTurn = ROTATIONS_PER_TURN),
        clock = System::currentTimeMillis,
        recordClock = store::recordClock,
    )

    private var runner: TurnRunner? = null
    private var sessionId = ""
    private val historyCompactor = HistoryCompactor()
    private var activeJob: Job? = null
    private var activeAssistantId: Long? = null
    private var activeModel: String? = null
    private var lastPrompt: String? = null
    private val storedSessions = mutableListOf<StoredSession>()

    private var autoContinuePending = false
    private var autoContinueCount = 0
    private var autoContinueJob: Job? = null
    private var autoResumeJob: Job? = null
    private var autoResumeAttempt = 0
    /** Visible explanation bubble while a long Clock hold is pending, if any. */
    private var holdNoticeId: Long? = null
    /** Last exit-rotation failure in this turn, folded into the hold explanation. */
    private var lastRotationFailure: String? = null
    /** Typed cause of [lastRotationFailure], used to show the right next step. */
    private var lastRotationFailureKind: RotateFailure? = null

    /** Local loopback dashboard hub; snapshots read state without secrets. */
    private val webUiHub = object : WebUiHub {
        override fun snapshot(): WebUiSnapshot = this@ChatViewModel.snapshot()
        override fun send(text: String) {
            mainHandler.post { this@ChatViewModel.send(text) }
        }
        override fun newChat() {
            mainHandler.post { this@ChatViewModel.newChat() }
        }
        override fun selectSession(id: String) {
            mainHandler.post { this@ChatViewModel.selectSession(id) }
        }
        override fun rotateNow() {
            mainHandler.post { this@ChatViewModel.rotateNow() }
        }
        override fun clearLockout() {
            mainHandler.post { this@ChatViewModel.clearLockout() }
        }
        override fun refresh() {
            mainHandler.post { refreshConnectionStatus() }
        }
    }

    init {
        WebUiRuntime.token = prefs.getString(KEY_WEBUI_TOKEN, null)
            ?.takeIf { it.length >= 24 }
            ?: newWebUiToken().also { token ->
                prefs.edit().putString(KEY_WEBUI_TOKEN, token).apply()
            }
        WebUiRuntime.port = prefs.getInt(KEY_WEBUI_PORT, WebUiRuntime.DEFAULT_PORT)
            .coerceIn(1024, 65535)
        WebUiRuntime.hub = webUiHub
        rotator.freshWarpEnabled = _unlimited.value.freshWarp
        debugLog(
            "vm.init",
            "debug=${_uiPrefs.value.debugLog} rotation=${effectiveRotationOn()} mode=${selectedMode().mode}",
        )
        restoreConversation()
        refreshConnectionStatus()
        if (effectiveRotationOn()) {
            viewModelScope.launch {
                if (laneManager.status()?.ok == true) rotator.activateLane()
            }
        }
    }

    private fun newWebUiToken(): String {
        val bytes = ByteArray(24)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun currentVersionName(): String = runCatching {
        @Suppress("DEPRECATION")
        app.packageManager.getPackageInfo(app.packageName, 0).versionName.orEmpty()
    }.getOrDefault("")

    private fun roleName(kind: Kind): String = when (kind) {
        Kind.USER -> "user"
        Kind.ASSISTANT -> "assistant"
        Kind.THINKING -> "thinking"
        Kind.ERROR -> "error"
    }

    /** Read-only dashboard snapshot; contains no API keys or WARP private keys. */
    private fun snapshot(): WebUiSnapshot {
        val conn = _connection.value
        val u = _unlimited.value
        val providers = _providers.value
        val guard = _guard.value
        return WebUiSnapshot(
            app = "LeakCode",
            version = currentVersionName(),
            generatedAt = System.currentTimeMillis(),
            status = _status.value,
            busy = _busy.value,
            activeSessionId = sessionId,
            sessions = _sessions.value.map { WebUiSession(it.id, it.title, it.updatedAt, it.active) },
            messages = _items.value.map {
                WebUiMessage(id = it.id, role = roleName(it.kind), text = it.text)
            },
            connection = WebUiConnection(
                laneOk = conn.laneOk,
                laneMode = conn.laneMode,
                laneScope = conn.laneScope,
                exitIp = conn.exitIp,
                warpTunnelUp = conn.warpTunnelUp,
                vpnConsent = conn.vpnConsent,
                termuxInstalled = conn.termuxInstalled,
                termuxPermission = conn.termuxPermission,
                companionInstalled = conn.companionInstalled,
                companionAvailable = conn.companionAvailable,
                shizuku = conn.shizuku,
                shizukuState = conn.shizukuState,
                protectApplied = conn.protectApplied,
                engineReady = conn.engineReady,
                message = conn.message,
            ),
            unlimited = WebUiUnlimited(
                master = u.master,
                autoContinue = u.autoContinue,
                autoResume = u.autoResume,
                rotateOnLimit = u.rotateOnLimit,
                freshWarp = u.freshWarp,
                shield = u.shield,
                egressMode = u.egressMode,
                customProxy = u.customProxy,
                customType = u.customType,
            ),
            providers = providers.mapIndexed { index, profile ->
                WebUiProvider(
                    name = profile.name,
                    baseUrl = profile.baseUrl,
                    modelId = profile.modelId,
                    primary = index == 0,
                )
            },
            guard = WebUiGuard(guard.strikes, guard.repairs, guard.lastDecision),
        )
    }

    fun saveProvider(baseUrl: String, modelId: String, apiKey: String, name: String = "") {
        val current = _providers.value
        val primary = current.first()
        val base = baseUrl.trim().ifEmpty { DEFAULT_BASE }
        val changedBase = primary.baseUrl.trimEnd('/') != base.trimEnd('/')
        val resolvedName = name.trim().ifEmpty {
            if (changedBase) ProviderProfiles.nameFor(base, primary.name) else primary.name
        }
        val updated = ProviderProfiles.normalize(
            primary.copy(
                name = resolvedName,
                baseUrl = base,
                modelId = modelId,
                apiKey = apiKey,
            ),
        )
        updateProviders(listOf(updated) + current.drop(1))
    }

    private fun updateProviders(next: List<ProviderProfile>) {
        val clean = ProviderProfiles.sanitize(next)
        _providers.value = clean
        _form.value = clean.first().toForm()
        prefs.edit()
            .putString(KEY_PROVIDERS, ProviderProfiles.encode(clean))
            .remove(KEY_BASE)
            .remove(KEY_MODEL)
            .remove(KEY_KEY)
            .apply()
        runner = null
    }

    /** Adds a provider at the end of the failover order (never replaces primary). */
    fun addProvider(name: String, baseUrl: String, modelId: String, apiKey: String) {
        val profile = ProviderProfiles.newProfile(name, baseUrl, modelId, apiKey)
        updateProviders(ProviderProfiles.add(_providers.value, profile))
        _status.value = "Added ${ProviderProfiles.normalize(profile).name} to failover order."
    }

    fun updateProvider(id: String, name: String, baseUrl: String, modelId: String, apiKey: String) {
        val existing = _providers.value.firstOrNull { it.id == id } ?: return
        val updated = existing.copy(
            name = name,
            baseUrl = baseUrl,
            modelId = modelId,
            apiKey = apiKey,
        )
        updateProviders(ProviderProfiles.replace(_providers.value, updated))
        _status.value = "Updated ${ProviderProfiles.normalize(updated).name}"
    }

    fun removeProvider(id: String) {
        val current = _providers.value
        if (current.size <= 1) {
            _status.value = "Keep at least one provider."
            return
        }
        val wasPrimary = current.first().id == id
        updateProviders(ProviderProfiles.remove(current, id))
        if (wasPrimary) {
            _status.value = "Primary provider is now ${_providers.value.first().name}"
        }
    }

    /** Moves a provider up (-1) or down (+1); index 0 is primary. */
    fun moveProvider(id: String, delta: Int) {
        val current = _providers.value
        val moved = ProviderProfiles.move(current, id, delta)
        if (moved.map { it.id } == current.map { it.id }) return
        updateProviders(moved)
        _status.value = if (moved.first().id == id) {
            "Primary provider is now ${moved.first().name}"
        } else {
            "Failover order updated."
        }
    }

    fun completeWelcome() {
        prefs.edit().putBoolean(KEY_WELCOME, true).apply()
        _welcomeSeen.value = true
    }

    /**
     * Leaves first-run setup and opens chat. Pairing the engine is optional;
     * when the lane is already paired and any needed WARP consent is present,
     * start it in the background without blocking chat.
     */
    fun completeEngineSetup() {
        prefs.edit().putBoolean(KEY_ENGINE_PAIRED, true).apply()
        _enginePaired.value = true
        val u = _unlimited.value
        val needsVpn = EngineGate.needsVpn(u.master, u.rotateOnLimit, u.egressMode)
        val lanePaired = CompanionLane.available(app) ||
            (TermuxRelay.installed(app) && TermuxRelay.permissionGranted(app))
        val conn = _connection.value
        if (!conn.busy && !conn.laneOk && lanePaired && (!needsVpn || warp.hasConsent())) {
            startEngineSetup()
        } else {
            refreshConnectionStatus()
        }
    }

    private fun loadRecentSearches(): List<String> =
        (prefs.getString(KEY_RECENT_SEARCHES, "") ?: "")
            .split('\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    fun addRecentSearch(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        val next = (listOf(q) + _recentSearches.value.filterNot { it.equals(q, ignoreCase = true) })
            .take(MAX_RECENT_SEARCHES)
        prefs.edit().putString(KEY_RECENT_SEARCHES, next.joinToString("\n")).apply()
        _recentSearches.value = next
    }

    fun clearRecentSearches() {
        prefs.edit().remove(KEY_RECENT_SEARCHES).apply()
        _recentSearches.value = emptyList()
    }

    private fun loadFavoriteModels(): List<String> =
        (prefs.getString(KEY_FAVORITE_MODELS, "") ?: "")
            .split('\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    fun addFavoriteModel(modelId: String) {
        val m = modelId.trim()
        if (m.isEmpty()) return
        val next = (listOf(m) + _favoriteModels.value.filterNot { it.equals(m, ignoreCase = true) }).take(12)
        prefs.edit().putString(KEY_FAVORITE_MODELS, next.joinToString("\n")).apply()
        _favoriteModels.value = next
    }

    fun removeFavoriteModel(modelId: String) {
        val next = _favoriteModels.value.filterNot { it.equals(modelId, ignoreCase = true) }
        prefs.edit().putString(KEY_FAVORITE_MODELS, next.joinToString("\n")).apply()
        _favoriteModels.value = next
    }

    /** Switches to a model id, resolving built-in free and curated BYOK catalog entries. */
    fun setModel(modelId: String) {
        val clean = modelId.trim()
        if (clean.isEmpty()) return
        val free = FreeModels.find(clean)
        if (free != null) {
            selectModel(FreeModels.BASE_URL, free.id)
            return
        }
        val current = _form.value
        val currentCurated = OpenAiCompatAdapter.curatedModelsFor(current.baseUrl)
        val currentBase = current.baseUrl
        val resolvedBase = when {
            currentCurated.any { it.id == clean } -> currentBase
            else -> OpenAiCompatAdapter.PRESETS.values
                .firstOrNull { (_, models) -> models.any { it.id == clean } }
                ?.first
                ?: currentBase
        }
        selectModel(resolvedBase, clean)
    }

    /**
     * Selects a model and its endpoint. Profiles already serving that endpoint
     * are promoted to primary with their saved key intact; switching to a new
     * endpoint demotes the previous primary to failover so its key is preserved.
     */
    fun selectModel(baseUrl: String, modelId: String) {
        val clean = modelId.trim()
        val base = baseUrl.trim().ifEmpty { DEFAULT_BASE }
        val next = ProviderProfiles.selectModel(_providers.value, base, clean)
        updateProviders(next)
        val model = next.first().modelId
        recordRecentModel(model)
        _status.value = if (FreeModels.isFreeBase(next.first().baseUrl)) {
            "Free model: ${FreeModels.label(model)}"
        } else {
            "Model set to $model"
        }
    }

    private fun loadSettings(): UiSettings = UiSettings(
        holiday = prefs.getBoolean(KEY_HOLIDAY, true),
        snow = prefs.getBoolean(KEY_SNOW, true),
        lights = prefs.getBoolean(KEY_LIGHTS, true),
        sounds = prefs.getBoolean(KEY_SOUNDS, true),
        performanceMode = prefs.getBoolean(KEY_PERFORMANCE, lowRamDevice),
    )

    fun setHoliday(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HOLIDAY, enabled).apply()
        _settings.value = _settings.value.copy(holiday = enabled)
    }

    fun setSnow(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SNOW, enabled).apply()
        _settings.value = _settings.value.copy(snow = enabled)
    }

    fun setLights(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_LIGHTS, enabled).apply()
        _settings.value = _settings.value.copy(lights = enabled)
    }

    fun setSounds(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SOUNDS, enabled).apply()
        _settings.value = _settings.value.copy(sounds = enabled)
    }

    fun setPerformanceMode(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_PERFORMANCE, enabled).apply()
        _settings.value = _settings.value.copy(performanceMode = enabled)
    }

    private fun loadDisplay(): DisplaySettings = DisplaySettings(
        amoledBlack = prefs.getBoolean(KEY_AMOLED_BLACK, false),
        uiScale = normalizeScale(prefs.getFloat(KEY_UI_SCALE, 1.0f)),
    )

    fun setAmoledBlack(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AMOLED_BLACK, enabled).apply()
        _display.value = _display.value.copy(amoledBlack = enabled)
    }

    fun setUiScale(scale: Float) {
        val clean = normalizeScale(scale)
        prefs.edit().putFloat(KEY_UI_SCALE, clean).apply()
        _display.value = _display.value.copy(uiScale = clean)
    }

    private fun loadUiPrefs(): UiPrefs = UiPrefs(
        layout = prefs.getString(KEY_UI_LAYOUT, LAYOUT_TABS)
            ?.takeIf { it == LAYOUT_TABS || it == LAYOUT_SIDEBAR } ?: LAYOUT_TABS,
        tabPosition = prefs.getString(KEY_TAB_POSITION, TAB_POSITION_TOP)
            ?.takeIf { it == TAB_POSITION_TOP || it == TAB_POSITION_BOTTOM } ?: TAB_POSITION_TOP,
        showThinking = prefs.getBoolean(KEY_SHOW_THINKING, true),
        showModelFooter = prefs.getBoolean(KEY_SHOW_MODEL_FOOTER, true),
        haptics = prefs.getBoolean(KEY_HAPTICS, true),
        wrapCode = prefs.getBoolean(KEY_WRAP_CODE, true),
        reduceMotion = prefs.getBoolean(KEY_REDUCE_MOTION, false),
        glassEffect = prefs.getBoolean(KEY_GLASS_EFFECT, !lowRamDevice),
        enterToSend = prefs.getBoolean(KEY_ENTER_TO_SEND, true),
        fontSize = prefs.getInt(KEY_FONT_SIZE, 14).coerceIn(MIN_FONT_SIZE, MAX_FONT_SIZE),
        debugLog = prefs.getBoolean(KEY_DEBUG_LOG, false),
    )

    /** Persists UI-only preferences; no provider, network or chat behaviour changes. */
    fun setUiPrefs(next: UiPrefs) {
        val clean = next.copy(
            layout = if (next.layout == LAYOUT_SIDEBAR) LAYOUT_SIDEBAR else LAYOUT_TABS,
            tabPosition = if (next.tabPosition == TAB_POSITION_BOTTOM) TAB_POSITION_BOTTOM else TAB_POSITION_TOP,
            fontSize = next.fontSize.coerceIn(MIN_FONT_SIZE, MAX_FONT_SIZE),
        )
        val wasDebug = _uiPrefs.value.debugLog
        _uiPrefs.value = clean
        prefs.edit()
            .putString(KEY_UI_LAYOUT, clean.layout)
            .putString(KEY_TAB_POSITION, clean.tabPosition)
            .putBoolean(KEY_SHOW_THINKING, clean.showThinking)
            .putBoolean(KEY_SHOW_MODEL_FOOTER, clean.showModelFooter)
            .putBoolean(KEY_HAPTICS, clean.haptics)
            .putBoolean(KEY_WRAP_CODE, clean.wrapCode)
            .putBoolean(KEY_REDUCE_MOTION, clean.reduceMotion)
            .putBoolean(KEY_GLASS_EFFECT, clean.glassEffect)
            .putBoolean(KEY_ENTER_TO_SEND, clean.enterToSend)
            .putInt(KEY_FONT_SIZE, clean.fontSize)
            .putBoolean(KEY_DEBUG_LOG, clean.debugLog)
            .apply()
        if (clean.debugLog && !wasDebug) {
            debugLog("debuglog.enabled", "path=${DebugLog.file(app).absolutePath}")
        }
    }

    private fun loadIdList(key: String): List<String> =
        (prefs.getString(key, "") ?: "")
            .split('\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

    private fun saveIdList(key: String, values: List<String>) {
        prefs.edit().putString(key, values.joinToString("\n")).apply()
    }

    private fun draftKey(id: String): String = "draft_$id"

    private fun saveOpenTabs() {
        saveIdList(KEY_OPEN_TABS, _openTabs.value)
    }

    /** Adds a session to the tab strip if it is not open yet. */
    private fun ensureTab(id: String) {
        val tabs = _openTabs.value
        if (id !in tabs) {
            _openTabs.value = tabs + id
            saveOpenTabs()
        }
    }

    private fun loadDrafts(validIds: Set<String>) {
        val loaded = LinkedHashMap<String, String>()
        for (id in validIds) {
            val text = prefs.getString(draftKey(id), "") ?: ""
            if (text.isNotEmpty()) loaded[id] = text
        }
        _drafts.value = loaded
    }

    /** Saves the composer draft for one session (persisted per session id). */
    fun setDraft(session: String, text: String) {
        if (session.isBlank()) return
        val current = _drafts.value
        if (current[session].orEmpty() == text) return
        if (text.isEmpty()) {
            _drafts.value = current - session
            prefs.edit().remove(draftKey(session)).apply()
        } else {
            _drafts.value = current + (session to text)
            prefs.edit().putString(draftKey(session), text).apply()
        }
    }

    /** Remembers the last five picked models for the model sheet. */
    fun recordRecentModel(modelId: String) {
        val clean = modelId.trim()
        if (clean.isEmpty()) return
        val next = (listOf(clean) + _recentModels.value.filterNot { it.equals(clean, ignoreCase = true) }).take(5)
        _recentModels.value = next
        saveIdList(KEY_RECENT_MODELS, next)
    }

    /** Hides or restores a model in the model picker without deleting config. */
    fun setModelEnabled(modelId: String, enabled: Boolean) {
        val clean = modelId.trim()
        if (clean.isEmpty()) return
        val without = _disabledModels.value.filterNot { it.equals(clean, ignoreCase = true) }
        val next = if (enabled) without else without + clean
        _disabledModels.value = next
        saveIdList(KEY_DISABLED_MODELS, next)
    }

    /** Pins or unpins a session at the top of the sessions drawer. */
    fun togglePinnedSession(id: String) {
        if (storedSessions.none { it.id == id }) return
        val current = _pinnedSessions.value
        val next = if (id in current) current - id else listOf(id) + current
        _pinnedSessions.value = next
        saveIdList(KEY_PINNED_SESSIONS, next)
    }

    /**
     * Closes a tab only. The underlying session is kept; when the active tab
     * closes, the nearest remaining tab is shown (if any). Never deletes data.
     */
    fun closeTab(id: String) {
        val tabs = _openTabs.value
        val index = tabs.indexOf(id)
        if (index < 0) return
        val remaining = tabs.toMutableList().apply { removeAt(index) }
        _openTabs.value = remaining
        saveOpenTabs()
        if (id == sessionId) {
            if (remaining.isEmpty()) {
                newChat()
            } else {
                val neighbor = remaining.getOrNull(index.coerceAtMost(remaining.lastIndex)) ?: remaining.last()
                selectSession(neighbor)
            }
        }
    }

    /** Re-opens a just-closed tab at its old position, if the session still exists. */
    fun restoreTab(id: String, index: Int) {
        if (storedSessions.none { it.id == id }) return
        val tabs = _openTabs.value
        if (id in tabs) return
        val next = tabs.toMutableList()
        next.add(index.coerceIn(0, next.size), id)
        _openTabs.value = next
        saveOpenTabs()
    }

    /** Closes every tab except [id]. Sessions stay saved. */
    fun closeOtherTabs(id: String) {
        if (storedSessions.none { it.id == id }) return
        _openTabs.value = listOf(id)
        saveOpenTabs()
        if (sessionId != id) selectSession(id)
    }

    /** Renames a session in the drawer and tab strip (stored as a UI label). */
    fun renameSession(id: String, rawTitle: String) {
        if (storedSessions.none { it.id == id }) return
        val title = rawTitle.trim().replace('\n', ' ').take(80)
        if (title.isEmpty()) {
            prefs.edit().remove(titleKey(id)).apply()
        } else {
            prefs.edit().putString(titleKey(id), title).apply()
        }
        publishSessions()
    }

    private fun titleKey(id: String): String = "session_title_$id"

    /** Plain-text transcript of a session for the Share action. */
    fun sessionTranscript(id: String): String {
        val session = storedSessions.firstOrNull { it.id == id } ?: return ""
        val entries: List<Pair<Kind, String>> = if (id == sessionId) {
            _items.value.map { it.kind to it.text }
        } else {
            session.items.map { parseKind(it.kind) to it.text }
        }
        val parts = mutableListOf<String>()
        for ((kind, text) in entries) {
            if (text.isBlank() || kind == Kind.THINKING) continue
            parts += when (kind) {
                Kind.USER -> "You:\n$text"
                Kind.ASSISTANT -> "LeakCode:\n$text"
                else -> text
            }
        }
        return parts.joinToString("\n\n")
    }

    /** Starts the foreground service that serves the loopback-only WebUI. */
    fun startWebUi() {
        if (WebUiRuntime.token.isBlank()) {
            WebUiRuntime.token = newWebUiToken().also { token ->
                prefs.edit().putString(KEY_WEBUI_TOKEN, token).apply()
            }
        }
        WebUiRuntime.hub = webUiHub
        runCatching { WebUiService.start(app) }.onFailure { t ->
            WebUiRuntime.publish(
                WebUiState(
                    running = false,
                    port = WebUiRuntime.port,
                    token = WebUiRuntime.token,
                    error = t.message ?: t.javaClass.simpleName,
                ),
            )
        }
    }

    fun stopWebUi() {
        runCatching { WebUiService.stop(app) }
    }

    /** Checks LeakCode's own public GitHub releases feed; never auto-installs. */
    fun checkForUpdates() {
        if (_update.value.checking) return
        _update.value = _update.value.copy(checking = true, message = "Checking GitHub releases...")
        viewModelScope.launch {
            val current = currentVersionName()
            _update.value = when (val result = UpdateChecker.check(baseClient, current)) {
                is UpdateCheckResult.UpdateAvailable -> UpdateUiState(
                    checking = false,
                    available = true,
                    latestVersion = result.info.latestVersion,
                    releaseUrl = result.info.releaseUrl,
                    message = "LeakCode ${result.info.latestVersion} is available (this build is ${current.ifBlank { "unknown" }}).",
                )
                is UpdateCheckResult.UpToDate -> UpdateUiState(
                    checking = false,
                    latestVersion = result.info.latestVersion,
                    releaseUrl = result.info.releaseUrl,
                    message = "Up to date: LeakCode ${result.info.latestVersion}.",
                )
                is UpdateCheckResult.Failure -> UpdateUiState(
                    checking = false,
                    message = "Update check failed: ${result.message}",
                )
            }
        }
    }

    /** QR payload with provider names, endpoints and models only; never keys. */
    fun setupQrPayload(): String = QrSetup.encodeProviders(
        _providers.value.map { QrProvider(name = it.name, baseUrl = it.baseUrl, modelId = it.modelId) },
    )

    /**
     * Imports providers from a setup QR. Keys are never part of the payload;
     * imported profiles start keyless and are appended to the failover order.
     */
    fun importSetupQr(raw: String): Int {
        val incoming = QrSetup.decodeProviders(raw)
        if (incoming.isEmpty()) {
            _qrMessage.value = "No LeakCode provider setup found in that QR."
            return 0
        }
        val current = _providers.value
        val seen = current.map { it.baseUrl.trimEnd('/') + "|" + it.modelId.trim().lowercase(Locale.ROOT) }
            .toMutableSet()
        val additions = mutableListOf<ProviderProfile>()
        for (provider in incoming) {
            val key = provider.baseUrl.trimEnd('/') + "|" + provider.modelId.trim().lowercase(Locale.ROOT)
            if (seen.add(key)) {
                additions += ProviderProfiles.newProfile(
                    name = provider.name,
                    baseUrl = provider.baseUrl,
                    modelId = provider.modelId,
                    apiKey = "",
                )
            }
        }
        if (additions.isEmpty()) {
            _qrMessage.value = "Those setup providers are already configured."
            return 0
        }
        updateProviders(current + additions)
        _qrMessage.value =
            "Added ${additions.size} provider${if (additions.size == 1) "" else "s"} from QR. Add any API keys here; keys are never shared."
        return additions.size
    }

    fun setQrMessage(message: String) {
        _qrMessage.value = message
    }

    private fun recordStrike(decision: String) {
        val g = _guard.value
        _guard.value = g.copy(strikes = g.strikes + 1, lastDecision = decision)
    }

    private fun recordRepair(decision: String) {
        val g = _guard.value
        _guard.value = g.copy(repairs = g.repairs + 1, lastDecision = decision)
    }

    private fun recordDecision(decision: String) {
        _guard.value = _guard.value.copy(lastDecision = decision)
    }

    private fun loadUnlimited(): UnlimitedSettings = UnlimitedSettings(
        master = prefs.getBoolean(KEY_UNLIMITED, true),
        autoContinue = prefs.getBoolean(KEY_AUTO_CONTINUE, true),
        autoResume = prefs.getBoolean(KEY_AUTO_RESUME, true),
        rotateOnLimit = prefs.getBoolean(KEY_ROTATE, true),
        freshWarp = prefs.getBoolean(KEY_FRESH_WARP, true),
        shield = prefs.getBoolean(KEY_SHIELD, true),
        egressMode = prefs.getString(KEY_EGRESS_MODE, EgressMode.MODE_WARP) ?: EgressMode.MODE_WARP,
        customProxy = prefs.getString(KEY_CUSTOM_PROXY, "") ?: "",
        customType = prefs.getString(KEY_CUSTOM_TYPE, EgressMode.TYPE_SOCKS5) ?: EgressMode.TYPE_SOCKS5,
    )

    private fun effectiveRotationOn(): Boolean = _unlimited.value.master && _unlimited.value.rotateOnLimit

    /**
     * Custom proxy pool. The lane writes one custom_proxy per egress_mode.json,
     * so comma/newline/semicolon separated entries become a round-robin pool in
     * LaneRotator (same idea as openhop's custom_proxy_index.txt).
     */
    private fun customModesFromSettings(): List<EgressMode> {
        val u = _unlimited.value
        if (!u.master) return emptyList()
        return CustomProxyPool.parse(u.customProxy, u.customType)
    }

    private fun selectedMode(): EgressMode {
        val u = _unlimited.value
        return EgressMode(
            mode = u.egressMode,
            warpScope = EgressMode.SCOPE_ISOLATED,
            customProxy = u.customProxy,
            customType = u.customType,
        ).normalized()
    }

    /** Saves the OpenCode Unlimited switches and applies routing changes immediately. */
    fun setUnlimited(next: UnlimitedSettings) {
        val clean = next.copy(
            egressMode = next.egressMode.trim().lowercase().takeIf { it in EgressMode.MODES } ?: EgressMode.MODE_WARP,
            customProxy = next.customProxy.trim(),
            customType = if (next.customType.trim().equals(EgressMode.TYPE_HTTP, ignoreCase = true)) {
                EgressMode.TYPE_HTTP
            } else {
                EgressMode.TYPE_SOCKS5
            },
        )
        val previous = _unlimited.value
        _unlimited.value = clean
        prefs.edit()
            .putBoolean(KEY_UNLIMITED, clean.master)
            .putBoolean(KEY_AUTO_CONTINUE, clean.autoContinue)
            .putBoolean(KEY_AUTO_RESUME, clean.autoResume)
            .putBoolean(KEY_ROTATE, clean.rotateOnLimit)
            .putBoolean(KEY_FRESH_WARP, clean.freshWarp)
            .putBoolean(KEY_SHIELD, clean.shield)
            .putString(KEY_EGRESS_MODE, clean.egressMode)
            .putString(KEY_CUSTOM_PROXY, clean.customProxy)
            .putString(KEY_CUSTOM_TYPE, clean.customType)
            .apply()
        _rotation.value = clean.rotateOnLimit
        rotator.freshWarpEnabled = clean.freshWarp
        val modeChanged = previous.egressMode != clean.egressMode ||
            previous.customProxy != clean.customProxy ||
            previous.customType != clean.customType
        debugLog(
            "settings.setUnlimited",
            "master=${clean.master} rotate=${clean.rotateOnLimit} mode=${clean.egressMode} modeChanged=$modeChanged",
        )
        if (!clean.master || !clean.rotateOnLimit) {
            rotator.restoreDirect()
            autoResumeJob?.cancel()
            autoResumeJob = null
        } else {
            viewModelScope.launch {
                val laneOk = laneManager.status()?.ok == true
                debugLog("settings.lane.sync", "laneOk=$laneOk modeChanged=$modeChanged")
                if (laneOk) {
                    if (modeChanged) {
                        val applied = laneManager.applyMode(selectedMode())
                        debugLog("settings.lane.apply", "ok=$applied mode=${selectedMode().mode}")
                    }
                    val egress = rotator.activateLane()
                    debugLog("settings.lane.activate", "ip=${egress?.ip ?: "-"}")
                }
            }
        }
        runner = null
        refreshConnectionStatus()
    }

    /**
     * Reads Termux/lane/WARP/Shizuku state without touching the active route.
     * Single-flight with coalescing: calls while one refresh is running mark
     * one follow-up pass instead of launching overlapping status polls.
     */
    fun refreshConnectionStatus() {
        refreshPending.set(true)
        if (!refreshRunning.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                while (refreshPending.getAndSet(false)) {
                    refreshConnectionStatusOnce()
                }
            } finally {
                refreshRunning.set(false)
                if (refreshPending.getAndSet(false)) refreshConnectionStatus()
            }
        }
    }

    private suspend fun refreshConnectionStatusOnce() {
        val st = runCatching { laneManager.status() }.getOrNull()
        val laneOk = st?.ok == true
        val exitIp = if (laneOk) rotator.route.egress?.ip else null
        val termuxInstalled = TermuxRelay.installed(app)
        val termuxPermission = TermuxRelay.permissionGranted(app)
        val companionInstalled = CompanionLane.installed(app)
        val companionAvailable = CompanionLane.available(app)
        val vpnConsent = warp.hasConsent()
        val shizukuState = ShizukuShell.state(app)
        val protectApplied = prefs.getBoolean(KEY_PROTECT_APPLIED, false)
        val u = _unlimited.value
        val needsVpn = EngineGate.needsVpn(u.master, u.rotateOnLimit, u.egressMode)
        val ready = EngineGate.engineReady(
            termuxInstalled = termuxInstalled,
            termuxPermission = termuxPermission,
            laneOk = laneOk,
            vpnConsent = vpnConsent,
            needsVpn = needsVpn,
            companionAvailable = companionAvailable,
        )
        _connection.value = _connection.value.copy(
            checked = true,
            laneOk = laneOk,
            laneMode = st?.mode.orEmpty(),
            laneScope = st?.warpScope.orEmpty(),
            exitIp = exitIp,
            warpTunnelUp = warp.isUp(),
            vpnConsent = vpnConsent,
            termuxInstalled = termuxInstalled,
            termuxPermission = termuxPermission,
            companionInstalled = companionInstalled,
            companionAvailable = companionAvailable,
            shizuku = ShizukuShell.describe(app),
            shizukuState = shizukuState.name,
            protectApplied = protectApplied,
            protectSummary = prefs.getString(KEY_PROTECT_SUMMARY, "") ?: "",
            engineReady = ready,
        )
    }

    private fun setConnMessage(message: String) {
        _connection.value = _connection.value.copy(message = message)
    }

    private fun withConnBusy(initial: String, block: suspend () -> String?) {
        if (_connection.value.busy) return
        viewModelScope.launch {
            _connection.value = _connection.value.copy(busy = true, message = initial)
            val outcome = runCatching { block() }
            val message = outcome.getOrElse { "Failed: ${it.message ?: it.javaClass.simpleName}" }
            _connection.value = _connection.value.copy(busy = false, message = message ?: _connection.value.message)
            refreshConnectionStatus()
        }
    }

    /** Assembles the embedded Termux APK and opens the installer, or the install-permission page. */
    fun installTermux() {
        withConnBusy("Staging embedded Termux installer...") {
            val apk = withContext(Dispatchers.IO) { AssetStager.stageTermux(app) }
            if (!AssetStager.canRequestInstall(app)) {
                _installEvent.value = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${app.packageName}"),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                "Allow installs from LeakCode, then tap Install Termux again."
            } else {
                _installEvent.value = AssetStager.installIntent(app, apk)
                "Termux installer ready."
            }
        }
    }

    /** Stages and installs the small same-signature lane companion APK. */
    fun installCompanion() {
        withConnBusy("Staging LeakCode lane companion...") {
            val staged = runCatching {
                withContext(Dispatchers.IO) { AssetStager.stageCompanion(app) }
            }
            val apk = staged.getOrNull()
            if (apk == null) {
                "Companion staging failed: ${staged.exceptionOrNull()?.message ?: "unknown error"}"
            } else if (!AssetStager.canRequestInstall(app)) {
                _installEvent.value = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${app.packageName}"),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                "Allow installs from LeakCode, then tap Install lane companion again."
            } else {
                _installEvent.value = AssetStager.installIntent(app, apk)
                "Install the LeakCode lane companion, then come back; pairing continues automatically."
            }
        }
    }

    fun consumeInstallEvent() {
        _installEvent.value = null
    }

    /** One-time Termux setup: copy allow-external-apps=true command and open Termux to paste it. */
    fun enableTermuxExternalApps() {
        val copied = TermuxRelay.copyEnableCommand(app)
        TermuxRelay.openTermux(app)
        setConnMessage(
            if (copied) "Copied the one-line Termux command. Paste it in Termux, press enter, then come back."
            else "Could not copy the Termux setup command.",
        )
    }

    fun requestShizukuPermission() {
        if (!ShizukuShell.installed(app)) {
            setConnMessage("Shizuku is not installed. Install it once to enable Protect.")
            return
        }
        if (!ShizukuShell.alive()) {
            ShizukuShell.openShizuku(app)
            setConnMessage("Shizuku server is not running. Start it in Shizuku, then come back.")
            return
        }
        ShizukuShell.requestPermission { granted ->
            setConnMessage(if (granted) "Shizuku permission granted." else "Shizuku permission denied.")
            if (granted) ShizukuShell.ensureBound(app)
            refreshConnectionStatus()
        }
    }

    /**
     * Prepares Android's system VPN consent prompt for the embedded WARP
     * tunnel. ChatScreen launches it with startActivityForResult so Allow and
     * Cancel both feed back into [vpnConsentResult].
     */
    fun requestVpnConsent() {
        val intent = warp.consentIntent()
        if (intent == null) {
            setConnMessage(
                if (warp.hasConsent()) "Android VPN permission is already granted."
                else "Android's VPN prompt is unavailable on this device. Open VPN settings and allow LeakCode there.",
            )
            refreshConnectionStatus()
            return
        }
        _vpnConsentEvent.value = intent
        setConnMessage(
            "Android will open its system VPN dialog (Connection request) for LeakCode. Tap OK to allow WARP exit rotation; chat works without it.",
        )
    }

    fun consumeVpnConsentEvent() {
        _vpnConsentEvent.value = null
    }

    /** Handles the Android VPN consent dialog result reported by ChatScreen. */
    fun vpnConsentResult(resultOk: Boolean) {
        val granted = resultOk || warp.hasConsent()
        refreshConnectionStatus()
        if (!granted) {
            setConnMessage(
                "VPN permission was cancelled. Chat still works without it; allow WARP VPN again when you want fresh-exit rotation.",
            )
            return
        }
        setConnMessage("Android VPN permission granted. WARP exit rotation is available when the lane is running.")
        if (!_enginePaired.value || _connection.value.busy) return
        val u = _unlimited.value
        val needsVpn = EngineGate.needsVpn(u.master, u.rotateOnLimit, u.egressMode)
        val lanePaired = CompanionLane.available(app) ||
            (TermuxRelay.installed(app) && TermuxRelay.permissionGranted(app))
        if (needsVpn && lanePaired && !_connection.value.laneOk && warp.hasConsent()) {
            startEngineSetup()
        }
    }

    /** Called when no Activity can show the system VPN prompt. */
    fun vpnConsentLaunchFailed(detail: String?) {
        val reason = detail?.takeIf { it.isNotBlank() }
        setConnMessage(
            "Could not open Android's system VPN dialog" +
                (reason?.let { " ($it)" } ?: "") +
                ". Use Open VPN settings below or open Android VPN settings, allow LeakCode there, then refresh.",
        )
        refreshConnectionStatus()
    }

    /** Opens Android's VPN settings as a fallback when the system prompt fails. */
    fun openVpnSettings() {
        val intents = listOf(
            Intent(Settings.ACTION_VPN_SETTINGS),
            Intent(Settings.ACTION_WIRELESS_SETTINGS),
            Intent(Settings.ACTION_SETTINGS),
        )
        val opened = intents.any { intent ->
            runCatching { app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        }
        setConnMessage(
            if (opened) "Opened Android VPN settings. Allow LeakCode there if listed, then come back and refresh."
            else "Could not open Android VPN settings.",
        )
        refreshConnectionStatus()
    }

    /** Records the outcome of the Termux RUN_COMMAND runtime permission request. */
    fun termuxPermissionResult(granted: Boolean) {
        setConnMessage(
            if (granted) "Termux relay permission granted. Enable external apps next, then start the lane."
            else "Termux relay permission denied. Grant com.termux.permission.RUN_COMMAND to continue.",
        )
        refreshConnectionStatus()
    }

    fun openShizuku() {
        ShizukuShell.openShizuku(app)
    }

    /** Opens the Shizuku install page when the helper app is missing. */
    fun openShizukuDownload() {
        val market = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("market://details?id=${ShizukuShell.PACKAGE}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val web = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://shizuku.rikka.app/download/"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val opened = runCatching { app.startActivity(market) }.isSuccess ||
            runCatching { app.startActivity(web) }.isSuccess
        setConnMessage(
            if (opened) "Install Shizuku, start its server, then come back to pair it."
            else "Could not open the Shizuku download page.",
        )
    }

    /** Runs ZappCode's Protect command set through Shizuku. */
    fun protectDevice() {
        val strong = _unlimited.value.shield
        withConnBusy("Applying protection through Shizuku...") {
            val report = Protect.apply(app, strong = strong)
            if (report.ok) {
                prefs.edit()
                    .putBoolean(KEY_PROTECT_APPLIED, true)
                    .putString(KEY_PROTECT_SUMMARY, report.summary)
                    .apply()
            }
            report.summary
        }
    }

    /** Starts the lane (companion first, Termux fallback), applies the mode and activates the route. */
    fun startLane() {
        debugLog("engine.startLane.begin", "companion=${CompanionLane.available(app)}")
        withConnBusy("Starting lane engine...") {
            val companion = CompanionLane.available(app)
            if (!companion) {
                if (!TermuxRelay.installed(app)) return@withConnBusy "Install the lane companion or Termux first."
                if (!TermuxRelay.permissionGranted(app)) return@withConnBusy "Grant Termux RUN_COMMAND permission first."
            }
            val started = laneManager.ensureLane()
            debugLog("engine.startLane.ensureLane", "ok=${started.ok} failure=${started.failure} message=${started.message}")
            if (!started.ok) {
                started.message.ifBlank {
                    "Lane did not start. ${if (companion) "Retry, or open Termux once." else "Open Termux once, run the copied enable command if needed, then retry."}"
                }
            } else {
                laneManager.applyMode(selectedMode())
                val eg = if (effectiveRotationOn()) rotator.activateLane() else null
                if (eg != null) {
                    "Lane ready (${selectedMode().mode}). Exit ${eg.ip}"
                } else {
                    "Lane ready on 127.0.0.1:${TermuxScripts.LANE_PORT}"
                }
            }
        }
    }

    /**
     * Optional engine start: ensures the lane is up, applies the selected
     * egress mode and pins provider calls to the lane. It does not register a
     * fresh WARP identity or run the full rotation ladder; that work stays
     * deferred until the first wall or a manual rotate so onboarding stays fast.
     */
    fun startEngineSetup() {
        if (_connection.value.busy) {
            debugLog("engine.setup.skip", "reason=busy")
            return
        }
        debugLog("engine.setup.begin", "laneOk=${_connection.value.laneOk} rotation=${effectiveRotationOn()}")
        viewModelScope.launch {
            _connection.value = _connection.value.copy(busy = true, message = "Starting the engine...")
            val outcome = runCatching { startEngineInternal() }
            val message = outcome.getOrElse {
                "Engine start failed: ${it.message ?: it.javaClass.simpleName}"
            }
            debugLog("engine.setup.end", "message=${preview(message, 200)}")
            _connection.value = _connection.value.copy(busy = false, message = message)
            refreshConnectionStatus()
        }
    }

    private suspend fun startEngineInternal(): String {
        val companion = CompanionLane.available(app)
        if (!companion) {
            if (!TermuxRelay.installed(app)) return "Install the lane companion or Termux first."
            if (!TermuxRelay.permissionGranted(app)) {
                return "Allow LeakCode to run commands in Termux first."
            }
        }
        var mode = selectedMode()
        if (mode.mode == EgressMode.MODE_CUSTOM && mode.customProxy.isBlank()) {
            mode = EgressMode(mode = EgressMode.MODE_WARP, warpScope = EgressMode.SCOPE_ISOLATED)
        }
        if (effectiveRotationOn() && mode.mode == EgressMode.MODE_WARP && !warp.hasConsent()) {
            return "Allow the WARP VPN consent dialog first."
        }
        _connection.value = _connection.value.copy(message = "Starting the lane engine...")
        val started = laneManager.ensureLane()
        debugLog("engine.ensureLane.result", "ok=${started.ok} failure=${started.failure} message=${started.message}")
        if (!started.ok) {
            return started.message.ifBlank {
                "Lane did not answer. ${if (companion) "Retry the engine start." else "Paste the one-line command in Termux, then come back and retry."}"
            }
        }
        _connection.value = _connection.value.copy(message = "Applying ${mode.mode} lane mode...")
        val applied = laneManager.applyMode(mode)
        debugLog("engine.applyMode.result", "ok=$applied mode=${mode.mode}")
        if (!applied) return "Could not apply ${mode.mode} lane mode."
        if (!effectiveRotationOn()) {
            return "Lane running on 127.0.0.1:${TermuxScripts.LANE_PORT}. Rotation is off."
        }
        _connection.value = _connection.value.copy(message = "Proving the lane exit...")
        val egress = runCatching { rotator.activateLane() }.getOrNull()
        val ip = egress?.ip
        return if (ip.isNullOrBlank()) {
            "Lane running on ${mode.mode}; exit not proven yet. Chat still works directly."
        } else {
            "Lane running. Exit $ip via ${mode.mode}."
        }
    }

    /** Clears client-side lockouts, pending auto jobs and lane pause/fallback flags. */
    fun clearLockout() {
        autoResumeJob?.cancel()
        autoResumeJob = null
        autoContinueJob?.cancel()
        autoContinueJob = null
        autoContinuePending = false
        clearHoldNotice()
        lastRotationFailure = null
        lastRotationFailureKind = null
        val cleared = lockoutStore.clearAll()
        recordDecision("lockout cleared")
        viewModelScope.launch {
            runCatching { store.clear(sessionId) }
            runCatching { laneManager.clearLockout() }
            _status.value = "Lockout cleared ($cleared active window${if (cleared == 1) "" else "s"})."
        }
        setConnMessage("Lockout cleared.")
        refreshConnectionStatus()
    }

    private fun restoreConversation() {
        val archive = conversationStore.load()
        storedSessions += archive.sessions.filter { it.id.isNotBlank() }
        if (storedSessions.isEmpty()) {
            val now = System.currentTimeMillis()
            storedSessions += StoredSession(
                id = newSessionId(),
                title = "New chat",
                createdAt = now,
                updatedAt = now,
                items = emptyList(),
            )
        }
        sessionId = archive.activeId?.takeIf { id -> storedSessions.any { it.id == id } }
            ?: storedSessions.maxByOrNull { it.updatedAt }?.id
            ?: storedSessions.first().id
        val valid = storedSessions.map { it.id }.toSet()
        val restoredTabs = loadIdList(KEY_OPEN_TABS).filter { it in valid }
        _openTabs.value = if (sessionId in restoredTabs) restoredTabs else restoredTabs + sessionId
        saveOpenTabs()
        _pinnedSessions.value = _pinnedSessions.value.filter { it in valid }
        loadDrafts(valid)
        loadActiveIntoUi()
        publishSessions()
    }

    private fun newSessionId(): String = "s-" + UUID.randomUUID().toString()

    private fun parseKind(raw: String): Kind =
        runCatching { Kind.valueOf(raw) }.getOrDefault(Kind.ASSISTANT)

    private fun loadActiveIntoUi() {
        val session = storedSessions.firstOrNull { it.id == sessionId } ?: return
        val items = session.items.map { Item(it.id, parseKind(it.kind), it.text) }
        _items.value = items
        nextId = (items.maxOfOrNull { it.id } ?: 0L) + 1
        lastPrompt = items.lastOrNull { it.kind == Kind.USER && it.text.isNotBlank() }?.text
        thinkingId = null
        synchronized(streamLock) {
            pendingStream.clear()
            mainHandler.removeCallbacks(flushRunnable)
            flushScheduled = false
        }
    }

    private fun publishSessions() {
        _sessions.value = storedSessions
            .sortedByDescending { it.updatedAt }
            .map { session ->
                val title = prefs.getString(titleKey(session.id), null)
                    ?.takeIf { it.isNotBlank() } ?: session.title
                val hasError = session.items.any { parseKind(it.kind) == Kind.ERROR }
                SessionSummary(session.id, title, session.updatedAt, session.id == sessionId, hasError)
            }
    }

    private fun saveArchive() {
        val snapshot = SessionArchive(activeId = sessionId, sessions = storedSessions.toList())
        persistence.execute { conversationStore.save(snapshot) }
    }

    private fun trimStoredSessions() {
        val trimmed = ConversationStore.trim(storedSessions.toList(), sessionId)
        if (trimmed.size != storedSessions.size) {
            storedSessions.clear()
            storedSessions += trimmed
        }
    }

    /**
     * Snapshot the active transcript into [storedSessions] and queue a write.
     * Called on the main thread at turn boundaries; only the active transcript
     * has pending state, so no other writer can race the snapshot.
     */
    private fun persistCurrent() {
        val index = storedSessions.indexOfFirst { it.id == sessionId }
        if (index < 0) return
        val items = _items.value
            .filter { it.kind != Kind.THINKING && !(it.kind == Kind.ASSISTANT && it.text.isBlank()) }
            .map { StoredItem(it.id, it.kind.name, it.text) }
        val previous = storedSessions[index]
        storedSessions[index] = previous.copy(
            title = ConversationStore.titleFor(items),
            updatedAt = System.currentTimeMillis(),
            items = items,
        )
        trimStoredSessions()
        publishSessions()
        saveArchive()
    }

    /** Searches the live active transcript plus every saved conversation. */
    fun searchSessions(query: String): List<SearchHit> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val hits = mutableListOf<SearchHit>()
        storedSessions
            .sortedByDescending { it.updatedAt }
            .forEach { session ->
                val items = if (session.id == sessionId) {
                    _items.value
                } else {
                    session.items.map { Item(it.id, parseKind(it.kind), it.text) }
                }
                items
                    .filter { it.kind != Kind.THINKING && it.text.isNotBlank() && it.text.contains(q, ignoreCase = true) }
                    .forEach { item -> hits += SearchHit(session.id, session.title, item) }
            }
        return hits
    }

    private fun ProviderProfile.toForm(): ProviderForm = ProviderForm(baseUrl, modelId, apiKey)

    private fun loadProviders(): List<ProviderProfile> {
        val stored = prefs.getString(KEY_PROVIDERS, null)
        if (stored != null) return ProviderProfiles.decode(stored)
        return ProviderProfiles.migrateLegacy(
            prefs.getString(KEY_BASE, null),
            prefs.getString(KEY_MODEL, null),
            prefs.getString(KEY_KEY, ""),
        )
    }

    private fun runnerFor(form: ProviderForm): TurnRunner {
        runner?.let { return it }
        val entries = LinkedHashMap<String, InMemoryProviderDirectory.Entry>()
        for (profile in _providers.value) {
            val curated = OpenAiCompatAdapter.curatedModelsFor(profile.baseUrl)
            val adapter = OpenAiCompatAdapter(
                id = profile.id,
                defaultBaseUrl = profile.baseUrl,
                client = rotator.client,
                curatedModels = curated,
            )
            val config = ProviderConfig(
                id = profile.id,
                baseUrl = profile.baseUrl,
                modelId = profile.modelId,
                contextWindow = OpenAiCompatAdapter.contextWindowFor(profile.baseUrl, profile.modelId),
                keyAlias = ProviderProfiles.proofStamp(profile),
                customModel = curated.none { it.id == profile.modelId },
            )
            entries[profile.id] = InMemoryProviderDirectory.Entry(config, adapter, profile.apiKey)
        }
        if (entries.isEmpty()) {
            // ProviderProfiles.sanitize guarantees a free fallback; kept for safety.
            val curated = OpenAiCompatAdapter.curatedModelsFor(form.baseUrl)
            val adapter = OpenAiCompatAdapter(
                id = "primary",
                defaultBaseUrl = form.baseUrl,
                client = rotator.client,
                curatedModels = curated,
            )
            val config = ProviderConfig(
                id = "primary",
                baseUrl = form.baseUrl,
                modelId = form.modelId,
                contextWindow = form.contextWindow,
                keyAlias = "primary",
                customModel = curated.none { it.id == form.modelId },
            )
            entries["primary"] = InMemoryProviderDirectory.Entry(config, adapter, form.apiKey)
        }
        val directory = InMemoryProviderDirectory(entries)
        return TurnRunner(
            engine = engine,
            directory = directory,
            store = store,
            scope = viewModelScope,
            compactor = Compactor { _, history, window -> compactHistory(history, window) },
            rotator = if (effectiveRotationOn()) rotator else null,
            clock = System::currentTimeMillis,
            onDebug = { e, d -> debugLog(e, d) },
        ).also { runner = it }
    }

    /**
     * Trims the oldest transcript rows alongside the sliding-window history
     * so the UI, the next turn's history, and the retry all agree.
     */
    private fun compactHistory(history: List<ChatMessage>, contextWindow: Int): List<ChatMessage>? {
        val compacted = historyCompactor.compact(history, contextWindow) ?: return null
        var remaining = history.size - compacted.size
        _items.value = _items.value.filter { item ->
            if (item.kind == Kind.THINKING || item.kind == Kind.ERROR) return@filter false
            if (remaining > 0 && item.text.isNotBlank() &&
                (item.kind == Kind.USER || item.kind == Kind.ASSISTANT)
            ) {
                remaining--
                false
            } else {
                true
            }
        }
        thinkingId = null
        persistCurrent()
        return compacted
    }

    fun setRotationEnabled(enabled: Boolean) {
        _rotation.value = enabled
        prefs.edit().putBoolean(KEY_ROTATE, enabled).apply()
        val u = _unlimited.value
        if (u.rotateOnLimit != enabled) {
            _unlimited.value = u.copy(rotateOnLimit = enabled)
        }
        val on = enabled && _unlimited.value.master
        if (!on) {
            rotator.restoreDirect()
        } else {
            viewModelScope.launch {
                if (laneManager.status()?.ok == true) rotator.activateLane()
            }
        }
        runner = null
        _status.value = if (enabled) {
            "Exit rotation on."
        } else {
            "Exit rotation off - direct route restored; Clock walls hold instead."
        }
        refreshConnectionStatus()
    }

    private fun debugLog(event: String, detail: String = "") {
        if (_uiPrefs.value.debugLog) DebugLog.append(app, event, detail)
    }

    private fun preview(text: String, limit: Int = 240): String {
        val oneLine = text.replace('\n', ' ').replace('\r', ' ').trim()
        return if (oneLine.length > limit) oneLine.take(limit) + "..." else oneLine
    }

    /** Manual rotate from the header; also forgets the old spent exits' hold on the UI. */
    fun rotateNow() {
        if (_busy.value) return
        debugLog("rotate.manual.start", "model=${activeModel ?: _form.value.modelId}")
        withConnBusy("Rotating exit...") {
            _status.value = "Rotating exit..."
            val res = rotator.rotate()
            debugLog(
                "rotate.manual.result",
                "ok=${res.ok} ip=${res.ip ?: "-"} proxy=${res.proxy ?: "-"} tried=${res.tried} " +
                    "failure=${res.failure} message=${res.message}",
            )
            _status.value = if (res.ok) {
                "New exit ${res.ip ?: "?"} (tried ${res.tried})"
            } else {
                "Rotation failed: ${res.message}"
            }
            if (res.ok) {
                recordRepair("manual rotate -> ${res.ip ?: "?"}")
                "New exit ${res.ip ?: "?"} via ${res.proxy ?: "?"}"
            } else {
                recordStrike("manual rotate failed: ${res.message}")
                "Rotation failed: ${res.message}"
            }
        }
    }

    fun send(raw: String) {
        submit(raw, resetRecovery = true)
    }

    private fun submit(raw: String, resetRecovery: Boolean) {
        val text = raw.trim()
        if (text.isEmpty() || _busy.value) return
        if (resetRecovery) resetRecoveryState()
        if (resetRecovery || lastPrompt == null) lastPrompt = text
        setDraft(sessionId, "")
        debugLog(
            "user.send",
            "model=${activeModel ?: _form.value.modelId} base=${_form.value.baseUrl} " +
                "chars=${text.length} text=${preview(text)}",
        )
        append(Kind.USER, text)
        persistCurrent()
        startTurn()
    }

    private fun resetRecoveryState() {
        autoContinuePending = false
        autoContinueCount = 0
        autoResumeAttempt = 0
        autoContinueJob?.cancel()
        autoContinueJob = null
        autoResumeJob?.cancel()
        autoResumeJob = null
        lastRotationFailure = null
        lastRotationFailureKind = null
        clearHoldNotice()
    }

    /** Removes the transient long-hold/auto-resume explanation once the turn moves on. */
    private fun clearHoldNotice() {
        val id = holdNoticeId ?: return
        holdNoticeId = null
        _items.value = _items.value.filterNot { it.id == id }
    }

    /** Inserts or updates the single explanation bubble for holds and auto-resume. */
    private fun updateHoldNotice(text: String) {
        val existing = holdNoticeId
        if (existing == null) {
            holdNoticeId = append(Kind.ERROR, text)
        } else {
            _items.value = _items.value.map { item ->
                if (item.id == existing) item.copy(text = text) else item
            }
        }
    }

    private fun rotationActionHint(): String {
        val hint = RotationGuidance.action(lastRotationFailureKind)
        return hint.ifBlank { "Tap retry, or check Settings > Engine & recovery." }
    }

    private fun providerIsFree(id: String?): Boolean {
        val base = _providers.value.firstOrNull { it.id == id }?.baseUrl
            ?: _form.value.baseUrl
        return FreeModels.isFreeBase(base)
    }

    private fun lockoutKeyFor(wall: Wall): String? = when (wall) {
        is Wall.Clock -> if (providerIsFree(null)) "free-limit" else "usage_limit"
        else -> LockoutStore.lockoutKeyFor(
            if (wall is Wall.Down) wall.status else 0,
            if (wall is Wall.Down) wall.detail else null,
        )
    }

    /**
     * Auto-resume after a final failure (429 after hop budget, exhausted
     * failover, or transient transport). Mirrors OpenCode Unlimited: clear the
     * lockout flags, rotate the exit when the lane is up, back off on ZappCode's
     * wall ladder, then send `continue` for the same turn.
     */
    private fun maybeScheduleAutoResume(wall: Wall?): Boolean {
        val u = _unlimited.value
        if (!u.master || !u.autoResume) return false
        if (wall != null && wall !is Wall.Clock && wall !is Wall.Down) return false
        if (autoResumeAttempt >= MAX_AUTO_RESUMES) return false
        if (_items.value.none { it.kind == Kind.USER || (it.kind == Kind.ASSISTANT && it.text.isNotBlank()) }) {
            return false
        }
        val rung = autoResumeAttempt
        autoResumeAttempt++
        val attemptNumber = autoResumeAttempt
        val delayMs = WallCore.freeWallLadderMs(rung)
        val secs = (delayMs / 1000).coerceAtLeast(1)
        val free = providerIsFree(null)
        val reason = if (free && wall is Wall.Clock) {
            "Free usage limit reached"
        } else {
            RecoveryText.wallSummary(wall)
        }
        recordDecision("auto-resume in ${secs}s (attempt $attemptNumber/$MAX_AUTO_RESUMES): $reason")
        debugLog(
            "autoResume.schedule",
            "attempt=$attemptNumber/$MAX_AUTO_RESUMES delayMs=$delayMs free=$free reason=$reason",
        )
        autoResumeJob?.cancel()
        autoResumeJob = viewModelScope.launch {
            _status.value = RecoveryText.autoResumeStatus(wall, attemptNumber, MAX_AUTO_RESUMES, secs, free)
            updateHoldNotice(
                "$reason. Auto-resume in ${secs}s (attempt $attemptNumber/$MAX_AUTO_RESUMES). " +
                    "Exit rotation runs first when enabled.",
            )
            persistCurrent()
            delay(delayMs)
            autoResumeJob = null
            if (_busy.value || activeAssistantId != null) return@launch
            lockoutStore.clearAll()
            recordRepair("auto-resume $attemptNumber/$MAX_AUTO_RESUMES")
            runCatching { laneManager.clearLockout() }
            var rotationNote = ""
            var rotationHint = ""
            if (effectiveRotationOn()) {
                _status.value = "Rotating exit for recovery (attempt $attemptNumber/$MAX_AUTO_RESUMES)…"
                debugLog("rotation.auto.start", "attempt=$attemptNumber/$MAX_AUTO_RESUMES reason=$reason")
                val outcome = runCatching { rotator.rotate() }
                val res = outcome.getOrNull()
                val error = outcome.exceptionOrNull()
                when {
                    error != null -> {
                        val detail = error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
                        debugLog("rotation.auto.result", "ok=false error=$detail")
                        lastRotationFailure = "rotation error: $detail"
                        lastRotationFailureKind = RotateFailure.NO_CLEAN_EXIT
                        rotationHint = rotationActionHint()
                        rotationNote = "Exit rotation failed: ${lastRotationFailure}."
                        recordStrike("auto-resume $lastRotationFailure")
                    }
                    res != null && res.ok && !res.ip.isNullOrBlank() -> {
                        debugLog(
                            "rotation.auto.result",
                            "ok=true ip=${res.ip} proxy=${res.proxy ?: "-"} tried=${res.tried} message=${res.message}",
                        )
                        lastRotationFailure = null
                        lastRotationFailureKind = null
                        _connection.value = _connection.value.copy(exitIp = res.ip)
                        recordDecision("auto-resume rotated -> ${res.ip}")
                        rotationNote = "New exit ${res.ip} via ${res.proxy ?: "lane"}."
                    }
                    else -> {
                        val message = res?.message?.takeIf { it.isNotBlank() } ?: "no clean exit"
                        debugLog(
                            "rotation.auto.result",
                            "ok=false ip=${res?.ip ?: "-"} proxy=${res?.proxy ?: "-"} tried=${res?.tried ?: 0} " +
                                "failure=${res?.failure ?: RotateFailure.NONE} message=$message",
                        )
                        lastRotationFailure = message
                        lastRotationFailureKind = res?.failure?.takeIf { it != RotateFailure.NONE }
                            ?: RotateFailure.NO_CLEAN_EXIT
                        rotationHint = rotationActionHint()
                        rotationNote = "Exit rotation failed: $message."
                        recordStrike("auto-resume rotation failed: $message")
                    }
                }
            } else {
                debugLog("rotation.auto.skipped", "reason=rotation_disabled")
                rotationNote = "Exit rotation is off."
            }
            updateHoldNotice(
                buildString {
                    append(reason)
                    append(". ")
                    if (rotationNote.isNotBlank()) append(rotationNote).append(' ')
                    if (rotationHint.isNotBlank()) append(rotationHint).append(' ')
                    append("Sending continue (attempt $attemptNumber/$MAX_AUTO_RESUMES).")
                },
            )
            _status.value = null
            append(Kind.USER, AUTO_CONTINUE_PROMPT)
            persistCurrent()
            // Keep the explanation bubble visible until the next reply starts.
            startTurn(keepNotice = true)
        }
        return true
    }

    /** Re-sends the last prompt after an error; drops the failed error/empty reply rows. */
    fun retry() {
        if (_busy.value) return
        if (lastPrompt == null) return
        resetRecoveryState()
        _items.value = _items.value.filterNot {
            it.kind == Kind.ERROR || (it.kind == Kind.ASSISTANT && it.text.isBlank())
        }
        persistCurrent()
        startTurn()
    }

    private fun startTurn(keepNotice: Boolean = false) {
        val form = _form.value
        if (!keepNotice) clearHoldNotice()
        // Keep lastRotationFailure across auto-resume so a repeat failure still
        // explains why the previous rotation did not happen.
        thinkingId = null
        val assistantId = append(Kind.ASSISTANT, "")
        _busy.value = true
        _status.value = null
        _latencyMs.value = null
        sendStartedAt = System.currentTimeMillis()

        val history = buildHistory()
        activeAssistantId = assistantId
        activeModel = form.modelId
        debugLog(
            "turn.start",
            "model=${form.modelId} base=${form.baseUrl} messages=${history.size} " +
                "rotation=${effectiveRotationOn()} keepNotice=$keepNotice " +
                "timeoutsMs=connect:${baseClient.connectTimeoutMillis},read:${baseClient.readTimeoutMillis}," +
                "write:${baseClient.writeTimeoutMillis},call:${baseClient.callTimeoutMillis}",
        )
        try {
            activeJob = runnerFor(form).send(sessionId, history) { event -> onEvent(event, assistantId) }
        } catch (t: Throwable) {
            onEvent(TurnEvent.Failed(Wall.Fatal(t)), assistantId)
        }
    }

    /** Stops the active generation, keeping any partial text already streamed. */
    fun stop() {
        if (!_busy.value) return
        debugLog("turn.stop", "session=${sessionId.take(8)}")
        resetRecoveryState()
        val assistantId = activeAssistantId
        interruptActiveTurn()
        val hadText = assistantId != null &&
            _items.value.any { it.id == assistantId && it.kind == Kind.ASSISTANT && it.text.isNotBlank() }
        _status.value = "Stopped"
        if (!hadText) {
            append(Kind.ERROR, "Stopped before any reply.")
        }
        persistCurrent()
    }

    /** Cancels any active turn and starts a fresh conversation. */
    fun newChat() {
        if (interruptActiveTurn()) persistCurrent()
        val now = System.currentTimeMillis()
        val session = StoredSession(
            id = newSessionId(),
            title = "New chat",
            createdAt = now,
            updatedAt = now,
            items = emptyList(),
        )
        storedSessions += session
        sessionId = session.id
        ensureTab(session.id)
        trimStoredSessions()
        loadActiveIntoUi()
        publishSessions()
        saveArchive()
        _status.value = null
        _latencyMs.value = null
    }

    /** Switches to a saved conversation; cancels any in-flight turn on the old one. */
    fun selectSession(id: String) {
        if (id == sessionId) return
        if (storedSessions.none { it.id == id }) return
        if (interruptActiveTurn()) persistCurrent()
        sessionId = id
        ensureTab(id)
        loadActiveIntoUi()
        publishSessions()
        saveArchive()
        _status.value = null
        _latencyMs.value = null
    }

    /** Deletes a saved conversation; deleting the last one opens a fresh chat. */
    fun deleteSession(id: String) {
        if (storedSessions.none { it.id == id }) return
        val wasActive = id == sessionId
        if (wasActive) {
            interruptActiveTurn()
            storedSessions.removeAll { it.id == id }
            if (storedSessions.isEmpty()) {
                val now = System.currentTimeMillis()
                storedSessions += StoredSession(
                    id = newSessionId(),
                    title = "New chat",
                    createdAt = now,
                    updatedAt = now,
                    items = emptyList(),
                )
            }
            sessionId = storedSessions.maxByOrNull { it.updatedAt }!!.id
            loadActiveIntoUi()
            _status.value = null
            _latencyMs.value = null
        } else {
            storedSessions.removeAll { it.id == id }
        }
        _openTabs.value = _openTabs.value.filterNot { it == id }
        if (wasActive) ensureTab(sessionId)
        saveOpenTabs()
        if (id in _pinnedSessions.value) {
            _pinnedSessions.value = _pinnedSessions.value - id
            saveIdList(KEY_PINNED_SESSIONS, _pinnedSessions.value)
        }
        _drafts.value = _drafts.value - id
        prefs.edit().remove(draftKey(id)).remove(titleKey(id)).apply()
        publishSessions()
        saveArchive()
    }

    /** Clears the active transcript in place and keeps the session. */
    fun clearCurrent() {
        interruptActiveTurn()
        _items.value = emptyList()
        nextId = 1L
        lastPrompt = null
        _status.value = null
        _latencyMs.value = null
        thinkingId = null
        persistCurrent()
    }

    /** Cancels an in-flight turn; returns true when one was actually active. */
    private fun interruptActiveTurn(): Boolean {
        resetRecoveryState()
        val assistantId = activeAssistantId
        val wasActive = _busy.value || activeJob != null || activeAssistantId != null
        debugLog("turn.interrupt", "wasActive=$wasActive busy=${_busy.value}")
        activeAssistantId = null
        activeJob?.cancel()
        activeJob = null
        runner?.cancel(sessionId)
        flushStreamNow()
        _items.value = _items.value.filterNot { item ->
            item.kind == Kind.THINKING ||
                (item.id == assistantId && item.kind == Kind.ASSISTANT && item.text.isBlank())
        }
        thinkingId = null
        _busy.value = false
        return wasActive
    }

    private fun buildHistory(): List<ChatMessage> = _items.value
        .filter { it.text.isNotBlank() && (it.kind == Kind.USER || it.kind == Kind.ASSISTANT) }
        .map {
            ChatMessage(
                role = if (it.kind == Kind.USER) Role.USER else Role.ASSISTANT,
                content = it.text,
            )
        }

    private fun providerLabel(id: String): String =
        _providers.value.firstOrNull { it.id == id }?.name ?: id

    private fun onEvent(event: TurnEvent, assistantId: Long) {
        if (activeAssistantId != assistantId) return
        when (event) {
            is TurnEvent.TextDelta -> {
                clearHoldNotice()
                lastRotationFailure = null
                lastRotationFailureKind = null
                if (_latencyMs.value == null && sendStartedAt > 0L) {
                    _latencyMs.value = (System.currentTimeMillis() - sendStartedAt).toInt().coerceAtLeast(0)
                }
                val firstText = _items.value.firstOrNull { it.id == assistantId }?.text.isNullOrEmpty()
                if (firstText) {
                    debugLog(
                        "response.text",
                        "model=${activeModel ?: "?"} chars=${event.text.length} text=${preview(event.text)}",
                    )
                }
                appendTo(assistantId, event.text)
            }
            is TurnEvent.ThinkingDelta -> appendTo(thinkingIdFor(assistantId), event.text)
            is TurnEvent.Held -> {
                val remaining = Classifier.formatRemaining(event.until - System.currentTimeMillis())
                val label = providerLabel(event.providerId)
                val free = providerIsFree(event.providerId)
                debugLog("wall.held", "provider=$label free=$free remaining=$remaining until=${event.until}")
                recordDecision("hold $label")
                _status.value = if (free) {
                    "Free usage limit on $label - auto-retry in $remaining (tap stop to cancel)"
                } else {
                    "Usage limit on $label - auto-retry in $remaining (tap stop to cancel)"
                }
                val notice = buildString {
                    if (free) {
                        append("Free usage limit reached on $label. The free endpoint asked to wait $remaining.")
                    } else {
                        append("Usage limit reached on $label. The provider asked to wait $remaining.")
                    }
                    lastRotationFailure?.takeIf { it.isNotBlank() }?.let {
                        append(" Exit rotation failed: $it.")
                        val hint = RotationGuidance.action(lastRotationFailureKind)
                        if (hint.isNotBlank()) append(" $hint")
                    }
                    if (free) {
                        append(
                            " To skip the wait, allow WARP VPN and start the lane in Settings > Engine & recovery, " +
                                "or add your own provider/API key in Settings > Providers.",
                        )
                    }
                    append(" Tap the stop button next to the input to cancel this wait.")
                }
                updateHoldNotice(notice)
                persistCurrent()
            }
            is TurnEvent.Failover -> {
                debugLog("turn.failover", "from=${event.from?.let(::providerLabel) ?: "-"} to=${providerLabel(event.to)}")
                recordStrike("failover -> ${providerLabel(event.to)}")
                _status.value =
                    "Switched provider: ${event.from?.let(::providerLabel) ?: "?"} to ${providerLabel(event.to)}"
            }
            is TurnEvent.Rotating -> {
                debugLog("rotation.turn.start", "provider=${providerLabel(event.providerId)}")
                lockoutStore.record(if (providerIsFree(event.providerId)) "free-limit" else "usage_limit")
                recordStrike("rotating exit")
                lastRotationFailure = null
                lastRotationFailureKind = null
                _status.value = "Exit metered on ${providerLabel(event.providerId)} - rotating exit…"
            }
            is TurnEvent.Rotated -> {
                debugLog(
                    "rotation.turn.result",
                    "ok=true provider=${providerLabel(event.providerId)} ip=${event.egressIp ?: "-"} message=${event.message}",
                )
                lastRotationFailure = null
                lastRotationFailureKind = null
                recordRepair("rotated -> ${event.egressIp ?: "?"}")
                _status.value = "New exit ${event.egressIp ?: "?"} - retrying ${providerLabel(event.providerId)}"
            }
            is TurnEvent.RotateFailed -> {
                debugLog(
                    "rotation.turn.result",
                    "ok=false failure=${event.failure} message=${event.message}",
                )
                lastRotationFailure = event.message
                lastRotationFailureKind = event.failure.takeIf { it != RotateFailure.NONE }
                recordStrike("rotation failed: ${event.message}")
                _status.value = "Rotation failed (${event.message}) - falling back"
            }
            is TurnEvent.RouteRestored -> {
                debugLog("rotation.route_restored", "provider=${providerLabel(event.providerId)}")
                recordDecision("route restored direct")
                _status.value = "Proxy exit failed - back on direct connection, retrying ${providerLabel(event.providerId)}"
            }
            is TurnEvent.Compacting -> {
                recordDecision("compacting")
                _status.value = "Compacting conversation…"
            }
            is TurnEvent.Compacted -> {
                recordRepair("compacted (${event.dropped} dropped)")
                _status.value = "Compacted conversation (trimmed ${event.dropped} older messages) - retrying"
            }
            is TurnEvent.ContinuationNeeded -> {
                val u = _unlimited.value
                if (u.master && u.autoContinue) {
                    autoContinuePending = true
                    _status.value =
                        "Output limit reached - sending continue (${autoContinueCount + 1}/$MAX_AUTO_CONTINUES)"
                }
            }
            is TurnEvent.Finished -> {
                flushStreamNow()
                clearHoldNotice()
                lastRotationFailure = null
                lastRotationFailureKind = null
                dropEmptyReply(assistantId)
                collapseThinking()
                stampReply(assistantId)
                val reply = _items.value.firstOrNull { it.id == assistantId }?.text.orEmpty()
                debugLog(
                    "response.finished",
                    "provider=${providerLabel(event.providerId)} model=${activeModel ?: "?"} " +
                        "chars=${reply.length} text=${preview(reply, 500)}",
                )
                _busy.value = false
                activeJob = null
                activeAssistantId = null
                autoResumeAttempt = 0
                val continuePending = autoContinuePending
                autoContinuePending = false
                val u = _unlimited.value
                val canContinue = continuePending && u.master && u.autoContinue &&
                    autoContinueCount < MAX_AUTO_CONTINUES
                if (canContinue) {
                    autoContinueCount++
                    recordRepair("auto-continue $autoContinueCount/$MAX_AUTO_CONTINUES")
                    _status.value =
                        "Output limit reached - continuing (${autoContinueCount}/$MAX_AUTO_CONTINUES)"
                    persistCurrent()
                    autoContinueJob?.cancel()
                    autoContinueJob = viewModelScope.launch {
                        delay(AUTO_CONTINUE_DELAY_MS)
                        autoContinueJob = null
                        if (_busy.value || activeAssistantId != null) return@launch
                        append(Kind.USER, AUTO_CONTINUE_PROMPT)
                        persistCurrent()
                        startTurn()
                    }
                } else {
                    _status.value = if (continuePending && u.master && u.autoContinue) {
                        "Auto-continue limit reached ($MAX_AUTO_CONTINUES)."
                    } else {
                        null
                    }
                    persistCurrent()
                }
            }
            is TurnEvent.Blocked -> {
                debugLog("turn.blocked", "reason=${event.reason}")
                flushStreamNow()
                clearHoldNotice()
                _status.value = null
                _busy.value = false
                activeJob = null
                activeAssistantId = null
                dropEmptyReply(assistantId)
                dropThinking()
                val msg = when (event.reason) {
                    BlockReason.NeedsAuth -> "Provider rejected the API key (401/403). Fix it in Settings > Providers."
                    BlockReason.PolicyRefusal -> "The model refused this request."
                    BlockReason.NoProviders -> "No providers configured."
                }
                val auto = event.reason == BlockReason.NoProviders && maybeScheduleAutoResume(null)
                if (!auto) {
                    append(Kind.ERROR, msg)
                    persistCurrent()
                }
            }
            is TurnEvent.Failed -> {
                flushStreamNow()
                clearHoldNotice()
                _status.value = null
                _busy.value = false
                activeJob = null
                activeAssistantId = null
                dropEmptyReply(assistantId)
                dropThinking()
                val wall = event.wall
                debugLog(
                    "turn.failed",
                    "summary=${RecoveryText.wallSummary(wall)} status=${(wall as? Wall.Down)?.status ?: 0} " +
                        "detail=${(wall as? Wall.Down)?.detail.orEmpty()}",
                )
                lockoutKeyFor(wall)?.let { lockoutStore.record(it) }
                val auto = maybeScheduleAutoResume(wall)
                if (!auto) {
                    val msg = when (wall) {
                        is Wall.Clock -> "Rate limit still active after recovery (wait " +
                            "${Classifier.formatRemaining(wall.retryAfterMs)}) - try again shortly."
                        Wall.Size -> "Conversation is too large for this model's context window."
                        is Wall.Down -> buildString {
                            append("Send failed: provider unavailable")
                            if (wall.status > 0) append(" (HTTP ${wall.status})")
                            wall.detail?.takeIf { it.isNotBlank() }?.let { append(" - $it") }
                        }
                        Wall.Unauthorized -> "Send failed: provider rejected the API key (401/403)."
                        is Wall.Policy -> "Send failed: request refused - ${wall.message}"
                        is Wall.Fatal -> {
                            val cause = wall.cause
                            val detail = cause?.message?.takeIf { it.isNotBlank() } ?: cause?.javaClass?.simpleName
                            "Send failed: unexpected error" + (detail?.let { " - $it" } ?: "")
                        }
                    }
                    val withRotation = buildString {
                        append(msg)
                        if (!lastRotationFailure.isNullOrBlank()) {
                            append(" Exit rotation failed: $lastRotationFailure.")
                            append(" ${rotationActionHint()}")
                        }
                    }
                    append(Kind.ERROR, withRotation)
                    persistCurrent()
                }
            }
        }
    }

    private var thinkingId: Long? = null

    private fun thinkingIdFor(assistantId: Long): Long {
        thinkingId?.let { return it }
        val id = append(Kind.THINKING, "")
        thinkingId = id
        return id
    }

    private fun append(kind: Kind, text: String): Long {
        val id = nextId++
        _items.value = _items.value + Item(id, kind, text)
        return id
    }

    /**
     * Stream chunks are buffered and flushed to the UI list at most every
     * [STREAM_FLUSH_MS]; terminal events force a synchronous flush so the final
     * text is never lost. Only one list copy is made per flush, not per token.
     */
    private fun appendTo(id: Long, chunk: String) {
        synchronized(streamLock) {
            pendingStream.getOrPut(id) { StringBuilder() }.append(chunk)
            if (!flushScheduled) {
                flushScheduled = true
                mainHandler.postDelayed(flushRunnable, STREAM_FLUSH_MS)
            }
        }
    }

    private fun flushStreamNow() {
        synchronized(streamLock) {
            mainHandler.removeCallbacks(flushRunnable)
            flushScheduled = false
        }
        flushStream()
    }

    private fun flushStream() {
        val updates: Map<Long, String> = synchronized(streamLock) {
            flushScheduled = false
            if (pendingStream.isEmpty()) return
            val copy = pendingStream.mapValues { it.value.toString() }
            pendingStream.clear()
            copy
        }
        _items.value = _items.value.map { item ->
            val extra = updates[item.id]
            if (extra != null) item.copy(text = item.text + extra) else item
        }
    }

    /** Removes an empty streaming placeholder when the turn fails before any text. */
    private fun dropEmptyReply(assistantId: Long) {
        synchronized(streamLock) { pendingStream.remove(assistantId) }
        _items.value = _items.value.filterNot {
            (it.id == assistantId || it.kind == Kind.THINKING) && it.text.isBlank()
        }
    }

    /** Reasoning is live scratch; don't leave raw thinking rows on failed turns. */
    private fun dropThinking() {
        thinkingId = null
        _items.value = _items.value.filterNot { it.kind == Kind.THINKING }
    }

    /** Keeps the finished turn's reasoning as a collapsed row, with duration if tracked. */
    private fun collapseThinking() {
        val id = thinkingId ?: return
        thinkingId = null
        val elapsed = elapsedTurnMs()
        _items.value = _items.value.filterNot { it.kind == Kind.THINKING && it.text.isBlank() }.map { item ->
            if (item.id == id) item.copy(durationMs = elapsed) else item
        }
    }

    /** Stamps the reply with its model and wall-clock duration when tracked. */
    private fun stampReply(assistantId: Long) {
        val model = activeModel ?: return
        val elapsed = elapsedTurnMs()
        _items.value = _items.value.map { item ->
            if (item.id == assistantId && item.kind == Kind.ASSISTANT && item.text.isNotBlank()) {
                item.copy(model = model, durationMs = elapsed)
            } else {
                item
            }
        }
    }

    private fun elapsedTurnMs(): Long? {
        if (sendStartedAt <= 0L) return null
        val elapsed = System.currentTimeMillis() - sendStartedAt
        return elapsed.takeIf { it > 0L }
    }

    override fun onCleared() {
        autoContinueJob?.cancel()
        autoResumeJob?.cancel()
        if (WebUiRuntime.hub === webUiHub) {
            WebUiRuntime.hub = null
            runCatching { WebUiService.stop(app) }
        }
        persistence.shutdown()
        super.onCleared()
    }

    companion object {
        const val DEFAULT_BASE = FreeModels.BASE_URL
        const val DEFAULT_MODEL = FreeModels.DEFAULT_MODEL

        /** Clamps a requested UI scale and snaps it to 0.05 steps (0.85x..1.2x). */
        fun normalizeScale(scale: Float): Float = dev.leakcode.core.settings.DisplayPolicy.normalizeScale(scale)

        private const val KEY_PROVIDERS = "providers_json"
        private const val KEY_BASE = "base_url"
        private const val KEY_MODEL = "model_id"
        private const val KEY_KEY = "api_key"
        private const val KEY_ROTATE = "rotation_enabled"
        private const val KEY_UNLIMITED = "unlimited_master"
        private const val KEY_AUTO_CONTINUE = "unlimited_auto_continue"
        private const val KEY_AUTO_RESUME = "unlimited_auto_resume"
        private const val KEY_FRESH_WARP = "unlimited_fresh_warp"
        private const val KEY_SHIELD = "unlimited_shield"
        private const val KEY_EGRESS_MODE = "egress_mode"
        private const val KEY_CUSTOM_PROXY = "custom_proxy"
        private const val KEY_CUSTOM_TYPE = "custom_proxy_type"
        private const val KEY_HOLIDAY = "holiday_enabled"
        private const val KEY_SNOW = "holiday_snow"
        private const val KEY_LIGHTS = "holiday_lights"
        private const val KEY_SOUNDS = "holiday_sounds"
        private const val KEY_PERFORMANCE = "performance_mode"
        private const val KEY_WELCOME = "welcome_seen"
        private const val KEY_ENGINE_PAIRED = "engine_paired"
        private const val KEY_PROTECT_APPLIED = "protect_applied"
        private const val KEY_PROTECT_SUMMARY = "protect_summary"
        private const val KEY_RECENT_SEARCHES = "recent_searches"
        private const val KEY_FAVORITE_MODELS = "favorite_models"
        private const val KEY_AMOLED_BLACK = "display_amoled_black"
        private const val KEY_UI_SCALE = "display_ui_scale"
        private const val KEY_WEBUI_TOKEN = "webui_token"
        private const val KEY_WEBUI_PORT = "webui_port"
        private const val KEY_UI_LAYOUT = "ui_layout"
        private const val KEY_TAB_POSITION = "ui_tab_position"
        private const val KEY_SHOW_THINKING = "ui_show_thinking"
        private const val KEY_SHOW_MODEL_FOOTER = "ui_show_model_footer"
        private const val KEY_HAPTICS = "ui_haptics"
        private const val KEY_WRAP_CODE = "ui_wrap_code"
        private const val KEY_REDUCE_MOTION = "ui_reduce_motion"
        private const val KEY_GLASS_EFFECT = "ui_glass_effect"
        private const val KEY_ENTER_TO_SEND = "ui_enter_to_send"
        private const val KEY_FONT_SIZE = "ui_font_size"
        private const val KEY_DEBUG_LOG = "ui_debug_log"
        private const val KEY_OPEN_TABS = "tabs_open"
        private const val KEY_PINNED_SESSIONS = "sessions_pinned"
        private const val KEY_RECENT_MODELS = "models_recent"
        private const val KEY_DISABLED_MODELS = "models_disabled"
        const val LAYOUT_TABS = "tabs"
        const val LAYOUT_SIDEBAR = "sidebar"
        const val TAB_POSITION_TOP = "top"
        const val TAB_POSITION_BOTTOM = "bottom"
        const val MIN_FONT_SIZE = 12
        const val MAX_FONT_SIZE = 16
        const val DEFAULT_FONT_SIZE = 14
        private const val MAX_RECENT_SEARCHES = 8
        private const val STREAM_FLUSH_MS = 50L
        /** ZappCode's FREE_WALL_HOPS_MAX: two fresh-exit hops per wall, then pause. */
        private const val ROTATIONS_PER_TURN = 2
        private const val MAX_AUTO_CONTINUES = 4
        private const val MAX_AUTO_RESUMES = 4
        private const val AUTO_CONTINUE_DELAY_MS = 350L
        private const val AUTO_CONTINUE_PROMPT = "continue"
    }
}
