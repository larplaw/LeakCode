package dev.leakcode.ui.chat

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dev.leakcode.core.agent.InMemoryProviderDirectory
import dev.leakcode.core.agent.InMemoryTurnStore
import dev.leakcode.core.agent.TurnEvent
import dev.leakcode.core.agent.TurnRunner
import dev.leakcode.core.provider.ChatMessage
import dev.leakcode.core.provider.OpenAiCompatAdapter
import dev.leakcode.core.provider.ProviderConfig
import dev.leakcode.core.provider.Role
import dev.leakcode.core.recovery.BlockReason
import dev.leakcode.core.recovery.Classifier
import dev.leakcode.core.recovery.HealthPool
import dev.leakcode.core.recovery.RecoveryConfig
import dev.leakcode.core.recovery.RecoveryEngine
import dev.leakcode.core.recovery.Wall
import dev.leakcode.core.rotator.ProxyRotator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class ChatViewModel(app: Application) : AndroidViewModel(app) {

    enum class Kind { USER, ASSISTANT, THINKING, ERROR }

    data class Item(
        val id: Long,
        val kind: Kind,
        val text: String,
    )

    data class ProviderForm(
        val baseUrl: String,
        val modelId: String,
        val apiKey: String,
    )

    private val prefs = EncryptedSharedPreferences.create(
        app,
        "leakcode",
        MasterKey.Builder(app).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    private val _items = MutableStateFlow<List<Item>>(emptyList())
    val items: StateFlow<List<Item>> = _items.asStateFlow()

    private val _status = MutableStateFlow<String?>(null)
    val status: StateFlow<String?> = _status.asStateFlow()

    private val _form = MutableStateFlow(loadForm())
    val form: StateFlow<ProviderForm> = _form.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private var nextId = 1L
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
    private var sessionId = "local-session"

    fun saveProvider(baseUrl: String, modelId: String, apiKey: String) {
        val clean = ProviderForm(baseUrl.trim(), modelId.trim(), apiKey.trim())
        _form.value = clean
        prefs.edit()
            .putString(KEY_BASE, clean.baseUrl)
            .putString(KEY_MODEL, clean.modelId)
            .putString(KEY_KEY, clean.apiKey)
            .apply()
        runner = null
    }

    private fun loadForm(): ProviderForm = ProviderForm(
        baseUrl = prefs.getString(KEY_BASE, DEFAULT_BASE) ?: DEFAULT_BASE,
        modelId = prefs.getString(KEY_MODEL, DEFAULT_MODEL) ?: DEFAULT_MODEL,
        apiKey = prefs.getString(KEY_KEY, "") ?: "",
    )

    private fun runnerFor(form: ProviderForm): TurnRunner {
        runner?.let { return it }
        val adapter = OpenAiCompatAdapter(
            id = "primary",
            defaultBaseUrl = form.baseUrl,
            client = rotator.client,
            curatedModels = emptyList(),
        )
        val config = ProviderConfig(
            id = "primary",
            baseUrl = form.baseUrl,
            modelId = form.modelId,
            contextWindow = OpenAiCompatAdapter.CUSTOM_MODEL_CONTEXT_WINDOW,
            keyAlias = "primary",
            customModel = true,
        )
        val directory = InMemoryProviderDirectory(
            linkedMapOf("primary" to InMemoryProviderDirectory.Entry(config, adapter, form.apiKey)),
        )
        return TurnRunner(
            engine = engine,
            directory = directory,
            store = store,
            scope = viewModelScope,
            rotator = if (_rotation.value) rotator else null,
            clock = System::currentTimeMillis,
        ).also { runner = it }
    }

    fun setRotationEnabled(enabled: Boolean) {
        _rotation.value = enabled
        prefs.edit().putBoolean(KEY_ROTATE, enabled).apply()
        runner = null
        _status.value = if (enabled) "Exit rotation on." else "Exit rotation off — Clock walls hold instead."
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
        val form = _form.value
        if (form.apiKey.isBlank()) {
            append(Kind.ERROR, "Add an API key in Settings first.")
            return
        }

        thinkingId = null
        append(Kind.USER, text)
        val assistantId = append(Kind.ASSISTANT, "")
        _busy.value = true
        _status.value = null

        val history = buildHistory()
        runnerFor(form).send(sessionId, history) { event -> onEvent(event, assistantId) }
    }

    private fun buildHistory(): List<ChatMessage> = _items.value
        .filter { it.text.isNotBlank() && (it.kind == Kind.USER || it.kind == Kind.ASSISTANT) }
        .map {
            ChatMessage(
                role = if (it.kind == Kind.USER) Role.USER else Role.ASSISTANT,
                content = it.text,
            )
        }

    private fun onEvent(event: TurnEvent, assistantId: Long) {
        when (event) {
            is TurnEvent.TextDelta -> appendTo(assistantId, event.text)
            is TurnEvent.ThinkingDelta -> appendTo(thinkingIdFor(assistantId), event.text)
            is TurnEvent.Held -> {
                val remaining = Classifier.formatRemaining(event.until - System.currentTimeMillis())
                _status.value = "Free window on ${event.providerId} — resuming in $remaining"
            }
            is TurnEvent.Failover -> _status.value = "Switched provider: ${event.from ?: "?"} → ${event.to}"
            is TurnEvent.Rotating -> _status.value = "Exit metered on ${event.providerId} — rotating exit…"
            is TurnEvent.Rotated -> _status.value = "New exit ${event.egressIp ?: "?"} — retrying ${event.providerId}"
            is TurnEvent.RotateFailed -> _status.value = "Rotation failed (${event.message}) — falling back"
            is TurnEvent.Compacting -> _status.value = "Compacting conversation…"
            is TurnEvent.Finished -> {
                _status.value = null
                _busy.value = false
            }
            is TurnEvent.Blocked -> {
                _status.value = null
                _busy.value = false
                val msg = when (event.reason) {
                    BlockReason.NeedsAuth -> "Provider rejected the API key (401/403). Fix it in Settings."
                    BlockReason.PolicyRefusal -> "The model refused this request."
                    BlockReason.NoProviders -> "No providers configured."
                }
                append(Kind.ERROR, msg)
            }
            is TurnEvent.Failed -> {
                _status.value = null
                _busy.value = false
                val msg = when (val wall = event.wall) {
                    is Wall.Clock -> "Provider still rate limited — try again shortly."
                    Wall.Size -> "Conversation is too large for this model's context window."
                    is Wall.Down -> "Provider unavailable (${wall.status})."
                    Wall.Unauthorized -> "Provider rejected the API key."
                    is Wall.Policy -> "Request refused: ${wall.message}"
                    is Wall.Fatal -> "Unexpected error: ${wall.cause?.message ?: "unknown"}"
                }
                append(Kind.ERROR, msg)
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

    private fun appendTo(id: Long, chunk: String) {
        _items.value = _items.value.map { item ->
            if (item.id == id) item.copy(text = item.text + chunk) else item
        }
    }

    companion object {
        const val DEFAULT_BASE = "https://api.openai.com/v1"
        const val DEFAULT_MODEL = "gpt-4o-mini"
        private const val KEY_BASE = "base_url"
        private const val KEY_MODEL = "model_id"
        private const val KEY_KEY = "api_key"
        private const val KEY_ROTATE = "rotation_enabled"
        /** ZappCode's FREE_WALL_HOPS_MAX: two fresh-exit hops per wall, then pause. */
        private const val ROTATIONS_PER_TURN = 2
    }
}
