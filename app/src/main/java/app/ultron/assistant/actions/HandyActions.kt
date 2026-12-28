package app.ultron.assistant.actions

import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.failed
import app.ultron.assistant.core.action.flag
import app.ultron.assistant.core.action.number
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.command.saidTime
import app.ultron.assistant.core.handy.Dates
import app.ultron.assistant.core.handy.Portions
import app.ultron.assistant.core.handy.Sums
import app.ultron.assistant.core.handy.Units
import app.ultron.assistant.core.info.InfoTexts
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.schedule.Now
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.speech.Say
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.IsoFields
import java.util.Locale
import javax.inject.Inject
import app.ultron.assistant.core.handy.Party
import kotlin.random.asKotlinRandom

/** Nobody can guess what comes next. */
private val Random = java.security.SecureRandom().asKotlinRandom()
private fun both(text: String) = ActionResult.Done(LocalizedText(text, text))

/** Sums, units and small decisions. All of it works without internet. */
class MathActions @Inject constructor() : ActionGroup {
    private fun money(value: Double) = String.format(Locale.US, "%.2f", value).removeSuffix(".00")

    override val actions: List<UltronAction> = listOf(
        action("calculate", "מחשבון", "Works out a sum, such as 15 times 7 or (3+4)*2", text("expression", "התרגיל", "The sum")) {
            val value = Sums.value(it.text("expression")) ?: return@action failed("לא הבנתי את התרגיל.", "I did not understand the sum.")
            if (value.isNaN() || value.isInfinite()) failed("לתרגיל הזה אין תוצאה. אי אפשר לחלק באפס, ואין שורש למספר שלילי.", "This sum has no answer. Nothing can be divided by zero, and a negative number has no square root.") else both(Sums.show(value))
        },
        action("unit_convert", "המרת יחידות", "Converts length, weight, volume, speed, area, temperature or data size. Not money", number("amount", "כמה", "How much"), text("from", "מ", "From, such as miles"), text("to", "ל", "To, such as km")) {
            val from = Units.find(it.text("from")); val to = Units.find(it.text("to"))
            val value = if (from == null || to == null) null else Units.convert(it.number("amount"), from, to)
            if (value == null) return@action ActionResult.NotUnderstood(LocalizedText("אני לא מכיר את ההמרה הזאת.", "I do not know that conversion."))
            val amount = Sums.show(it.number("amount"))
            val shown = String.format(Locale.US, if (kotlin.math.abs(value) < 1) "%.4f" else "%.2f", value).trimEnd('0').trimEnd('.')
            done("$amount ${from!!.name.hebrew} הם $shown ${to!!.name.hebrew}.", "$amount ${from.name.english} is $shown ${to.name.english}.")
        },
        action("percent_of", "אחוז ממספר", "Works out a percentage of a number", number("percent", "אחוז", "Percent"), number("amount", "מתוך", "Of what")) { both(Sums.show(it.number("percent") * it.number("amount") / 100)) },
        action("discount_price", "מחיר אחרי הנחה", "The price after a discount", number("percent", "אחוז הנחה", "Percent off"), number("price", "מחיר", "The price before")) {
            val price = it.number("price"); val off = price * it.number("percent") / 100
            done("${money(price - off)} אחרי ההנחה. חוסכים ${money(off)}.", "${money(price - off)} after the discount. You save ${money(off)}.")
        },
        action("price_compare", "מה יותר זול", "Which of two offers costs less for each one, such as 3 for 20 or 5 for 30", number("count1", "כמות ראשונה", "How many in the first offer"), number("price1", "מחיר ראשון", "Its price"), number("count2", "כמות שנייה", "How many in the second offer"), number("price2", "מחיר שני", "Its price")) {
            val counts = listOf(it.number("count1"), it.number("count2")); val prices = listOf(it.number("price1"), it.number("price2"))
            if ((counts + prices).any { one -> one <= 0 }) return@action failed("אני צריך כמויות ומחירים גדולים מאפס.", "I need amounts and prices above zero.")
            val each = counts.zip(prices) { count, price -> price / count }; val best = if (each[0] <= each[1]) 0 else 1
            fun offer(i: Int, word: String) = "${Sums.show(counts[i])} $word${Sums.show(prices[i])}"
            if (Math.abs(each[0] - each[1]) < 1e-9) return@action done("זה אותו מחיר: ${money(each[0])} לאחד.", "The price is the same: ${money(each[0])} each.")
            done("${offer(best, "ב-")} יותר זול: ${money(each[best])} לאחד, לעומת ${money(each[1 - best])}.", "${offer(best, "for ")} is cheaper: ${money(each[best])} each, against ${money(each[1 - best])}.")
        },
        action("price_total", "מחיר של כמה יחידות", "The price of several of the same thing", number("count", "כמות", "How many"), number("price", "מחיר", "The price of one")) {
            money(it.number("count") * it.number("price")).let { all -> done("ביחד $all.", "$all in all.") }
        },
        action("change_due", "כמה עודף מגיע", "The change after paying", number("paid", "כמה שילמו", "What was paid"), number("price", "מחיר", "The price")) {
            val change = it.number("paid") - it.number("price")
            when { change > 0 -> done("העודף הוא ${money(change)}.", "The change is ${money(change)}."); change == 0.0 -> done("אין עודף, זה בדיוק.", "No change, it is exact."); else -> done("חסרים ${money(-change)}.", "${money(-change)} is missing.") }
        },
        action("savings_plan", "כמה כסף יצטבר", "How much money adds up when the same amount is saved every month, without interest", number("amount", "סכום לחודש", "Saved every month"), number("months", "חודשים", "How many months", required = false), number("years", "שנים", "How many years", required = false)) {
            val months = ((it.values["months"] as? Number)?.toDouble() ?: 0.0) + ((it.values["years"] as? Number)?.toDouble() ?: 0.0) * 12
            if (months <= 0) return@action failed("לכמה חודשים או שנים?", "For how many months or years?")
            money(it.number("amount") * months).let { all -> done("יצטברו $all, בלי ריבית.", "It adds up to $all, without interest.") }
        },
        action("fuel_need", "כמה דלק צריך", "How much fuel a drive takes, and what it costs", number("km", "קילומטרים", "How far"), number("per_liter", "קילומטרים לליטר", "How far the car goes on one liter"), number("price", "מחיר לליטר", "The price of a liter", required = false)) {
            val each = it.number("per_liter"); if (each <= 0) return@action failed("כמה קילומטרים הרכב עושה בליטר?", "How far does the car go on a liter?")
            val liters = it.number("km") / each; val cost = (it.values["price"] as? Number)?.toDouble()?.let { price -> money(price * liters) }; val said = Sums.show(Math.round(liters * 10) / 10.0)
            if (cost == null) done("בערך $said ליטר.", "About $said liters.") else done("בערך $said ליטר, שהם $cost.", "About $said liters, which cost $cost.")
        },
        action("bill_split", "חלוקת חשבון", "Splits a bill between people, with a tip if wanted", number("amount", "סכום", "The bill"), number("people", "כמה אנשים", "How many people"), number("tip", "אחוז טיפ", "Tip in percent", required = false)) {
            val people = it.number("people"); if (people < 1) return@action failed("בין כמה אנשים?", "Between how many people?")
            val tip = it.numberOrNull("tip") ?: 0.0; val all = it.number("amount") * (1 + tip / 100)
            if (tip == 0.0) done("${money(all / people)} לכל אחד.", "${money(all / people)} each.") else done("${money(all / people)} לכל אחד. ביחד ${money(all)} עם הטיפ.", "${money(all / people)} each. ${money(all)} in all with the tip.")
        },
        action("tip_amount", "כמה טיפ להשאיר", "Works out the tip on a bill", number("amount", "סכום", "The bill"), number("percent", "אחוז", "Percent. 12 when left out", required = false)) {
            val percent = it.numberOrNull("percent") ?: 12.0; val tip = it.number("amount") * percent / 100
            done("טיפ של ${Sums.show(percent)} אחוז הוא ${money(tip)}, וביחד ${money(tip + it.number("amount"))}.", "A ${Sums.show(percent)} percent tip is ${money(tip)}, and ${money(tip + it.number("amount"))} in all.")
        },
        action("coin_flip", "הטלת מטבע", "Flips a coin", number("coins", "כמה מטבעות", "How many. 1 when left out", required = false)) {
            Party.start()
            val sides = List((it.numberOrNull("coins") ?: 1.0).toInt().coerceIn(1, 20)) { Random.nextBoolean() }; val heads = sides.count { side -> side }
            if (sides.size == 1) { if (sides[0]) done("עץ.", "Heads.") else done("פלי.", "Tails.") }
            else done(sides.joinToString(", ") { side -> if (side) "עץ" else "פלי" } + ". עץ: $heads, פלי: ${sides.size - heads}.", sides.joinToString(", ") { side -> if (side) "heads" else "tails" }.replaceFirstChar(Char::uppercase) + ". Heads: $heads, tails: ${sides.size - heads}.")
        },
        action("dice_roll", "הטלת קוביות", "Rolls one or more dice", number("dice", "כמה קוביות", "How many. 1 when left out", required = false), number("sides", "כמה פאות", "How many sides, 6 when left out", required = false)) {
            Party.start()
            val sides = (it.numberOrNull("sides") ?: 6.0).toInt().coerceIn(2, 1_000)
            val rolled = List((it.numberOrNull("dice") ?: 1.0).toInt().coerceIn(1, 10)) { Random.nextInt(1, sides + 1) }
            if (rolled.size == 1) both("${rolled[0]}") else done("${rolled.joinToString(", ")}. ביחד ${rolled.sum()}.", "${rolled.joinToString(", ")}. Together ${rolled.sum()}.")
        },
        action("random_number", "מספר אקראי", "Picks a random whole number between two numbers", number("from", "מ", "The lowest"), number("to", "עד", "The highest")) {
            val a = it.number("from").toLong(); val b = it.number("to").toLong(); Party.start(); both("${Random.nextLong(minOf(a, b), maxOf(a, b) + 1)}")
        },
        action("pick_one", "בחירה בין אפשרויות", "Picks one of several options by chance", text("options", "האפשרויות", "The options, separated by commas or 'or'")) {
            val all = it.text("options").split(Regex("""\s*,\s*(?:or |או )?|\s+(?:or|and|או|לבין)\s+|\s+(?=ל?בין )|\s+ו(?=[א-ת]{2})""")).map { one -> one.trim().removePrefix("לבין ") }.filter(String::isNotBlank)
                // "Between pizza ל-burger", with nothing else between them.
                .let { found -> if (found.size == 1) found[0].split(Regex("""\s+ל-?(?=[א-ת]{2})""")).filter(String::isNotBlank) else found }
            if (all.size < 2) failed("בין מה למה?", "Between what and what?") else { Party.start(); both(all.random(Random)) }
        },
        action("say_text", "לומר משהו בקול", "Says the user's own words back", text("text", "מה לומר", "The words")) { both(it.text("text")) },
    )
}

/** Dates and times that can be worked out on the phone. */
class DateActions @Inject constructor(private val now: Now, private val info: InfoTexts, private val scheduler: app.ultron.assistant.core.schedule.Scheduler) : ActionGroup {
    private fun moment(): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(now.millis()), ZoneId.systemDefault())
    private fun today() = moment().toLocalDate()
    private val date = text("date", "תאריך", "A date in the user's words or as 2026-12-31")
    private fun read(words: String): LocalDate? = saidTime(words, moment())?.time?.toLocalDate()
    private fun full(day: LocalDate) = LocalizedText("${Say.day(day.dayOfWeek).hebrew}, ${Say.date(day).hebrew} ${day.year}", "${Say.day(day.dayOfWeek).english}, ${Say.date(day).english}, ${day.year}")
    private fun inDays(days: Long) = when (days) { 0L -> LocalizedText("היום", "today"); 1L -> LocalizedText("מחר", "tomorrow"); 2L -> LocalizedText("עוד יומיים", "in 2 days"); else -> LocalizedText("עוד $days ימים", "in $days days") }
    private val unclear = failed("לא הבנתי את התאריך.", "I did not understand the date.")

    override val actions: List<UltronAction> = listOf(
        action("world_time", "מה השעה בעיר אחרת", "The time in another city or country", text("city", "עיר", "City or country"), text("time", "שעה", "Another time than now, as a local date and time", required = false)) {
            val zone = Dates.zone(it.text("city")) ?: return@action failed("אני לא מכיר את השעה ב${it.text("city")}.", "I do not know the time in ${it.text("city")}.")
            it.textOrNull("time")?.let { said ->
                val at = saidTime(said, moment())?.time ?: return@action ActionResult.NotUnderstood(LocalizedText("לא הבנתי את השעה.", "I did not understand the time."))
                val other = at.atZone(ZoneId.systemDefault()).withZoneSameInstant(zone)
                val shift = when (ChronoUnit.DAYS.between(at.toLocalDate(), other.toLocalDate())) { 1L -> LocalizedText(" למחרת", " the next day"); -1L -> LocalizedText(" ביום הקודם", " the day before"); else -> LocalizedText("", "") }
                val city = it.text("city"); val (first, second) = Say.time(at) to Say.time(other.toLocalDateTime())
                return@action done("כשכאן $first, ב$city $second${shift.hebrew}.", "When it is $first here, it is $second${shift.english} in $city.")
            }
            val there = Instant.ofEpochMilli(now.millis()).atZone(zone).toLocalDateTime()
            val day = ChronoUnit.DAYS.between(today(), there.toLocalDate())
            done("ב${it.text("city")} השעה ${Say.time(there)}" + when (day) { 1L -> ", כבר מחר."; -1L -> ", עדיין אתמול."; else -> "." }, "It is ${Say.time(there)} in ${it.text("city")}" + when (day) { 1L -> ", already tomorrow."; -1L -> ", still yesterday."; else -> "." })
        },
        action("days_until", "כמה ימים עד תאריך", "Counts the days until a date", date) {
            val day = read(it.text("date")) ?: return@action unclear
            val count = ChronoUnit.DAYS.between(today(), day)
            done("${full(day).hebrew}: ${inDays(count).hebrew}.", "${full(day).english}: ${inDays(count).english}.")
        },
        action("date_after", "איזה תאריך יהיה בעוד כמה ימים", "The date a number of days from now, or before now", number("days", "ימים", "How many days"), flag("past", "לפני", "True for days ago", required = false), text("unit", "יחידה", "week, month or year, when it is not days", required = false)) {
            val days = it.number("days") * if (it.values["past"] == true) -1 else 1; if (kotlin.math.abs(days) > 40_000) return@action failed("זה רחוק מדי.", "That is too far.")
            val day = full(when (it.textOrNull("unit")) { "week" -> today().plusWeeks(days.toLong()); "month" -> today().plusMonths(days.toLong()); "year" -> today().plusYears(days.toLong().coerceIn(-1_000, 1_000)); else -> today().plusDays(days.toLong()) }); done("${day.hebrew}.", "${day.english}.")
        },
        action("days_since", "כמה ימים עברו מתאריך", "Counts the days that have passed since a date", date) {
            // "January 1" alone is read as the next one. What has passed is the one before it.
            val day = (read(it.text("date")) ?: return@action unclear).let { read -> generateSequence(read) { d -> d.minusYears(1) }.first { d -> d <= today() } }
            val count = ChronoUnit.DAYS.between(day, today())
            if (count == 0L) done("זה היום.", "That is today.") else done("עברו $count ימים מאז ${full(day).hebrew}.", "$count days have passed since ${full(day).english}.")
        },
        action("weekday_of", "איזה יום בשבוע", "The day of the week of a date", date) { val day = read(it.text("date")) ?: return@action unclear; full(day).let { said -> done("${said.hebrew}.", "${said.english}.") } },
        action("week_number", "מספר השבוע", "The number of this week, by the international count") {
            val week = today().get(IsoFields.WEEK_OF_WEEK_BASED_YEAR); done("שבוע $week, לפי הספירה הבינלאומית שמתחילה ביום שני.", "Week $week, by the international count that starts on Monday.")
        },
        action("hebrew_date", "התאריך העברי", "Today's date in the Hebrew calendar") { Dates.hebrew(today()).let { done("${it.hebrew}. התאריך העברי מתחלף בשקיעה.", "${it.english}. The Hebrew date changes at sunset.") } },
        action("torah_portion", "פרשת השבוע", "The weekly Torah portion, by the order of Israel", number("weeks", "בעוד כמה שבועות", "0 is this week, 1 is next week", required = false)) {
            val from = today().plusWeeks((it.numberOrNull("weeks") ?: 0.0).toLong().coerceIn(0, 60))
            val shabbat = from.with(java.time.temporal.TemporalAdjusters.nextOrSame(java.time.DayOfWeek.SATURDAY)); val at = full(shabbat)
            val portion = Portions.of(shabbat)
            if (portion != null) return@action done("פרשת ${portion.hebrew}, ${at.hebrew}. לפי סדר הקריאה בישראל.", "${portion.english}, ${at.english}. By the order of reading in Israel.")
            val next = generateSequence(shabbat) { day -> day.plusWeeks(1) }.firstNotNullOf(Portions::of)
            done("השבת הזו היא חג עם קריאה משלה. הפרשה הבאה: ${next.hebrew}.", "This Shabbat is a holiday with its own reading. The next portion is ${next.english}.")
        },
        action("jewish_holiday", "מתי החג", "When a Jewish holiday is, or which one is next", text("name", "שם החג", "The holiday. Leave out for the next one", required = false)) {
            val wanted = it.textOrNull("name")
            val (name, day) = (if (wanted == null) Dates.nextHoliday(today()) else Dates.holiday(wanted, today())) ?: return@action ActionResult.NotUnderstood(LocalizedText("אני לא מכיר את החג הזה.", "I do not know that holiday."))
            val when_ = inDays(ChronoUnit.DAYS.between(today(), day))
            done("${name.hebrew}: ${full(day).hebrew}, ${when_.hebrew}. מתחיל בערב שלפני.", "${name.english}: ${full(day).english}, ${when_.english}. It starts the evening before.")
        },
        action("sun_times", "זריחה ושקיעה", "When the sun rises and sets, where the phone is", number("days", "בעוד כמה ימים", "0 is today, 1 is tomorrow", required = false), permissions = setOf(AppPermission.LOCATION)) {
            val place = info.place(null, Language.HEBREW) ?: return@action failed("לא הצלחתי למצוא את המיקום.", "I could not find the location.")
            val after = (it.numberOrNull("days") ?: 0.0).toLong().coerceIn(0, 366)
            val sun = Dates.sun(today().plusDays(after), place.latitude, place.longitude, ZoneId.systemDefault()) ?: return@action failed("ביום הזה השמש לא זורחת או לא שוקעת כאן.", "On that day the sun does not rise or set here.")
            val name = when (after) { 0L -> LocalizedText("", ""); 1L -> LocalizedText("מחר: ", "Tomorrow: "); else -> full(today().plusDays(after)).let { day -> LocalizedText("${day.hebrew}: ", "${day.english}: ") } }
            done("${name.hebrew}זריחה ב-${sun.first}, שקיעה ב-${sun.second}.", "${name.english}Sunrise at ${sun.first}, sunset at ${sun.second}.")
        },
        action(
            "sun_alarm", "צלצול בזריחה או בשקיעה", "Sets an alarm, or a reminder when there is a text, for the next sunrise or sunset where the phone is",
            text("event", "זריחה או שקיעה", "sunrise or sunset"), number("seconds", "כמה זמן לפני", "How many seconds before it", required = false), text("text", "מה להזכיר", "What to remind. Leave out for an alarm", required = false),
            permissions = setOf(AppPermission.LOCATION),
        ) {
            val place = info.place(null, Language.HEBREW) ?: return@action failed("לא הצלחתי למצוא את המיקום.", "I could not find the location.")
            val rise = it.text("event") == "sunrise"; val before = (it.numberOrNull("seconds") ?: 0.0).toLong().coerceIn(0, 12 * 3600)
            val at = (0L..1L).firstNotNullOfOrNull { after ->
                val day = today().plusDays(after)
                Dates.sun(day, place.latitude, place.longitude, ZoneId.systemDefault())?.let { sun -> day.atTime(if (rise) sun.first else sun.second).minusSeconds(before) }?.takeIf { time -> time > moment() }
            } ?: return@action failed("השמש לא זורחת או לא שוקעת כאן ביום הקרוב.", "The sun does not rise or set here in the next day.")
            val label = it.textOrNull("text").orEmpty()
            scheduler.plan(if (label.isEmpty()) app.ultron.assistant.core.schedule.Kind.ALARM else app.ultron.assistant.core.schedule.Kind.REMINDER, at, label = label) ?: return@action failed("השעה הזו כבר עברה.", "That time has already passed.")
            val said = Say.moment(at, today())
            if (label.isEmpty()) done("השעון המעורר יצלצל ${said.hebrew}.", "The alarm will ring ${said.english}.") else done("אזכיר ${said.hebrew}: $label", "I will remind you ${said.english}: $label")
        },
        action("moon_phase", "מצב הירח", "What the moon looks like tonight") {
            val phase = Dates.moon(Instant.ofEpochMilli(now.millis())); val full = Dates.daysToFullMoon(phase)
            val name = Dates.moonName(phase)
            done("${name.hebrew}. " + if (full in 1..28) "ירח מלא בעוד $full ימים בערך." else "הירח מלא עכשיו.", "${name.english.replaceFirstChar(Char::uppercase)}. " + if (full in 1..28) "A full moon in about $full days." else "The moon is full now.")
        },
    )
}
