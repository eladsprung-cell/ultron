package app.ultron.assistant.actions

import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.failed
import app.ultron.assistant.core.action.number
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.command.saidTime
import app.ultron.assistant.core.info.InfoTexts
import app.ultron.assistant.core.know.Cities
import app.ultron.assistant.core.know.Everyday
import app.ultron.assistant.core.schedule.Now
import app.ultron.assistant.core.speech.Say
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.roundToLong

/** Small sums of everyday life: sleep, walking, cooking and work days. All of it is worked out on the phone. */
class SumActions @Inject constructor(private val now: Now) : ActionGroup {
    private fun moment(): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(now.millis()), ZoneId.systemDefault())
    private fun said(value: Double) = InfoTexts.number(Math.round(value * 100) / 100.0)
    private fun span(seconds: Double) = WonderActions.span((seconds / 60).roundToLong().coerceAtLeast(1))

    override val actions: List<UltronAction> = listOf(
        action("sleep_times", "מתי ללכת לישון", "Good hours to go to sleep before waking up at a time, or good hours to wake up after going to sleep now", text("wake", "שעת הקימה", "When the user wakes up. Leave out for going to sleep now", required = false)) {
            val wake = it.textOrNull("wake")
            if (wake == null) {
                val hours = Everyday.SLEEP.reversed().joinToString(", ") { minutes -> Say.time(moment().plusMinutes(minutes + Everyday.FALLING_ASLEEP)) }
                done("אם הולכים לישון עכשיו, שעות נוחות לקום: $hours. זו הערכה לפי מחזורי שינה של 90 דקות.", "Going to sleep now, good times to wake up are $hours. This is an estimate by sleep cycles of 90 minutes.")
            } else {
                val time = saidTime(wake, moment())?.takeIf { found -> !found.onlyDay }?.time ?: return@action ActionResult.NotUnderstood(LocalizedText("לא הבנתי את השעה.", "I did not understand the time."))
                val hours = Everyday.SLEEP.joinToString(", ") { minutes -> Say.time(time.minusMinutes(minutes + Everyday.FALLING_ASLEEP)) }
                done("כדי לקום ב-${Say.time(time)}, שעות נוחות לישון: $hours. זו הערכה לפי מחזורי שינה של 90 דקות.", "To wake up at ${Say.time(time)}, good times to go to sleep are $hours. This is an estimate by sleep cycles of 90 minutes.")
            }
        },
        action("city_distance", "מרחק בין ערים", "The distance in a straight line between two well-known cities", text("from", "מאיפה", "A city"), text("to", "לאן", "A city")) {
            val from = Cities.find(it.text("from")); val to = Cities.find(it.text("to"))
            if (from == null || to == null || from === to) return@action ActionResult.NotUnderstood(LocalizedText("אני לא מכיר את אחת הערים האלה.", "I do not know one of these cities."))
            val far = Cities.kilometers(from, to).let { km -> if (km < 100) km.roundToLong() else (km / 10).roundToLong() * 10 }
            done("בין ${from.name.hebrew} ל${to.name.hebrew} יש בערך $far קילומטר בקו אווירי. בדרך זה יותר.", "${from.name.english} and ${to.name.english} are about $far kilometers apart in a straight line. By road it is more.")
        },
        action("pace_speed", "קצב ומהירות", "The speed and the pace of a run, a walk or a ride", number("km", "קילומטרים", "The distance in kilometers"), number("seconds", "שניות", "How long it took, in seconds")) {
            val km = it.number("km"); val seconds = it.number("seconds")
            if (km <= 0 || seconds <= 0) return@action failed("צריך מרחק וזמן.", "I need a distance and a time.")
            val pace = (seconds / km).roundToLong(); val clock = "%d:%02d".format(java.util.Locale.ROOT, pace / 60, pace % 60)
            done("${said(km / seconds * 3_600)} קמ\"ש בממוצע, $clock דקות לקילומטר.", "${said(km / seconds * 3_600)} km/h on average, $clock minutes for a kilometer.")
        },
        action("distance_time", "כמה זמן לוקח מרחק", "How long a distance takes at a speed, on foot or by bicycle", number("km", "קילומטרים", "The distance in kilometers"), number("speed", "מהירות", "Kilometers in an hour. 5 for walking, 15 for a bicycle")) {
            val km = it.number("km"); val speed = it.number("speed")
            if (km <= 0 || speed <= 0) return@action failed("צריך מרחק ומהירות.", "I need a distance and a speed.")
            val time = span(km / speed * 3_600)
            done("בערך ${time.hebrew}, במהירות ${said(speed)} קמ\"ש.", "About ${time.english}, at ${said(speed)} km/h.")
        },
        action("cooking_weight", "כמה שוקלת כוס של מצרך", "About how many grams a cup or a spoon of an ingredient weighs", number("amount", "כמות", "How many"), text("unit", "כוס, כף או כפית", "cup, tablespoon or teaspoon"), text("item", "מצרך", "Such as flour, sugar, butter")) {
            val item = Everyday.ingredient(it.text("item")) ?: return@action ActionResult.NotUnderstood(LocalizedText("אני לא יודע כמה זה שוקל.", "I do not know how much that weighs."))
            val part = when (it.text("unit")) { "tablespoon" -> 16.0; "teaspoon" -> 48.0; else -> 1.0 }
            val grams = it.number("amount") * item.grams / part
            if (grams <= 0 || grams > 100_000) return@action failed("הכמות הזאת לא הגיונית.", "That amount makes no sense.")
            val number = if (grams >= 20) (grams / 5).roundToLong() * 5 else grams.roundToLong().coerceAtLeast(1)
            done("בערך $number גרם ${item.hebrew}. המשקל תלוי באיך ממלאים את הכוס.", "About $number grams of ${item.english}. It depends on how the cup is filled.")
        },
        action("percent_change", "שינוי באחוזים", "By how many percent something went up or down", number("from", "ממספר", "The number before"), number("to", "למספר", "The number after")) {
            val from = it.number("from"); val to = it.number("to")
            if (from == 0.0) return@action failed("אי אפשר לחשב אחוזים מאפס.", "A change from zero has no percent.")
            val change = (to - from) / abs(from) * 100
            when { change == 0.0 -> done("אין שינוי.", "No change."); change > 0 -> done("עלייה של ${said(change)} אחוז.", "Up ${said(change)} percent."); else -> done("ירידה של ${said(-change)} אחוז.", "Down ${said(-change)} percent.") }
        },
        action("chinese_year", "החיה בלוח הסיני", "The animal of a year in the Chinese calendar", number("year", "שנה", "The year. This year when left out", required = false)) {
            val year = it.numberOrNull("year")?.toInt() ?: moment().year
            if (year !in 1..9_999) return@action failed("אני לא מכיר את השנה הזאת.", "I do not know that year.")
            val animal = Everyday.chineseYear(year)
            done("$year היא שנת ${animal.hebrew}. בסין השנה מתחילה בין סוף ינואר לאמצע פברואר.", "$year is the year of the ${animal.english}. In China the year begins between late January and the middle of February.")
        },
        action("friday_13", "יום שישי ה-13 הבא", "The next Friday the 13th") {
            val today = moment().toLocalDate()
            val next = generateSequence(today.withDayOfMonth(13)) { it.plusMonths(1) }.first { it >= today && it.dayOfWeek == DayOfWeek.FRIDAY }
            Say.date(next).let { date -> done("${date.hebrew} ${next.year}.", "${date.english} ${next.year}.") }
        },
        action("work_days", "כמה ימי עבודה עד תאריך", "Counts the days from Sunday to Thursday until a date, without holidays", text("date", "עד מתי", "The date")) {
            val today = moment().toLocalDate()
            val end = saidTime(it.text("date"), moment())?.time?.toLocalDate() ?: return@action ActionResult.NotUnderstood(LocalizedText("לא הבנתי את התאריך.", "I did not understand the date."))
            if (end <= today || end > today.plusYears(10)) return@action failed("צריך תאריך בעתיד.", "I need a date in the future.")
            val count = generateSequence(today) { day -> day.plusDays(1) }.takeWhile { day -> day < end }.count { day -> day.dayOfWeek != DayOfWeek.FRIDAY && day.dayOfWeek != DayOfWeek.SATURDAY }
            done("$count ימים, מראשון עד חמישי, כולל היום אם הוא יום עבודה. חגים לא הורדתי.", "$count days, Sunday to Thursday, with today if it is one of them. Holidays are not taken off.")
        },
    )
}
