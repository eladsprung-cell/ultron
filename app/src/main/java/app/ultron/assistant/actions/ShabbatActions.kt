package app.ultron.assistant.actions

import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.failed
import app.ultron.assistant.core.action.flag
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.command.saidTime
import app.ultron.assistant.core.handy.Dates
import app.ultron.assistant.core.handy.JewishDays
import app.ultron.assistant.core.handy.ShabbatMode
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Say
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import javax.inject.Inject

/** Shabbat, holidays and fasts, worked out on the phone by the calendar of Israel. */
class ShabbatActions @Inject constructor(private val shabbat: ShabbatMode, private val settings: SettingsStore) : ActionGroup {
    private val city = text("city", "עיר", "A city. Leave out for where the phone is", required = false)
    private val unknown = failed("אני לא מכיר את העיר הזאת.", "I do not know that city.")
    private val noSun = failed("בתאריך הזה השמש לא שוקעת שם.", "On that date the sun does not set there.")

    private fun day(at: LocalDate) = LocalizedText("${Say.day(at.dayOfWeek).hebrew} ${Say.date(at).hebrew}", "${Say.day(at.dayOfWeek).english}, ${Say.date(at).english}")
    private fun moment(at: LocalDateTime) = day(at.toLocalDate()).let { LocalizedText("${it.hebrew} ב-${Say.time(at)}", "${it.english} at ${Say.time(at)}") }
    private fun where(found: ShabbatMode.Found) = when {
        found.guessed -> LocalizedText(" לפי ירושלים, כי המיקום כבוי. אפשר גם להגיד שם של עיר.", " For Jerusalem, because the location is off. You can also say a city.")
        found.place.name.english.isEmpty() -> LocalizedText("", "")
        else -> LocalizedText(" לפי ${found.place.name.hebrew}.", " For ${found.place.name.english}.")
    }
    private fun answer(hebrew: String, english: String, found: ShabbatMode.Found): ActionResult = where(found).let { done(hebrew + it.hebrew, english + it.english) }

    override val actions: List<UltronAction> = listOf(
        action("shabbat_times", "כניסת ויציאת שבת", "When Shabbat starts and ends, also for a holiday", text("part", "start, end או holiday", "start, end, or holiday for the next Shabbat or holiday, whichever comes first", required = false), city) { arguments ->
            val found = shabbat.place(arguments.textOrNull("city")) ?: return@action unknown
            val part = arguments.textOrNull("part")
            val rest = JewishDays.rest(shabbat.time(found.place), found.place, shabbat = part != "holiday") ?: return@action noSun
            val start = moment(rest.candles); val end = moment(rest.end)
            when (part) {
                "end" -> answer("${rest.name.hebrew} יוצאת ב${end.hebrew}.", "${rest.name.english} ends on ${end.english}.", found)
                "start" -> answer("${rest.name.hebrew}: הדלקת נרות ב${start.hebrew}.", "${rest.name.english}: candle lighting is on ${start.english}.", found)
                else -> answer("${rest.name.hebrew}: כניסה ב${start.hebrew}, יציאה ב${end.hebrew}.", "${rest.name.english}: from ${start.english}, until ${end.english}.", found)
            }
        },
        action("jewish_day", "האם יש חג", "Whether a day is a Jewish or Israeli holiday, a fast or Rosh Chodesh", text("date", "תאריך", "A date in the user's words. Leave out for today", required = false)) { arguments ->
            val now = shabbat.time(JewishDays.JERUSALEM)
            val at = arguments.textOrNull("date")?.let { saidTime(it, now)?.time?.toLocalDate() ?: return@action failed("לא הבנתי את התאריך.", "I did not understand the date.") } ?: now.toLocalDate()
            val names = JewishDays.names(at); val said = day(at); val hebrew = Dates.hebrew(at)
            if (names.isNotEmpty()) return@action done("כן. ${said.hebrew}: ${names.joinToString(", ") { it.hebrew }}. ${hebrew.hebrew}.", "Yes. ${said.english}: ${names.joinToString(", ") { it.english }}. ${hebrew.english}.")
            val next = generateSequence(at.plusDays(1)) { it.plusDays(1) }.first { one -> JewishDays.names(one).any { it.english != "Shabbat" } }
            val name = JewishDays.names(next).first { it.english != "Shabbat" }; val day = day(next)
            done("לא. ${said.hebrew} הוא יום רגיל, ${hebrew.hebrew}. הקרוב: ${name.hebrew}, ${day.hebrew}.", "No. ${said.english} is an ordinary day, ${hebrew.english}. The next one is ${name.english}, on ${day.english}.")
        },
        action("rosh_chodesh", "מתי ראש חודש", "When the next Hebrew month starts") {
            val today = shabbat.time(JewishDays.JERUSALEM).toLocalDate()
            val at = JewishDays.nextRoshChodesh(today); val month = JewishDays.monthOf(at); val day = day(at)
            val two = JewishDays.isRoshChodesh(at.plusDays(1))
            done("ראש חודש ${month.hebrew}: ${day.hebrew}${if (two) ", וגם ביום שאחריו" else ""}. מתחיל בערב שלפני.", "Rosh Chodesh ${month.english}: ${day.english}${if (two) ", and the day after it" else ""}. It starts the evening before.")
        },
        action("fast_times", "מתי הצום", "When the next Jewish fast starts and ends", city) { arguments ->
            val found = shabbat.place(arguments.textOrNull("city")) ?: return@action unknown
            val fast = JewishDays.fast(shabbat.time(found.place), found.place) ?: return@action noSun
            val days = ChronoUnit.DAYS.between(shabbat.time(found.place).toLocalDate(), fast.end.toLocalDate())
            val soon = if (days > 1) LocalizedText(" עוד $days ימים.", " In $days days.") else LocalizedText("", "")
            val start = moment(fast.start); val end = moment(fast.end)
            answer("${fast.name.hebrew}: מ${start.hebrew} עד ${end.hebrew}.${soon.hebrew}", "${fast.name.english.replaceFirstChar(Char::uppercase)}: from ${start.english} until ${end.english}.${soon.english}", found)
        },
        action("shabbat_mode", "מצב שבת", "From candle lighting until Shabbat ends, Ultron does not speak on its own", flag("on", "להפעיל", "true for on")) { arguments ->
            settings.update { it.copy(shabbatMode = arguments.flag("on")) }
            if (arguments.flag("on")) done("מצב שבת פעיל. מהדלקת נרות ועד צאת השבת אני לא מדבר מעצמי. שעונים מעוררים ימשיכו לצלצל.", "Shabbat mode is on. From candle lighting until Shabbat ends I will not speak on my own. Alarms still ring.")
            else done("מצב שבת כבוי.", "Shabbat mode is off.")
        },
    )
}
