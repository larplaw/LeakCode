package dev.leakcode.core.session

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class StoredItem(
    val id: Long,
    val kind: String,
    val text: String,
)

@Serializable
data class StoredSession(
    val id: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val items: List<StoredItem> = emptyList(),
)

@Serializable
data class SessionArchive(
    val activeId: String? = null,
    val sessions: List<StoredSession> = emptyList(),
)

/**
 * JSON-file persistence for chat sessions. Pure JVM (no Android dependencies)
 * so it is unit-testable. Writes go through a temp file and rename so a crash
 * mid-write cannot corrupt the previous archive; errors degrade to an empty
 * archive instead of crashing the app.
 *
 * No API keys are stored here — those stay in Keystore-backed encrypted prefs.
 */
class ConversationStore(private val file: File) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun load(): SessionArchive {
        if (!file.exists()) return SessionArchive()
        return runCatching {
            json.decodeFromString<SessionArchive>(file.readText())
        }.getOrElse { SessionArchive() }
    }

    fun save(archive: SessionArchive): Boolean = runCatching {
        val parent = file.absoluteFile.parentFile
        parent?.mkdirs()
        val tmp = File(parent, "${file.name}.tmp")
        tmp.writeText(json.encodeToString(archive))
        if (!tmp.renameTo(file)) {
            file.writeText(tmp.readText())
            tmp.delete()
        }
        true
    }.getOrDefault(false)

    companion object {
        const val MAX_SESSIONS = 50
        const val TITLE_MAX = 44

        /** Title is the first line of the first non-blank user message. */
        fun titleFor(items: List<StoredItem>): String =
            items.firstOrNull { it.kind == "USER" && it.text.isNotBlank() }
                ?.text
                ?.trim()
                ?.substringBefore('\n')
                ?.trim()
                ?.take(TITLE_MAX)
                ?.trim()
                ?.ifBlank { null }
                ?: "New chat"

        /** Keeps the newest [MAX_SESSIONS] sessions while never dropping the active one. */
        fun trim(sessions: List<StoredSession>, activeId: String?): List<StoredSession> {
            if (sessions.size <= MAX_SESSIONS) return sessions
            val active = sessions.firstOrNull { it.id == activeId }
            val keep = sessions.sortedByDescending { it.updatedAt }
                .take(MAX_SESSIONS)
                .toMutableList()
            if (active != null && keep.none { it.id == active.id }) {
                keep[MAX_SESSIONS - 1] = active
            }
            return keep
        }
    }
}
