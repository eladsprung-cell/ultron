package app.ultron.assistant.actions

import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import app.ultron.assistant.core.speech.Say
import app.ultron.assistant.core.Navigator
import app.ultron.assistant.core.action.*
import app.ultron.assistant.core.calendar.CalendarBox
import app.ultron.assistant.core.calls.CallHistory
import app.ultron.assistant.core.command.saidTime
import app.ultron.assistant.core.control.Block
import app.ultron.assistant.core.control.Safety
import app.ultron.assistant.core.control.Screen
import app.ultron.assistant.core.files.FileFinder
import app.ultron.assistant.core.files.FileKind
import app.ultron.assistant.core.files.FileWish
import app.ultron.assistant.core.handy.Countdown
import app.ultron.assistant.core.handy.Countdowns
import app.ultron.assistant.core.handy.Dates
import app.ultron.assistant.core.look.PictureReader
import app.ultron.assistant.core.messages.Alerts
import app.ultron.assistant.core.mind.Mind
import app.ultron.assistant.core.mind.Sources
import app.ultron.assistant.core.names.NameMatcher
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.phone.ContactWriter
import app.ultron.assistant.core.phone.Contacts
import app.ultron.assistant.core.phone.Written
import app.ultron.assistant.core.phone.asPhoneNumber
import app.ultron.assistant.core.phone.find
import app.ultron.assistant.core.phone.launch
import app.ultron.assistant.core.phone.saidEmail
import app.ultron.assistant.core.qr.QrCode
import app.ultron.assistant.core.qr.QrReader
import app.ultron.assistant.core.qr.QrSafety
import app.ultron.assistant.core.settings.SettingsStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import javax.inject.Inject

private fun off(hebrew: String, english: String) = ActionResult.Failed(LocalizedText("קודם מפעילים את \"$hebrew\" בהגדרות > תוספות חכמות.", "First turn on \"$english\" in Settings > Smart extras."))

/** How long is left until something. */
class CountdownActions @Inject constructor(private val countdowns: Countdowns, private val settings: SettingsStore, private val calendar: CalendarBox, private val device: DeviceState, private val scheduler: app.ultron.assistant.core.schedule.Scheduler) : ActionGroup {
    private val Off = off("ספירות לאחור", "Countdowns")
    private fun tell(one: Countdown) = Countdowns.left(one.at, countdowns.moment()).let { LocalizedText("${one.name}: ${it.hebrew}.", "${one.name}: ${it.english}.") }

    override val actions: List<UltronAction> = listOf(
        action("countdown_add", "ספירה לאחור", "Adds a countdown to a date", text("date", "תאריך", "The date in the user's words, or as 2026-12-31. \"birthday\" for the user's own birthday"), text("name", "למה", "What it is for", required = false)) {
            if (!settings.current().countdownsOn) return@action Off
            val said = it.text("date"); val moment = countdowns.moment()
            val one = if (BIRTHDAY.containsMatchIn(said)) {
                val (month, day) = settings.current().birthday.orEmpty().split('-').mapNotNull(String::toIntOrNull).takeIf { parts -> parts.size == 2 } ?: return@action failed("אני לא יודע מתי יום ההולדת שלך. אפשר לומר: יום ההולדת שלי ב-3 במאי.", "I do not know your birthday. You can say: my birthday is May 3.")
                val year = generateSequence(moment.year) { y -> y + 1 }.first { y -> runCatching { LocalDate.of(y, month, day) }.getOrNull()?.let { date -> date >= moment.toLocalDate() } == true }
                Countdown(if (said.any { c -> c in 'א'..'ת' }) "יום ההולדת שלי" else "My birthday", LocalDate.of(year, month, day).atStartOfDay(), yearly = true)
            } else {
                val holiday = Dates.holiday(said, moment.toLocalDate())
                val time = saidTime(said, moment)
                val at = holiday?.second?.atStartOfDay() ?: time?.let { found -> if (found.time.hour == 9 && !HOUR.containsMatchIn(said)) found.time.toLocalDate().atStartOfDay() else found.time } ?: return@action failed("לא הבנתי את התאריך.", "I did not understand the date.")
                if (at.toLocalDate() < moment.toLocalDate()) return@action failed("התאריך הזה כבר עבר.", "That date has passed.")
                Countdown(it.textOrNull("name")?.trim() ?: said.trim(), at)
            }
            countdowns.add(one)
            tell(one).let { told -> done("הוספתי. ${told.hebrew}", "Added. ${told.english}") }
        },
        action("countdown_read", "כמה זמן נשאר", "Tells how long is left until something, from the countdowns or the calendar", text("name", "למה", "What for. Leave out for all of them", required = false)) {
            val said = it.textOrNull("name")
            // "כמה זמן נשאר לפסטה" is about the timer with that name, when one is running.
            if (said != null) scheduler.timers().firstOrNull { timer -> timer.label.isNotBlank() && (timer.label.contains(said, true) || said.contains(timer.label, true)) }?.let { timer ->
                val left = Say.duration((timer.remaining(System.currentTimeMillis()) + 999) / 1_000); return@action done("${timer.label}: נשארו ${left.hebrew}.", "${timer.label}: ${left.english} left.")
            }
            // A question like this can also be for the AI.
            if (!settings.current().countdownsOn) return@action if (said == null) Off else ActionResult.NotUnderstood(Off.reason)
            if (said == null) {
                val all = countdowns.allNow()
                if (all.isEmpty()) return@action done("אין ספירות לאחור. אפשר לומר: תספור לאחור עד 20 בינואר.", "There are no countdowns. You can say: count down to January 20.")
                return@action all.take(10).map(::tell).let { lines -> ActionResult.Done(LocalizedText(lines.joinToString("\n") { l -> l.hebrew }, lines.joinToString("\n") { l -> l.english }), isPrivate = true) }
            }
            countdowns.find(said)?.let { one -> return@action ActionResult.Done(tell(one), isPrivate = true) }
            val moment = countdowns.moment()
            Dates.holiday(said, moment.toLocalDate())?.let { (name, day) -> Countdowns.left(day.atStartOfDay(), moment).let { left -> return@action done("${name.hebrew}: ${left.hebrew}.", "${name.english}: ${left.english}.") } }
            if (!device.isGranted(AppPermission.CALENDAR)) return@action failed("אין ספירה כזאת, ובלי הרשאת היומן אני לא יכול לחפש שם.", "There is no such countdown, and without the calendar permission I cannot look there.")
            val events = calendar.between(moment, moment.plusYears(1)).filter { event -> event.start > moment }.sortedBy { event -> event.start }
            val event = events.find { event -> said.trim().lowercase() in event.title.lowercase() } ?: NameMatcher.find(said, events) { event -> listOf(event.title) }.firstOrNull()
                ?: return@action failed("לא מצאתי \"$said\" בספירות או ביומן.", "I did not find \"$said\" in the countdowns or the calendar.")
            ActionResult.Done(tell(Countdown(event.title, event.start)), isPrivate = true)
        },
        action("countdown_remove", "ביטול ספירה לאחור", "Removes a countdown", text("name", "איזו", "Which one")) {
            val one = countdowns.find(it.text("name")) ?: return@action failed("אין ספירה כזאת.", "There is no such countdown.")
            countdowns.remove(one.name); done("הורדתי את \"${one.name}\".", "Removed \"${one.name}\".")
        },
    )
    private companion object {
        val BIRTHDAY = Regex("birthday|יום ה?הולדת", RegexOption.IGNORE_CASE)
        val HOUR = Regex("""\d{1,2}:\d{2}|\b(?:at|am|pm|o'clock)\b|בשעה|בבוקר|בערב|בצהריים|T\d{2}""", RegexOption.IGNORE_CASE)
    }
}

/** "Where did you get that?" The name of the source is only told when asked. */
class SourceActions @Inject constructor(private val mind: Mind, private val settings: SettingsStore, @param:ApplicationContext private val context: Context) : ActionGroup {
    private val none = failed("עוד לא עניתי על שום דבר.", "I have not answered anything yet.")
    private suspend fun last() = mind.lastAnswer()?.let { Sources.of(it.action) }
    override val actions: List<UltronAction> = listOf(
        action("source_tell", "מאיפה המידע", "Tells where Ultron's last answer came from") {
            if (!settings.current().sources) return@action off("לזכור מקורות", "Remember sources")
            val from = last() ?: return@action none
            if (from.page == null) done(from.name.hebrew, from.name.english) else done("${from.name.hebrew}\n${from.page}", "${from.name.english}\n${from.page}")
        },
        action("source_open", "פתיחת המקור", "Opens the page of the source of the last answer", internet = true, unlock = true) {
            if (!settings.current().sources) return@action off("לזכור מקורות", "Remember sources")
            val page = (last() ?: return@action none).page ?: return@action failed("לתשובה הזאת אין דף שאפשר לפתוח.", "That answer has no page to open.")
            if (context.launch(Intent(Intent.ACTION_VIEW, page.toUri()))) done("פותח.", "Opening.") else failed("לא מצאתי דפדפן.", "I found no browser.")
        },
    )
}

/** QR codes. What is inside is only data, and it opens only after the user's yes. */
class QrActions @Inject constructor(
    @param:ApplicationContext private val context: Context, private val reader: QrReader, private val screen: Screen, private val files: FileFinder, private val pictures: PictureReader, private val navigator: Navigator, private val settings: SettingsStore,
) : ActionGroup {
    private val Off = off("קודי QR", "QR codes")
    override val actions: List<UltronAction> = listOf(
        action("qr_scan", "סריקת QR", "Opens the page that reads a QR code with the phone's camera app", unlock = true) {
            if (!settings.current().qrCodes) return@action Off
            navigator.open("qr")
            context.launch(Intent(context, app.ultron.assistant.UltronActivity::class.java))
            done("מצלמים את הקוד, ואני אומר לאן הוא מוביל.", "Take a picture of the code, and I will say where it leads.")
        },
        action(
            "qr_read", "קריאת QR מהמסך", "Reads a QR code that is on the screen, or in the last screenshot or photo. Says where it leads and asks before opening", text("from", "מאיפה", "One of: screen, screenshot, photo"), text("code", "הקוד", "Filled in by the phone", required = false),
            unlock = true, confirm = true,
            prepare = prepare@{ said ->
                if (!settings.current().qrCodes) return@prepare Preparation.Rejected(Off.reason)
                fun no(hebrew: String, english: String) = Preparation.Rejected(LocalizedText(hebrew, english))
                val picture = when (said.text("from")) {
                    "screen" -> {
                        val view = screen.glance() ?: return@prepare no("כדי לראות את המסך צריך את שירות הנגישות.", "To see the screen I need the accessibility service.")
                        if (Safety.screen(view, context.packageName).let { it == Block.SECRET || it == Block.MONEY }) return@prepare no("את המסך הזה אני לא קורא.", "I do not read this screen.")
                        screen.picture()
                    }
                    else -> files.find(FileWish(if (said.text("from") == "photo") FileKind.PHOTO else FileKind.SCREENSHOT), 1).firstOrNull()?.let { pictures.load(it.uri.toUri()) }
                } ?: return@prepare no("לא הצלחתי להגיע לתמונה.", "I could not get the picture.")
                val codes = reader.read(picture)
                when {
                    codes.isEmpty() -> no("לא מצאתי שם קוד QR.", "I found no QR code there.")
                    codes.size > 1 -> no("יש שם כמה קודים. אפשר לצלם רק אחד מהם.", "There are several codes. Take a picture of just one.")
                    else -> {
                        val code = codes[0]; val told = QrSafety.full(code)
                        // Words, a contact or an event have nothing to open from here.
                        if (code !is QrCode.Web) if (code is QrCode.Wifi) Preparation.Ready(mapOf("from" to "wifi", "code" to ""), LocalizedText("${told.hebrew}\nלפתוח את הגדרות ה-Wi-Fi?", "${told.english}\nOpen the Wi-Fi settings?")) else Preparation.Rejected(told)
                        else Preparation.Ready(mapOf("from" to "web", "code" to code.address), LocalizedText("${told.hebrew}\nלפתוח?", "${told.english}\nOpen it?"))
                    }
                }
            },
        ) {
            val open = if (it.text("from") == "wifi") Intent(android.provider.Settings.ACTION_WIFI_SETTINGS) else it.textOrNull("code")?.takeIf(QrSafety::isWeb)?.let { address -> Intent(Intent.ACTION_VIEW, address.toUri()) } ?: return@action failed("אין מה לפתוח.", "There is nothing to open.")
            if (context.launch(open)) done("פותח.", "Opening.") else failed("אין אפליקציה שפותחת את זה.", "No app can open this.")
        },
    )
}

/** Saving a number or an address of someone. Only adds, and only after a yes. */
class ContactActions @Inject constructor(private val writer: ContactWriter, private val contacts: Contacts, private val calls: CallHistory, private val alerts: Alerts, private val screen: Screen, private val device: DeviceState, private val settings: SettingsStore, @param:ApplicationContext private val context: Context) : ActionGroup {
    private suspend fun lastCall(): String? = if (!device.isGranted(AppPermission.CALL_LOG)) null else calls.since(System.currentTimeMillis() - 7 * 86_400_000L).firstOrNull { it.number.isNotBlank() }?.number
    /** Someone who is not a contact is shown by the number. */
    private fun lastMessage(): String? = alerts.now.value.firstNotNullOfOrNull { asPhoneNumber(it.title)?.takeIf { number -> number.count(Char::isDigit) >= 7 } }
    private fun onScreen(): List<String> {
        val view = screen.glance() ?: return emptyList()
        if (Safety.screen(view, context.packageName).let { it == Block.SECRET || it == Block.MONEY }) return emptyList()
        return view.items.filterNot { it.field }.flatMap { NUMBER.findAll(it.label).map { found -> found.value.filter { c -> c.isDigit() || c == '+' } } }.filter { it.count(Char::isDigit) in 9..13 }.distinct()
    }

    override val actions: List<UltronAction> = listOf(
        action(
            "contact_save", "שמירת איש קשר", "Saves a phone number or an email address of someone in the contacts, after a yes", text("name", "שם", "The person's name"), text("number", "מספר", "The number, if the user said one", required = false), text("email", "אימייל", "The email address, if the user said one", required = false),
            text("from", "מאיפה", "Where the number is, when the user says \"this number\". One of: call, message, screen", required = false), text("into", "לאן", "Filled in by the phone", required = false), unlock = true, confirm = true,
            prepare = prepare@{ said ->
                fun no(hebrew: String, english: String) = Preparation.Rejected(LocalizedText(hebrew, english))
                if (!settings.current().saveContacts) return@prepare Preparation.Rejected(off("שמירת אנשי קשר בקול", "Save contacts by voice").reason)
                val name = said.text("name").trim()
                val email = said.textOrNull("email")?.let { saidEmail(it) ?: return@prepare no("זו לא נראית כמו כתובת אימייל.", "That does not look like an email address.") }
                val number = said.textOrNull("number")?.let { asPhoneNumber(it) ?: return@prepare no("זה לא נראה כמו מספר טלפון.", "That does not look like a phone number.") } ?: if (email != null) null else {
                    val seen = if (said.textOrNull("from").let { it == null || it == "screen" }) onScreen() else emptyList()
                    if (said.textOrNull("from") == "screen" && seen.size > 1) return@prepare no("יש על המסך כמה מספרים. אפשר לומר את המספר.", "There are several numbers on the screen. You can say the number.")
                    when (said.textOrNull("from")) { "call" -> lastCall(); "message" -> lastMessage(); "screen" -> seen.singleOrNull(); else -> seen.singleOrNull() ?: lastCall() ?: lastMessage() }
                        ?: return@prepare no("לא מצאתי מספר בשיחה האחרונה, בהודעות או על המסך. אפשר לומר את המספר.", "I found no number in the last call, the messages or on the screen. You can say the number.")
                }
                val what = number ?: email.orEmpty()
                fun values(into: String): Map<String, Any> = buildMap { put("name", name); put("into", into); number?.let { put("number", it) }; email?.let { put("email", it) } }
                val same = if (device.isGranted(AppPermission.CONTACTS)) contacts.find(name).map { it.name }.distinct() else emptyList()
                if (same.isEmpty()) Preparation.Ready(values(""), LocalizedText("לשמור את $what בתור \"$name\"?", "Save $what as \"$name\"?"))
                else Preparation.Choose(LocalizedText("כבר יש איש קשר בשם דומה. לאן לשמור את $what?", "There is already a contact with a similar name. Where should I save $what?"), same.take(4).map { Choice("+ $it", values(it)) } + Choice("$name (חדש / new)", values("")))
            },
        ) {
            val into = it.textOrNull("into")
            val written = if (into == null) writer.create(it.text("name"), it.textOrNull("number"), it.textOrNull("email")) else writer.addTo(into, it.textOrNull("number"), it.textOrNull("email"))
            when (written) {
                Written.SAVED -> done("שמרתי.", "Saved.")
                Written.FORM -> done("הטופס של הטלפון פתוח ומלא. נשאר ללחוץ שם על שמירה.", "The phone's form is open and filled in. Press save there.")
                Written.NO -> failed("לא הצלחתי לשמור.", "I could not save it.")
            }
        },
    )
    private companion object { val NUMBER = Regex("""\+?\d[\d\s()\-]{7,16}\d""") }
}

/** The daily tip and the levels. */
class LevelActions @Inject constructor(private val levels: app.ultron.assistant.core.handy.Levels, private val settings: SettingsStore, private val navigator: Navigator) : ActionGroup {
    override val actions: List<UltronAction> = listOf(
        action("level_tell", "הרמה שלי", "Tells the user's level with Ultron and what the next one unlocks") {
            if (!settings.current().levels) return@action off("רמות", "Levels")
            val score = levels.current(); val next = app.ultron.assistant.core.handy.Levels.UNLOCKS.firstOrNull { one -> one.level > score.level }
            navigator.open("levels")
            if (next == null) done("רמה ${score.level}, הכי גבוהה. הכול פתוח.", "Level ${score.level}, the highest. Everything is unlocked.")
            else done("רמה ${score.level}, ${score.points} נקודות. עוד ${score.missing} לרמה הבאה. הדבר הבא שנפתח, ברמה ${next.level}: ${next.title.hebrew}.", "Level ${score.level}, ${score.points} points. ${score.missing} more to the next level. The next thing to open, at level ${next.level}: ${next.title.english}.")
        },
        action("tips_off", "בלי טיפים", "Turns off the daily tip") { settings.update { all -> all.copy(dailyTip = false) }; done("בלי טיפים. אפשר להחזיר בתוספות חכמות.", "No more tips. You can turn them on again in Smart extras.") },
    )
}
