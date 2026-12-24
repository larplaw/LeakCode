package dev.leakcode.core.agent

import dev.leakcode.core.provider.ChatMessage
import dev.leakcode.core.provider.ModelInfo
import dev.leakcode.core.provider.ProviderAdapter
import dev.leakcode.core.provider.ProviderConfig
import dev.leakcode.core.provider.ProviderEvent
import dev.leakcode.core.provider.Role
import dev.leakcode.core.recovery.BlockReason
import dev.leakcode.core.recovery.Classifier
import dev.leakcode.core.recovery.HealthPool
import dev.leakcode.core.recovery.HealthState
import dev.leakcode.core.recovery.RecoveryEngine
import dev.leakcode.core.recovery.Wall
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class TurnRunnerTest {

    private open class FakeAdapter(
        override val id: String,
        private val script: (Int) -> List<ProviderEvent>,
    ) : ProviderAdapter {
        override val defaultBaseUrl = "http://localhost"
        override val curatedModels: List<ModelInfo> = emptyList()
        var calls = 0
        var probes = 0
        var verifies = 0
        var lastMessages: List<ChatMessage> = emptyList()

        override suspend fun probe(config: ProviderConfig, apiKey: String): Boolean {
            probes++
            return true
        }

        override suspend fun verify(config: ProviderConfig, apiKey: String): Boolean {
            verifies++
            return true
        }

        override fun classify(status: Int, headers: Map<String, String>, body: String?): Wall =
            Classifier.classify(status, headers, body)

        override fun send(
            config: ProviderConfig,
            apiKey: String,
            messages: List<ChatMessage>,
        ): Flow<ProviderEvent> = flow {
            calls++
            lastMessages = messages
            script(calls).forEach { emit(it) }
        }
    }

    private fun providerConfig(id: String) = ProviderConfig(
        id = id,
        baseUrl = "http://localhost",
        modelId = "m",
        contextWindow = 128_000,
        keyAlias = "alias-$id",
    )

    private class Fixture(
        val runner: TurnRunner,
        val adapters: Map<String, FakeAdapter>,
        val store: InMemoryTurnStore,
        val pool: HealthPool,
    )

    /**
     * @param scripts (providerId) -> (callNumber) -> events for that call
     */
    private fun fixture(
        scope: CoroutineScope,
        now: () -> Long,
        order: List<String>,
        compactor: Compactor = Compactor.Noop,
        scripts: (String) -> (Int) -> List<ProviderEvent>,
    ): Fixture {
        val adapters = order.associateWith { FakeAdapter(it, scripts(it)) }
        val entries = LinkedHashMap<String, InMemoryProviderDirectory.Entry>()
        for (id in order) {
            entries[id] = InMemoryProviderDirectory.Entry(providerConfig(id), adapters.getValue(id), "key-$id")
        }
        val store = InMemoryTurnStore()
        val pool = HealthPool()
        val engine = RecoveryEngine(pool, clock = now, recordClock = store::recordClock)
        val runner = TurnRunner(
            engine = engine,
            directory = InMemoryProviderDirectory(entries),
            store = store,
            scope = scope,
            compactor = compactor,
            clock = now,
        )
        return Fixture(runner, adapters, store, pool)
    }

    private val hello = listOf(ChatMessage(Role.USER, "hello"))
    private val ok = listOf(ProviderEvent.Delta("hi"), ProviderEvent.Done)

    @Test fun `successful turn streams deltas and finishes`() = runTest {
        val f = fixture(this, { testScheduler.currentTime }, listOf("a")) { { _ -> ok } }
        val events = mutableListOf<TurnEvent>()
        f.runner.send("s1", hello) { events += it }.join()

        assertEquals(listOf(TurnEvent.TextDelta("hi"), TurnEvent.Finished("a")), events)
        assertEquals(1, f.adapters.getValue("a").calls)
    }

    @Test fun `length finish reason asks for continuation before finishing`() = runTest {
        val f = fixture(this, { testScheduler.currentTime }, listOf("a")) {
            { _ ->
                listOf(
                    ProviderEvent.Delta("partial"),
                    ProviderEvent.FinishReason("length"),
                    ProviderEvent.Done,
                )
            }
        }
        val events = mutableListOf<TurnEvent>()
        f.runner.send("s1", hello) { events += it }.join()

        assertEquals(
            listOf(
                TurnEvent.TextDelta("partial"),
                TurnEvent.ContinuationNeeded("a"),
                TurnEvent.Finished("a"),
            ),
            events,
        )
    }

    @Test fun `stop finish reason does not ask for continuation`() = runTest {
        val f = fixture(this, { testScheduler.currentTime }, listOf("a")) {
            { _ ->
                listOf(
                    ProviderEvent.Delta("done"),
                    ProviderEvent.FinishReason("stop"),
                    ProviderEvent.Done,
                )
            }
        }
        val events = mutableListOf<TurnEvent>()
        f.runner.send("s1", hello) { events += it }.join()

        assertEquals(listOf(TurnEvent.TextDelta("done"), TurnEvent.Finished("a")), events)
    }

    @Test fun `proof runs once then the provider is cached as proven`() = runTest {
        val f = fixture(this, { testScheduler.currentTime }, listOf("a")) { { _ -> ok } }
        f.runner.send("s1", hello) {}.join()

        val adapter = f.adapters.getValue("a")
        assertEquals(1, adapter.probes)
        assertEquals(1, adapter.verifies)

        f.runner.send("s2", hello) {}.join()
        assertEquals(2, adapter.calls)
        // Second turn used the cached proof: no second probe/verify.
        assertEquals(1, adapter.probes)
        assertEquals(1, adapter.verifies)
    }

    @Test fun `long clock holds, then resumes the same turn automatically`() = runTest {
        val f = fixture(this, { testScheduler.currentTime }, listOf("a")) {
            { call -> if (call == 1) listOf(ProviderEvent.Failed(Wall.Clock(120_000L))) else ok }
        }
        val events = mutableListOf<TurnEvent>()
        f.runner.send("s1", hello) { events += it }.join()

        val adapter = f.adapters.getValue("a")
        assertEquals(2, adapter.calls)
        assertTrue(events.any { it is TurnEvent.Held && it.providerId == "a" })
        assertEquals(TurnEvent.Finished("a"), events.last())
        assertTrue(testScheduler.currentTime >= 120_000L)
    }

    @Test fun `down fails over to the next provider and finishes there`() = runTest {
        val f = fixture(this, { testScheduler.currentTime }, listOf("a", "b")) { id ->
            { _ -> if (id == "a") listOf(ProviderEvent.Failed(Wall.Down(503))) else ok }
        }
        val events = mutableListOf<TurnEvent>()
        f.runner.send("s1", hello) { events += it }.join()

        assertEquals(1, f.adapters.getValue("a").calls)
        assertEquals(1, f.adapters.getValue("b").calls)
        assertTrue(events.contains(TurnEvent.Failover("a", "b")))
        assertEquals(TurnEvent.Finished("b"), events.last())
    }

    @Test fun `failover uses the new provider window and keeps its target through compaction`() = runTest {
        val b = FakeAdapter("b") { _ -> ok }
        val a = FakeAdapter("a") { _ -> listOf(ProviderEvent.Failed(Wall.Down(503))) }
        // A tiny declared window forces compaction before sending to the failover target.
        val tinyWindow = ProviderConfig("b", "http://localhost", "m", 1, "alias-b")
        val entries = linkedMapOf(
            "a" to InMemoryProviderDirectory.Entry(providerConfig("a"), a, "key-a"),
            "b" to InMemoryProviderDirectory.Entry(tinyWindow, b, "key-b"),
        )
        val store = InMemoryTurnStore()
        var compactorWindow = 0
        val runner = TurnRunner(
            engine = RecoveryEngine(HealthPool(), clock = { testScheduler.currentTime }, recordClock = store::recordClock),
            directory = InMemoryProviderDirectory(entries),
            store = store,
            scope = this,
            compactor = Compactor { _, messages, window ->
                compactorWindow = window
                messages.takeLast(1)
            },
            clock = { testScheduler.currentTime },
        )
        val history = listOf(
            ChatMessage(Role.USER, "one"),
            ChatMessage(Role.ASSISTANT, "two"),
            ChatMessage(Role.USER, "three"),
        )
        val events = mutableListOf<TurnEvent>()
        runner.send("s1", history) { events += it }.join()

        assertEquals(1, a.calls)
        assertEquals(1, compactorWindow)
        assertEquals(1, b.calls)
        assertEquals(listOf(ChatMessage(Role.USER, "three")), b.lastMessages)
        val compactAt = events.indexOfFirst { it is TurnEvent.Compacting }
        assertTrue(compactAt >= 0 && compactAt < events.indexOfFirst { it is TurnEvent.TextDelta })
        assertEquals(TurnEvent.Finished("b"), events.last())
    }

    @Test fun `user send during a hold goes out immediately (R3)`() = runTest {
        val f = fixture(this, { testScheduler.currentTime }, listOf("a")) {
            { call -> if (call == 1) listOf(ProviderEvent.Failed(Wall.Clock(600_000L))) else ok }
        }
        val first = mutableListOf<TurnEvent>()
        f.runner.send("s1", hello) { first += it }
        runCurrent()
        assertTrue(first.any { it is TurnEvent.Held })
        assertEquals(1, f.adapters.getValue("a").calls)

        val second = mutableListOf<TurnEvent>()
        f.runner.send("s1", hello) { second += it }.join()

        assertEquals(2, f.adapters.getValue("a").calls)
        assertEquals(TurnEvent.Finished("a"), second.last())
        assertTrue(testScheduler.currentTime < 600_000L, "user send must not wait out the hold")
    }

    @Test fun `unauthorized blocks instead of retrying`() = runTest {
        val f = fixture(this, { testScheduler.currentTime }, listOf("a")) {
            { _ -> listOf(ProviderEvent.Failed(Wall.Unauthorized)) }
        }
        val events = mutableListOf<TurnEvent>()
        f.runner.send("s1", hello) { events += it }.join()

        assertEquals(listOf<TurnEvent>(TurnEvent.Blocked(BlockReason.NeedsAuth)), events)
    }

    @Test fun `size without a compactor fails honestly`() = runTest {
        val f = fixture(this, { testScheduler.currentTime }, listOf("a")) {
            { _ -> listOf(ProviderEvent.Failed(Wall.Size)) }
        }
        val events = mutableListOf<TurnEvent>()
        f.runner.send("s1", hello) { events += it }.join()

        assertIs<TurnEvent.Compacting>(events.first())
        assertEquals(TurnEvent.Failed(Wall.Size), events.last())
    }

    @Test fun `provider proven after success`() = runTest {
        val f = fixture(this, { testScheduler.currentTime }, listOf("a")) { { _ -> ok } }
        f.runner.send("s1", hello) {}.join()

        assertEquals(HealthState.PROVEN, f.pool.healthOf("a").state)
        assertEquals(1, f.store.clocks.size + 1) // sanity: store is wired
    }

    @Test fun `proof Down fails over with a single strike and never sends on the broken provider`() = runTest {
        val a = object : FakeAdapter("a", { _ -> ok }) {
            override suspend fun prove(config: ProviderConfig, apiKey: String): Wall? = Wall.Down(503)
        }
        val b = FakeAdapter("b") { _ -> ok }
        val entries = linkedMapOf(
            "a" to InMemoryProviderDirectory.Entry(providerConfig("a"), a, "key-a"),
            "b" to InMemoryProviderDirectory.Entry(providerConfig("b"), b, "key-b"),
        )
        val store = InMemoryTurnStore()
        val pool = HealthPool()
        val runner = TurnRunner(
            engine = RecoveryEngine(pool, clock = { testScheduler.currentTime }, recordClock = store::recordClock),
            directory = InMemoryProviderDirectory(entries),
            store = store,
            scope = this,
            clock = { testScheduler.currentTime },
        )
        val events = mutableListOf<TurnEvent>()
        runner.send("s1", hello) { events += it }.join()

        assertEquals(0, a.calls)
        assertEquals(0, a.probes + a.verifies)
        assertEquals(1, pool.healthOf("a").strikes)
        assertEquals(listOf(TurnEvent.Failover("a", "b"), TurnEvent.TextDelta("hi"), TurnEvent.Finished("b")), events)
    }

    @Test fun `size wall compacts history and retries with the trimmed suffix`() = runTest {
        val history = listOf(
            ChatMessage(Role.USER, "one"),
            ChatMessage(Role.ASSISTANT, "two"),
            ChatMessage(Role.USER, "three"),
        )
        var compactorWindow = 0
        val f = fixture(
            scope = this,
            now = { testScheduler.currentTime },
            order = listOf("a"),
            compactor = Compactor { _, messages, window ->
                compactorWindow = window
                messages.takeLast(1)
            },
        ) { id ->
            { call -> if (call == 1) listOf(ProviderEvent.Failed(Wall.Size)) else ok }
        }
        val events = mutableListOf<TurnEvent>()
        f.runner.send("s1", history) { events += it }.join()

        assertEquals(2, f.adapters.getValue("a").calls)
        assertEquals(listOf(ChatMessage(Role.USER, "three")), f.adapters.getValue("a").lastMessages)
        // The compactor receives the active provider's declared context window.
        assertEquals(128_000, compactorWindow)
        assertTrue(events.any { it is TurnEvent.Compacting })
        assertEquals(TurnEvent.Compacted(2), events[events.indexOfFirst { it is TurnEvent.Compacting } + 1])
        assertEquals(TurnEvent.Finished("a"), events.last())
    }

    @Test fun `size wall fails honestly when compactor cannot shrink history`() = runTest {
        val f = fixture(
            scope = this,
            now = { testScheduler.currentTime },
            order = listOf("a"),
            compactor = Compactor { _, messages, _ -> messages },
        ) {
            { _ -> listOf(ProviderEvent.Failed(Wall.Size)) }
        }
        val events = mutableListOf<TurnEvent>()
        f.runner.send("s1", hello) { events += it }.join()

        assertEquals(1, f.adapters.getValue("a").calls)
        assertEquals(TurnEvent.Failed(Wall.Size), events.last())
    }

    @Test fun `proof Clock records the wall and holds before retrying proof`() = runTest {
        var first = true
        val a = object : FakeAdapter("a", { _ -> ok }) {
            override suspend fun prove(config: ProviderConfig, apiKey: String): Wall? {
                if (first) {
                    first = false
                    return Wall.Clock(120_000L)
                }
                return null
            }
        }
        val store = InMemoryTurnStore()
        val pool = HealthPool()
        val entries = linkedMapOf("a" to InMemoryProviderDirectory.Entry(providerConfig("a"), a, "key-a"))
        val runner = TurnRunner(
            engine = RecoveryEngine(pool, clock = { testScheduler.currentTime }, recordClock = store::recordClock),
            directory = InMemoryProviderDirectory(entries),
            store = store,
            scope = this,
            clock = { testScheduler.currentTime },
        )
        val events = mutableListOf<TurnEvent>()
        runner.send("s1", hello) { events += it }.join()

        assertEquals(1, store.clocks.size)
        assertEquals("a", store.clocks.single().providerId)
        assertTrue(events.any { it is TurnEvent.Held && it.providerId == "a" })
        assertEquals(TurnEvent.Finished("a"), events.last())
        assertEquals(1, a.calls)
        assertTrue(testScheduler.currentTime >= 120_000L)
    }

    @Test fun `cancel stops a streaming turn without emitting a failure`() = runTest {
        val adapter = object : ProviderAdapter {
            override val id = "a"
            override val defaultBaseUrl = "http://localhost"
            override val curatedModels: List<ModelInfo> = emptyList()
            override suspend fun probe(config: ProviderConfig, apiKey: String) = true
            override suspend fun verify(config: ProviderConfig, apiKey: String) = true
            override fun classify(status: Int, headers: Map<String, String>, body: String?): Wall =
                Classifier.classify(status, headers, body)
            override fun send(
                config: ProviderConfig,
                apiKey: String,
                messages: List<ChatMessage>,
            ): Flow<ProviderEvent> = flow {
                emit(ProviderEvent.Delta("partial"))
                awaitCancellation()
            }
        }
        val store = InMemoryTurnStore()
        val entries = linkedMapOf("a" to InMemoryProviderDirectory.Entry(providerConfig("a"), adapter, "key-a"))
        val runner = TurnRunner(
            engine = RecoveryEngine(HealthPool(), clock = { testScheduler.currentTime }, recordClock = store::recordClock),
            directory = InMemoryProviderDirectory(entries),
            store = store,
            scope = this,
            clock = { testScheduler.currentTime },
        )
        val events = mutableListOf<TurnEvent>()
        val job = runner.send("s1", hello) { events += it }
        runCurrent()
        assertEquals(listOf<TurnEvent>(TurnEvent.TextDelta("partial")), events)

        job.cancelAndJoin()
        assertEquals(listOf<TurnEvent>(TurnEvent.TextDelta("partial")), events)
    }

}
