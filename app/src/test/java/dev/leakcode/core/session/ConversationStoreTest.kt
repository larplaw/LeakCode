package dev.leakcode.core.session

import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConversationStoreTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun store() = ConversationStore(File(temp.root, "conversations.json"))

    private fun session(id: String, updatedAt: Long, items: List<StoredItem> = emptyList()) =
        StoredSession(
            id = id,
            title = ConversationStore.titleFor(items),
            createdAt = updatedAt,
            updatedAt = updatedAt,
            items = items,
        )

    @Test fun `saves and restores archive round-trip`() {
        val store = store()
        val first = session(
            id = "a",
            updatedAt = 100L,
            items = listOf(
                StoredItem(1, "USER", "hello"),
                StoredItem(2, "ASSISTANT", "world"),
                StoredItem(3, "ERROR", "boom"),
            ),
        )
        val second = session(id = "b", updatedAt = 200L, items = listOf(StoredItem(1, "USER", "other")))
        assertTrue(store.save(SessionArchive(activeId = "a", sessions = listOf(first, second))))

        val loaded = store.load()
        assertEquals("a", loaded.activeId)
        assertEquals(listOf(first, second), loaded.sessions)
    }

    @Test fun `missing or corrupt file degrades to empty archive`() {
        val store = store()
        assertEquals(SessionArchive(), store.load())

        File(temp.root, "conversations.json").writeText("{not json")
        assertEquals(SessionArchive(), store.load())
    }

    @Test fun `title uses first non-blank user line and trims to limit`() {
        val items = listOf(
            StoredItem(1, "ASSISTANT", "greeting"),
            StoredItem(2, "USER", "   "),
            StoredItem(3, "USER", "  first line  \nsecond line"),
            StoredItem(4, "USER", "later prompt"),
        )
        assertEquals("first line", ConversationStore.titleFor(items))
        assertEquals("New chat", ConversationStore.titleFor(emptyList()))
        assertEquals(
            "New chat",
            ConversationStore.titleFor(listOf(StoredItem(1, "ASSISTANT", "only assistant"))),
        )
        assertEquals(
            "z".repeat(ConversationStore.TITLE_MAX),
            ConversationStore.titleFor(listOf(StoredItem(1, "USER", "z".repeat(100)))),
        )
    }

    @Test fun `trim keeps newest sessions and never drops active`() {
        val sessions = (1..ConversationStore.MAX_SESSIONS + 5).map { i ->
            session(id = "s$i", updatedAt = i.toLong())
        }
        val activeOldest = sessions.first()
        val trimmed = ConversationStore.trim(sessions, activeOldest.id)
        assertEquals(ConversationStore.MAX_SESSIONS, trimmed.size)
        assertTrue(trimmed.any { it.id == activeOldest.id })
        assertTrue(trimmed.none { it.id == "s2" })
        assertEquals(ConversationStore.MAX_SESSIONS + 5L, trimmed.maxOf { it.updatedAt })

        // Without an active pin the oldest entries are the ones dropped.
        val plain = ConversationStore.trim(sessions, null)
        assertNull(plain.firstOrNull { it.id == activeOldest.id })
    }
}
