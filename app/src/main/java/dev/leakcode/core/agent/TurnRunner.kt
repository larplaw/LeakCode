package dev.leakcode.core.agent

import dev.leakcode.core.compact.TokenEstimator
import dev.leakcode.core.provider.ChatMessage
import dev.leakcode.core.provider.ProviderAdapter
import dev.leakcode.core.provider.ProviderConfig
import dev.leakcode.core.provider.ProviderEvent
import dev.leakcode.core.recovery.BlockReason
import dev.leakcode.core.recovery.ClockRecord
import dev.leakcode.core.recovery.Decision
import dev.leakcode.core.recovery.RecoveryEngine
import dev.leakcode.core.recovery.TurnState
import dev.leakcode.core.recovery.Wall
import dev.leakcode.core.rotator.RotateFailure
import dev.leakcode.core.rotator.Rotator
import dev.leakcode.core.rotator.RouteKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/** Persistence boundary for the runner. Room-backed implementation: `RoomTurnStore`. */
interface TurnStore {
    suspend fun load(sessionId: String): TurnState?
    suspend fun save(turn: TurnState)
    /** R2: called at classification time. Implementations must enqueue the write immediately. */
    fun recordClock(record: ClockRecord)
    suspend fun clear(sessionId: String)
    suspend fun pending(): List<TurnState> = emptyList()
}

class InMemoryTurnStore : TurnStore {
    private val turns = ConcurrentHashMap<String, TurnState>()
    val clocks = mutableListOf<ClockRecord>()

    override suspend fun load(sessionId: String): TurnState? = turns[sessionId]
    override suspend fun save(turn: TurnState) { turns[turn.sessionId] = turn }
    override fun recordClock(record: ClockRecord) { synchronized(clocks) { clocks += record } }
    override suspend fun clear(sessionId: String) { turns.remove(sessionId) }
    override suspend fun pending(): List<TurnState> =
        turns.values.filter { it.wakeAt > 0L || it.activeProviderId != null }
}

/** Everything the runner needs to know about the user's configured providers. */
interface ProviderDirectory {
    /** Provider ids in failover priority order. */
    val order: List<String>
    fun adapter(providerId: String): ProviderAdapter?
    fun config(providerId: String): ProviderConfig?
    fun apiKey(providerId: String): String?

    /** R8 proof scope: (providerId | modelId | keyAlias). */
    fun keyOf(providerId: String): String {
        val c = config(providerId) ?: return providerId
        return "${c.id}|${c.modelId}|${c.keyAlias}"
    }
}

class InMemoryProviderDirectory(
    private val entries: LinkedHashMap<String, Entry>,
) : ProviderDirectory {

    data class Entry(
        val config: ProviderConfig,
        val adapter: ProviderAdapter,
        val apiKey: String,
    )

    override val order: List<String> get() = entries.keys.toList()
    override fun adapter(providerId: String): ProviderAdapter? = entries[providerId]?.adapter
    override fun config(providerId: String): ProviderConfig? = entries[providerId]?.config
    override fun apiKey(providerId: String): String? = entries[providerId]?.apiKey
}

/** Implemented by `HistoryCompactor` wiring; a request that cannot compact fails honestly. */
fun interface Compactor {
    /** Returns the reduced history to retry with, or null when compaction is impossible. */
    suspend fun compact(
        sessionId: String,
        history: List<ChatMessage>,
        contextWindow: Int,
    ): List<ChatMessage>?

    companion object {
        val Noop = Compactor { _, _, _ -> null }
    }
}

sealed interface TurnEvent {
    data class TextDelta(val text: String) : TurnEvent
    data class ThinkingDelta(val text: String) : TurnEvent
    data class Held(val providerId: String, val until: Long) : TurnEvent
    data class Failover(val from: String?, val to: String) : TurnEvent
    data class Rotating(val providerId: String) : TurnEvent
    data class Rotated(val providerId: String, val egressIp: String?, val message: String) : TurnEvent
    data class RotateFailed(
        val message: String,
        val failure: RotateFailure = RotateFailure.NONE,
    ) : TurnEvent
    /** A committed proxy route died; traffic is back on direct and the same provider is retried. */
    data class RouteRestored(val providerId: String) : TurnEvent
    data class Compacting(val sessionId: String) : TurnEvent
    data class Compacted(val dropped: Int) : TurnEvent
    /** The provider stopped on its output limit (finish_reason=length); more text is available. */
    data class ContinuationNeeded(val providerId: String) : TurnEvent
    data class Finished(val providerId: String) : TurnEvent
    data class Blocked(val reason: BlockReason) : TurnEvent
    data class Failed(val wall: Wall) : TurnEvent
}

/**
 * Executes one turn against the recovery engine.
 *
 * The runner owns the mutable loop; the engine only returns decisions. Applying
 * a decision mutates [TurnState] in exactly one place (`turn = ...`) and
 * persists it before acting — which is what makes process-death recovery (M2)
 * a matter of loading the record rather than replaying timers.
 */
class TurnRunner(
    private val engine: RecoveryEngine,
    private val directory: ProviderDirectory,
    private val store: TurnStore,
    private val scope: CoroutineScope,
    private val compactor: Compactor = Compactor.Noop,
    private val estimator: TokenEstimator = TokenEstimator(),
    /** Exit rotator. Null = rotation disabled; Clock walls fall through to hold/failover. */
    private val rotator: Rotator? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val jobs = ConcurrentHashMap<String, Job>()

    /** A human send. Cancels any pending hold/resume for the session (R3). */
    fun send(sessionId: String, history: List<ChatMessage>, onEvent: (TurnEvent) -> Unit): Job =
        launchTurn(sessionId, history, clearHold = true, onEvent)

    /**
     * Resume after process death. Unlike [send], this honours an open hold:
     * the turn waits out the stored `wakeAt` instead of clearing it.
     */
    fun resume(sessionId: String, history: List<ChatMessage>, onEvent: (TurnEvent) -> Unit): Job =
        launchTurn(sessionId, history, clearHold = false, onEvent)

    private fun launchTurn(
        sessionId: String,
        history: List<ChatMessage>,
        clearHold: Boolean,
        onEvent: (TurnEvent) -> Unit,
    ): Job {
        jobs.remove(sessionId)?.cancel()
        val job = scope.launch { runTurn(sessionId, history, clearHold, onEvent) }
        jobs[sessionId] = job
        return job
    }

    private suspend fun runTurn(
        sessionId: String,
        history: List<ChatMessage>,
        clearHold: Boolean,
        onEvent: (TurnEvent) -> Unit,
    ) {
        try {
            runTurnInner(sessionId, history, clearHold, onEvent)
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            onEvent(TurnEvent.Failed(Wall.Fatal(t)))
        }
    }

    private suspend fun runTurnInner(
        sessionId: String,
        history: List<ChatMessage>,
        clearHold: Boolean,
        onEvent: (TurnEvent) -> Unit,
    ) {
        var activeHistory = history
        val order = directory.order
        var turn = (store.load(sessionId) ?: TurnState(sessionId, order)).copy(providerOrder = order)
        if (turn.activeProviderId == null) turn = turn.copy(activeProviderId = order.firstOrNull())
        if (clearHold) turn = turn.clearedHold()
        turn = withRatio(turn, activeHistory)
        store.save(turn)

        var decision: Decision = engine.onTurnStart(turn, directory::keyOf)

        while (true) {
            when (decision) {
                is Decision.Proceed -> {
                    turn = withRatio(turn.copy(activeProviderId = decision.providerId), activeHistory)
                    store.save(turn)

                    val adapter = directory.adapter(decision.providerId)
                    val config = directory.config(decision.providerId)
                    val key = directory.apiKey(decision.providerId)
                    if (adapter == null || config == null || key == null) {
                        decision = engine.onFailure(turn, Wall.Down(0), directory::keyOf)
                        continue
                    }

                    // R7/R8: proof only when the pool has none, and never mid-stream.
                    if (decision.needsProof) {
                        val proofWall = prove(adapter, config, key)
                        if (proofWall != null) {
                            if (proofWall is Wall.Down && recoverDeadProxy(decision.providerId, onEvent)) {
                                decision = Decision.Proceed(decision.providerId, needsProof = true)
                                continue
                            }
                            decision = engine.onFailure(turn, proofWall, directory::keyOf)
                            continue
                        }
                        engine.health.markProven(
                            decision.providerId,
                            directory.keyOf(decision.providerId),
                            clock(),
                        )
                    }

                    val outcome = sendOnce(adapter, config, key, activeHistory, onEvent)
                    val wall = outcome.wall
                    if (wall == null) {
                        engine.health.markProven(decision.providerId, directory.keyOf(decision.providerId), clock())
                        store.clear(sessionId)
                        if (outcome.finishReason.equals("length", ignoreCase = true)) {
                            onEvent(TurnEvent.ContinuationNeeded(decision.providerId))
                        }
                        onEvent(TurnEvent.Finished(decision.providerId))
                        return
                    }
                    if (wall is Wall.Down && recoverDeadProxy(decision.providerId, onEvent)) {
                        decision = engine.onFailoverApplied(turn, decision.providerId, directory::keyOf)
                        continue
                    }
                    decision = engine.onFailure(turn, wall, directory::keyOf)
                }

                is Decision.Hold -> {
                    turn = turn.held(decision.providerId, decision.until)
                    store.save(turn)
                    onEvent(TurnEvent.Held(decision.providerId, decision.until))
                    val wait = decision.until - clock()
                    if (wait > 0) delay(wait)
                    decision = engine.onTurnStart(turn, directory::keyOf)
                }

                is Decision.CompactThenRetry -> {
                    val pinnedProvider = decision.providerId
                    onEvent(TurnEvent.Compacting(sessionId))
                    val window = directory.config(turn.activeProviderId ?: "")?.contextWindow ?: 128_000
                    val compacted = compactor.compact(sessionId, activeHistory, window)
                    if (compacted.isNullOrEmpty() || compacted.size >= activeHistory.size) {
                        onEvent(TurnEvent.Failed(Wall.Size))
                        return
                    }
                    onEvent(TurnEvent.Compacted(activeHistory.size - compacted.size))
                    activeHistory = compacted
                    turn = turn.compacted()
                    turn = withRatio(turn, activeHistory)
                    store.save(turn)
                    decision = if (pinnedProvider != null) {
                        engine.onFailoverApplied(turn, pinnedProvider, directory::keyOf)
                    } else {
                        engine.onTurnStart(turn, directory::keyOf)
                    }
                }

                is Decision.Rotate -> {
                    val r = rotator
                    if (r == null) {
                        // A failed hop still spends the turn's hop budget, so a
                        // permanently dead lane cannot rotate forever.
                        turn = turn.rotated()
                        store.save(turn)
                        decision = engine.onRotateFailed(turn, decision.wall, directory::keyOf)
                    } else {
                        onEvent(TurnEvent.Rotating(decision.providerId))
                        val res = r.rotate()
                        if (res.ok) {
                            turn = turn.rotated()
                            store.save(turn)
                            onEvent(TurnEvent.Rotated(decision.providerId, res.ip, res.message))
                            // Same provider, fresh exit: honour context/size before resending.
                            decision = engine.onFailoverApplied(turn, decision.providerId, directory::keyOf)
                        } else {
                            turn = turn.rotated()
                            store.save(turn)
                            onEvent(TurnEvent.RotateFailed(res.message, res.failure))
                            decision = engine.onRotateFailed(turn, decision.wall, directory::keyOf)
                        }
                    }
                }

                is Decision.Failover -> {
                    turn = withRatio(turn.movedTo(decision.providerId), activeHistory)
                    store.save(turn)
                    onEvent(TurnEvent.Failover(decision.from, decision.providerId))
                    decision = engine.onFailoverApplied(turn, decision.providerId, directory::keyOf)
                }

                is Decision.Blocked -> {
                    onEvent(TurnEvent.Blocked(decision.reason))
                    return
                }

                is Decision.Failed -> {
                    onEvent(TurnEvent.Failed(decision.wall))
                    return
                }
            }
        }
    }

    private fun withRatio(turn: TurnState, history: List<ChatMessage>): TurnState {
        if (history.isEmpty()) return turn.copy(contextRatio = 0.0)
        val window = directory.config(turn.activeProviderId ?: "")?.contextWindow ?: 128_000
        val ratio = estimator.estimate(history).toDouble() / window.coerceAtLeast(1)
        return turn.copy(contextRatio = ratio)
    }

    /**
     * A proxy route that fails with a transport/5xx wall is dropped in favour
     * of the direct connection. Returns true only when a proxy was actually
     * active, so a direct failure still follows normal failover/failure rules
     * and can never loop.
     */
    private fun recoverDeadProxy(providerId: String, onEvent: (TurnEvent) -> Unit): Boolean {
        val r = rotator ?: return false
        if (r.route.kind != RouteKind.PROXY) return false
        r.restoreDirect()
        onEvent(TurnEvent.RouteRestored(providerId))
        return true
    }

    /** Two-stage proof: cheap probe, then a real 1-token completion; returns the wall on failure. */
    private suspend fun prove(adapter: ProviderAdapter, config: ProviderConfig, key: String): Wall? =
        adapter.prove(config, key)

    private data class SendOutcome(val wall: Wall?, val finishReason: String? = null)

    /** Streams one attempt. Returns the wall that ended it, or the finish reason on success. */
    private suspend fun sendOnce(
        adapter: ProviderAdapter,
        config: ProviderConfig,
        key: String,
        history: List<ChatMessage>,
        onEvent: (TurnEvent) -> Unit,
    ): SendOutcome {
        var failure: Wall? = null
        var finishReason: String? = null
        adapter.send(config, key, history).collect { event ->
            when (event) {
                is ProviderEvent.Delta -> onEvent(TurnEvent.TextDelta(event.text))
                is ProviderEvent.Thinking -> onEvent(TurnEvent.ThinkingDelta(event.text))
                is ProviderEvent.FinishReason -> finishReason = event.reason
                ProviderEvent.Done -> Unit
                is ProviderEvent.Failed -> failure = event.wall
            }
        }
        return SendOutcome(failure, finishReason)
    }

    fun cancel(sessionId: String) {
        jobs.remove(sessionId)?.cancel()
    }
}
