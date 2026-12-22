package dev.leakcode.core.agent

import dev.leakcode.core.provider.ChatMessage
import dev.leakcode.core.provider.ModelInfo
import dev.leakcode.core.provider.ProviderAdapter
import dev.leakcode.core.provider.ProviderConfig
import dev.leakcode.core.provider.ProviderEvent
import dev.leakcode.core.provider.Role
import dev.leakcode.core.recovery.Classifier
import dev.leakcode.core.recovery.HealthPool
import dev.leakcode.core.recovery.RecoveryConfig
import dev.leakcode.core.recovery.RecoveryEngine
import dev.leakcode.core.recovery.Wall
import dev.leakcode.core.rotator.Egress
import dev.leakcode.core.rotator.ProxyEndpoint
import dev.leakcode.core.rotator.RotateResult
import dev.leakcode.core.rotator.Rotator
import dev.leakcode.core.rotator.Route
import dev.leakcode.core.rotator.RouteKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class RotatorTurnRunnerTest {

    private class ScriptedAdapter(private val script: (Int) -> List<ProviderEvent>) : ProviderAdapter {
        override val id: String = "primary"
        override val defaultBaseUrl: String = "http://localhost"
        override val curatedModels: List<ModelInfo> = emptyList()
        var calls = 0

        override suspend fun probe(config: ProviderConfig, apiKey: String): Boolean = true
        override suspend fun verify(config: ProviderConfig, apiKey: String): Boolean = true

        override fun classify(status: Int, headers: Map<String, String>, body: String?): Wall =
            Classifier.classify(status, headers, body)

        override fun send(
            config: ProviderConfig,
            apiKey: String,
            messages: List<ChatMessage>,
        ): Flow<ProviderEvent> = flow {
            calls++
            script(calls).forEach { emit(it) }
        }
    }

    private class FakeRotator(
        private val succeed: Boolean,
        initialRoute: Route = Route.DIRECT,
    ) : Rotator {
        var calls = 0
        var restoreDirectCalls = 0
        override val client: OkHttpClient = OkHttpClient()
        override var route: Route = initialRoute
            private set
        override suspend fun currentEgress(): Egress? = null
        override fun clearBurned() = Unit
        override fun restoreDirect() {
            restoreDirectCalls++
            route = Route.DIRECT
        }
        override suspend fun rotate(attempts: Int): RotateResult {
            calls++
            return if (succeed) {
                RotateResult(ok = true, ip = "104.28.220.31", proxy = "http://1.2.3.4:8080", tried = 3, message = "new exit")
            } else {
                RotateResult(ok = false, tried = 5, message = "no clean exit")
            }
        }
    }

    private fun fixture(
        scope: CoroutineScope,
        rotator: Rotator?,
        script: (Int) -> List<ProviderEvent>,
    ): Pair<TurnRunner, ScriptedAdapter> {
        val adapter = ScriptedAdapter(script)
        val config = ProviderConfig("primary", "http://localhost", "m", 128_000, "primary")
        val directory = InMemoryProviderDirectory(
            linkedMapOf("primary" to InMemoryProviderDirectory.Entry(config, adapter, "key")),
        )
        val store = InMemoryTurnStore()
        val engine = RecoveryEngine(
            health = HealthPool(),
            config = RecoveryConfig(maxRotationsPerTurn = 2),
            clock = { System.currentTimeMillis() },
        )
        val runner = TurnRunner(
            engine = engine,
            directory = directory,
            store = store,
            scope = scope,
            rotator = rotator,
        )
        return runner to adapter
    }

    private val hello = listOf(ChatMessage(Role.USER, "hello"))

    @Test fun `metered wall rotates the exit and retries the same provider`() = runTest {
        val rotator = FakeRotator(succeed = true)
        val (runner, adapter) = fixture(this, rotator) { call ->
            if (call == 1) {
                listOf(ProviderEvent.Failed(Wall.Clock(30_000L)))
            } else {
                listOf(ProviderEvent.Delta("hi"), ProviderEvent.Done)
            }
        }
        val events = mutableListOf<TurnEvent>()
        runner.send("s1", hello) { events += it }.join()

        assertEquals(1, rotator.calls)
        assertEquals(2, adapter.calls)
        assertTrue(events.any { it is TurnEvent.Rotating })
        assertTrue(events.any { it is TurnEvent.Rotated && it.egressIp == "104.28.220.31" })
        assertEquals(TurnEvent.Finished("primary"), events.last())
    }

    @Test fun `dead proxy Down restores direct and retries the same provider`() = runTest {
        val proxyRoute = Route(
            kind = RouteKind.PROXY,
            proxy = ProxyEndpoint("http://1.2.3.4:8080", "1.2.3.4", 8080),
            egress = Egress("104.28.220.31", false, "MNL", "104.28.220.0/24", "104.28.0.0/16"),
        )
        val rotator = FakeRotator(succeed = true, initialRoute = proxyRoute)
        val (runner, adapter) = fixture(this, rotator) { call ->
            if (call == 1) {
                listOf(ProviderEvent.Failed(Wall.Down(0, "proxy reset")))
            } else {
                listOf(ProviderEvent.Delta("hi"), ProviderEvent.Done)
            }
        }
        val events = mutableListOf<TurnEvent>()
        runner.send("s1", hello) { events += it }.join()

        assertEquals(1, rotator.restoreDirectCalls)
        assertEquals(RouteKind.DIRECT, rotator.route.kind)
        assertEquals(2, adapter.calls)
        assertTrue(events.any { it is TurnEvent.RouteRestored && it.providerId == "primary" })
        assertEquals(TurnEvent.Finished("primary"), events.last())
    }

    @Test fun `direct Down is not retried on the same provider`() = runTest {
        val rotator = FakeRotator(succeed = true)
        val (runner, adapter) = fixture(this, rotator) { _ ->
            listOf(ProviderEvent.Failed(Wall.Down(503)))
        }
        val events = mutableListOf<TurnEvent>()
        runner.send("s1", hello) { events += it }.join()

        assertEquals(0, rotator.restoreDirectCalls)
        assertEquals(1, adapter.calls)
        assertTrue(events.none { it is TurnEvent.RouteRestored })
        assertTrue(events.last() is TurnEvent.Failed)
    }

    @Test fun `failed rotation falls back to failover or hold`() = runTest {
        val rotator = FakeRotator(succeed = false)
        val (runner, adapter) = fixture(this, rotator) { _ ->
            listOf(ProviderEvent.Failed(Wall.Clock(40 * 60_000L)))
        }
        val events = mutableListOf<TurnEvent>()
        val job = runner.send("s1", hello) { events += it }
        testScheduler.runCurrent()

        assertEquals(1, rotator.calls)
        assertEquals(1, adapter.calls)
        assertTrue(events.any { it is TurnEvent.RotateFailed })
        assertTrue(events.any { it is TurnEvent.Held && it.providerId == "primary" })
        job.cancel()
    }
}
