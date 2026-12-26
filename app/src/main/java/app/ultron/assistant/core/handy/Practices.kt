package app.ultron.assistant.core.handy

import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.schedule.Now
import app.ultron.assistant.core.settings.SettingsStore
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Something the user wants to do again and again: [times] a day, or a week when [weekly]. */
data class Practice(val name: String, val times: Int = 1, val weekly: Boolean = false, /** When to ask. Null for never. */ val ask: LocalTime? = null, val done: Map<LocalDate, Int> = emptyMap(), val asked: LocalDate? = null) {
    private fun week(day: LocalDate) = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))
    fun count(day: LocalDate): Int = if (!weekly) done[day] ?: 0 else week(day).let { first -> (0L..6L).sumOf { done[first.plusDays(it)] ?: 0 } }
    fun enough(day: LocalDate) = count(day) >= times
    /** Days or weeks in a row. The current one counts when it is done, and does not break anything while it is not. */
    fun row(today: LocalDate): Int {
        val step = if (weekly) 7L else 1L
        val start = if (enough(today)) today else today.minusDays(step)
        return generateSequence(start) { it.minusDays(step) }.takeWhile(::enough).count()
    }
}

/** The habits of the person who uses the phone now. In the settings, so that they are in the backup. */
@Singleton
class Practices @Inject constructor(private val settings: SettingsStore, private val now: Now) {
    fun moment(): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(now.millis()), ZoneId.systemDefault())
    val all = settings.settings.map { read(it.practices) }
    suspend fun allNow() = read(settings.current().practices)
    suspend fun save(one: Practice) = change { all -> all.filterNot { it.name.equals(one.name, true) } + one }
    suspend fun remove(name: String) = change { all -> all.filterNot { it.name == name } }
    private suspend fun change(act: (List<Practice>) -> List<Practice>) = settings.update { it.copy(practices = write(act(read(it.practices)))) }

    /** The habit meant by the user's words: "I drank water" is "drink water". Null when none of them is clearly meant. */
    suspend fun meant(said: String): Practice? = allNow().filter { fits(it.name, said) }.let { all -> all.singleOrNull() ?: all.find { it.name.equals(said.trim(), true) } }

    suspend fun mark(name: String): Practice? {
        val day = moment().toLocalDate()
        val new = allNow().find { it.name == name }?.let { it.copy(done = (it.done + (day to (it.done[day] ?: 0) + 1)).filterKeys { old -> old > day.minusDays(KEPT) }) } ?: return null
        save(new); return new
    }

    /** What to ask about now. Each of them once a day, and never about something that was done. */
    suspend fun due(time: LocalDateTime): List<Practice> {
        val day = time.toLocalDate()
        val all = allNow().filter { it.ask != null && it.ask <= time.toLocalTime() && it.asked != day && !it.enough(day) && (it.done[day] ?: 0) == 0 }
        all.forEach { save(it.copy(asked = day)) }
        return all
    }
    suspend fun next(time: LocalDateTime): LocalDateTime? = allNow().mapNotNull { one -> one.ask?.let { at -> time.toLocalDate().atTime(at).let { if (it > time) it else it.plusDays(1) } } }.minOrNull()

    companion object {
        private const val KEPT = 400L
        private val FINAL = mapOf('ך' to 'כ', 'ם' to 'מ', 'ן' to 'נ', 'ף' to 'פ', 'ץ' to 'צ')
        private val PAST = mapOf("read" to "read", "drank" to "drink", "went" to "go", "ran" to "run", "wrote" to "write", "swam" to "swim", "slept" to "sleep", "ate" to "eat", "did" to "do", "took" to "take", "rode" to "ride", "taught" to "teach", "learned" to "learn", "הלכתי" to "ללכת", "ישנתי" to "לישון", "אכלתי" to "לאכול", "שתיתי" to "לשתות", "עשיתי" to "לעשות")
        private val SMALL = setOf("i", "have", "the", "a", "an", "to", "my", "today", "already", "some", "just", "of", "in", "at", "לי", "את", "היום", "כבר", "של", "עם", "אני", "go", "do", "take", "ללכת", "לעשות")
        /** "לקרוא" and "קראתי" are the same three letters. */
        private fun root(word: String): String {
            val plain = PAST[word] ?: word
            if (plain.any { it in 'א'..'ת' }) return plain.map { FINAL[it] ?: it }.joinToString("").let { if (it.length > 3 && it[0] in "לה") it.drop(1) else it }.removeSuffix("תי").filterNot { it in "וי" }
            return plain.removeSuffix("ing").removeSuffix("ed").removeSuffix("s").removeSuffix("e").let { if (it.length > 3 && it[it.length - 1] == it[it.length - 2]) it.dropLast(1) else it }
        }
        private fun roots(text: String) = text.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() && it !in SMALL && (PAST[it] ?: it) !in SMALL }.map(::root).filter { it.length >= 2 }.toSet()
        /** "I drank" may be "drink water", and "I drank coffee" is something else. */
        fun fits(name: String, said: String): Boolean { val wanted = roots(name); val here = roots(said); return if (wanted.any { it !in here } && here.any { it !in wanted && !it.all(Char::isDigit) }) false else if (wanted.isEmpty()) name.equals(said.trim(), true) else wanted.count(here::contains) * 2 >= wanted.size && here.isNotEmpty() && wanted.any(here::contains) }

        fun read(text: String): List<Practice> = if (text.isBlank()) emptyList() else try {
            JSONArray(text).let { all -> (0 until all.length()).map { all.getJSONObject(it) } }.map { one ->
                val done = one.getJSONObject("done")
                Practice(one.getString("name"), one.getInt("times").coerceIn(1, 50), one.getBoolean("weekly"), one.optString("ask").takeIf(String::isNotEmpty)?.let(LocalTime::parse), done.keys().asSequence().associate { LocalDate.parse(it) to done.getInt(it) }, one.optString("asked").takeIf(String::isNotEmpty)?.let(LocalDate::parse))
            }
        } catch (_: JSONException) { emptyList() } catch (_: java.time.format.DateTimeParseException) { emptyList() }
        fun write(all: List<Practice>): String = JSONArray().also { out -> all.takeLast(30).forEach { one ->
            out.put(JSONObject().put("name", one.name.trim().take(60)).put("times", one.times).put("weekly", one.weekly).put("ask", one.ask?.toString().orEmpty()).put("asked", one.asked?.toString().orEmpty()).put("done", JSONObject().also { days -> one.done.forEach { (day, count) -> days.put(day.toString(), count) } }))
        } }.toString()

        fun progress(one: Practice, day: LocalDate): LocalizedText = one.count(day).let { if (one.weekly) LocalizedText("$it מתוך ${one.times} השבוע", "$it of ${one.times} this week") else LocalizedText("$it מתוך ${one.times} היום", "$it of ${one.times} today") }
        fun rowOf(one: Practice, day: LocalDate): LocalizedText? = one.row(day).takeIf { it > 1 }?.let { if (one.weekly) LocalizedText("$it שבועות ברצף", "$it weeks in a row") else LocalizedText("$it ימים ברצף", "$it days in a row") }
    }
}
