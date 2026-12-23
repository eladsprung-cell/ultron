package app.ultron.assistant.core.messages

import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.brain.Summarizer
import app.ultron.assistant.core.mind.WritingStyle
import app.ultron.assistant.core.names.NameMatcher
import app.ultron.assistant.core.action.Gate
import app.ultron.assistant.core.routine.AlertBox
import app.ultron.assistant.core.routine.Proactive
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Language
import dagger.Lazy
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow

/** A short answer that waits in the text box of a chat. The user sends it, or not. */
data class Filled(val app: ChatApp, val person: String, val text: String)

/** Up to three short answers to a message. They are only offered: the user picks one, sees it, and sends it. */
@Singleton
class Replies @Inject constructor(
    private val settings: SettingsStore, private val gate: Gate, private val style: WritingStyle, private val summarizer: Summarizer, private val device: DeviceState, private val box: AlertBox, private val proactive: Lazy<Proactive>,
) {
    /** For the Messages tab. */
    val filled = MutableStateFlow<Filled?>(null)
    /** What the notifications on the phone offer. In memory only. */
    private val offered = LinkedHashMap<Int, Pair<Alert, List<String>>>()
    private var count = 0
    private val seen = LinkedHashSet<String>()

    suspend fun allowed(app: String, person: String): Boolean {
        val set = settings.current(); val chat = ChatApp.of(app) ?: return false
        return set.replyIdeas && !gate.kids && chat.name in set.replyApps && (EVERYONE in set.replyPeople || set.replyPeople.any { NameMatcher.find(it, listOf(person)) { listOf(it) }.isNotEmpty() })
    }

    /** With [ask], the user asked for it, so Gemini may help if they allowed it to read notifications. By itself only the phone's own rules are used. */
    suspend fun ideas(app: String, text: String, ask: Boolean): List<String> {
        if (MessageFilter.isPrivate(app, "", text)) return emptyList()
        val language = Language.dominant(text) ?: Language.ENGLISH
        if (ask && settings.current().alertsToCloud == true && device.isOnline()) summarizer.replies(text, style.shortNotes(language), language).takeIf { it.isNotEmpty() }?.let { return it }
        return of(text, language).map { style.dressed(it, language) }
    }

    /** A quiet notification with answers to press, once for each message. */
    suspend fun seen(all: List<Alert>) {
        for (alert in all.filter { it.isMessage && it.canReply && !it.isGroup && it.lines.isNotEmpty() }) {
            val print = SmartQuiet.print(alert)
            if (print in seen) continue
            seen += print; if (seen.size > 200) seen.remove(seen.first())
            val person = IncomingMessages.cleanTitle(alert.title)
            if (!allowed(alert.app, person) || !proactive.get().goodMoment()) continue
            val ideas = ideas(alert.app, alert.lines.last().text, ask = false).ifEmpty { continue }
            val id = ++count
            offered[id] = alert to ideas; if (offered.size > 20) offered.remove(offered.keys.first())
            box.suggest("$id", person, ideas.mapIndexed { i, idea -> idea to "answer/$id/$i" })
        }
    }

    /** The user pressed one. It is only put into the text box. */
    fun take(id: Int, number: Int): Boolean {
        val (alert, ideas) = offered[id] ?: return false
        filled.value = Filled(ChatApp.of(alert.app) ?: return false, IncomingMessages.cleanTitle(alert.title), ideas.getOrNull(number) ?: return false)
        return true
    }

    companion object {
        const val EVERYONE = "*"
        private class Rule(pattern: String, val hebrew: List<String>, val english: List<String>) { val pattern = Regex(pattern, RegexOption.IGNORE_CASE) }
        private val RULES = listOf(
            Rule("""\b(?:thanks|thank you|thx)\b|תודה""", listOf("בשמחה", "אין בעד מה", "תמיד"), listOf("You're welcome", "No problem", "Anytime")),
            Rule("""\b(?:happy birthday|congrat\w*|mazal tov)\b|מזל טוב|יום הולדת שמח""", listOf("תודה רבה!", "איזה כיף, תודה!"), listOf("Thank you so much!", "Thanks, that means a lot!")),
            Rule("""\b(?:where are you|where r u|on your way|how long)\b|איפה (?:אתה|את|אתם)|בדרך\?|עוד כמה זמן""", listOf("בדרך", "עוד 10 דקות", "אעדכן עוד מעט"), listOf("On my way", "10 more minutes", "I'll update you soon")),
            Rule("""\b(?:when|what time)\b|(?<![א-ת])(?:מתי|באיזו שעה|באיזה שעה|מתיי)(?![א-ת])""", listOf("אבדוק ואחזור עם תשובה", "עוד מעט", "עוד לא יודע/ת"), listOf("Let me check and get back to you", "Soon", "Not sure yet")),
            Rule("""\b(?:sorry|my bad)\b|סליחה|מצטער""", listOf("הכול בסדר", "לא נורא", "זה בסדר גמור"), listOf("It's all good", "No worries", "That's okay")),
            Rule("""\b(?:good night|gn)\b|לילה טוב""", listOf("לילה טוב", "לילה טוב, נדבר מחר"), listOf("Good night", "Good night, talk tomorrow")),
            Rule("""\b(?:good morning|gm)\b|בוקר טוב""", listOf("בוקר טוב", "בוקר טוב! מה קורה?"), listOf("Good morning", "Good morning! What's up?")),
            Rule("""\b(?:how are you|what'?s up|how'?s it going)\b|מה (?:קורה|נשמע|שלומך|המצב|איתך)""", listOf("הכול טוב, ואצלך?", "סבבה, מה איתך?", "קצת עסוק/ה, נדבר אחר כך"), listOf("All good, and you?", "Doing well, what about you?", "A bit busy, talk later")),
            Rule("""\bcall me\b|תתקשר|תצלצל|דבר איתי|דברי איתי""", listOf("אתקשר עוד מעט", "עכשיו לא נוח, אפשר בכתב?"), listOf("I'll call you soon", "Not a good time, can you text?")),
        )
        private val QUESTION = listOf("כן", "לא, הפעם לא", "אבדוק ואחזור עם תשובה") to listOf("Yes", "Not this time", "Let me check and get back to you")
        private val REST = listOf("אוקיי", "סבבה", "נדבר אחר כך") to listOf("Okay", "Sounds good", "Talk later")

        /** On the phone, by simple rules. A question that needs a fact gets only "I will check". */
        fun of(text: String, language: Language): List<String> {
            fun pick(hebrew: List<String>, english: List<String>) = if (language == Language.HEBREW) hebrew else english
            RULES.firstOrNull { it.pattern.containsMatchIn(text) }?.let { return pick(it.hebrew, it.english) }
            if (Regex("""\b(?:who|what|which|how|why|where)\b|(?<![א-ת])(?:מי|מה|איזה|איזו|איך|למה|כמה|איפה)(?![א-ת])""", RegexOption.IGNORE_CASE).containsMatchIn(text) && '?' in text) return pick(listOf("אבדוק ואחזור עם תשובה", "לא יודע/ת, אברר"), listOf("Let me check and get back to you", "Not sure, I'll find out"))
            return if ('?' in text) pick(QUESTION.first, QUESTION.second) else pick(REST.first, REST.second)
        }
    }
}
