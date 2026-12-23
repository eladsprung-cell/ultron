package app.ultron.assistant.core.messages

import app.ultron.assistant.core.names.NameMatcher
import app.ultron.assistant.core.schedule.Now
import app.ultron.assistant.core.settings.SettingsStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

data class ChatMute(val app: ChatApp, val person: String, val until: Long)

/**
 * Mutes one chat. Android lets no app change the notifications of another, so its notifications are put aside with Android's own snooze and come back at the end.
 * The chat itself, its app and its messages are never touched.
 */
@Singleton
class ChatMutes @Inject constructor(private val settings: SettingsStore, private val alerts: Alerts, private val chats: ChatMessageDao, private val now: Now) {
    val all: Flow<List<ChatMute>> = settings.settings.map { read(it.mutedChats).filter { one -> one.until > now.millis() } }

    /** Chats whose notifications were seen, so nothing new has to be read. */
    suspend fun find(name: String): List<Pair<ChatApp, String>> {
        val known = (alerts.now.value.filter { it.isMessage }.mapNotNull { one -> ChatApp.of(one.app)?.let { it to IncomingMessages.cleanTitle(one.title) } } + chats.chats().first().map { it.app to it.person }).filter { it.first != ChatApp.SMS }.distinct()
        return NameMatcher.find(name, known) { listOf(it.second) }
    }

    suspend fun mute(app: ChatApp, person: String, until: Long) {
        settings.update { it.copy(mutedChats = write(read(it.mutedChats).filterNot { one -> one.app == app && one.person == person || one.until <= now.millis() } + ChatMute(app, person, until))) }
        rest(alerts.now.value)
    }

    suspend fun end(mute: ChatMute) = settings.update { it.copy(mutedChats = write(read(it.mutedChats).filterNot { one -> one.app == mute.app && one.person == mute.person })) }

    /** Puts aside what belongs to a muted chat and gives back the others. Calls always come through. */
    suspend fun rest(all: List<Alert>): List<Alert> {
        val time = now.millis()
        val muted = if (settings.current().mutesOn) read(settings.current().mutedChats).filter { it.until > time } else emptyList()
        if (muted.isEmpty()) return all
        return all.filter { alert ->
            val mute = if (alert.urgent || !alert.isMessage) null else muted.find { it.app == ChatApp.of(alert.app) && it.person == IncomingMessages.cleanTitle(alert.title) }
            if (mute != null) alerts.hold(alert.key, mute.until - time)
            mute == null
        }
    }

    companion object {
        fun read(text: String) = text.split('\n').mapNotNull { row -> row.split('\t').let { p -> if (p.size != 3) null else ChatMute(ChatApp.entries.find { it.name == p[0] } ?: return@let null, p[1], p[2].toLongOrNull() ?: return@let null) } }
        fun write(all: List<ChatMute>) = all.takeLast(50).joinToString("\n") { "${it.app.name}\t${it.person.replace(Regex("[\t\n]"), " ")}\t${it.until}" }
    }
}
