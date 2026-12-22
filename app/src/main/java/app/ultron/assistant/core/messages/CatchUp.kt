package app.ultron.assistant.core.messages

import android.content.Context
import app.ultron.assistant.core.brain.Summarizer
import app.ultron.assistant.core.command.SaidTime
import app.ultron.assistant.core.command.readTime
import app.ultron.assistant.core.names.NameMatcher
import app.ultron.assistant.core.speech.Language
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDateTime
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow

/** In the order in which they are told. */
enum class PointKind(val hebrew: String, val english: String) {
    TO_ME("אליך", "To you"), PLAN("תוכניות וזמנים", "Plans and times"), DECISION("החלטות", "Decisions"), TOPIC("נושאים עיקריים", "Main topics"),
}

/** [messages] are the real messages behind a point. Without them there is no point. */
data class CatchUpPoint(val kind: PointKind, val text: String, val messages: List<ChatMessage>, val time: SaidTime? = null) {
    val senders get() = messages.map { it.sender }.distinct()
}

data class GroupReport(val app: ChatApp, val group: String, val messages: List<ChatMessage>, val since: Long, val points: List<CatchUpPoint>, val byCloud: Boolean)

/** Finds the important messages of a group with rules, on the phone. */
object CatchUpRules {
    private val DAYS = """\b(?:today|tonight|tomorrow|sunday|monday|tuesday|wednesday|thursday|friday|saturday|weekend)\b|(?<![א-ת])[בלהו]?(?:היום|הערב|הלילה|מחר|מחרתיים|יום (?:ראשון|שני|שלישי|רביעי|חמישי|שישי)|שבת|סופ["״]?ש)(?![א-ת])"""
    private val DAY = Regex(DAYS, RegexOption.IGNORE_CASE)
    private val CLOCK = Regex("""(?<![\d:.])(?:[01]?\d|2[0-3]):[0-5]\d(?![\d:])|\b(?:at|by) \d{1,2}(?![\d:]) ?(?:am|pm)?\b|(?<![א-ת])ב(?:שעה )?-?\d{1,2}(?![\d.,%/₪])(?= ?(?:$|[?!.,]|בערב|בבוקר|בצהריים|אחרי))""", RegexOption.IGNORE_CASE)
    private val PLAN = Regex(
        """\b(?:meet|meeting|come|coming|party|dinner|lunch|breakfast|game|practice|class|trip|flight|appointment|start|starts|leave|leaving|pick(?:ing)? up|see you|event|due|deadline)\b|""" +
            """נפגש|ניפגש|פגישה|מפגש|מגיעים|באים|בואו|מסיבה|ארוחה|ארוחת|משחק|אימון|שיעור|טיול|טיסה|תור|מתחיל|יוצאים|אוספים|לאסוף|נתראה|אירוע|להגיש|חוג|אסיפה""", RegexOption.IGNORE_CASE,
    )
    private val DECISION = Regex(
        """\b(?:decided|it'?s settled|settled|let'?s go with|we(?:'re| are) going with|agreed|final(?:ly)? (?:answer|decision)|confirmed|it'?s a deal|booked)\b|(?<![א-ת])(?:החלטנו|הוחלט|סגרנו|סוכם|סיכמנו|נקבע|קבענו|הולכים על|הזמנתי מקום|אז סגור|סגור ש)""", RegexOption.IGNORE_CASE,
    )

    fun points(messages: List<ChatMessage>, names: List<String>, now: LocalDateTime): List<CatchUpPoint> = messages.mapNotNull { message ->
        val kind = when {
            isFor(message.text, names) -> PointKind.TO_ME
            DECISION.containsMatchIn(message.text) -> PointKind.DECISION
            isPlan(message.text) -> PointKind.PLAN
            else -> return@mapNotNull null
        }
        CatchUpPoint(kind, message.text.take(200), listOf(message), time(message.text, now))
    }.sortedBy { it.kind }

    fun isPlan(text: String) = CLOCK.containsMatchIn(text) || DAY.containsMatchIn(text) && PLAN.containsMatchIn(text)

    fun isFor(text: String, names: List<String>): Boolean {
        val words = text.lowercase().split(Regex("""[^\p{L}\p{N}]+""")).filter { it.length > 1 }
        return names.map { it.trim().lowercase() }.filter { it.length > 1 }.any { name ->
            words.any { word -> word == name || word.length == name.length + 1 && word[0] in "ולהבש" && word.endsWith(name) || isHebrew(word) != isHebrew(name) && name.length > 2 && NameMatcher.similarity(word, name) >= 0.9 }
        }
    }

    /** The day and the hour that a message names, for a reminder. The user sees it before anything is made. */
    fun time(text: String, now: LocalDateTime): SaidTime? {
        val parts = listOfNotNull(DAY.find(text)?.value?.trim()?.lowercase()?.let { if (it.length > 3 && it[0] in "בלו" && !it.startsWith("לילה")) it.drop(1) else it }, CLOCK.find(text)?.value?.trim()?.lowercase())
        if (parts.isEmpty()) return null
        return readTime(app.ultron.assistant.core.command.words(parts.joinToString(" ")), now)?.takeIf { it.time.isAfter(now) }
    }

    private fun isHebrew(text: String) = text.any { it in 'א'..'ת' }
}

/** What was written in groups since the last time the user asked. It knows only messages that arrived as notifications. */
@Singleton
class CatchUp @Inject constructor(@ApplicationContext context: Context, private val dao: ChatMessageDao, private val summarizer: Summarizer) {
    private val asked = context.getSharedPreferences("catch_up", Context.MODE_PRIVATE)
    /** For the screen with the details. */
    val reports = MutableStateFlow<List<GroupReport>>(emptyList())

    /** Newest group first. Null for [group] means all of them. */
    suspend fun waiting(group: String?, now: Long): Map<Pair<ChatApp, String>, List<ChatMessage>> {
        val all = dao.inGroups(now - DAY).filter { it.time > since(it.app, it.person, now) }.groupBy { it.app to it.person }
        val wanted = if (group == null) all.keys else NameMatcher.find(group, all.keys.toList()) { listOf(it.second) }.toSet()
        return all.filterKeys { it in wanted }.toList().sortedByDescending { (_, messages) -> messages.last().time }.take(MOST_GROUPS).toMap()
    }

    suspend fun tell(waiting: Map<Pair<ChatApp, String>, List<ChatMessage>>, names: List<String>, cloud: Boolean, language: Language, now: Long, clock: LocalDateTime): List<GroupReport> {
        val made = waiting.map { (key, all) ->
            val messages = all.takeLast(MOST_MESSAGES)
            val rules = CatchUpRules.points(messages, names, clock)
            val asked = if (cloud && messages.size > FEW) ask(messages, names, language, clock) else null
            GroupReport(key.first, key.second, all, since(key.first, key.second, now), asked ?: rules, asked != null)
        }
        made.forEach { remember(it.app, it.group, now) }
        reports.value = made
        return made
    }

    private suspend fun ask(messages: List<ChatMessage>, names: List<String>, language: Language, clock: LocalDateTime): List<CatchUpPoint>? {
        val text = messages.mapIndexed { i, message -> "[${i + 1}] ${message.sender}: ${message.text.take(400).replace('\n', ' ')}" }.joinToString("\n")
        val me = names.filter { it.isNotBlank() }.joinToString(" or ").ifEmpty { "unknown" }
        val wish = """
            Pick the most important points, at most eight. Write each one on its own line, exactly like this: KIND|numbers|sentence
            KIND is ME (addressed to the user, whose name is $me), PLAN (a plan or a time), DECISION or TOPIC (a main topic).
            numbers are the messages it comes from, such as 3 or 4,7. The sentence is short and does not say who wrote it.
            Write nothing else.
        """.trimIndent()
        return summarizer.summarize("messages of a group chat", text, language, wish)?.let { read(it, messages, clock) }?.ifEmpty { null }
    }

    /** The app keeps where the user stopped. Asking again a moment later repeats the same messages. */
    private fun since(app: ChatApp, group: String, now: Long): Long {
        val (from, at) = asked.getString("$app/$group", null)?.split(',')?.map(String::toLong) ?: return now - DAY
        return maxOf(now - DAY, if (now - at < AGAIN) from else at)
    }

    private fun remember(app: ChatApp, group: String, now: Long) = asked.edit().putString("$app/$group", "${since(app, group, now)},$now").apply()

    companion object {
        private const val DAY = 24 * 60 * 60_000L
        private const val AGAIN = 10 * 60_000L
        private const val MOST_GROUPS = 8
        private const val MOST_MESSAGES = 120
        private const val FEW = 3

        /** Drops every line that does not point at real messages, or that names a writer who is not in them. */
        fun read(answer: String, messages: List<ChatMessage>, clock: LocalDateTime): List<CatchUpPoint> {
            val writers = messages.map { it.sender }.distinct()
            return answer.lines().mapNotNull { line ->
                val parts = line.trim().trimStart('-', '*', ' ').split('|', limit = 3).map(String::trim)
                if (parts.size != 3 || parts[2].isEmpty()) return@mapNotNull null
                val kind = when (parts[0].uppercase()) { "ME" -> PointKind.TO_ME; "PLAN" -> PointKind.PLAN; "DECISION" -> PointKind.DECISION; "TOPIC" -> PointKind.TOPIC; else -> return@mapNotNull null }
                val numbers = parts[1].split(',').map { it.trim().trim('[', ']').toIntOrNull() ?: return@mapNotNull null }
                val real = numbers.map { messages.getOrNull(it - 1) ?: return@mapNotNull null }.distinct()
                val known = real.joinToString(" ") { "${it.sender} ${it.text}" }
                if (writers.any { it.length > 2 && parts[2].contains(it, ignoreCase = true) && !known.contains(it, ignoreCase = true) }) return@mapNotNull null
                CatchUpPoint(kind, parts[2], real, if (kind == PointKind.PLAN || kind == PointKind.TO_ME) real.firstNotNullOfOrNull { CatchUpRules.time(it.text, clock) } else null)
            }.sortedBy { it.kind }
        }
    }
}
