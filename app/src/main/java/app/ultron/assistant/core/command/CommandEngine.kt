package app.ultron.assistant.core.command

import app.ultron.assistant.core.handy.Sums
import app.ultron.assistant.core.routine.RoutineParser
import app.ultron.assistant.core.action.ActionCall
import app.ultron.assistant.core.persona.Curses
import app.ultron.assistant.core.persona.Slang
import app.ultron.assistant.core.memory.MemoryCommandParser
import app.ultron.assistant.core.speech.Language
import java.time.LocalDateTime
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Singleton

/** Understands commands on the phone, with no internet. Returns nothing when it is not sure. */
@Singleton
class CommandEngine @Inject constructor() {
    val phrases: List<Phrase> by lazy {
        val parser = PhraseParser()
        FILES.flatMap { name ->
            val file = checkNotNull(javaClass.classLoader?.getResource("commands/$name.txt")) { "Missing phrases: $name" }
            parser.parse(file.readText())
        }
    }
    /** Names of tasks that the user taught. They win, because the user chose them. */
    @Volatile internal var taught: (String) -> ActionCall? = { null }
    private val grammar by lazy { Grammar(phrases) }
    /** The words of the phrases of each action. */
    internal val wordsOf: Map<String, Set<String>> get() = grammar.wordsOf

    /** Reading all the phrases takes long on a phone, so it never happens on the thread that draws the screen. */
    internal var thinking: CoroutineDispatcher = Dispatchers.Default
    suspend fun <T> think(block: CommandEngine.() -> T): T = withContext(thinking) { block() }

    /** Gets ready before the first command, so that it is answered at once. */
    suspend fun warm() = think { grammar; Unit }

    /** The commands in [text], in order. Empty when the sentence is not clearly a command. */
    fun parse(text: String, now: LocalDateTime = LocalDateTime.now()): List<ActionCall> {
        // Nobody says this much in one command, and the rules would work on it for minutes. It goes to the chat.
        if (text.length > MOST_LETTERS || text.count { it == ' ' } > MOST_WORDS) return emptyList()
        Sums.parse(text)?.let { return listOf(it) }
        RoutineParser.parse(text) { commands(it, now) }?.let { return listOf(it) }
        return commands(text, now)
    }

    private fun commands(text: String, now: LocalDateTime): List<ActionCall> {
        val whole = one(text, now)
        // "Open YouTube and turn on the flashlight" also fits "open {name}". Two clear commands win
        // over a strange name or item. A reminder that ends with its own words keeps its "and".
        if (whole != null && !whole.splittable) return listOf(whole.call)
        val split = split(text, now)
        return split ?: listOfNotNull(whole?.call)
    }

    private class Found(val call: ActionCall, val splittable: Boolean)

    private fun one(text: String, now: LocalDateTime): Found? {
        taught(text)?.let { return Found(it, splittable = false) }
        // "Remember where I parked" saves the place itself. Any other "remember" is a memory.
        if (PARKED.containsMatchIn(text)) match(text, now, emptySet())?.takeIf { it.call.id == "parking_save" }?.let { return Found(it.call.also { call -> call.said = text }, splittable = false) }
        MemoryCommandParser.parse(text)?.let { return Found(it, splittable = false) }
        val match = match(text, now, emptySet()) ?: return null
        // "Open my game and start it" is one request: "it" is no app.
        return Found(match.call.also { it.said = text }, match.splittable && match.call.id != "own_app_start")
    }

    private fun match(text: String, now: LocalDateTime, skip: Set<String>): Grammar.Match? {
        val asSaid = grammar.match(text, now, skip) ?: grammar.match(withoutPoliteness(text), now, skip)
        // What goes to another person or into a text field stays exactly as it was said.
        if (asSaid != null && asSaid.call.id in WORD_FOR_WORD) return asSaid
        val plain = Slang.plain(Curses.withoutEmphasis(text))
        if (plain == text) return asSaid
        val calm = grammar.match(plain, now, skip) ?: grammar.match(withoutPoliteness(plain), now, skip)
        return if (asSaid == null || calm != null && Curses.has(text) || calm != null && calm.call.id == asSaid.call.id && calm.call.arguments.size > asSaid.call.arguments.size) calm else asSaid
    }

    /**
     * The next best meaning of a sentence. "Open the blinds" looks like "open WhatsApp" until it
     * turns out that there is no such app.
     */
    fun other(call: ActionCall, tried: Set<String>, now: LocalDateTime = LocalDateTime.now()): ActionCall? =
        call.said.takeIf { it.isNotEmpty() }?.let { said -> match(said, now, tried)?.call?.also { it.said = said } }

    private fun split(text: String, now: LocalDateTime): List<ActionCall>? {
        for (joint in JOINT.findAll(text)) {
            val first = one(text.substring(0, joint.range.first), now) ?: continue
            val rest = text.substring(joint.range.last + 1)
            val others = commands(rest, now).ifEmpty { continue }
            return listOf(first.call) + others
        }
        return null
    }

    private fun withoutPoliteness(text: String): String {
        var rest = text.trim()
        while (true) {
            val shorter = rest.replace(POLITE_START, "").replace(POLITE_END, "").trim()
            if (shorter == rest) return rest
            rest = shorter
        }
    }

    private companion object {
        const val MOST_LETTERS = 1_500; const val MOST_WORDS = 150
        val WORD_FOR_WORD = setOf("message_send", "friend_send", "message_reply", "voice_note_send", "email_write", "screen_type", "say_text", "translate", "share_text", "send_text", "spell_word", "web_search", "youtube_search", "music_search", "own_app_play", "own_app_search", "calendar_add")
        val FILES = listOf("phone", "sound", "time", "lists", "messages", "control", "saved", "helper", "teach", "transit", "games", "info", "home", "offline", "routines", "handy", "ownapps", "friends")

        /** Between two commands: "and", "then", a comma, or a Hebrew ו at the start of a word. */
        val JOINT = Regex("""\s*(?:,|;|\.)\s+(?:and |then |and then |ואז |אחר כך )?|\s+(?:and then|and|then|ואז|ואחר כך)\s+|\s+ו(?=[א-ת]{3})""", RegexOption.IGNORE_CASE)

        val PARKED = Regex("park|חני|חונה", RegexOption.IGNORE_CASE)

        val POLITE_START = Regex(
            """^(?:(?:hey|hi|ok|okay|ultron|please|(?:can|could|would|will) you(?: please)?|i want you to|i need you to|go ahead and|just|""" +
                """היי|הי|אוקיי|אולטרון|בבקשה|(?:אתה|את) (?:יכול|יכולה)|תוכל|תוכלי|אפשר|בוא|בואי|נא)(?=[\s,.!:-])[\s,.!:-]*|(?:אני רוצה|אני צריך|אני צריכה) ש)""",
            RegexOption.IGNORE_CASE,
        )
        val POLITE_END = Regex(
            """[\s,.!?]+(?:please|ultron|now|right now|thanks|thank you|for me|בבקשה|אולטרון|עכשיו|תודה|מיד)[\s,.!?]*$""",
            RegexOption.IGNORE_CASE,
        )
    }
}

private val SAMPLES = mapOf(
    SlotType.NUMBER to ("50" to "50"), SlotType.DURATION to ("5 דקות" to "5 minutes"), SlotType.TIME to ("7:30" to "7:30"),
    SlotType.DAYS to ("כל יום" to "every day"),
)
private val NAMED = mapOf(
    "app" to ("וואטסאפ" to "WhatsApp"), "contact" to ("דני" to "Dani"), "item" to ("חלב" to "milk"), "list" to ("טיול" to "camping"),
    "device" to ("האור בסלון" to "living room lights"), "color" to ("כחול" to "blue"),
    "name" to ("פסטה" to "pasta"), "text" to ("לשתות מים" to "drink water"),
)

/** Two ways to say it, with the blanks filled in, for the list of what Ultron can do. */
fun CommandEngine.examples(action: String, language: Language): List<String> = phrases
    .filter { it.action == action && it.language == language }
    .let { found -> listOfNotNull(found.firstOrNull(), found.getOrNull(found.size / 2)) }.distinct()
    .map { phrase ->
        Regex("""\{(\w+):(\w+)\}""").replace(phrase.sentences.first()) { slot ->
            val (name, type) = slot.destructured
            val sample = NAMED[name] ?: SAMPLES[SlotType.valueOf(type.uppercase())] ?: (name to name)
            if (language == Language.HEBREW) sample.first else sample.second
        }.replaceFirstChar(Char::uppercase)
    }.distinct()
