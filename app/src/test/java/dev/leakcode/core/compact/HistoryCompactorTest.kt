package dev.leakcode.core.compact

import dev.leakcode.core.provider.ChatMessage
import dev.leakcode.core.provider.Role
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HistoryCompactorTest {

    private val compactor = HistoryCompactor()

    @Test fun `drops oldest messages and keeps newest suffix under budget`() {
        val history = listOf(
            ChatMessage(Role.USER, "a".repeat(2_000)),
            ChatMessage(Role.ASSISTANT, "b".repeat(2_000)),
            ChatMessage(Role.USER, "latest prompt"),
        )
        val compacted = compactor.compact(history, contextWindow = 2_000)
        assertEquals(listOf(ChatMessage(Role.USER, "latest prompt")), compacted)
    }

    @Test fun `keeps as much recent context as fits`() {
        val history = listOf(
            ChatMessage(Role.USER, "x".repeat(4_000)),
            ChatMessage(Role.ASSISTANT, "recent"),
            ChatMessage(Role.USER, "latest"),
        )
        val compacted = compactor.compact(history, contextWindow = 500)
        assertEquals(history.takeLast(2), compacted)
    }

    @Test fun `cannot compact a single oversized message`() {
        assertNull(compactor.compact(listOf(ChatMessage(Role.USER, "x".repeat(10_000))), 500))
        assertNull(compactor.compact(emptyList(), 500))
    }

    @Test fun `falls back to newest message when target ratio cannot be met`() {
        val latest = ChatMessage(Role.USER, "y".repeat(1_500))
        val history = listOf(ChatMessage(Role.USER, "old"), latest)
        assertEquals(listOf(latest), compactor.compact(history, contextWindow = 100))
    }
}
