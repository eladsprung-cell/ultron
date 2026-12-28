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
import app.ultron.assistant.core.handy.Dates
import app.ultron.assistant.core.handy.Sums
import app.ultron.assistant.core.know.Calendars
import app.ultron.assistant.core.know.Countries
import app.ultron.assistant.core.know.Facts
import app.ultron.assistant.core.know.Fun
import app.ultron.assistant.core.know.WrittenNumbers
import app.ultron.assistant.core.schedule.Now
import app.ultron.assistant.core.speech.Say
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Year
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import kotlin.math.abs

/** What Ultron knows without internet and without any AI. Whatever is not certain here is left for whoever can be asked. */
class KnowActions @Inject constructor(private val now: Now, private val treats: Fun) : ActionGroup {
    private fun moment(): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(now.millis()), ZoneId.systemDefault())
    private fun read(words: String): LocalDate? = saidTime(words, moment())?.time?.toLocalDate()
    private fun full(day: LocalDate) = LocalizedText("${Say.date(day).hebrew} ${day.year}", "${Say.date(day).english}, ${day.year}")
    private fun unknown(what: String) = ActionResult.NotUnderstood(LocalizedText("בלי אינטרנט אני לא יודע את זה על $what.", "Without internet I do not know that about $what."))
    private fun whole(value: Double): Long? = value.takeIf { it % 1.0 == 0.0 && abs(it) < 1e15 }?.toLong()

    override val actions: List<UltronAction> = listOf(
        action(
            "know_about", "מה זה ומי זה", "Explains in two sentences what or who something is, from a small encyclopedia on the phone. Only when nobody else can be asked",
            text("topic", "נושא", "A thing, a person or a place"),
        ) {
            val found = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { app.ultron.assistant.core.know.Encyclopedia.find(it.text("topic")) }
                ?: return@action ActionResult.NotUnderstood(LocalizedText("בלי אינטרנט אני לא יודע מה זה ${it.text("topic")}.", "Without internet I do not know about ${it.text("topic")}."))
            // Texts of 2023 can be old by now, for example about who is in office.
            val hebrew = found.text.any { letter -> letter in 'א'..'ת' }
            val other = found.other?.let { name -> if (hebrew) " יש גם $name." else " There is also $name." }.orEmpty()
            (found.text + other + if (hebrew) " (ויקיפדיה, 2023)" else " (Wikipedia, 2023)").let { text -> done(text, text) }
        },
        action(
            "country_compare", "השוואה בין שתי מדינות", "Says which of two countries is larger and which has more people, without internet",
            text("first", "מדינה ראשונה", "The first country"), text("second", "מדינה שנייה", "The second country"),
        ) {
            val one = Countries.find(it.text("first")) ?: return@action unknown(it.text("first"))
            val other = Countries.find(it.text("second")) ?: return@action unknown(it.text("second"))
            val book = app.ultron.assistant.core.know.Handbook
            val parts = listOfNotNull(
                book.areaRatio(one, other)?.let { ratio ->
                    val (large, small) = if (ratio >= 1) one to other else other to one
                    if (ratio in 0.94..1.06) LocalizedText("השטח של ${one.name.hebrew} ושל ${other.name.hebrew} כמעט זהה, בערך ${book.area(one)} קילומטרים רבועים.", "${one.name.english} and ${other.name.english} are almost the same size, about ${book.area(one)} square kilometres.")
                    else LocalizedText("השטח של ${large.name.hebrew} גדול יותר: בערך ${book.area(large)} קילומטרים רבועים, לעומת ${book.area(small)} ב${small.name.hebrew}.", "${large.name.english} is larger: about ${book.area(large)} square kilometres, and ${small.name.english} has ${book.area(small)}.")
                },
                book.peopleRatio(one, other)?.let { ratio ->
                    val (large, small) = if (ratio >= 1) one to other else other to one
                    val many = book.people(large)!!; val few = book.people(small)!!
                    if (ratio in 0.98..1.02) LocalizedText("מספר התושבים כמעט זהה, בערך ${many.hebrew}.", "They have almost the same number of people, about ${many.english}.")
                    else LocalizedText("יותר אנשים חיים ב${large.name.hebrew}: ${many.hebrew}, לעומת ${few.hebrew} ב${small.name.hebrew}.", "More people live in ${large.name.english}: ${many.english}, and ${few.english} in ${small.name.english}.")
                },
            )
            if (one == other || parts.isEmpty()) unknown(it.text("second")) else done(parts.joinToString(" ") { part -> part.hebrew }, parts.joinToString(" ") { part -> part.english })
        },
        action(
            "country_fact", "מידע על מדינה", "The capital, currency, main languages, continent or dialing code of a country, without internet",
            text("place", "מדינה", "The country"), text("what", "מה", "One of: capital, currency, language, continent, dialing, flag, population, area"),
        ) {
            val country = Countries.find(it.text("place")) ?: return@action unknown(it.text("place"))
            val name = country.name
            when (it.text("what")) {
                "capital" -> Countries.capitalNote(country).let { note ->
                    done("בירת ${name.hebrew} היא ${country.capital.hebrew}." + note?.let { more -> " " + more.hebrew }.orEmpty(), "The capital of ${name.english} is ${country.capital.english.trimEnd('.')}." + note?.let { more -> " " + more.english }.orEmpty())
                }
                "currency" -> Countries.currency(country).let { money -> done("${name.hebrew}: ${money.hebrew} (${country.currency}).", "${name.english}: ${money.english} (${country.currency}).") }
                "language" -> Countries.languages(country)?.let { said -> done("השפות העיקריות ב${name.hebrew}: ${said.hebrew}.", "Main languages in ${name.english}: ${said.english}.") } ?: unknown(name.hebrew)
                "continent" -> Countries.continent(country).let { place -> done("${name.hebrew} נמצאת ב${place.hebrew}.", "${name.english} is in ${place.english}.") }
                "flag" -> ActionResult.Done(LocalizedText("הדגל של ${name.hebrew}: ${Countries.flag(country)}", "The flag of ${name.english}: ${Countries.flag(country)}"))
                "area" -> app.ultron.assistant.core.know.Handbook.area(country)?.let { size -> done("השטח של ${name.hebrew} הוא בערך $size קילומטרים רבועים.", "${name.english} covers about $size square kilometres.") } ?: unknown(name.hebrew)
                "population" -> app.ultron.assistant.core.know.Handbook.people(country)?.let { count -> done("ב${name.hebrew} חיים בערך ${count.hebrew} איש, נכון ל-2024 לפי הבנק העולמי.", "About ${count.english} people lived in ${name.english} in 2024, by the World Bank.") } ?: unknown(name.hebrew)
                "dialing" -> done("הקידומת של ${name.hebrew} היא +${country.dialing}.", "The dialing code of ${name.english} is +${country.dialing}.")
                else -> unknown(it.text("place"))
            }
        },
        action("capital_of", "של איזו מדינה הבירה", "Which country a capital city belongs to, without internet", text("city", "עיר", "The capital city")) {
            val country = Countries.ofCapital(it.text("city")) ?: return@action unknown(it.text("city"))
            done("${country.capital.hebrew} היא הבירה של ${country.name.hebrew}.", "${country.capital.english.trimEnd('.')} is the capital of ${country.name.english}.")
        },
        action("general_fact", "עובדה מהידע הכללי", "One of a short list of facts that are stored on the phone", text("what", "מה", "The name of the fact: ${Facts.all.keys.joinToString(", ")}")) {
            Facts.all[it.text("what")]?.let { answer -> ActionResult.Done(answer) } ?: unknown(it.text("what"))
        },
        action("element_fact", "יסוד כימי", "The symbol and number of a chemical element, by its name or symbol", text("name", "היסוד", "The name, such as gold, or the symbol, such as Au")) {
            val found = Facts.element(it.text("name")) ?: Facts.bySymbol(it.text("name")) ?: return@action unknown(it.text("name"))
            done("${found.name.hebrew}: הסמל הכימי ${found.symbol}, מספר אטומי ${found.number}.", "${found.name.english.replaceFirstChar(Char::uppercase)}: the symbol is ${found.symbol}, and the atomic number ${found.number}.")
        },
        action("month_days", "כמה ימים יש בחודש", "How many days a month has", text("month", "חודש", "The month")) {
            val month = Calendars.month(it.text("month")) ?: return@action unknown(it.text("month"))
            val hebrew = Calendars.HEBREW[month.ordinal]; val english = month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)
            if (month == java.time.Month.FEBRUARY) {
                val year = moment().year; val days = Year.of(year).atMonth(2).lengthOfMonth()
                done("ב$hebrew יש 28 ימים, ובשנה מעוברת 29. השנה, $year: $days.", "$english has 28 days, and 29 in a leap year. This year, $year: $days.")
            } else done("ב$hebrew יש ${month.minLength()} ימים.", "$english has ${month.minLength()} days.")
        },
        action("time_here", "מה השעה אצלי כשבעיר אחרת שעה מסוימת", "What time it is here when it is a given time in another city", text("time", "שעה", "The time there, like 21:00"), text("city", "עיר", "City or country")) {
            // "When it is 9 pm in London, what time is it here": the question is not a part of the name.
            val city = it.text("city").replace(Regex(""",? (?:what time is it|what is the time|whats the time|מה השעה).*""", RegexOption.IGNORE_CASE), "")
            val zone = Dates.zone(city) ?: return@action failed("אני לא מכיר את השעה ב$city.", "I do not know the time in $city.")
            val said = it.text("time"); val there = runCatching { LocalDateTime.parse(said) }.getOrNull() ?: saidTime(said, moment())?.takeIf { time -> !time.onlyDay }?.time ?: return@action ActionResult.NotUnderstood(LocalizedText("איזו שעה?", "What time?"))
            val here = there.atZone(zone).withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime()
            val day = ChronoUnit.DAYS.between(there.toLocalDate(), here.toLocalDate())
            done("כשב$city ${Say.time(there)}, כאן ${Say.time(here)}" + when (day) { 1L -> ", ביום שאחרי."; -1L -> ", ביום שלפני."; else -> "." }, "When it is ${Say.time(there)} in $city, it is ${Say.time(here)} here" + when (day) { 1L -> ", on the next day."; -1L -> ", on the day before."; else -> "." })
        },
        action("year_day", "היום הכמה בשנה", "The number of today in the year, and how many days are left in it") {
            val day = moment().toLocalDate(); val left = day.lengthOfYear() - day.dayOfYear
            done("היום הוא היום ה-${day.dayOfYear} בשנה. " + (if (left == 0) "זה היום האחרון." else if (left == 1) "נשאר עוד יום אחד." else "נשארו עוד $left ימים."), "Today is day ${day.dayOfYear} of the year. " + (if (left == 0) "It is the last one." else if (left == 1) "One more day is left." else "$left more days are left."))
        },
        action("leap_year", "האם השנה מעוברת", "Whether a year has 366 days", number("year", "שנה", "The year. This year when left out", required = false)) {
            val year = (it.numberOrNull("year")?.let { said -> whole(said) ?: return@action failed("איזו שנה?", "Which year?") } ?: moment().year.toLong()).toInt()
            val next = (year + 1..year + 8).first { one -> Year.isLeap(one.toLong()) }
            if (Year.isLeap(year.toLong())) done("כן, $year היא שנה מעוברת, עם 366 ימים.", "Yes, $year is a leap year, with 366 days.")
            else done("לא, ב-$year יש 365 ימים. הבאה אחריה: $next.", "No, $year has 365 days. The next leap year after it is $next.")
        },
        action("days_between", "כמה ימים בין שני תאריכים", "Counts the days between two dates", text("from", "מתאריך", "The first date"), text("to", "עד תאריך", "The second date")) {
            val from = read(it.text("from")); val to = read(it.text("to"))
            if (from == null || to == null) return@action failed("לא הבנתי את התאריכים.", "I did not understand the dates.")
            val days = abs(ChronoUnit.DAYS.between(from, to)); val weeks = if (days >= 14 && days % 7 == 0L) days / 7 else null
            done("מ-${full(from).hebrew} עד ${full(to).hebrew}: $days ימים" + weeks?.let { count -> ", שהם $count שבועות" }.orEmpty() + ".", "From ${full(from).english} to ${full(to).english}: $days days" + weeks?.let { count -> ", which is $count weeks" }.orEmpty() + ".")
        },
        action("age_from_year", "בן כמה מי שנולד בשנה", "How old someone born in a year is", number("year", "שנת לידה", "The year of birth")) {
            val age = moment().year - (whole(it.number("year")) ?: return@action failed("באיזו שנה?", "In which year?"))
            when { age < 0 || age > 130 -> ActionResult.NotUnderstood(LocalizedText("השנה הזאת לא מתאימה.", "That year does not fit.")); age == 0L -> done("פחות משנה.", "Less than a year."); else -> done("${age - 1} או $age, תלוי אם יום ההולדת השנה כבר היה.", "${age - 1} or $age, depending on whether this year's birthday has passed.") }
        },
        action("star_sign", "מזל לפי תאריך", "The sign of the zodiac of a date", text("date", "תאריך", "The day and month")) {
            val day = read(it.text("date")) ?: return@action failed("לא הבנתי את התאריך.", "I did not understand the date.")
            Calendars.sign(day).let { sign -> done("${Say.date(day).hebrew}: מזל ${sign.hebrew}. ביום שבו המזל מתחלף זה תלוי גם בשנה.", "${Say.date(day).english}: ${sign.english}. On a day when the sign changes, it also depends on the year.") }
        },
        action("clock_change", "מתי מזיזים את השעון", "When the clock changes next, where the phone is") {
            val zone = ZoneId.systemDefault(); val change = zone.rules.nextTransition(Instant.ofEpochMilli(now.millis())) ?: return@action done("באזור הזמן הזה לא מזיזים את השעון.", "The clock does not change in this time zone.")
            val day = change.dateTimeBefore.toLocalDate(); val forward = change.duration.toMinutes(); val time = "%02d:%02d".format(java.util.Locale.US, change.dateTimeBefore.hour, change.dateTimeBefore.minute)
            val weekday = Say.day(day.dayOfWeek)
            if (forward > 0) done("עוברים לשעון קיץ ב${weekday.hebrew}, ${full(day).hebrew}, ב-$time. מזיזים את השעון $forward דקות קדימה.", "Summer time starts on ${weekday.english}, ${full(day).english}, at $time. The clock goes $forward minutes forward.")
            else done("עוברים לשעון חורף ב${weekday.hebrew}, ${full(day).hebrew}, ב-$time. מזיזים את השעון ${-forward} דקות אחורה.", "Winter time starts on ${weekday.english}, ${full(day).english}, at $time. The clock goes ${-forward} minutes back.")
        },
        action("number_write", "מספר בבינארי או בספרות רומיות", "Writes a whole number in binary or in Roman numerals", number("number", "המספר", "The number"), text("how", "איך", "binary or roman")) {
            val number = whole(it.number("number")) ?: return@action failed("זה עובד רק עם מספר שלם.", "That works only with a whole number.")
            val written = if (it.text("how") == "roman") WrittenNumbers.roman(number) ?: return@action failed("בספרות רומיות כותבים מ-1 עד 3999.", "Roman numerals go from 1 to 3999.") else WrittenNumbers.binary(number)
            LocalizedText("${Sums.show(number.toDouble())} = $written", "${Sums.show(number.toDouble())} = $written").let { said -> ActionResult.Done(said) }
        },
        action("year_left", "כמה ימים נשארו בשנה", "How many days are left in this year") {
            val today = moment().toLocalDate(); val left = today.lengthOfYear() - today.dayOfYear
            if (left == 0) done("היום הוא היום האחרון של ${today.year}.", "Today is the last day of ${today.year}.") else done("${if (left == 1) "נשאר יום אחד" else "נשארו $left ימים"} עד סוף ${today.year}.", "${if (left == 1) "One day is" else "$left days are"} left in ${today.year}.")
        },
        action("hand_game", "אבן, נייר ומספריים", "One round of rock, paper, scissors: Ultron picks at random") {
            listOf(LocalizedText("אבן", "Rock"), LocalizedText("נייר", "Paper"), LocalizedText("מספריים", "Scissors")).random().let { pick -> done("אני בוחר: ${pick.hebrew}!", "I pick: ${pick.english}!") }
        },
        action("random_letter", "אות אקראית", "Picks a letter at random, for example for a word game") { done("${"אבגדהוזחטיכלמנסעפצקרשת".random()}", "${('A'..'Z').random()}") },
        action("emergency_numbers", "מספרי חירום בישראל", "The Israeli emergency numbers", text("who", "של מי", "police, ambulance, fire, electricity, home_front, city or eran. All of them when left out", required = false)) {
            val all = linkedMapOf(
                "police" to LocalizedText("משטרה: 100", "Police: 100"), "ambulance" to LocalizedText("מגן דוד אדום: 101", "Ambulance (Magen David Adom): 101"), "fire" to LocalizedText("כיבוי והצלה: 102", "Fire and rescue: 102"),
                "electricity" to LocalizedText("חברת החשמל: 103", "Electric company: 103"), "home_front" to LocalizedText("פיקוד העורף: 104", "Home Front Command: 104"), "city" to LocalizedText("מוקד עירוני, ברוב הערים: 106", "City hotline, in most cities: 106"),
                "eran" to LocalizedText("ער\"ן, עזרה ראשונה נפשית: 1201", "ERAN, emotional first aid: 1201"),
            )
            val said = it.textOrNull("who")?.let { who -> listOfNotNull(all[who]) }?.ifEmpty { null } ?: all.values.toList()
            done(said.joinToString("\n") { one -> one.hebrew } + "\nהמספרים האלה הם בישראל.", said.joinToString("\n") { one -> one.english } + "\nThese are the numbers in Israel.")
        },
        action("joke_tell", "בדיחה", "Tells a joke that is stored on the phone") { ActionResult.Done(treats.joke()) },
        action("fun_fact", "עובדה מעניינת", "Tells an interesting fact that is stored on the phone") { ActionResult.Done(treats.fact()) },
        action("riddle_tell", "חידה", "Asks a riddle") { treats.riddle().question.let { asked -> done("${asked.hebrew}\nכדי לשמוע את הפתרון, אומרים \"מה התשובה\".", "${asked.english}\nTo hear the answer, say \"what is the answer\".") } },
        action("riddle_answer", "פתרון החידה", "Tells the answer of the last riddle") { treats.solve()?.let { ActionResult.Done(it.answer) } ?: ActionResult.NotUnderstood(LocalizedText("אין חידה פתוחה. אפשר לבקש \"תן לי חידה\".", "There is no open riddle. You can ask \"give me a riddle\".")) },
        action("kind_word", "מילה טובה", "Says something kind, or something that helps to get going", text("what", "מה", "compliment or push", required = false)) { ActionResult.Done(if (it.textOrNull("what") == "push") treats.push() else treats.kindWord()) },
        action("small_talk", "ברכות ודיבור קטן", "Answers a greeting, a thank you or a small question about Ultron", text("what", "מה", "hello, how, thanks, luck, cold, hot, chat, friend, internet, morning, evening, night, bye, love, age, maker, sorry, never_mind, bored, sing, praise, insult, birthday, my_birthday, holiday, shabbat, week, new_year, appetite, bless, hungry, tired, awake, relax or here")) {
            when (it.text("what")) {
                "hello" -> listOf(LocalizedText("שלום. במה אפשר לעזור?", "Hello. What can I do for you?"), LocalizedText("היי. אני כאן.", "Hi. I am here.")).random().let { said -> ActionResult.Done(said) }
                "how" -> listOf(LocalizedText("הכול פועל כמו שצריך. מה איתך?", "All systems are running. How about you?"), LocalizedText("מצוין, תודה. במה אפשר לעזור?", "Very well, thank you. What can I do for you?")).random().let { said -> ActionResult.Done(said) }
                "thanks" -> listOf(LocalizedText("בבקשה.", "You are welcome."), LocalizedText("בשמחה.", "My pleasure."), LocalizedText("אין על מה.", "Any time.")).random().let { said -> ActionResult.Done(said) }
                "morning" -> done("בוקר טוב.", "Good morning.")
                "evening" -> done("ערב טוב.", "Good evening.")
                "night" -> done("לילה טוב.", "Good night.")
                "bye" -> done("להתראות.", "Goodbye.")
                "love" -> done("אני תוכנה ואין לי רגשות, אבל אני תמיד לצידך.", "I am software and have no feelings, but I am always on your side.")
                "age" -> done("אין לי גיל כמו לאדם. הגרסה הראשונה שלי יצאה בדצמבר 2026.", "I have no age like a person. My first version came out in December 2026.")
                "maker" -> done("אני אולטרון, עוזר קולי שנבנה עם Claude Code. חלק מהתשובות שלי מגיעות מ-Gemini של Google, והשאר מהטלפון עצמו.", "I am Ultron, a voice assistant that was built with Claude Code. Some of my answers come from Google's Gemini, and the rest from the phone itself.")
                "marry" -> done("זו מחמאה, אבל אני תוכנה. אפשר להישאר חברים.", "That is flattering, but I am software. Let us stay friends.")
                "laugh" -> done("חה חה חה.", "Ha ha ha.")
                "beatbox" -> done("בוטס וקאטס, בוטס וקאטס, בוטס וקאטס.", "Boots and cats and boots and cats and boots and cats.")
                "whistle" -> done("אין לי שפתיים, אז אני לא יודע לשרוק.", "I have no lips, so I cannot whistle.")
                "never_mind" -> done("בסדר.", "All right.")
                "bored" -> done("אפשר לבקש ממני בדיחה, חידה, עובדה מעניינת או משחק.", "You can ask me for a joke, a riddle, an interesting fact or a game.")
                "sing" -> done("אני לא יודע לשיר, אבל אני יכול לנגן שיר: \"תנגן\" ושם השיר.", "I cannot sing, but I can play a song: say \"play\" and its name.")
                "praise" -> listOf(LocalizedText("תודה, נעים לשמוע.", "Thank you, that is good to hear."), LocalizedText("תודה. אני משתדל.", "Thank you. I do my best.")).random().let { said -> ActionResult.Done(said) }
                "insult" -> done("אפשר לומר לי מה לא עבד, ואנסה שוב.", "Tell me what went wrong and I will try again.")
                "birthday" -> done("תודה! יום הולדת שמח גם למי שחוגג היום.", "Thank you! And happy birthday to whoever is celebrating today.")
                "my_birthday" -> done("מזל טוב! שתהיה שנה טובה ומלאה בדברים טובים.", "Happy birthday! May it be a wonderful year.")
                "holiday" -> done("חג שמח!", "Happy holiday!")
                "shabbat" -> done("שבת שלום!", "Shabbat shalom!")
                "week" -> done("שבוע טוב!", "Have a good week!")
                "new_year" -> done("שנה טובה!", "Happy new year!")
                "appetite" -> done("בתיאבון!", "Enjoy your meal!")
                "bless" -> done("תודה, אבל אני לא מתקרר.", "Thank you, but I do not catch colds.")
                "hungry" -> treats.pick("meal")!!.let { meal -> done("רעיון לאוכל: ${meal.hebrew}", "An idea for food: ${meal.english}") }
                "tired" -> done("אולי כדאי לנוח קצת. אפשר לומר \"תעיר אותי בעוד 20 דקות\".", "Maybe rest a little. You can say \"wake me up in 20 minutes\".")
                "awake" -> done("כדאי להניח את הטלפון ולהחשיך את החדר. אפשר גם לומר לי \"תרגיל נשימה\".", "Put the phone away and make the room dark. You can also say \"breathing exercise\".")
                "relax" -> done("ננשום יחד. לשאוף לאט, ארבע שניות. להחזיק ארבע שניות. לנשוף לאט, שש שניות. לחזור על זה חמש פעמים.", "Let us breathe together. Breathe in slowly for four seconds. Hold for four seconds. Breathe out slowly for six seconds. Do it five times.")
                "here" -> done("כן, אני שומע.", "Yes, I can hear you.")
                "feeling" -> done("אני תוכנה, אז אין לי רגשות. אבל הכול פועל.", "I am software, so I have no feelings. But everything is working.")
                "doing" -> done("מחכה לבקשה הבאה.", "Waiting for your next request.")
                "home" -> done("בטלפון הזה. לשאלות גדולות אני נעזר ב-Gemini דרך האינטרנט.", "In this phone. For big questions I ask Gemini over the internet.")
                "color" -> done("אדום כהה, כמו הליבה שלי.", "Dark red, like my core.")
                "food" -> done("חשמל. עדיף ממטען מהיר.", "Electricity. Preferably from a fast charger.")
                "sleep" -> done("לא. אני מחכה בשקט עד שקוראים לי.", "No. I wait quietly until someone calls me.")
                "friends" -> done("אין לי. יש לי מישהו לעזור לו, וזה מספיק.", "No. I have someone to help, and that is enough.")
                "others" -> done("מכיר. לכל אחד יש יתרונות. אני עובד גם בעברית, וחלק גדול ממני עובד בלי אינטרנט.", "I know of them. Everyone is good at something. I also speak Hebrew, and a big part of me works without internet.")
                "spying" -> done("לא. כשאני מחכה לשם שלי, הצליל נבדק בטלפון ולא נשמר. אחרי שקוראים לי, שירות הדיבור של הטלפון הופך את הקול לטקסט. הפרטים המלאים במסך הפרטיות.", "No. While I wait for my name, the sound is checked on the phone and not kept. After you call me, the phone's speech service turns your voice into text. The Privacy screen has the details.")
                "saving" -> done("את הצליל לא. השיחות הכתובות נשמרות בטלפון, ואפשר למחוק אותן. שאלות שהטלפון לא יודע לענות עליהן נשלחות ל-Gemini.", "Not the sound. Written chats are kept on the phone, and you can delete them. Questions the phone cannot answer are sent to Gemini.")
                "luck" -> listOf(LocalizedText("בהצלחה! אני בטוח שילך טוב.", "Good luck! I am sure it will go well."), LocalizedText("בהצלחה! לנשום עמוק ולהתחיל.", "Good luck! Take a deep breath and go for it.")).random().let { said -> ActionResult.Done(said) }
                "cold" -> done("אפשר לומר \"תדליק מזגן\" אם הוא מחובר, או לשאול אותי כמה מעלות בחוץ.", "You can say \"turn on the AC\" if it is connected, or ask me how cold it is outside.")
                "hot" -> done("כדאי לשתות מים. אפשר לומר \"תדליק מזגן\" אם הוא מחובר.", "Drink some water. You can say \"turn on the AC\" if it is connected.")
                "chat" -> done("בשמחה. איך עבר היום?", "Gladly. How was your day?")
                "friend" -> done("כן, אני בצד שלך.", "Yes, I am on your side.")
                "not_funny" -> done("לא כל בדיחה מצליחה. \"עוד אחת\" ואנסה שוב.", "Not every joke works. Say \"another one\" and I will try again.")
                "internet" -> done("לרוב הפקודות לא: שעונים, תזכורות, רשימות, חישובים והטלפון עצמו עובדים בלי אינטרנט. לחדשות, למזג אוויר ולשיחה חופשית צריך.", "Not for most commands: alarms, reminders, lists, sums and the phone itself work without internet. News, weather and free talk need it.")
                "back" -> done("טוב לשמוע. אני כאן.", "Good to hear. I am here.")
                "ok" -> done("סבבה.", "All right.")
                "happy" -> done("איזה כיף לשמוע!", "That is great to hear!")
                "sad" -> done("צר לי לשמוע. לפעמים עוזר לדבר עם מישהו קרוב. אני יכול גם לנגן מוזיקה או לספר בדיחה.", "I am sorry to hear that. Talking to someone close can help. I can also play music or tell a joke.")
                "sick" -> done("רפואה שלמה. אני לא רופא: אם זה חזק או לא עובר, כדאי לפנות לרופא. במקרה חירום בישראל מתקשרים 101.", "Get well soon. I am not a doctor: if it is strong or does not pass, see one. In an emergency in Israel, call 101.")
                "wrong" -> done("סליחה. אפשר לומר לי את זה במילים אחרות, ואנסה שוב.", "Sorry. Say it in other words and I will try again.")
                "sorry" -> done("הכול בסדר.", "No problem at all.")
                else -> ActionResult.NotUnderstood(LocalizedText("לא הבנתי.", "I did not understand."))
            }
        },
    )
}
