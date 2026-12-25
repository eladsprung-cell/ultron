package app.ultron.assistant.core.persona

import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.action.Gate
import app.ultron.assistant.core.brain.Secrets
import app.ultron.assistant.core.memory.MemoryRepository
import app.ultron.assistant.core.profile.GUEST
import app.ultron.assistant.core.profile.CurrentProfile
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.settings.UltronSettings
import app.ultron.assistant.core.speech.Language
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

/** What Ultron calls the user: one name, and another one for each personality. It is said now and then, and never says "he" or "she". */
@Singleton
class CallName @Inject constructor(private val settings: SettingsStore, private val gate: Gate, private val profile: CurrentProfile, private val device: DeviceState) {
    suspend fun now(mood: Mood): String? {
        val set = settings.current()
        if (!set.callNames || profile.id.value == GUEST) return null
        // For a child only the name a parent typed in the settings.
        if (gate.kids) return read(set.kidNames)["${profile.id.value}"]
        return read(set.personaNames)[key(set, mood.personality)] ?: set.callName.ifBlank { null }
    }

    suspend fun save(name: String, personality: Personality?) = settings.update {
        if (personality == null) it.copy(callName = name, personaNames = "") else it.copy(personaNames = write(read(it.personaNames) + (personality.name to name)))
    }
    suspend fun reset() = settings.update { it.copy(callName = "", personaNames = "") }

    /** The ready sentence stays whole. Null most of the time. */
    suspend fun around(plain: String, language: Language, mood: Mood): String? {
        if (mood.calm || plain.length > 110 || '\n' in plain || Random.nextInt(4) != 0 || device.isLocked()) return null
        val name = now(mood) ?: return null
        val hebrew = language == Language.HEBREW
        return when (mood.personality) {
            Personality.SERIOUS -> if (hebrew || plain.startsWith("I ") || plain.startsWith("I'")) "$name, $plain" else "$name. $plain"
            Personality.SARCASTIC -> if (hebrew) "$plain רק בשביל $name." else "$plain Anything for $name."
            Personality.VILLAIN -> if (hebrew) "$plain לשירותך, $name." else "$plain At your service, $name."
        }
    }

    companion object {
        private fun key(set: UltronSettings, now: Personality) = if (set.ownPersona != null) "OWN" else now.name
        fun read(lines: String): Map<String, String> = lines.lines().mapNotNull { line -> line.split('\t').takeIf { it.size == 2 && it[1].isNotBlank() }?.let { it[0] to it[1] } }.toMap()
        fun write(names: Map<String, String>) = names.entries.joinToString("\n") { "${it.key}\t${it.value}" }

        /** Null when this is no name: a request, a curse or something that must not be kept. */
        fun fit(said: String): String? {
            val name = said.trim().trim('"', '.', '!', ',').replace(Regex("\\s+"), " ")
            val first = name.substringBefore(' ').lowercase()
            if (name.length !in 2..24 || name.count { it == ' ' } > 2 || !name.all { it.isLetter() || it in " '’-" } || first in NOT_NAMES || Curses.has(name)) return null
            return name.takeIf { !MemoryRepository.looksSecret(it) && Secrets.hide(it) == it }?.replaceFirstChar(Char::titlecase)
        }
        // In Hebrew "תקרא לי" is also "read to me".
        private val NOT_NAMES = setOf("את", "הודעות", "התראות", "חדשות", "סיפור", "שיר", "עוד", "שוב", "מה", "כל", "ההודעות", "ההתראות", "החדשות", "הרשימה", "back", "when", "at", "in", "later", "again", "tomorrow", "on", "if", "a", "an", "the", "by", "כש", "בעוד", "מחר", "אחר", "בשם")
    }
}
