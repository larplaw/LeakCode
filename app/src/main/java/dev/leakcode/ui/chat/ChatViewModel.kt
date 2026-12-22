package dev.leakcode.ui.chat

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.Handler
import android.os.Looper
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
import dev.leakcode.core.provider.ChatMessage
import dev.leakcode.core.provider.FreeModels
import dev.leakcode.core.provider.OpenAiCompatAdapter
import dev.leakcode.core.provider.ProviderConfig
import dev.leakcode.core.provider.ProviderProfile
import dev.leakcode.core.provider.ProviderProfiles
import dev.leakcode.core.provider.Role
import dev.leakcode.core.recovery.BlockReason
import dev.leakcode.core.recovery.Classifier
import dev.leakcode.core.recovery.HealthPool
import dev.leakcode.core.recovery.RecoveryConfig
import dev.leakcode.core.recovery.RecoveryEngine
import dev.leakcode.core.recovery.Wall
import dev.leakcode.core.rotator.ProxyRotator
import dev.leakcode.core.session.ConversationStore
import dev.leakcode.core.session.SessionArchive
import dev.leakcode.core.session.StoredItem
import dev.leakcode.core.session.StoredSession
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class ChatViewModel(app: Application) : AndroidViewModel(app) {

    enum class Kind { USER, ASSISTANT, THINKING, ERROR }

    data class Item(
        val id: Long,
        val kind: Kind,
        val text: String,
    )

    data class SessionSummary(
        val id: String,
        val title: String,
        val updatedAt: Long,
        val active: Boolean,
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
    private val baseClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    /** Exit rotator; its [ProxyRotator.client] carries every provider call. */
    private val rotator = ProxyRotator(baseClient)

    private val _rotation = MutableStateFlow(prefs.getBoolean(KEY_ROTATE, true))
    val rotationEnabled: StateFlow<Boolean> = _rotation.asStateFlow()

    private val store = InMemoryTurnStore()
    private val pool = HealthPool()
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
    private var lastPrompt: String? = null
    private val storedSessions = mutableListOf<StoredSession>()

    init {
        restoreConversation()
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
            .map { SessionSummary(it.id, it.title, it.updatedAt, it.id == sessionId) }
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
            rotator = if (_rotation.value) rotator else null,
            clock = System::currentTimeMillis,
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
        if (!enabled) rotator.restoreDirect()
        runner = null
        _status.value = if (enabled) {
            "Exit rotation on."
        } else {
            "Exit rotation off — direct route restored; Clock walls hold instead."
        }
    }

    /** Manual rotate from the header; also forgets the old spent exits' hold on the UI. */
    fun rotateNow() {
        if (_busy.value) return
        viewModelScope.launch {
            _status.value = "Rotating exit…"
            val res = rotator.rotate()
            _status.value = if (res.ok) {
                "New exit ${res.ip ?: "?"} (tried ${res.tried})"
            } else {
                "Rotation failed: ${res.message}"
            }
        }
    }

    fun send(raw: String) {
        val text = raw.trim()
        if (text.isEmpty() || _busy.value) return
        lastPrompt = text
        append(Kind.USER, text)
        persistCurrent()
        startTurn()
    }

    /** Re-sends the last prompt after an error; drops the failed error/empty reply rows. */
    fun retry() {
        if (_busy.value) return
        if (lastPrompt == null) return
        _items.value = _items.value.filterNot {
            it.kind == Kind.ERROR || (it.kind == Kind.ASSISTANT && it.text.isBlank())
        }
        persistCurrent()
        startTurn()
    }

    private fun startTurn() {
        val form = _form.value
        thinkingId = null
        val assistantId = append(Kind.ASSISTANT, "")
        _busy.value = true
        _status.value = null
        _latencyMs.value = null
        sendStartedAt = System.currentTimeMillis()

        val history = buildHistory()
        activeAssistantId = assistantId
        try {
            activeJob = runnerFor(form).send(sessionId, history) { event -> onEvent(event, assistantId) }
        } catch (t: Throwable) {
            onEvent(TurnEvent.Failed(Wall.Fatal(t)), assistantId)
        }
    }

    /** Stops the active generation, keeping any partial text already streamed. */
    fun stop() {
        if (!_busy.value) return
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
        loadActiveIntoUi()
        publishSessions()
        saveArchive()
        _status.value = null
        _latencyMs.value = null
    }

    /** Deletes a saved conversation; deleting the last one opens a fresh chat. */
    fun deleteSession(id: String) {
        if (storedSessions.none { it.id == id }) return
        if (id == sessionId) {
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
        val assistantId = activeAssistantId
        val wasActive = _busy.value || activeJob != null || activeAssistantId != null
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
                if (_latencyMs.value == null && sendStartedAt > 0L) {
                    _latencyMs.value = (System.currentTimeMillis() - sendStartedAt).toInt().coerceAtLeast(0)
                }
                appendTo(assistantId, event.text)
            }
            is TurnEvent.ThinkingDelta -> appendTo(thinkingIdFor(assistantId), event.text)
            is TurnEvent.Held -> {
                val remaining = Classifier.formatRemaining(event.until - System.currentTimeMillis())
                _status.value = "Free window on ${providerLabel(event.providerId)} — resuming in $remaining"
            }
            is TurnEvent.Failover -> _status.value =
                "Switched provider: ${event.from?.let(::providerLabel) ?: "?"} → ${providerLabel(event.to)}"
            is TurnEvent.Rotating -> _status.value = "Exit metered on ${providerLabel(event.providerId)} — rotating exit…"
            is TurnEvent.Rotated -> _status.value = "New exit ${event.egressIp ?: "?"} — retrying ${providerLabel(event.providerId)}"
            is TurnEvent.RotateFailed -> _status.value = "Rotation failed (${event.message}) — falling back"
            is TurnEvent.RouteRestored ->
                _status.value = "Proxy exit failed — back on direct connection, retrying ${providerLabel(event.providerId)}"
            is TurnEvent.Compacting -> _status.value = "Compacting conversation…"
            is TurnEvent.Compacted ->
                _status.value = "Compacted conversation (trimmed ${event.dropped} older messages) — retrying"
            is TurnEvent.Finished -> {
                flushStreamNow()
                _status.value = null
                _busy.value = false
                activeJob = null
                activeAssistantId = null
                dropThinking()
                persistCurrent()
            }
            is TurnEvent.Blocked -> {
                flushStreamNow()
                _status.value = null
                _busy.value = false
                activeJob = null
                activeAssistantId = null
                dropEmptyReply(assistantId)
                dropThinking()
                val msg = when (event.reason) {
                    BlockReason.NeedsAuth -> "Provider rejected the API key (401/403). Fix it in Settings → Models & provider."
                    BlockReason.PolicyRefusal -> "The model refused this request."
                    BlockReason.NoProviders -> "No providers configured."
                }
                append(Kind.ERROR, msg)
                persistCurrent()
            }
            is TurnEvent.Failed -> {
                flushStreamNow()
                _status.value = null
                _busy.value = false
                activeJob = null
                activeAssistantId = null
                dropEmptyReply(assistantId)
                dropThinking()
                val msg = when (val wall = event.wall) {
                    is Wall.Clock -> "Provider still rate limited — try again shortly."
                    Wall.Size -> "Conversation is too large for this model's context window."
                    is Wall.Down -> buildString {
                        append("Send failed: provider unavailable")
                        if (wall.status > 0) append(" (HTTP ${wall.status})")
                        wall.detail?.takeIf { it.isNotBlank() }?.let { append(" — $it") }
                    }
                    Wall.Unauthorized -> "Send failed: provider rejected the API key (401/403)."
                    is Wall.Policy -> "Send failed: request refused — ${wall.message}"
                    is Wall.Fatal -> {
                        val cause = wall.cause
                        val detail = cause?.message?.takeIf { it.isNotBlank() } ?: cause?.javaClass?.simpleName
                        "Send failed: unexpected error" + (detail?.let { " — $it" } ?: "")
                    }
                }
                append(Kind.ERROR, msg)
                persistCurrent()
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

    /** Reasoning is live scratch; don't leave raw thinking rows in the transcript. */
    private fun dropThinking() {
        thinkingId = null
        _items.value = _items.value.filterNot { it.kind == Kind.THINKING }
    }

    override fun onCleared() {
        persistence.shutdown()
        super.onCleared()
    }

    companion object {
        const val DEFAULT_BASE = FreeModels.BASE_URL
        const val DEFAULT_MODEL = FreeModels.DEFAULT_MODEL
        private const val KEY_PROVIDERS = "providers_json"
        private const val KEY_BASE = "base_url"
        private const val KEY_MODEL = "model_id"
        private const val KEY_KEY = "api_key"
        private const val KEY_ROTATE = "rotation_enabled"
        private const val KEY_HOLIDAY = "holiday_enabled"
        private const val KEY_SNOW = "holiday_snow"
        private const val KEY_LIGHTS = "holiday_lights"
        private const val KEY_SOUNDS = "holiday_sounds"
        private const val KEY_PERFORMANCE = "performance_mode"
        private const val KEY_WELCOME = "welcome_seen"
        private const val KEY_RECENT_SEARCHES = "recent_searches"
        private const val KEY_FAVORITE_MODELS = "favorite_models"
        private const val MAX_RECENT_SEARCHES = 8
        private const val STREAM_FLUSH_MS = 50L
        /** ZappCode's FREE_WALL_HOPS_MAX: two fresh-exit hops per wall, then pause. */
        private const val ROTATIONS_PER_TURN = 2
    }
}
