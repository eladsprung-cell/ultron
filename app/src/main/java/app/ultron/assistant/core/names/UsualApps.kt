package app.ultron.assistant.core.names

import app.ultron.assistant.core.action.Gate
import app.ultron.assistant.core.messages.ChatApp
import app.ultron.assistant.core.settings.SettingsStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.map

/** With which app someone is usually written to. [fixed] is the user's own choice, and [counts] come only from messages that were sent through Ultron. */
data class UsualApp(val name: String, val fixed: ChatApp? = null, val counts: Map<ChatApp, Int> = emptyMap()) {
    /** One message is no habit yet, and with two equal apps nothing is known. */
    val app: ChatApp? get() = fixed ?: counts.entries.sortedByDescending { it.value }.let { all -> all.firstOrNull()?.takeIf { it.value >= ENOUGH && it.value > (all.getOrNull(1)?.value ?: 0) }?.key }
    private companion object { const val ENOUGH = 2 }
}

@Singleton
class UsualApps @Inject constructor(private val settings: SettingsStore, private val gate: Gate) {
    val all = settings.settings.map { read(it.usualApps) }

    suspend fun of(name: String): ChatApp? = settings.current().let { set -> if (!set.usualAppOn || gate.kids) null else read(set.usualApps).find { it.name.equals(name, true) }?.app }

    suspend fun sent(name: String, app: ChatApp) {
        // A bare number is nobody.
        if (!settings.current().usualAppOn || gate.kids || name.none(Char::isLetter)) return
        change(name) { it.copy(counts = it.counts + (app to minOf((it.counts[app] ?: 0) + 1, MOST_COUNT))) }
    }
    suspend fun choose(name: String, app: ChatApp?) = change(name) { it.copy(fixed = app) }
    suspend fun forget(name: String) = settings.update { it.copy(usualApps = write(read(it.usualApps).filterNot { one -> one.name.equals(name, true) })) }

    private suspend fun change(name: String, edit: (UsualApp) -> UsualApp) = settings.update { set ->
        val all = read(set.usualApps)
        val old = all.find { it.name.equals(name, true) } ?: UsualApp(name)
        set.copy(usualApps = write(all.filterNot { it.name.equals(name, true) } + edit(old)))
    }

    companion object {
        private const val MOST = 100
        private const val MOST_COUNT = 50
        fun read(lines: String): List<UsualApp> = lines.lines().mapNotNull { line ->
            val part = line.split('\t').takeIf { it.size == 3 && it[0].isNotBlank() } ?: return@mapNotNull null
            fun app(name: String) = ChatApp.entries.find { it.name == name }
            UsualApp(part[0], app(part[1]), part[2].split(',').mapNotNull { one -> val (key, count) = one.split(':').takeIf { it.size == 2 } ?: return@mapNotNull null; app(key)?.let { it to (count.toIntOrNull()?.coerceIn(0, MOST_COUNT) ?: 0) } }.toMap())
        }
        fun write(all: List<UsualApp>) = all.takeLast(MOST).joinToString("\n") { "${it.name.replace(Regex("\\s+"), " ").trim().take(60)}\t${it.fixed?.name.orEmpty()}\t${it.counts.entries.joinToString(",") { (app, count) -> "${app.name}:$count" }}" }
    }
}
