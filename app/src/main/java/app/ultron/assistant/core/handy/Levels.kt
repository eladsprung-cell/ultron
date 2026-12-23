package app.ultron.assistant.core.handy

import app.ultron.assistant.core.action.ActionDefinition
import app.ultron.assistant.core.action.Gate
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.looks.CoreShape
import app.ultron.assistant.core.looks.CoreTheme
import app.ultron.assistant.core.schedule.Now
import app.ultron.assistant.core.settings.SettingsStore
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.map

/** Something new that comes with a level. Never something that was free before. */
data class Unlock(val level: Int, val title: LocalizedText, val look: CoreTheme? = null)

data class Score(val points: Int = 0, /** Day of the epoch. */ val day: Long = 0, val today: Int = 0, val row: Int = 0) {
    val level get() = Levels.STEPS.count { points >= it }
    /** Points until the next level, or null at the last one. */
    val missing get() = Levels.STEPS.getOrNull(level)?.let { it - points }
}

/** A small game of using Ultron. It counts only safe, free things, and at most [DAILY] points a day. */
@Singleton
class Levels @Inject constructor(private val settings: SettingsStore, private val gate: Gate, private val now: Now) {
    val score = settings.settings.map { read(it.levelScore) }
    suspend fun current() = read(settings.current().levelScore)

    suspend fun did(action: ActionDefinition, byItself: Boolean) {
        if (!settings.current().levels || gate.kids || !counts(action)) return
        val day = Instant.ofEpochMilli(now.millis()).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()
        val worth = when { byItself || action.id == "routine_run" -> 2; action.id == "taught_run" || action.id == "ability_run" -> 3; else -> 1 }
        var rose = false
        var proud = false
        settings.update { all ->
            val old = read(all.levelScore); val new = add(old, day, worth)
            rose = new.level > old.level
            // The first thing of a day, after a day before it.
            proud = new.row > old.row && new.row > 1
            all.copy(levelScore = write(new))
        }
        if (rose) Party.start()
        if (rose || proud) app.ultron.assistant.core.look.Feelings.show(app.ultron.assistant.core.look.Feeling.PROUD)
    }

    companion object {
        /** Points where each level begins. */
        val STEPS = listOf(0, 20, 60, 120, 200, 300, 420, 560, 720, 900)
        const val DAILY = 30
        const val ROW_BONUS = 5
        /** Nothing that sends, calls, costs, opens a door or deletes, so that the game never pushes to do it. */
        private val NEVER = Regex("send|message|reply|call|dial|share|friend|invite|pay|taxi|scooter|store|unlock|disarm|home_open|uninstall|delete|clear|dismiss|like|app_task|screen_|^level|^tips|^source|save_contact|contact_save")
        fun counts(action: ActionDefinition) = !action.needsConfirmation && !NEVER.containsMatchIn(action.id)

        fun add(old: Score, day: Long, worth: Int): Score {
            val new = if (old.day == day) old else Score(old.points, day, 0, if (old.day == day - 1) old.row + 1 else 1)
            val given = worth.coerceAtMost(DAILY - new.today).coerceAtLeast(0)
            // Coming back every day counts once a day, from the second day on.
            val bonus = if (old.day != day && new.row > 1) ROW_BONUS else 0
            return new.copy(points = new.points + given + bonus, today = new.today + given)
        }
        fun read(text: String): Score = text.split('|').mapNotNull(String::toLongOrNull).takeIf { it.size == 4 }?.let { Score(it[0].toInt(), it[1], it[2].toInt(), it[3].toInt()) } ?: Score()
        fun write(score: Score) = "${score.points}|${score.day}|${score.today}|${score.row}"

        private fun look(level: Int, hebrew: String, english: String, theme: CoreTheme) = Unlock(level, LocalizedText("מראה לליבה: $hebrew", "A look for the core: $english"), theme.copy(name = english))
        const val LINES = 3; const val HOLIDAY = 5; const val MORE_LINES = 7
        val UNLOCKS = listOf(
            look(2, "טבעת גחלים", "Ember ring", CoreTheme(shape = CoreShape.RING, color = 0xFF5A1F, metal = 0xD9B38C, glow = 1.2f, particles = 8)),
            Unlock(LINES, LocalizedText("משפטים חדשים כשמשחקים עם הליבה", "New lines when you play with the core")),
            look(4, "זוהר צפוני", "Northern light", CoreTheme(shape = CoreShape.PETALS, color = 0x2FBF8F, metal = 0xBFD9F2, glow = 1.3f, particles = 14, speed = 0.7f)),
            Unlock(HOLIDAY, LocalizedText("ניצוצות סביב הליבה בחגים וביום ההולדת", "Sparks around the core on holidays and your birthday")),
            look(6, "כוכב קר", "Cold star", CoreTheme(shape = CoreShape.BLADES, color = 0x4F7DFF, metal = 0xE6EEFF, glow = 1.4f, particles = 18)),
            Unlock(MORE_LINES, LocalizedText("עוד משפטים כשמשחקים עם הליבה", "More lines when you play with the core")),
            look(8, "סערה סגולה", "Violet storm", CoreTheme(shape = CoreShape.DASHES, color = 0x9A3DFF, metal = 0xD8C7FF, glow = 1.5f, particles = 26, speed = 1.6f)),
            look(9, "סופרנובה", "Supernova", CoreTheme(shape = CoreShape.PETALS, color = 0xFF3D7F, metal = 0xFFE3B0, glow = 1.7f, particles = 34, speed = 1.3f)),
            look(10, "כתר זהב", "Golden crown", CoreTheme(shape = CoreShape.BLADES, color = 0xF2B21B, metal = 0xFFF1C9, glow = 1.8f, particles = 40, speed = 0.9f)),
        )
    }
}
