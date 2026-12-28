package app.ultron.assistant.core.command

import app.ultron.assistant.core.handy.Sums
import app.ultron.assistant.core.routine.RoutineParser
import app.ultron.assistant.core.action.ActionCall
import app.ultron.assistant.core.persona.Curses
import app.ultron.assistant.core.persona.Slang
import app.ultron.assistant.core.memory.MemoryCommandParser
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.lists.Groceries
import java.time.LocalDateTime
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Singleton

/** Understands commands on the phone, with no internet. Returns nothing when it is not sure. */
@Singleton
class CommandEngine @Inject constructor() {
    val phrases: List<Phrase> by lazy { read(FILES) }
    /** Loose wordings, for [guess] only. */
    internal val loosePhrases: List<Phrase> by lazy { read(listOf("alone")) }
    private fun read(files: List<String>): List<Phrase> {
        val parser = PhraseParser()
        return files.flatMap { name ->
            val file = checkNotNull(javaClass.classLoader?.getResource("commands/$name.txt")) { "Missing phrases: $name" }
            parser.parse(file.readText())
        }
    }
    /** Names of tasks that the user taught. They win, because the user chose them. */
    @Volatile internal var taught: (String) -> ActionCall? = { null }
    private val grammar by lazy { Grammar(phrases) }
    private val loose by lazy { Grammar(loosePhrases) }
    private val speller by lazy { Speller(grammar.wordsOf.values) }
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
        // "How much is 5 plus 3 and how much is 10 times 2".
        TWO_SUMS.find(text)?.let { middle -> Sums.parse(text.substring(0, middle.range.first))?.let { first -> Sums.parse(text.substring(middle.range.first).trim().removePrefix("and ").removePrefix("ו"))?.let { return listOf(first, it) } } }
        if (SUM.matches(text)) return listOf(ActionCall("calculate", mapOf("expression" to text.trim())).also { it.said = text })
        RoutineParser.parse(text) { commands(it, now) }?.let { return listOf(it) }
        return commands(text, now)
    }

    /**
     * The most likely command when the rules found none and nobody can be asked, for example without internet.
     * It is only for what the phone does by itself, and nothing here sends, calls or deletes.
     */
    fun guess(text: String, now: LocalDateTime = LocalDateTime.now(), tried: Set<String> = emptySet()): Guess? {
        if (text.length > MOST_LETTERS || text.count { it == ' ' } > MOST_LOOSE) return null
        val plain = withoutPoliteness(text)
        val found = loose.match(plain, now, tried + "open_app")?.call
        if (found != null) return Guess(found.also { it.said = text }, sure = true)
        // A slip of the finger: "flashligt on". The user is asked, because it is a guess.
        if (tried.all { it.startsWith("home_") }) speller.fixes(plain).asSequence()
            .mapNotNull { fixed -> commands(fixed, now).singleOrNull()?.takeIf { it.id !in tried && keepsNames(it, plain) }?.let { Guess(it, sure = false, fixed) } }
            // "The flashlight" is clearer than a device with the name "flashligt".
            .let { all -> all.firstOrNull { !isVague(it.call) } ?: all.firstOrNull() }?.let { return it }
        return loose.match(plain, now, tried)?.call?.let { Guess(it.also { call -> call.said = text }, sure = true) }
    }

    /** A correction is for the words of a command. It must not turn "לדני" into someone else, or change what is sent, written or bought. */
    private fun keepsNames(call: ActionCall, said: String): Boolean {
        val known = words(said).toSet()
        return NAMES.mapNotNull { call.arguments[it] as? String }.all { name -> words(name).all { word -> word in known || known.any { it.endsWith(word) && it.length - word.length <= 2 } } }
    }

    /** [sure] is false when a word was corrected. Then [text] is what was understood, and the user is asked first. */
    data class Guess(val call: ActionCall, val sure: Boolean, val text: String = call.said)

    /** "תדליק את המזגן על 24" is two commands: on, and then the temperature. */
    private fun coolRoom(text: String, now: LocalDateTime): List<ActionCall>? {
        val (on, device, degrees) = ON_AND_DEGREES.matchEntire(text.trim().trimEnd('.', '!'))?.destructured ?: return null
        val hebrew = device.any { it in 'א'..'ת' }
        val calls = listOf("$on$device", if (hebrew) "תכוון את ה$device על $degrees מעלות" else "set the $device to $degrees degrees").map { (one(it, now) ?: return null).call.also { call -> call.said = text } }
        return calls.takeIf { it[0].id == "home_power" && it[1].id == "home_temperature" }
    }

    /** "Wake me at 7 and at 7:30" and "שעון מעורר ל-7 ול-8": the words before the first hour belong to both. */
    private fun twoAlarms(text: String, now: LocalDateTime): List<ActionCall>? {
        val found = TWO_HOURS.matchEntire(text.trim()) ?: return null
        val (start, first, second, day) = found.destructured
        val calls = listOf(first, second).map { hour -> (one("$start$hour$day", now) ?: return null).call }
        return calls.takeIf { both -> both.all { it.id == "alarm_set" } && both[0].arguments["time"] != both[1].arguments["time"] }
    }

    /** "An alarm for 7 and another one for 8": the second one is said in full, so that both are understood. */
    private fun another(text: String, now: LocalDateTime): List<ActionCall>? {
        val english = ANOTHER.matchEntire(text)?.destructured?.let { (first, kind, time) -> first to "set ${if (kind.lowercase() == "alarm") "an alarm" else "a timer"} for ${withUnit(time, first)}" }
        val both = english ?: ANOTHER_HE.matchEntire(text)?.destructured?.let { (first, kind, time) -> first to "תפעיל ${if (kind == "שעון") "שעון מעורר" else "טיימר"} ל${withUnit(time, first)}" } ?: return null
        val calls = listOf(both.first, both.second).map { one(it, now)?.call ?: return null }
        return calls.takeIf { it[0].id == it[1].id }
    }

    /** "Remind me twice a day to take my pill": a reminder for every time, so that each can be moved or deleted. */
    private fun timesADay(text: String, now: LocalDateTime): List<ActionCall>? {
        val found = TIMES_A_DAY.find(text) ?: return null
        val hours = if (Regex("""twice|two|פעמיים""", RegexOption.IGNORE_CASE).containsMatchIn(found.value)) listOf(9, 20) else listOf(8, 14, 20)
        val rest = text.removeRange(found.range).replace(Regex("""\s+"""), " ").trim()
        val base = one(rest, now)?.call?.takeIf { it.id == "reminder_set" && "time" !in it.arguments } ?: return null
        return hours.map { hour -> ActionCall(base.id, base.arguments + mapOf("time" to now.toLocalDate().atTime(hour, 0).toString(), "days" to java.time.DayOfWeek.entries.joinToString(",") { it.name })).also { it.said = text } }
    }

    /** "A timer for 5 minutes and another one for 10" means 10 minutes. */
    private fun withUnit(time: String, first: String) = if (UNIT.containsMatchIn(time)) time else UNIT.findAll(first).lastOrNull()?.let { "$time ${it.value}" } ?: time

    /** "Play jazz and turn the volume up": the second half is no part of the song. Only what goes with music counts, because names of songs have an "and" too. */
    private fun musicAnd(text: String, now: LocalDateTime): List<ActionCall>? {
        if (!PLAYS.containsMatchIn(text)) return null
        for (joint in JOINT.findAll(text).take(JOINTS)) {
            val second = one(text.substring(joint.range.last + 1), now)?.call?.takeIf { call -> WITH_MUSIC.any { call.id.startsWith(it) } } ?: continue
            val said = text.substring(0, joint.range.first)
            val first = one(said, now)?.call ?: PLAY.matchEntire(said.trim())?.let { ActionCall("music_search", mapOf("query" to it.groupValues[1])).also { call -> call.said = said } } ?: continue
            return listOf(first, second)
        }
        return null
    }

    private fun commands(said: String, now: LocalDateTime): List<ActionCall> {
        val text = Repeats.plain(Spoken.heard(Misheard.always(said)), now)
        val found = asSaid(text, now)
        // "Open what you do not know yet" has a "no" too, and is a command as it is.
        Spoken.corrected(text) { one(it, now)?.call }?.let { new -> if (found.isEmpty() || found[0].id == new.id) return listOf(new) }
        // "Turn on turn on the flashlight" looks like a device with the name "turn on the flashlight".
        if (found.isEmpty() || found[0].id in ANY_NAME) Spoken.begunTwice(text)?.let { once -> asSaid(once, now).ifEmpty { null } }?.let { return it }
        // "Set" with Hebrew words after it looks like a color of a lamp.
        if (found.isEmpty() || found.any { it.id.startsWith("home_") || it.id == "open_app" }) Mixed.hebrew(text)?.let { hebrew -> asSaid(hebrew, now).takeIf { calls -> calls.isNotEmpty() && calls.none { it.id in WORD_FOR_WORD && it.id != "music_search" } } }?.let { calls -> return calls.onEach { it.said = text } }
        // "Sat a timer", "תדליק תפנס". A real device or app with such a name keeps its meaning, because then the correction finds nothing better.
        if (found.isEmpty() || found.any(::isVague)) Misheard.fix(text)?.let { heard -> asSaid(heard, now).takeIf { calls -> calls.isNotEmpty() && calls.none(::isVague) } }?.let { return it }
        return found.ifEmpty { Spoken.cleaned(text)?.let { asSaid(it, now) }.orEmpty() }
    }

    /** Almost any word can be the name of a device or an app. */
    private fun isVague(call: ActionCall) = call.id.startsWith("home_") || call.id == "open_app" || call.id == "music_search"

    private fun asSaid(text: String, now: LocalDateTime): List<ActionCall> {
        another(text, now)?.let { return it }
        timesADay(text, now)?.let { return it }
        musicAnd(text, now)?.let { return it }
        coolRoom(text, now)?.let { return it }
        Pairs.find(text, now) { one(it, now)?.call }?.let { return it }
        val whole = one(text, now)
        // "Open YouTube and turn on the flashlight" also fits "open {name}". Two clear commands win
        // over a strange name or item. A reminder that ends with its own words keeps its "and".
        if (whole != null && !whole.splittable) return listOf(whole.call)
        val split = split(text, now)
        return split ?: twoAlarms(text, now) ?: listOfNotNull(whole?.call)
    }

    private class Found(val call: ActionCall, val splittable: Boolean)

    private fun one(text: String, now: LocalDateTime): Found? {
        taught(text)?.let { return Found(it, splittable = false) }
        DayInside.statement(text, now) { said -> match(DayInside.order(said, now), now, emptySet())?.call }?.let { return Found(it.also { call -> call.said = text }, splittable = false) }
        Stated.read(text) { said -> match(DayInside.order(said, now), now, emptySet())?.call }?.let { return Found(it.also { call -> call.said = text }, splittable = false) }
        DayInside.order(text, now).takeIf { it != text }?.let { ordered -> match(ordered, now, emptySet())?.takeIf { it.call.id == "reminder_set" }?.let { return Found(it.call.also { call -> call.said = text }, splittable = false) } }
        // "Remember where I parked" saves the place itself. Any other "remember" is a memory.
        if (PARKED.containsMatchIn(text)) match(text, now, emptySet())?.takeIf { it.call.id == "parking_save" }?.let { return Found(it.call.also { call -> call.said = text }, splittable = false) }
        MemoryCommandParser.parse(text)?.let { return Found(it, splittable = false) }
        TimeRange.days(text, now) { said -> match(said, now, emptySet())?.call }?.let { return Found(it, splittable = false) }
        TimeRange.parse(text, now) { said -> match(said, now, emptySet())?.call }?.let { return Found(it, splittable = false) }
        Asking.read(text)?.let { return Found(it.also { call -> call.said = text }, splittable = false) }
        Pairs.question(text)?.let { return Found(it, splittable = true) }
        val match = match(missing(text) ?: text, now, emptySet()) ?: return null
        // "Open my game and start it" is one request: "it" is no app.
        return Found(match.call.also { it.said = text }, match.splittable && match.call.id != "own_app_start")
    }

    /** "אין חלב" belongs on the shopping list. "אין אינטרנט" and "אין בעיה" do not, so it has to be something that is bought. */
    private fun missing(text: String): String? {
        val item = MISSING.matchEntire(text.trim().trimEnd('.', '!'))?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }?.takeIf(Groceries::has) ?: return null
        return if (item.any { it in 'א'..'ת' }) "תוסיף $item לרשימת הקניות" else "add $item to my shopping list"
    }

    private fun match(text: String, now: LocalDateTime, skip: Set<String>): Grammar.Match? {
        val found = matched(text, now, skip).let { first ->
            // "תן לי שם לכלב" has the letter י after a ל. One letter is nobody's name.
            // "Message Dani about the movie" asks for words that Ultron cannot write by himself.
            val to = first?.call?.arguments?.get("contact")?.toString().orEmpty().trim()
            if (first?.call?.id == "message_send" && (to.substringBefore(' ').length == 1 || "message" !in first.call.arguments && ABOUT.containsMatchIn(to))) matched(text, now, skip + "message_send")
            // Ultron cannot attach a picture, and nobody is called "אמא תמונה".
            else if (first?.call?.id == "message_send" && PICTURE.containsMatchIn(to)) matched(text, now, skip + "message_send")
            // "Shut up", "change your voice", "call back": none of these is a device or a person.
            else if (first != null && listOf("device", "contact").any { (first.call.arguments[it] as? String)?.lowercase() in NOTHING }) matched(text, now, skip + first.call.id)
            // "Ten minutes before seven" is an hour, and no event has the name "seven".
            else if (first?.call?.id == "event_alert" && saidTime(first.call.arguments["event"]?.toString().orEmpty().removePrefix("ב").removePrefix("at "), now)?.onlyDay == false) matched(text, now, skip + "event_alert")
            // "I ran out of time" is nothing to buy.
            else if (first?.call?.id == "list_add" && OUT_OF.containsMatchIn(text)) matched(text, now, skip + "list_add")
            // "Call me boss" is a name for the user, and no contact.
            else if (first?.call?.id == "call_contact" && to.lowercase().startsWith("me ")) matched(text, now, skip + "call_contact")
            // "Tell Mom I am late" is a message. "Tell me a joke" is not.
            else if (first?.call?.id == "message_send" && to.lowercase() in NOBODY) matched(text, now, skip + "message_send")
            // "קבע לי תור לרופא מחר" is for the calendar, and "תוסיף חלב מחר" is not.
            else if (first?.call?.id == "calendar_add" && !CALENDAR.containsMatchIn(text) && !EVENT.containsMatchIn(text)) matched(text, now, skip + "calendar_add")
            // "Turn the volume down and play jazz": this is no color. "Light blue" is.
            else if (first?.call?.id == "home_color" && first.call.arguments["color"].toString().let { color -> color.count { it == ' ' } > 1 || color.any(Char::isDigit) || color.lowercase() in setOf("up", "down", "on", "off", "over", "back") }) matched(text, now, skip + "home_color")
            else first
        }
        // "תנגן בסלון" is a speaker at home, when there is one with that name. Otherwise it is asked for the next meaning.
        val speaker = if (found?.call?.id == "music_search" && SPEAKER.containsMatchIn(text)) matched(text, now, skip + "music_search")?.takeIf { it.call.id == "home_play" } else null
        return (speaker ?: found)?.let { WakeHours.fix(EventWords.fix(withWords(Tidy.fix(That.fix(it, text), text)), text, now), text, now) }
    }

    /** `Send Mom "I'm on my way"` and "write to Dani: call me": the words are marked. The question before sending shows both. */
    private fun withWords(found: Grammar.Match): Grammar.Match {
        if (found.call.id != "message_send" || "message" in found.call.arguments) return found
        val (contact, message) = QUOTED.matchEntire(found.call.arguments["contact"]?.toString().orEmpty().trim())?.destructured ?: return found
        return found.with(found.call.copy(arguments = found.call.arguments + mapOf("contact" to contact.trim(), "message" to message.trim())))
    }

    /** "תוריד לי את הצלצול" is "תוריד את הצלצול". Only when it is not understood as it was said, and never for words that are said on to others. */
    private fun forMe(text: String, now: LocalDateTime, skip: Set<String>): Grammar.Match? {
        val without = FOR_ME.find(text)?.let { text.removeRange(it.groups[1]!!.range) } ?: return null
        if (matchedAsSaid(text, now, skip)?.call?.id?.startsWith("home_") == false) return null
        return matchedAsSaid(without, now, skip)?.takeUnless { it.call.id.startsWith("home_") || it.call.id in WORD_FOR_WORD }
    }

    private fun matched(text: String, now: LocalDateTime, skip: Set<String>): Grammar.Match? {
        val usual = forMe(text, now, skip) ?: matchedAsSaid(text, now, skip)
        if (usual == null || CLOCKS.none { usual.call.id.startsWith(it) } || usual.call.id == "timer_start" && NO_NAME.containsMatchIn(usual.call.arguments["name"]?.toString().orEmpty()) || usual.call.id == "alarm_cancel" && MORNING.containsMatchIn(text)) Plainer.clock(withoutPoliteness(text))?.let { matchedAsSaid(it, now, skip) }?.takeIf { it.call.id in FROM_CLOCK }?.let { return it }
        Common.of(text, withoutPoliteness(text), usual?.call?.id)?.let { (plain, ids) -> (Sums.parse(plain)?.let { Grammar.Match(it, 0, splittable = false, textWords = 0) } ?: matchedAsSaid(plain, now, skip))?.takeIf { ids.isEmpty() || it.call.id in ids }?.let { return EventWords.fix(it, plain, now) } }
        // "תדליק שעון מעורר" is no lamp of the smart home.
        val clock = usual != null && usual.call.id.startsWith("home_") && Plainer.isClock(usual.call.arguments["device"]?.toString().orEmpty())
        if (usual != null && !clock) return usual
        return Plainer.of(withoutPoliteness(text))?.let { matchedAsSaid(it, now, skip) }?.takeUnless { it.call.id.startsWith("home_") && clock } ?: usual
    }

    private fun matchedAsSaid(text: String, now: LocalDateTime, skip: Set<String>): Grammar.Match? {
        val direct = grammar.match(text, now, skip)
        // "תדליק את הפנס בבקשה": the "please" is no part of a name. Only what goes to another person keeps it.
        val asSaid = if (direct != null && (direct.call.id in WORD_FOR_WORD || !THANKS.containsMatchIn(text) && !(direct.call.id in ANY_NAME && AT_ONCE.containsMatchIn(text)) && !PLEASE_INSIDE.containsMatchIn(text) && !SHORT_ET.containsMatchIn(text) && !GREETS.containsMatchIn(text))) direct else grammar.match(withoutPoliteness(text), now, skip) ?: direct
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
        call.said.takeIf { it.isNotEmpty() }?.let { said ->
            val screen = call.id == "home_brightness_change" && call.arguments["device"].toString().lowercase() in JUST_LIGHT
            val next = if (call.arguments["down"] == true) "brightness_down" else "brightness_up"
            // "Turn up the light" at a home without smart lights is about the screen.
            (if (screen && next !in tried) ActionCall(next, emptyMap()) else match(said, now, tried)?.call)?.also { it.said = said }
        }

    private fun split(text: String, now: LocalDateTime): List<ActionCall>? {
        for (joint in JOINT.findAll(text).take(JOINTS)) {
            // "Go ahead and call Mom" is one command with a polite beginning.
            if (withoutPoliteness(text.substring(0, joint.range.last + 1) + "x") == "x") continue
            val first = one(text.substring(0, joint.range.first), now) ?: continue
            val rest = text.substring(joint.range.last + 1)
            // "Play jazz" alone can be a game or an app. After "turn the volume down and" it is music.
            val others = commands(rest, now).ifEmpty { PLAY.matchEntire(rest.trim())?.let { listOf(ActionCall("music_search", mapOf("query" to it.groupValues[1])).also { call -> call.said = rest }) } ?: continue }
            return listOf(first.call) + others.map { sameThing(first.call, it) }
        }
        return null
    }

    /** "תדליק את האור בסלון ותכבה במטבח": in the kitchen it is the light too, and not everything there. */
    private fun sameThing(first: ActionCall, second: ActionCall): ActionCall {
        val room = second.arguments["device"]?.toString() ?: return second; val thing = first.arguments["device"]?.toString().orEmpty().substringBefore(" ב", "")
        if (thing.isEmpty() || !second.id.startsWith("home_") || !room.startsWith("ב") || ' ' in room) return second
        return ActionCall(second.id, second.arguments + ("device" to "$thing $room")).also { it.said = second.said }
    }

    private fun withoutPoliteness(text: String): String {
        var rest = text.trim().replace(PLEASE_INSIDE, "$1 ").replace(SHORT_ET, "את ה")
        while (true) {
            val shorter = rest.replace(POLITE_START, "").replace(POLITE_END, "").trim()
            if (shorter == rest) return rest
            rest = shorter
        }
    }

    private companion object {
        const val MOST_LETTERS = 1_500; const val MOST_WORDS = 150; const val MOST_LOOSE = 7
        val WORD_FOR_WORD = setOf("list_send", "message_send", "friend_send", "message_reply", "voice_note_send", "email_write", "screen_type", "say_text", "translate", "share_text", "send_text", "spell_word", "web_search", "youtube_search", "music_search", "own_app_play", "own_app_search", "calendar_add")
        /** "אין חלב", "there are no eggs left". */
        private val MISSING = Regex("""(?:אין|נגמרו?|נגמרה|חסרה?|חסרים)(?: לנו| לי)?(?: בבית)? ה?(\S.*?)(?: בבית)?|(?:there(?:['’]?s| is| are)|we have|i have) no (\S.*?)(?: left| at home)?""", RegexOption.IGNORE_CASE)
        private val PICTURE = Regex("""(?:^|\s)(?:את )?ה?(?:תמונה|תמונות|סרטון|סרטונים|קובץ|מסמך|צילום מסך)(?:\s|$)|(?:^|\s)(?:pictures?|photos?|videos?|file|document|screenshot)(?:\s|$)""", RegexOption.IGNORE_CASE)
        private val NAMES = listOf("contact", "message", "text", "item", "query", "title", "place", "name", "note", "device", "city")
        private val ANY_NAME = setOf("home_power", "open_app", "timer_start", "music_search")
        private val JUST_LIGHT = setOf("האור", "אור", "light", "lights")
        private val NOBODY = setOf("me", "us", "him", "her", "them", "it", "you", "the", "a", "everyone", "everybody", "someone", "people", "my", "your", "this", "that")
        val FILES = listOf("phone", "sound", "time", "lists", "messages", "control", "saved", "helper", "teach", "transit", "games", "wonder", "info", "home", "offline", "routines", "handy", "ownapps", "friends", "know", "week")

        /** Between two commands: "and", "then", a comma, or a Hebrew ו at the start of a word. */
        /** The first of several commands ends early. Trying every "and" of a long text is slow, and finds nothing. */
        const val JOINTS = 12
        val JOINT = Regex("""\s*(?:,|;|\.)\s+(?:and |then |and then |ואז |אחר כך )?|\s+(?:and then|and|then|ואז|ואחר כך)\s+|\s+ו(?=[א-ת]{3}|מה |מי )""", RegexOption.IGNORE_CASE)

        /** "7*8". A minus or a slash alone is also a phone number or a date. */
        val SUM = Regex("""\s*\d[\d.,]*(?:\s*[+*×]\s*\d[\d.,]*)+\s*""")

        val TWO_SUMS = Regex("""\s(?:and (?=how much is |what's |whats |what is )|ו(?=כמה זה |כמה הם ))""", RegexOption.IGNORE_CASE)
        val TWO_HOURS = Regex("""(\D+?)(\d{1,2}(?::\d\d)?(?: ?[ap]m| בבוקר| בערב)?) ?(?:,? and (?:at |for |another at )?|,? ו(?:גם )?[לב]?-?)(\d{1,2}(?::\d\d)?(?: ?[ap]m| בבוקר| בערב)?)((?: tomorrow| מחר| every day| כל יום)?)[.!]?""", RegexOption.IGNORE_CASE)
        val ANOTHER = Regex("""(.*\b(alarm|timer)\b.*?),? and (?:another|one more)(?: one| alarm| timer)? (?:for|at) (.+)""", RegexOption.IGNORE_CASE)
        val ANOTHER_HE = Regex("""(.*(שעון|טיימר).*?) ו(?:עוד|גם)(?: אחד| אחת)? ל-?(.+)""")
        val FOR_ME = Regex("""^(?:אולטרון,? )?\p{L}{2,}( לי)(?= \p{L})""")
        val TIMES_A_DAY = Regex("""\b(?:twice|two times|three times|3 times|2 times) (?:a|per|every) day\b|(?:פעמיים|שלוש פעמים|3 פעמים) (?:ביום|כל יום)""", RegexOption.IGNORE_CASE)
        val UNIT = Regex("""\b(?:seconds?|minutes?|hours?)\b|שניות|דקות|שעות""", RegexOption.IGNORE_CASE)
        val PLAYS = Regex("""^(?:play|put on|תנגן|תנגני|נגן|נגני|שים|שימי|תשים|תשימי)\s""", RegexOption.IGNORE_CASE)
        val WITH_MUSIC = listOf("volume_", "flashlight_", "brightness_", "timer_", "home_")
        val PLAY = Regex("""play ([^,.;]{2,60})""", RegexOption.IGNORE_CASE)
        val QUOTED = Regex("""([^:"“”״]+?)(?:: ?| ?["“”״])(.+?)["“”״]?""")
        val OUT_OF = Regex("""\bout of (?:time|patience|ideas|energy|money|cash|battery|space|storage|gas|fuel|breath|luck|town|office|the .+|here|bed|control|data)\W*$""", RegexOption.IGNORE_CASE)
        /** What is about time already, and is never read again as an alarm. */
        val CLOCKS = listOf("alarm_", "timer_", "reminder_", "stopwatch_", "time_", "ring_", "message_", "event_", "routine_", "sleep_")
        /** "Set me a new timer": none of this is what the timer is for. */
        val NO_NAME = Regex("""^(?:me|up|new|a|an|the|my|another)\b|\bfor$|^חדש""", RegexOption.IGNORE_CASE)
        /** "The alarm of tomorrow morning" is any alarm of tomorrow, and not only the one at eight. */
        val MORNING = Regex("""(?:tomorrow(?: morning)?|מחר(?: בבוקר)?)$""", RegexOption.IGNORE_CASE)
        val FROM_CLOCK = setOf("alarm_set", "alarm_cancel", "timer_start", "reminder_set", "ring_stop")
        val NOTHING = setOf("my", "the last number", "the last item", "all apps", "all the apps", "up", "your", "you", "back", "again", "me", "השיר", "השיר הזה", "שיר", "the song", "this song")
        val CALENDAR = Regex("""^schedule\b|\b(?:session|workshop|lesson|practice|class)\b|\b(?:calendar|(?:meeting|event) (?:called|named))\b|יומן|לו"?ז""", RegexOption.IGNORE_CASE)
        val EVENT = Regex("""\b(?:meeting|appointment|interview|lunch|dinner|breakfast|event|visit|haircut|party|class|lesson|training|check-?up)\b|(?:^|\s)(?:פגישה|פגישת|ישיבה|ישיבת|תור|אירוע|ראיון|שיעור|חוג|מסיבה|מסיבת|תספורת|טיפול|בדיקה|בדיקת|אימון|ארוחת|מבחן)(?:\s|$)""", RegexOption.IGNORE_CASE)
        val ON_AND_DEGREES = Regex("""((?:turn on|switch on) (?:the )?|(?:תדליק|תדליקי|תפעיל|תפעילי|הדלק|הדליקי|הפעל|הפעילי) (?:את ה)?)(ac|air conditioner|מזגן(?: ב[\p{L} ]+?)?) (?:at |to |on |ל-?|על )(\d{2})(?: degrees| מעלות)?""", RegexOption.IGNORE_CASE)
        val ABOUT = Regex("""\s(?:about|regarding|על|בקשר ל|לגבי)(?!\p{L})""", RegexOption.IGNORE_CASE)
        /** "Turn on the lamp now": no lamp has the name "lamp now". */
        val AT_ONCE = Regex("""[\s,.!?](?:now|right now|quickly|עכשיו|מיד)[\s,.!?]*$""", RegexOption.IGNORE_CASE)
        val THANKS = Regex("""[\s,.!?](?:please|thanks|thank you|בבקשה|תודה)[\s,.!?]*$""", RegexOption.IGNORE_CASE)
        val SPEAKER = Regex("""^\s*(?:תנגן|תנגני|נגן|נגני) ב""")

        val PARKED = Regex("park|חני|חונה", RegexOption.IGNORE_CASE)

        /** "תזכיר לי בבקשה מחר ...", and "תדליק ת'פנס". */
        /** "בוקר טוב מה השעה" does not ask about a city that begins with a "ב". */
        val GREETS = Regex("""^(?:בוקר טוב|ערב טוב|לילה טוב|צהריים טובים|שלום|good (?:morning|evening|night|afternoon)|hello)[\s,.!]+\S""", RegexOption.IGNORE_CASE)
        val PLEASE_INSIDE = Regex("""^((?:תתקשר|תדליק|תכבה|תפתח|תשלח|תשים|תוסיף|תנגן|תפעיל|תגביר|תנמיך|תעיר|תזכיר)י?(?: (?:לי|אותי))?(?= בבקשה )|\p{L}+ לי(?= בבקשה )|ת\p{L}+(?= כבר )) (?:בבקשה|כבר) """)
        val SHORT_ET = Regex("""(?<=\s)ת['’׳]ה?(?=[א-ת])""")
        val POLITE_START = Regex(
            """^(?:(?:hey|hi|ok|okay|so|well|ultron|please|(?:can|could|would|will) you(?: please)?|i want you to|i need you to|(?:can|could|may) i (?:please )?(?:get|have)|i(?: would|['’]?d) like (?:you )?to|i want to|would you please|if you can|maybe|perhaps|possibly|go ahead and|go ahead|do me a favou?r(?: and)?|let['’]?s|now|alright|all right|great|yeah|yes|thanks|thank you|good (?:morning|evening|night|afternoon)|i['’]?m (?:going|about) to (?:sleep|bed|(?:take|have) a nap|nap|rest)|just|first of all|first|then|after that|""" +
                """היי|הי|אוקיי|אולטרון|עכשיו|יאללה|נו|אנא|תודה|תודה רבה|שלום|בוקר טוב|צהריים טובים|ערב טוב|לילה טוב|אני הול(?:ך|כת) לישון|אם אפשר|בבקשה|(?:אתה|את) (?:יכול|יכולה)|תוכל|תוכלי|אפשר|בוא|בואי|נא|אחי|אח שלי|גבר|תקשיב|תקשיבי|טוב|אז|אכפת לך|תעשה לי טובה|תעשי לי טובה|קודם כל|קודם|אחרי זה|אחר כך|ואז|אולי|רגע לא|לא רגע|רגע|אם (?:אתה|את) (?:יכול|יכולה)|אם תוכל|אם תוכלי|(?:מה קורה|מה נשמע|מה שלומך|מה המצב)(?=[\s,.!?]+\S+\s+\S+\s+\S))(?=[\s,.!?:-])[\s,.!?:-]*|(?:אני רוצה|אני צריך|אני צריכה|יש מצב|בא לי) ש(?!עון|יר|קט)|""" +
            // "I forgot what time it is", "check how much battery I have": only what is asked counts.
            """(?:תגידי? לי|תגידי?|(?:אני )?רוצה לדעת|אפשר לדעת|לדעת|(?:אני )?(?:שכחתי|לא זוכרת?|לא יודעת?|לא בטוחה?)|תבדוק(?:י)?(?: לי)?|בדוק|בדקי)[\s,]+(?=(?:מה|כמה|מתי|איפה|איזה|איזו|מי|איך|אם יש|האם|אתה|את|תוכל|תוכלי|אפשר)\s)|(?:i(?: just)? (?:forgot|don[’']?t (?:know|remember)|want to know|need to know|wonder|was wondering)|check|tell me)[\s,]+(?=(?:what|how|when|where|which|who|if)\b))""",
            RegexOption.IGNORE_CASE,
        )
        val POLITE_END = Regex(
            """[\s,.!?]+(?:please|ultron|now|right now|thanks|thank you|for me|quickly|a (?:little )?bit|a little|קצת|טיפה|בבקשה|אולטרון|עכשיו|תודה|מיד)[\s,.!?]*$""",
            RegexOption.IGNORE_CASE,
        )
    }
}

/** Finds the words that were probably meant, one or two letters away from what was typed. */
internal class Speller(known: Collection<Set<String>>) {
    private val words = known.flatten().filterTo(HashSet()) { it.length >= SHORTEST - 1 && it.none(Char::isDigit) }

    /** The whole text with its strange words corrected, the most likely first. Empty when there is nothing to correct. */
    fun fixes(text: String): List<String> {
        // How many words were changed, and the words. The fewer, the more likely.
        var texts = listOf(0 to emptyList<String>())
        words(text).forEach { word ->
            val near = if (word.length < SHORTEST || word in words || word.any(Char::isDigit)) emptyList() else near(word)
            texts = texts.flatMap { (count, start) -> listOf(count to start + word) + near.map { count + 1 to start + it } }.sortedBy { it.first }.take(MOST_TEXTS)
        }
        return texts.filter { it.first > 0 }.map { it.second.joinToString(" ") }
    }

    private fun near(word: String): List<String> {
        val most = if (word.length >= LONG) 2 else 1
        val letters = word.toList().sorted()
        // Two letters in the wrong order are the most common slip.
        return words.map { it to distance(word, it, most) }.filter { it.second <= most }
            .sortedWith(compareBy({ it.second }, { it.first.toList().sorted() != letters }, { it.first })).take(MOST_WORDS).map { it.first }
    }

    /** Letters to add, remove, change or swap. Stops counting above [most]. */
    private fun distance(a: String, b: String, most: Int): Int {
        if (kotlin.math.abs(a.length - b.length) > most) return most + 1
        var before = IntArray(0)
        var last = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val row = IntArray(b.length + 1).also { it[0] = i }
            for (j in 1..b.length) {
                row[j] = minOf(last[j] + 1, row[j - 1] + 1, last[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) row[j] = minOf(row[j], before[j - 2] + 1)
            }
            before = last; last = row
        }
        return last[b.length]
    }

    private companion object { const val SHORTEST = 4; const val LONG = 8; const val MOST_WORDS = 4; const val MOST_TEXTS = 40 }
}

private val SAMPLES = mapOf(
    SlotType.NUMBER to ("50" to "50"), SlotType.DURATION to ("5 דקות" to "5 minutes"), SlotType.SPAN to ("5 דקות" to "5 minutes"), SlotType.TIME to ("7:30" to "7:30"),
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
