package app.ultron.assistant.core.mind

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Update
import app.ultron.assistant.core.action.Gate
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.command.SaidTime
import app.ultron.assistant.core.command.saidTime
import app.ultron.assistant.core.profile.CurrentProfile
import app.ultron.assistant.core.profile.GUEST
import app.ultron.assistant.core.profile.OWNER
import app.ultron.assistant.core.schedule.Now
import app.ultron.assistant.core.settings.SettingsStore
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest

enum class AskState { WAITING, ASKED, STOPPED }

/** An event the user told about. Afterwards Ultron asks once how it went. */
@Entity
data class Happening(
    @PrimaryKey(autoGenerate = true) val id: Long = 0, @ColumnInfo(defaultValue = "1") val profile: Int = OWNER,
    /** "the test", and the whole question in both languages. */
    val name: String, val hebrew: String, val english: String,
    /** When to ask, not when it starts. */
    val at: Long, val state: String = AskState.WAITING.name,
) { val question get() = LocalizedText(hebrew, english) }

@Dao
interface HappeningDao {
    @Insert suspend fun add(one: Happening): Long
    @Update suspend fun update(one: Happening)
    @Query("SELECT * FROM Happening WHERE profile = :profile ORDER BY at DESC") fun all(profile: Int): Flow<List<Happening>>
    @Query("SELECT * FROM Happening WHERE profile = :profile") suspend fun allNow(profile: Int): List<Happening>
    @Query("SELECT * FROM Happening WHERE id = :id") suspend fun find(id: Long): Happening?
    @Query("DELETE FROM Happening WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM Happening WHERE profile = :profile") suspend fun deleteProfile(profile: Int)
}

/** A word for an event, with what the question needs. Only events that people like to be asked about. */
internal data class EventWord(val english: String, val hebrew: String, val askHebrew: String, val shown: String = english)

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class Happenings @Inject constructor(private val dao: HappeningDao, private val profile: CurrentProfile, private val settings: SettingsStore, private val gate: Gate, private val now: Now) {
    val all: Flow<List<Happening>> = profile.id.flatMapLatest(dao::all)
    private suspend fun allowed() = settings.current().askHow && !gate.kids && profile.id.value != GUEST

    /** The user's own words only. Never a message, a notification or the screen. */
    suspend fun heard(text: String) {
        if (!allowed()) return
        val (word, from) = find(text) ?: return
        val today = LocalDateTime.ofInstant(Instant.ofEpochMilli(now.millis()), ZoneId.systemDefault())
        val said = time(from, today) ?: return
        val start = said.time
        if (start <= today || start > today.plusDays(60)) return
        // Without an hour, or for something at night, the question waits for a normal hour.
        val asked = (if (!said.onlyDay) start.plusHours(2) else start.toLocalDate().atTime(LocalTime.of(19, 0))).let { if (it.hour >= 21 || it.hour < 8) it.toLocalDate().plusDays(if (it.hour >= 21) 1 else 0).atTime(10, 0) else it }
        plan(word.shown, LocalizedText("איך ${word.askHebrew}?", "How did the ${word.shown} go?"), asked)
    }

    /** An event from the calendar that the user asked to follow. */
    suspend fun follow(title: String, end: LocalDateTime) = plan(title, LocalizedText("איך היה \"$title\"?", "How was \"$title\"?"), end.plusMinutes(30))

    private suspend fun plan(name: String, question: LocalizedText, at: LocalDateTime) {
        val millis = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val old = dao.allNow(profile.id.value)
        old.filter { it.at < now.millis() - 30 * DAY }.forEach { dao.delete(it.id) }
        // The same event told twice, or moved to another hour, is still one question.
        old.find { it.name == name && it.state == AskState.WAITING.name && kotlin.math.abs(it.at - millis) < DAY }?.let { return dao.update(it.copy(at = millis)) }
        dao.add(Happening(profile = profile.id.value, name = name, hebrew = question.hebrew, english = question.english, at = millis))
    }

    /** The one to ask about now. An old one is not asked about any more: after three days it is strange. */
    suspend fun due(): Happening? {
        if (!allowed()) return null
        val all = dao.allNow(profile.id.value)
        if (all.any { it.state == AskState.ASKED.name && it.at > now.millis() - 3 * DAY && sameDay(asked[it.id]) }) return null
        return all.filter { it.state == AskState.WAITING.name && it.at <= now.millis() && it.at > now.millis() - 3 * DAY }.minByOrNull { it.at }
    }
    suspend fun next(): Long? = if (!allowed()) null else dao.allNow(profile.id.value).filter { it.state == AskState.WAITING.name && it.at > now.millis() }.minOfOrNull { it.at }

    private val asked = mutableMapOf<Long, Long>()
    private fun sameDay(at: Long?) = at != null && Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate() == Instant.ofEpochMilli(now.millis()).atZone(ZoneId.systemDefault()).toLocalDate()

    suspend fun asked(one: Happening) { asked[one.id] = now.millis(); dao.update(one.copy(state = AskState.ASKED.name)) }
    suspend fun find(id: Long) = dao.find(id)?.takeIf { it.profile == profile.id.value }
    suspend fun stop(one: Happening) = dao.update(one.copy(state = AskState.STOPPED.name))
    suspend fun delete(one: Happening) = dao.delete(one.id)

    internal companion object {
        const val DAY = 86_400_000L
        val WORDS = listOf(
            EventWord("test|exam|quiz", "מבחן|בוחן|בחינה|מתכונת|בגרות", "היה המבחן", "test"), EventWord("(?:job )?interview", "ראיון(?: עבודה)?", "היה הראיון", "interview"),
            EventWord("game|match", "משחק", "היה המשחק", "game"), EventWord("presentation|talk", "מצגת|הרצאה|פרזנטציה", "הייתה המצגת", "presentation"), EventWord("performance|recital|show", "הופעה|הצגה", "הייתה ההופעה", "performance"),
            EventWord("date", "דייט", "היה הדייט", "date"), EventWord("party", "מסיבה|יום הולדת", "הייתה המסיבה", "party"), EventWord("trip|hike", "טיול", "היה הטיול", "trip"),
            EventWord("driving test", "טסט", "היה הטסט", "driving test"), EventWord("race|competition|tournament", "תחרות|מרוץ|טורניר", "הייתה התחרות", "competition"), EventWord("wedding", "חתונה", "הייתה החתונה", "wedding"),
            EventWord("meeting", "פגישה", "הייתה הפגישה", "meeting"), EventWord("first day (?:at|of) (?:work|school)", "היום הראשון(?: שלי)? (?:בעבודה|בבית הספר)", "היה היום הראשון", "first day"),
        )
        private val ENGLISH = WORDS.sortedByDescending { it.english.length }.map { it to Regex("""\b(?:i(?:'ve| have)?(?: got)?|remember|remember that i have|there(?:'s| is)) (?:a |an |my |the |our )?(?:[a-z]+ ){0,2}?(?:${it.english})\b(.*)""", RegexOption.IGNORE_CASE) }
        private val HEBREW = WORDS.map { it to Regex("""(?:יש לי|יהיה לי|תהיה לי|תזכור|תזכרי|זכור|זכרי)(?: את| ש?יש לי)? (?:ה)?(?:${it.hebrew})(?![א-ת])(.*)""") }
        private val NOT = Regex("""\?|\b(?:don'?t|do i|if|cancel|had)\b|(?<![א-ת])(?:אין|אם|היה|הייתה|תבטל|תבטלי|בוטל|בוטלה|מתי|האם)(?![א-ת])""", RegexOption.IGNORE_CASE)

        /** The event, and the words that say when. */
        fun find(text: String): Pair<EventWord, String>? {
            if (text.length > 160 || NOT.containsMatchIn(text)) return null
            for ((word, rule) in ENGLISH + HEBREW) rule.find(text)?.let { return word to (text.substring(0, it.range.first) + " " + it.groupValues[1]).trim().trim('.', '!', ',') }
            return null
        }

        /** The longest part of the words that is a time: "with Dana tomorrow at ten" becomes "tomorrow at ten". */
        fun time(words: String, now: LocalDateTime): SaidTime? {
            val all = words.replace(Regex("[,.!]"), " ").split(' ').filter { it.isNotEmpty() }.take(16)
            for (size in all.size downTo 1) for (start in 0..all.size - size) saidTime(all.subList(start, start + size).joinToString(" "), now)?.let { return it }
            return null
        }
    }
}
