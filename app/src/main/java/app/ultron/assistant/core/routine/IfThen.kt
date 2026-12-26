package app.ultron.assistant.core.routine

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Update
import app.ultron.assistant.core.action.ActionRegistry
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.action.Diary
import app.ultron.assistant.core.action.Gate
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.calls.CallPhone
import app.ultron.assistant.core.calls.Ring
import app.ultron.assistant.core.chat.SpokenTexts
import app.ultron.assistant.core.command.CommandEngine
import app.ultron.assistant.core.command.parseDuration
import app.ultron.assistant.core.command.saidTime
import app.ultron.assistant.core.command.tokenize
import app.ultron.assistant.core.drive.DrivingState
import app.ultron.assistant.core.messages.Alert
import app.ultron.assistant.core.messages.Alerts
import app.ultron.assistant.core.messages.ChatApp
import app.ultron.assistant.core.messages.ChatMessage
import app.ultron.assistant.core.messages.ChatMessageDao
import app.ultron.assistant.core.messages.IncomingMessages
import app.ultron.assistant.core.messages.MessageSender
import app.ultron.assistant.core.messages.Recipient
import app.ultron.assistant.core.messages.SendResult
import app.ultron.assistant.core.mind.Because
import app.ultron.assistant.core.profile.CurrentProfile
import app.ultron.assistant.core.profile.OWNER
import app.ultron.assistant.core.schedule.Now
import app.ultron.assistant.core.speech.Say
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.di.MainScope
import dagger.Lazy
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class WhenKind { CALL, MESSAGE, DRIVING, TIME, OTHER }

/**
 * "If Dani calls while I drive, tell him I'll call back." Everything in it was shown to the user, who said yes to exactly that.
 * [text] goes only to [toName]. A [command] runs like a line of a routine, so what needs a yes only waits for it.
 */
@Entity
data class IfThen(
    @PrimaryKey(autoGenerate = true) val id: Long = 0, @ColumnInfo(defaultValue = "1") val profile: Int = OWNER, val kind: String, val who: String = "", val number: String = "",
    /** A [Trigger] as text, for a place, a device, the battery or the charger. */
    val trigger: String = "", val time: Long = 0, val driving: Boolean = false,
    val toName: String = "", val toNumber: String = "", val app: String = "", val text: String = "", val command: String = "",
    val once: Boolean = true, val since: Long = 0,
    /** 0 means that it stays until the user cancels it. */
    val until: Long = 0, val last: Long = 0, val done: Boolean = false,
) {
    val samePerson get() = toName.isNotEmpty() && toName == who
    /** "In 10 minutes turn off the lights." It has a switch of its own. */
    val later get() = kind == WhenKind.TIME.name && command.isNotEmpty() && text.isEmpty()
    /** A message for one time. */
    val scheduled get() = kind == WhenKind.TIME.name && text.isNotEmpty()
    fun live(now: Long) = !done && (until == 0L || now <= until)

    /** The exact rule: the trigger, who gets what, the exact words, and when it ends. */
    fun words(): LocalizedText {
        val on = if (trigger.isEmpty()) null else Trigger.from(trigger).describe()
        val moment = if (time > 0) Say.moment(at(time), LocalDateTime.now().toLocalDate()) else null
        val hebrew = when (WhenKind.valueOf(kind)) {
            WhenKind.CALL -> "אם מתקשרים מ-$who ולא עונים"; WhenKind.MESSAGE -> "אם מגיעה הודעה מ-$who"; WhenKind.DRIVING -> "כשמצב נהיגה מתחיל"; WhenKind.TIME -> moment!!.hebrew; WhenKind.OTHER -> on!!.hebrew
        } + if (driving) ", במצב נהיגה" else ""
        val english = when (WhenKind.valueOf(kind)) {
            WhenKind.CALL -> "If $who calls and you do not answer"; WhenKind.MESSAGE -> "If a message comes from $who"; WhenKind.DRIVING -> "When driving mode starts"; WhenKind.TIME -> moment!!.english.replaceFirstChar(Char::uppercase); WhenKind.OTHER -> on!!.english
        } + if (driving) ", in driving mode" else ""
        val to = toName + if (toNumber.isNotEmpty()) " ($toNumber)" else ""
        val reply = kind == WhenKind.MESSAGE.name && samePerson
        val thenHebrew = if (text.isEmpty()) "לבצע: \"$command\"" else if (reply) "לענות באותו צ'אט ל-$toName: \"$text\"" else "לשלוח ל-$to ב-${ChatApp.valueOf(app).hebrew}: \"$text\""
        val thenEnglish = if (text.isEmpty()) "do this: \"$command\"" else if (reply) "answer $toName in the same chat: \"$text\"" else "send to $to with ${ChatApp.valueOf(app).english}: \"$text\""
        val end = if (until == 0L) LocalizedText("עד שמבטלים", "until you cancel it") else Say.moment(at(until), LocalDateTime.now().toLocalDate()).let { LocalizedText("עד ${it.hebrew}", "until ${it.english}") }
        // A single time needs no end of its own.
        val limit = if (kind == WhenKind.TIME.name) LocalizedText("פעם אחת.", "Once.") else if (once) LocalizedText("פעם אחת, ${end.hebrew}.", "Once, ${end.english}.") else LocalizedText("בכל פעם, ${end.hebrew}.", "Every time, ${end.english}.")
        return LocalizedText("$hebrew: $thenHebrew. ${limit.hebrew}", "$english: $thenEnglish. ${limit.english}")
    }

    companion object { internal fun at(millis: Long): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault()) }
}

@Dao
interface IfThenDao {
    @Insert suspend fun add(rule: IfThen): Long
    @Update suspend fun update(rule: IfThen)
    @Query("SELECT * FROM IfThen WHERE profile = :profile AND NOT done ORDER BY id DESC") fun all(profile: Int): Flow<List<IfThen>>
    @Query("SELECT * FROM IfThen WHERE NOT done") suspend fun allNow(): List<IfThen>
    @Query("SELECT * FROM IfThen WHERE id = :id") suspend fun find(id: Long): IfThen?
    @Query("DELETE FROM IfThen WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM IfThen WHERE profile = :profile") suspend fun deleteProfile(profile: Int)
    @Query("DELETE FROM IfThen WHERE (done AND max(last, time, since) < :before) OR (until > 0 AND until < :before)") suspend fun tidy(before: Long)
}

/** What the user said, before the names are looked up. */
data class SaidRule(
    val kind: WhenKind, val who: String = "", val trigger: Trigger? = null, val time: LocalDateTime? = null, val driving: Boolean = false,
    /** Empty means the person of the trigger. */
    val to: String = "", val app: ChatApp? = null, val text: String = "", val command: String = "", val once: Boolean = true, val until: LocalDateTime? = null, val forever: Boolean = false,
)

object IfThenParser {
    private fun r(text: String) = Regex(text, RegexOption.IGNORE_CASE)
    private const val APP = """(?: (?:on|by|via|with|in) (?:an? )?(whatsapp|sms|text message|telegram))?"""
    private const val HE_APP = """(?: (?:ב|דרך |ב-)(וואטסאפ|ווטסאפ|סמס|sms|טלגרם))?"""
    private val LIMIT = listOf(
        r("""^(?:(?:for|in|during) (?:the )?(?:next )?(.+?)|until (.+?)|(today|always|forever)),\s*(?=(?:if|when|whenever|every|each|next))"""),
        r("""^(?:(?:ב|במשך ה|במשך )(.+? (?:הקרובות|הקרובה|הקרובים|הבאות|הבאה|הבאים))|עד (.+?)|(היום|תמיד)),\s*(?=אם|כש|כאשר|כל|בכל)"""),
    )
    private val LIMIT_END = listOf(r(""",\s*(?:for (?:the )?(?:next )?(.+?)|until (.+?)|(today only|only today|always|forever|every time|each time))[.!]?$"""), r(""",\s*(?:במשך ה?(.+?)|עד (.+?)|(רק היום|תמיד|בכל פעם|כל פעם))[.!]?$"""))
    private val START = r("""^(?:(every time|each time|whenever|בכל פעם ש|כל פעם ש|תמיד כש)|(?:the )?next time|if|when|בפעם הבאה ש|אם|כש|כאשר|מתי ש)\s*""")
    private val AT = r("""^(?:at|on|tomorrow|today|in|ב|מחר|היום|בעוד)(?=[\s\d-])""")
    private val DRIVE = r(""",?\s*(?:and |but )?(?:while|when|and|if) (?:i'm|i am|im) (?:driving|on the road|in the car)|,?\s*(?:ו|כש|בזמן ש|תוך כדי ש|כאשר )אני (?:נוהג|נוהגת|בנהיגה|בדרך|ברכב|על הכביש)""")
    private const val MSG = """(?:(?:a |an )?(?:whatsapp |text |sms )?message )?"""
    private val TELL = listOf(
        r("""[,\s]+(?:then |please |just )*(?:tell|text|message|write(?: to)?|send(?: to)?|answer|reply(?: to)?)(?: (him|her|them))$APP(?: $MSG)?(?: ?(?:that|saying|:))? (.+)$"""),
        r("""[,\s]+(?:then |please |just )*let (him|her|them|[\p{L}'’-]+(?: [\p{Lu}][\p{L}'’-]+)?) know$APP(?: that)? (.+)$"""),
        r("""[,\s]+(?:then |please |just )*(?:tell|text|message|write(?: to)?|send(?: ${MSG}to)?) ([\p{L}'’-]+(?: [\p{L}'’-]+){0,2}?)$APP(?: a message)? ?(?:that|saying|:) (.+)$"""),
        r("""[,\s]+(?:then |please |just )*(?:tell|text|message) ([\p{L}'’-]+)$APP (.+)$"""),
        r("""[,\s]+(?:then |please |just )*(?:answer|reply)()$APP(?: with)?(?: that|:)? (.+)$"""),
        r("""[,\s]+(?:אז |בבקשה )*(?:תגיד|תגידי|תאמר|תאמרי|תשלח|תשלחי|תכתוב|תכתבי|תענה|תעני|תודיע|תודיעי|תחזיר|תחזירי|שלח|שלחי|כתוב|כתבי|ענה|עני)(?: הודעה)? (לו|לה|להם|להן)(?: הודעה)?$HE_APP(?: ש|: ?| )(.+)$"""),
        r("""[,\s]+(?:אז |בבקשה )*(?:תגיד|תגידי|תאמר|תאמרי|תשלח|תשלחי|תכתוב|תכתבי|תודיע|תודיעי|שלח|שלחי|כתוב|כתבי)(?: הודעה)? ל([\p{L}'’-]+(?: [\p{L}'’-]+){0,2}?)(?: הודעה)?$HE_APP(?: ש|: ?)(.+)$"""),
        r("""[,\s]+(?:אז |בבקשה )*(?:תענה|תעני|ענה|עני|תשיב|תשיבי)()$HE_APP(?: ש|: ?)(.+)$"""),
    )
    private val CALLS = listOf(r("""^(.+?) (?:calls|rings|phones|is calling|tries to call)(?: me)?$"""), r("""^(.+?) (?:מתקשר|מתקשרת|יתקשר|תתקשר|מצלצל|מצלצלת|יצלצל|תצלצל)(?: אליי| אלי| לי)?$"""), r("""^יש שיחה מ(.+)$"""))
    private val WRITES = listOf(
        r("""^(.+?) (?:writes|texts|messages|sends)(?: to)?(?: me)?(?: an? (?:whatsapp |text )?(?:message|text|sms))?(?: to me)?(?: (?:on|in|with) (?:whatsapp|telegram|sms))?$"""), r("""^(?:i get|there is|i receive) (?:a|an) (?:new )?(?:whatsapp |text )?(?:message|text|sms) from (.+)$"""),
        r("""^(.+?) (?:כותב|כותבת|שולח|שולחת|יכתוב|תכתוב|ישלח|תשלח|מסמס|מסמסת)(?: לי| אליי| אלי)?(?: הודעה)?(?: לי)?(?: בוואטסאפ| בטלגרם| בסמס)?$"""), r("""^(?:אני (?:מקבל|מקבלת)|יש(?: לי)?|מגיעה|מגיעה לי) הודעה מ(.+)$"""),
    )
    private val DRIVES = r("""^(?:i (?:start|begin|am) driving|i'm driving|driving mode (?:starts|turns on|is on)|אני (?:מתחיל|מתחילה) לנהוג|אני (?:נוהג|נוהגת)|מצב נהיגה (?:מתחיל|נדלק|פועל))$""")
    /** A message to nobody in particular would go to a stranger. */
    private val ANYONE = r("""^(?:someone|somebody|anyone|anybody|everyone|people|they|he|she|it|you|i|מישהו|מישהי|כולם|אנשים|הוא|היא|אני|מישהו אחר)$""")

    /** [understand] tells whether the phone knows a command. [all] also takes a place, a device or a time, which are routines while if-then is off. */
    fun read(said: String, now: LocalDateTime = LocalDateTime.now(), all: Boolean = true, understand: (String) -> Boolean): SaidRule? {
        var text = said.trim().trimEnd('.', '!')
        var until: LocalDateTime? = null
        var forever = false
        var every = false
        fun limit(found: MatchResult): Boolean {
            val (length, end, word) = found.destructured
            when {
                length.isNotEmpty() -> until = now.plusSeconds(parseDuration(tokenize(length.replace(Regex(" (?:הקרובות|הקרובה|הקרובים|הבאות|הבאה|הבאים)$"), "").removePrefix("ה")).map { it.word }) ?: return false)
                end.isNotEmpty() -> until = saidTime(end, now)?.let { if (it.onlyDay) it.time.toLocalDate().atTime(23, 59) else it.time } ?: return false
                "every" in word.lowercase() || "each" in word.lowercase() || "פעם" in word -> every = true
                "today" in word.lowercase() || "היום" in word -> until = now.toLocalDate().atTime(23, 59)
                else -> { forever = true; every = true }
            }
            return true
        }
        LIMIT.firstNotNullOfOrNull { it.find(text) }?.let { if (limit(it)) text = text.substring(it.range.last + 1) }
        LIMIT_END.firstNotNullOfOrNull { it.find(text) }?.let { if (limit(it)) text = text.substring(0, it.range.first) }
        val start = START.find(text)?.takeIf { it.value.isNotBlank() && (it.value.last().isWhitespace() || it.value.last() == 'ש') }
        if (start != null && start.groupValues[1].isNotEmpty()) every = true
        val timed = start == null && all && AT.containsMatchIn(text)
        if (start == null && !timed) return null

        for (tell in TELL) {
            val found = tell.find(text) ?: continue
            val moment = text.substring(0, found.range.first).trim(' ', ',')
            val to = found.groupValues[1]
            val message = toThem(app.ultron.assistant.core.command.That.whole(text, found.groupValues[3].trim()))
            // "Tell me" is not a message.
            if (moment.isEmpty() || message.isEmpty() || to.lowercase() in ME) continue
            val rule = moment(moment, start, now, all) ?: continue
            val him = to.isEmpty() || to.lowercase() in PRONOUNS
            // "When I get home, tell him" says nobody.
            if (him && rule.who.isEmpty()) return null
            return rule.copy(to = if (him) "" else to, app = ChatApp.named(found.groupValues[2]), text = message, once = !every, until = until, forever = forever)
        }
        // Other commands for a place or a time are routines, as before.
        if (start == null) return null
        val words = tokenize(text)
        for (cut in 2 until words.size) {
            val rest = text.substring(words[cut].start)
            val rule = moment(text.substring(0, words[cut - 1].end).trim(' ', ','), start, now, false) ?: continue
            if (understand(rest)) return rule.copy(command = rest.trim(), once = !every, until = until, forever = forever)
        }
        return null
    }

    private val ME = setOf("me", "us", "it", "י", "נו", "י את")
    private val PRONOUNS = setOf("him", "her", "them", "לו", "לה", "להם", "להן")

    private fun moment(text: String, start: MatchResult?, now: LocalDateTime, all: Boolean): SaidRule? {
        if (start == null) return saidTime(text, now)?.takeIf { !it.onlyDay && it.time > now }?.let { SaidRule(WhenKind.TIME, time = it.time) }
        val whole = text.removeRange(0, minOf(start.value.length, text.length)).trim()
        if (DRIVES.matches(whole)) return SaidRule(WhenKind.DRIVING)
        val drive = DRIVE.find(whole)
        val what = (if (drive != null) whole.removeRange(drive.range) else whole).trim(' ', ',')
        fun who(all: List<Regex>) = all.firstNotNullOfOrNull { it.find(what) }?.groupValues?.get(1)?.trim()?.takeIf { it.split(' ').size <= 4 && !ANYONE.matches(it) }
        who(CALLS)?.let { return SaidRule(WhenKind.CALL, who = it, driving = drive != null) }
        who(WRITES)?.let { return SaidRule(WhenKind.MESSAGE, who = it, driving = drive != null) }
        if (!all) return null
        return Trigger.read(tokenize(start.value + what).map { it.word })?.takeIf { it.kind != TriggerKind.TIME }?.let { SaidRule(WhenKind.OTHER, trigger = it, driving = drive != null) }
    }

    /** "I'll call him back" is said to him, so it becomes "I'll call you back". The user sees the result before it is saved. */
    internal fun toThem(text: String): String {
        var said = text.trim(' ', '"', '“', '”')
        listOf(r("""\b(?:him|her|them)\b""") to "you", r("""(?<![\p{L}])(?:אליו|אליה|אליהם)(?![\p{L}])""") to "אליך", r("""(?<![\p{L}])(?:אותו|אותה|אותם)(?![\p{L}])""") to "אותך", r("""(?<![\p{L}])(?:איתו|איתה|איתם)(?![\p{L}])""") to "איתך", r("""(?<![\p{L}])(?:לו|לה|להם)(?![\p{L}])""") to "לך")
            .forEach { (from, to) -> said = from.replace(said, to) }
        return said.replaceFirstChar(Char::uppercase)
    }
}

/** Keeps the rules, and does what the user approved when one of them fits. */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class IfThens @Inject constructor(
    private val dao: IfThenDao, private val profile: CurrentProfile, private val settings: SettingsStore, private val gate: Gate, private val device: DeviceState, private val driving: DrivingState,
    private val sender: MessageSender, private val alerts: Alerts, private val sent: ChatMessageDao, private val phone: CallPhone, private val commands: CommandEngine, private val box: AlertBox, private val hardware: RoutineHardware,
    private val routines: Lazy<Routines>, private val registry: Lazy<ActionRegistry>, private val diary: Diary, private val texts: SpokenTexts, private val now: Now, @param:MainScope private val scope: CoroutineScope,
) {
    private val lock = Mutex()
    private var ringing: String? = null
    val all: Flow<List<IfThen>> = profile.id.flatMapLatest(dao::all)

    fun live(rule: IfThen) = rule.live(now.millis())
    suspend fun allNow() = dao.allNow().filter { it.profile == profile.id.value && live(it) }

    fun begin() {
        scope.launch { settings.settings.map { listOf(it.ifThen, it.laterOn, it.promisesOn, it.sendLater) }.distinctUntilChanged().collect { (on, _, promise, send) -> commands.ifThen = on; commands.promises = promise; commands.sendLater = send; routines.get().arm() } }
        scope.launch { driving.on.collect { on -> if (on) waiting(WhenKind.DRIVING).forEach { fire(it) } } }
    }

    suspend fun save(rule: IfThen): Long {
        dao.tidy(now.millis() - KEPT)
        return dao.add(rule.copy(profile = profile.id.value, since = now.millis())).also { routines.get().arm() }
    }

    suspend fun cancel(rule: IfThen) { dao.delete(rule.id); hardware.cancelTime(-rule.id); routines.get().arm() }

    /** For the parts of Android that start routines. A rule is a routine with a number below zero there. */
    internal suspend fun asRoutines(): List<Routine> {
        if (!settings.current().ifThen) return emptyList()
        return dao.allNow().filter { it.kind == WhenKind.OTHER.name && live(it) }.map(::routine)
    }
    /** When each rule with a time is due. One that the phone slept through is not sent late. */
    internal suspend fun times(): Map<Long, Long> {
        val set = settings.current(); val time = now.millis()
        val all = dao.allNow().filter { it.kind == WhenKind.TIME.name && on(it, set) }
        // A command that is late by minutes, as after a restart, is still done. A later one is not, and the user hears about it.
        all.filter { it.later && it.time + LATE < time }.forEach { rule ->
            dao.update(rule.copy(done = true))
            if (rule.profile == profile.id.value) hardware.tell(routine(rule), LocalizedText("לא ביצעתי, כי הטלפון היה כבוי או במצב ילדים: ${rule.command}", "Not done, because the phone was off or in Kids Mode: ${rule.command}").inLanguage(texts.screenLanguage), null)
        }
        all.filter { it.scheduled && it.time + LATE < time }.forEach { hold(it, off = true) }
        return all.filter { it.time > time || it.time + LATE >= time }.associate { -it.id to maxOf(it.time, time + 2_000) }
    }
    private fun on(rule: IfThen, set: app.ultron.assistant.core.settings.UltronSettings) = if (rule.later) set.laterOn else if (rule.scheduled) set.ifThen || set.sendLater else set.ifThen
    internal suspend fun find(id: Long): Routine? = dao.find(-id)?.takeIf { !it.done }?.let(::routine)
    private fun routine(rule: IfThen) = Routine(-rule.id, (rule.toName.ifEmpty { rule.command }), rule.trigger.ifEmpty { Trigger(TriggerKind.TIME).toJson() }, rule.command)
    internal suspend fun fire(routine: Routine) { dao.find(-routine.id)?.let { fire(it) } }

    private suspend fun waiting(kind: WhenKind) = if (!settings.current().ifThen) emptyList() else dao.allNow().filter { it.kind == kind.name && live(it) }

    private fun same(rule: IfThen, shown: String): Boolean {
        val clean = shown.filterNot { it.isISOControl() || it in '\u200E'..'\u200F' || it in '\u202A'..'\u202E' || it in '\u2066'..'\u2069' }.trim()
        val digits = clean.filter(Char::isDigit)
        return clean.equals(rule.who.trim(), true) || rule.number.isNotEmpty() && digits.length >= 7 && clean.none(Char::isLetter) && rule.number.filter(Char::isDigit).takeLast(9) == digits.takeLast(9)
    }

    /** A call rings. The rule waits until it is over, and does nothing when the user answered. */
    fun ring(ring: Ring?) {
        if (ring?.key == ringing) return
        ringing = ring?.key
        if (ring != null) scope.launch {
            val drove = driving.on.value
            val rules = waiting(WhenKind.CALL).filter { same(it, ring.who) }
            if (rules.isEmpty()) return@launch
            // The notification can come a moment before the ringing.
            var rang = false
            for (step in 0 until 600) { if (phone.ringing()) rang = true else if (rang || step > 15) break; delay(200) }
            delay(1_000)
            if (rang && !box.inCall()) rules.forEach { fire(it, drove) }
        }
    }

    /** A message from one person, never from a group, where others would read the answer. */
    fun messages(all: List<Alert>) = scope.launch {
        val rules = waiting(WhenKind.MESSAGE)
        if (rules.isEmpty()) return@launch
        for (alert in all) {
            if (!alert.isMessage || alert.isGroup) continue
            val person = IncomingMessages.cleanTitle(alert.title)
            rules.filter { rule -> same(rule, person) && alert.lines.any { it.time > maxOf(rule.since, rule.last, now.millis() - FRESH) } }.forEach { fire(it, alert = alert) }
        }
    }

    private suspend fun fire(old: IfThen, drove: Boolean = driving.on.value, alert: Alert? = null) {
        // Kids Mode, or someone else has the phone now.
        if (gate.kids || !on(old, settings.current()) || old.profile != profile.id.value || old.driving && !drove) return
        val rule = lock.withLock {
            val fresh = dao.find(old.id) ?: return
            val time = now.millis()
            // Two assistants that answer each other must not go on for ever.
            if (!fresh.live(time) || !fresh.once && time - fresh.last < GAP) return
            // Written before it is done, so that it can never be done twice.
            fresh.copy(last = time, done = fresh.once).also { dao.update(it) }
        }
        withContext(Because(rule.words().let { LocalizedText("זה הכלל שאישרת: ${it.hebrew} מבטלים כללים בלשונית המוח.", "This is the rule you approved: ${it.english} Rules are cancelled in the Brain tab.") }, personal = true)) { act(rule, alert) }
    }

    private suspend fun act(rule: IfThen, alert: Alert?) {
        if (rule.command.isNotEmpty()) { routines.get().perform(routine(rule)); return }
        val app = ChatApp.valueOf(rule.app)
        // In the chat where the message came from. This works on a locked phone too.
        val here = alert?.takeIf { rule.samePerson && it.canReply }?.let { alerts.reply(it.key, rule.text) } == true
        val used = if (here) ChatApp.of(alert!!.app) ?: ChatApp.SMS else app
        val touches = !here && app != ChatApp.SMS
        val result = when {
            here -> SendResult.SENT
            touches && (device.isLocked() || driving.on.value) -> null
            else -> sender.send(app, Recipient(rule.toName, rule.toNumber.ifEmpty { null }), rule.text)
        }
        if (result == null && rule.scheduled) return hold(rule)
        if (result == SendResult.SENT && used != ChatApp.SMS) sent.add(ChatMessage(app = used, person = rule.toName, sender = "", text = rule.text, time = now.millis(), incoming = false, read = true))
        val told = when (result) {
            SendResult.SENT -> LocalizedText("שלחתי ל-${rule.toName}, כמו שאישרת: \"${rule.text}\"", "I sent this to ${rule.toName}, as you approved: \"${rule.text}\"")
            null -> LocalizedText("לא שלחתי ל-${rule.toName}, כי הטלפון נעול או במצב נהיגה. לשלוח עכשיו: \"${rule.text}\"?", "I did not send this to ${rule.toName}, because the phone is locked or in driving mode. Send it now: \"${rule.text}\"?")
            else -> LocalizedText("לא הצלחתי לשלוח ל-${rule.toName}: \"${rule.text}\"", "I could not send this to ${rule.toName}: \"${rule.text}\"")
        }
        hardware.tell(routine(rule), told.inLanguage(texts.screenLanguage), if (result == null) LocalizedText("תשלח ל${rule.toName} ש${rule.text}", "send a message to ${rule.toName} saying ${rule.text}").inLanguage(texts.screenLanguage) else null)
        registry.get().find("message_send")?.let { diary.wrote(it, mapOf("contact" to rule.toName, "message" to rule.text), if (result == SendResult.SENT) ActionResult.Done(told) else ActionResult.Failed(told), asked = true, unattended = true) }
    }

    /** The message waits for a tap on its notification. The tap sends exactly what was approved. */
    private suspend fun hold(rule: IfThen, off: Boolean = false) {
        dao.update(rule.copy(done = true, last = WAITS))
        if (rule.profile != profile.id.value) return
        val why = if (off) LocalizedText("הטלפון היה כבוי", "the phone was off") else LocalizedText("הטלפון נעול או במצב נהיגה", "the phone is locked or in driving mode")
        hardware.tell(routine(rule), LocalizedText("לא שלחתי ל-${rule.toName} בזמן, כי ${why.hebrew}. נגיעה כאן שולחת: \"${rule.text}\"", "Not sent to ${rule.toName} in time, because ${why.english}. Tap to send: \"${rule.text}\"").inLanguage(texts.screenLanguage), "$SEND${rule.id}")
    }

    /** The user tapped the notification. It works once, and never on a locked phone. */
    fun sendNow(id: Long) = scope.launch {
        // The notification is gone after a tap, so it comes again.
        if (gate.kids || device.isLocked()) { dao.find(id)?.takeIf { it.done && it.last == WAITS }?.let { hold(it) }; return@launch }
        val rule = lock.withLock { dao.find(id)?.takeIf { it.done && it.last == WAITS && it.profile == profile.id.value }?.also { dao.update(it.copy(last = now.millis())) } } ?: return@launch
        val app = ChatApp.valueOf(rule.app)
        val result = sender.send(app, Recipient(rule.toName, rule.toNumber.ifEmpty { null }), rule.text)
        if (result == SendResult.SENT && app != ChatApp.SMS) sent.add(ChatMessage(app = app, person = rule.toName, sender = "", text = rule.text, time = now.millis(), incoming = false, read = true))
        val told = if (result == SendResult.SENT) LocalizedText("שלחתי ל-${rule.toName}, כמו שאישרת: \"${rule.text}\"", "I sent this to ${rule.toName}, as you approved: \"${rule.text}\"") else LocalizedText("לא הצלחתי לשלוח ל-${rule.toName}: \"${rule.text}\"", "I could not send this to ${rule.toName}: \"${rule.text}\"")
        hardware.tell(routine(rule), told.inLanguage(texts.screenLanguage), null)
        registry.get().find("message_send")?.let { diary.wrote(it, mapOf("contact" to rule.toName, "message" to rule.text), if (result == SendResult.SENT) ActionResult.Done(told) else ActionResult.Failed(told), asked = true, unattended = false) }
    }

    companion object {
        /** Before the number of a message, in the notification. */
        const val SEND = "send:"
        private const val WAITS = -1L
        private const val KEPT = 7 * 86_400_000L
        const val GAP = 10 * 60_000L
        /** After this it is too late to do a command. */
        const val LATE = 15 * 60_000L
        /** An old message that is still on the phone is not news. */
        private const val FRESH = 2 * 60_000L
    }
}
