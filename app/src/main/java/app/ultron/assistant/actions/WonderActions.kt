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
import app.ultron.assistant.core.command.parseNumber
import app.ultron.assistant.core.command.saidTime
import app.ultron.assistant.core.command.words
import app.ultron.assistant.core.handy.Dates
import app.ultron.assistant.core.handy.Sums
import app.ultron.assistant.core.know.Countries
import app.ultron.assistant.core.know.Fun
import app.ultron.assistant.core.know.WordPlay
import app.ultron.assistant.core.know.WrittenNumbers
import app.ultron.assistant.core.schedule.Now
import app.ultron.assistant.core.speech.Say
import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.roundToInt

/** Times, numbers, words and small games of luck. All of it is worked out on the phone. */
class WonderActions @Inject constructor(private val now: Now, private val treats: Fun) : ActionGroup {
    private fun moment(): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(now.millis()), ZoneId.systemDefault())
    private val unclearTime = ActionResult.NotUnderstood(LocalizedText("לא הבנתי את השעה.", "I did not understand the time."))
    private fun whole(value: Double): Long? = value.takeIf { it % 1.0 == 0.0 && abs(it) < 1e15 }?.toLong()

    override val actions: List<UltronAction> = listOf(
        action("time_from_now", "מה תהיה השעה בעוד זמן מה", "What time it will be after some time", number("seconds", "שניות", "Seconds from now")) {
            val seconds = it.number("seconds").toLong()
            if (seconds !in 1..86_400L * 365) return@action failed("זה רחוק מדי.", "That is too far.")
            val then = moment().plusSeconds(seconds); val days = ChronoUnit.DAYS.between(moment().toLocalDate(), then.toLocalDate())
            done("השעה תהיה ${Say.time(then)}" + when (days) { 0L -> "."; 1L -> ", מחר."; else -> ", ${Say.date(then.toLocalDate()).hebrew}." }, "It will be ${Say.time(then)}" + when (days) { 0L -> "."; 1L -> ", tomorrow."; else -> ", ${Say.date(then.toLocalDate()).english}." })
        },
        action("time_sum", "שעה ועוד זמן", "The time some hours or minutes before or after another time", text("time", "שעה", "The time to start from"), number("seconds", "שניות", "How much time"), flag("before", "לפני", "True for before it", required = false)) {
            val from = saidTime(it.text("time"), moment())?.time ?: return@action unclearTime
            val seconds = it.number("seconds").toLong(); if (seconds !in 1..86_400L) return@action failed("אני מחשב עד 24 שעות.", "I work out up to 24 hours.")
            val before = it.values["before"] == true; val then = if (before) from.minusSeconds(seconds) else from.plusSeconds(seconds)
            val day = ChronoUnit.DAYS.between(from.toLocalDate(), then.toLocalDate())
            done("${Say.time(then)}${if (day > 0) ", ביום שאחרי" else if (day < 0) ", ביום שלפני" else ""}.", "${Say.time(then)}${if (day > 0) ", the day after" else if (day < 0) ", the day before" else ""}.")
        },
        action("time_left", "כמה זמן עד", "How much time is left until a time or a date", text("date", "עד מתי", "A time or a date"), text("unit", "יחידה: days, weeks, months, hours, minutes", "days, weeks, months, hours or minutes", required = false)) {
            val then = saidTime(it.text("date"), moment()) ?: return@action unclearTime
            val target = if (then.onlyDay) then.time.toLocalDate().atStartOfDay() else then.time
            val minutes = ChronoUnit.MINUTES.between(moment().truncatedTo(ChronoUnit.MINUTES), target)
            val days = ChronoUnit.DAYS.between(moment().toLocalDate(), target.toLocalDate())
            if (minutes < 0 && days <= 0) return@action failed("זה כבר עבר.", "That has already passed.")
            when (it.textOrNull("unit")) {
                "weeks" -> { val more = days % 7; done("${count(days / 7, WEEKS).hebrew}" + (if (more > 0) " ו-${count(more, DAYS).hebrew}" else "") + ".", count(days / 7, WEEKS).english + (if (more > 0) " and ${count(more, DAYS).english}" else "") + ".") }
                "months" -> {
                    val today = moment().toLocalDate(); val months = ChronoUnit.MONTHS.between(today, target.toLocalDate()); val more = ChronoUnit.DAYS.between(today.plusMonths(months), target.toLocalDate())
                    if (months == 0L) count(days, DAYS).let { said -> done("${said.hebrew}.", "${said.english}.") }
                    else done("${count(months, MONTHS).hebrew}" + (if (more > 0) " ו-${count(more, DAYS).hebrew}" else "") + ".", count(months, MONTHS).english + (if (more > 0) " and ${count(more, DAYS).english}" else "") + ".")
                }
                "minutes" -> count(minutes, MINUTES).let { said -> done("${said.hebrew}.", "${said.english}.") }
                "hours" -> span(minutes, inDays = false).let { said -> done("${said.hebrew}.", "${said.english}.") }
                "days" -> count(days, DAYS).let { said -> done("${said.hebrew}.", "${said.english}.") }
                else -> (if (then.onlyDay) count(days, DAYS) else span(minutes)).let { said -> done("${said.hebrew}.", "${said.english}.") }
            }
        },
        action("time_between", "כמה זמן בין שתי שעות", "The time between two hours of a day", text("from", "משעה", "The first hour, such as 9 am"), text("to", "עד שעה", "The second hour")) {
            val minutes = Clock.between(it.text("from"), it.text("to")) ?: return@action unclearTime
            span(minutes.toLong()).let { said -> done("${said.hebrew}.", "${said.english}.") }
        },
        action("time_difference", "הפרש שעות בין מקומות", "The time difference between two cities or countries", text("from", "ממקום", "City or country"), text("to", "למקום", "City or country. The user's place when left out", required = false)) {
            val first = Dates.zone(it.text("from")) ?: return@action failed("אני לא מכיר את השעה ב${it.text("from")}.", "I do not know the time in ${it.text("from")}.")
            val second = it.textOrNull("to")?.let { place -> Dates.zone(place) ?: return@action failed("אני לא מכיר את השעה ב$place.", "I do not know the time in $place.") } ?: ZoneId.systemDefault()
            val instant = Instant.ofEpochMilli(now.millis())
            val minutes = (first.rules.getOffset(instant).totalSeconds - second.rules.getOffset(instant).totalSeconds) / 60
            if (minutes == 0) return@action done("אין הפרש. השעה זהה בשני המקומות.", "There is no difference. The time is the same in both places.")
            val said = span(abs(minutes).toLong()); val other = it.textOrNull("to")
            done("ב${it.text("from")} השעה ${if (minutes > 0) "מאוחרת" else "מוקדמת"} ב-${said.hebrew} ${if (other == null) "מהשעה כאן" else "מהשעה ב$other"}.", "${it.text("from")} is ${said.english} ${if (minutes > 0) "ahead of" else "behind"} ${other ?: "here"}.")
        },
        action("age_exact", "בן כמה לפי תאריך לידה", "Age in years and in days from a full date of birth", text("date", "תאריך לידה", "The date of birth, with its year")) {
            val born = saidTime(it.text("date"), moment())?.time?.toLocalDate() ?: return@action ActionResult.NotUnderstood(LocalizedText("לא הבנתי את התאריך.", "I did not understand the date."))
            val today = moment().toLocalDate()
            if (born >= today) return@action failed("צריך תאריך מלא, עם השנה.", "I need the whole date, with the year.")
            val years = ChronoUnit.YEARS.between(born, today); val days = ChronoUnit.DAYS.between(born, today)
            done("$years שנים, שהן $days ימים.", "$years years, which is $days days.")
        },
        action("date_part", "החודש, השנה או העונה", "The current month, year or season", text("what", "מה", "month, year or season")) {
            val today = moment().toLocalDate(); val month = Say.date(today)
            when (it.text("what")) {
                "month" -> done("החודש הוא ${month.hebrew.substringAfter(" ב")}.", "It is ${today.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)}.")
                "year" -> done("השנה היא ${today.year}.", "It is ${today.year}.")
                "season" -> season(today.monthValue).let { (hebrew, english) -> done("עכשיו $hebrew. בחצי הכדור הדרומי העונות הפוכות.", "It is $english. In the southern half of the world it is the opposite season.") }
                else -> ActionResult.NotUnderstood(LocalizedText("לא הבנתי.", "I did not understand."))
            }
        },
        action("average_of", "ממוצע", "The average of some numbers", text("numbers", "מספרים", "The numbers, with spaces or commas")) {
            val all = numbers(it.text("numbers"))
            if (all.size < 2) return@action ActionResult.NotUnderstood(LocalizedText("צריך לפחות שני מספרים.", "I need at least two numbers."))
            Sums.show(all.average()).let { said -> done("הממוצע הוא $said.", "The average is $said.") }
        },
        action("number_compare", "איזה מספר גדול יותר", "Tells which of two numbers is bigger. Fractions such as 3/4 work too", text("first", "מספר ראשון", "The first number"), text("second", "מספר שני", "The second number")) {
            fun value(text: String) = text.trim().trimEnd('?', '.').let { said -> Sums.value(said) ?: parseNumber(words(said)) }
            val first = value(it.text("first")); val second = value(it.text("second"))
            if (first == null || second == null) return@action ActionResult.NotUnderstood(LocalizedText("לא הבנתי את המספרים.", "I did not understand the numbers."))
            val (big, small) = maxOf(first, second) to minOf(first, second)
            if (big == small) done("הם שווים.", "They are equal.") else done("${Sums.show(big)} גדול מ-${Sums.show(small)}.", "${Sums.show(big)} is bigger than ${Sums.show(small)}.")
        },
        action("number_work", "עיגול, גדול וקטן, מחלק משותף ועוד", "Rounds a number, finds the highest or lowest of some numbers, their greatest common divisor or least common multiple, a sine, cosine, tangent or logarithm, a decimal as a fraction, the remainder of a division, all factors, whether it is a perfect square, or reads a Roman numeral",
            text("what", "מה", "One of: round, highest, lowest, gcd, lcm, sin, cos, tan, log, fraction, remainder, factors, square, roman, double, circumference (of a circle with that radius), perimeter (of a rectangle with those sides, or a square with that side)"), text("numbers", "מספרים", "The numbers, with spaces or commas, or the Roman numeral", required = false), number("number", "מספר", "The number, when there is only one", required = false)) {
            val unclear = ActionResult.NotUnderstood(LocalizedText("לא הבנתי את המספרים.", "I did not understand the numbers."))
            val said = it.textOrNull("numbers").orEmpty().trim().trimEnd('?', '.')
                .let { said -> if (it.text("what") == "remainder") said.replace(Regex("(?:divided by|by|חלקי|מחולק ב-?|/)"), " ") else if (it.text("what") == "perimeter") said.replace(Regex("(?<!\\p{L})(?:by|times|x|על|כפול)(?!\\p{L})"), " ") else said }
            if (it.text("what") == "roman") return@action WrittenNumbers.fromRoman(said)?.let { value -> done("$said = $value", "$said = $value") } ?: unclear
            val all = it.numberOrNull("number")?.let(::listOf) ?: if (said.isEmpty()) return@action unclear else numbers(said.replace(BETWEEN, " ")).ifEmpty { return@action unclear }
            val one = all[0]
            fun shown(value: Double) = Sums.show(value).let { text -> done("$text.", "$text.") }
            when (it.text("what")) {
                "round" -> shown(BigDecimal(one.toString()).setScale(0, RoundingMode.HALF_UP).toDouble())
                "highest" -> shown(all.max())
                "double" -> shown(one * 2)
                "circumference" -> if (one <= 0) unclear else shown(Math.round(one * 2 * Math.PI * 100) / 100.0)
                "perimeter" -> if (all.any { side -> side <= 0 } || all.size > 2) unclear else shown(2 * (one + all.last()))
                "lowest" -> shown(all.min())
                "gcd", "lcm" -> {
                    val whole = all.map { value -> whole(value)?.takeIf { v -> v in 1..1_000_000_000L } ?: return@action unclear }
                    if (whole.size < 2) return@action unclear
                    tailrec fun gcd(a: Long, b: Long): Long = if (b == 0L) a else gcd(b, a % b)
                    if (it.text("what") == "gcd") shown(whole.reduce(::gcd).toDouble())
                    else shown(whole.reduce { a, b -> (a / gcd(a, b)).let { part -> if (part > 1_000_000_000_000_000L / b) return@action failed("זה מספר גדול מדי.", "That number is too big.") else part * b } }.toDouble())
                }
                // A sine of 30 degrees is exactly a half, and not 0.49999.
                "sin" -> shown(neat(kotlin.math.sin(Math.toRadians(one))))
                "cos" -> shown(neat(kotlin.math.cos(Math.toRadians(one))))
                "tan" -> if ((one - 90) % 180 == 0.0) failed("לטנגנס של הזווית הזו אין ערך.", "The tangent of that angle has no value.") else shown(neat(kotlin.math.tan(Math.toRadians(one))))
                "log" -> if (one <= 0) failed("יש לוגריתם רק למספרים גדולים מאפס.", "Only numbers above zero have a logarithm.") else shown(neat(kotlin.math.log10(one)))
                "remainder" -> {
                    val whole = all.map { value -> whole(value) ?: return@action unclear }; if (whole.size != 2 || whole[1] == 0L) return@action unclear
                    (whole[0] % whole[1]).let { rest -> done("${whole[0] / whole[1]}, ונשאר $rest.", "${whole[0] / whole[1]}, with $rest left over.") }
                }
                "factors" -> {
                    val value = whole(one)?.takeIf { v -> v in 1..1_000_000L } ?: return@action failed("אני מפרק מספרים שלמים עד מיליון.", "I take apart whole numbers up to a million.")
                    (1..value).filter { v -> value % v == 0L }.joinToString(", ").let { said -> done("המחלקים של $value: $said.", "The factors of $value: $said.") }
                }
                "square" -> {
                    val value = whole(one)?.takeIf { v -> v in 0..1_000_000_000_000L } ?: return@action unclear; val root = Math.round(kotlin.math.sqrt(value.toDouble()))
                    if (root * root == value) done("כן, $root כפול $root.", "Yes, $root times $root.") else done("לא. השורש הוא בערך ${Sums.show(Math.round(kotlin.math.sqrt(value.toDouble()) * 100) / 100.0)}.", "No. The root is about ${Sums.show(Math.round(kotlin.math.sqrt(value.toDouble()) * 100) / 100.0)}.")
                }
                "fraction" -> {
                    val exact = BigDecimal(one.toString()).stripTrailingZeros()
                    if (exact.scale() !in 1..6) return@action unclear
                    val below = BigInteger.TEN.pow(exact.scale()); val above = exact.unscaledValue(); val shared = above.gcd(below)
                    done("${above / shared}/${below / shared}", "${above / shared}/${below / shared}")
                }
                else -> unclear
            }
        },
        action("prime_check", "האם המספר ראשוני", "Whether a number is a prime number", number("number", "מספר", "A whole number")) {
            val value = whole(it.number("number"))?.takeIf { one -> one in 0..1_000_000_000_000L } ?: return@action failed("אני בודק רק מספרים שלמים עד טריליון.", "I only check whole numbers up to a trillion.")
            val divisor = if (value < 2) null else generateSequence(2L) { one -> one + 1 }.takeWhile { one -> one * one <= value }.firstOrNull { one -> value % one == 0L }
            when {
                value < 2 -> done("לא. המספר הראשוני הקטן ביותר הוא 2.", "No. The smallest prime number is 2.")
                divisor == null -> done("כן, $value הוא מספר ראשוני.", "Yes, $value is a prime number.")
                else -> done("לא. $value הוא $divisor כפול ${value / divisor}.", "No. $value is $divisor times ${value / divisor}.")
            }
        },
        action("factorial_of", "עצרת של מספר", "The factorial of a number", number("number", "מספר", "A whole number up to 20")) {
            val value = whole(it.number("number"))?.takeIf { one -> one in 0..20 } ?: return@action failed("אני מחשב עצרת של מספרים שלמים עד 20.", "I work out factorials of whole numbers up to 20.")
            (1..value).fold(1L) { all, one -> all * one }.let { said -> done("$value עצרת הם $said.", "$value factorial is $said.") }
        },
        action("fraction_of", "חלק של מספר", "A half, third, quarter or another part of a number", number("parts", "לכמה חלקים", "2 for a half, 3 for a third, 4 for a quarter"), number("amount", "מספר", "The whole number"), number("times", "כמה חלקים", "3 for three quarters. 1 when left out", required = false)) {
            val parts = it.number("parts"); if (parts == 0.0) return@action failed("אי אפשר לחלק באפס.", "Nothing can be divided by zero.")
            Sums.show(it.number("amount") * (it.numberOrNull("times") ?: 1.0) / parts).let { said -> done("$said.", "$said.") }
        },
        action("percent_is", "כמה אחוז זה", "What percent one number is of another", number("part", "החלק", "The part"), number("whole", "השלם", "The whole")) {
            if (it.number("whole") == 0.0) return@action failed("אי אפשר לחלק באפס.", "Nothing can be divided by zero.")
            Sums.show(((it.number("part") / it.number("whole")) * 10_000).roundToInt() / 100.0).let { said -> done("$said אחוז.", "$said percent.") }
        },
        action("vat", "מע\"מ", "Adds the Israeli VAT to a price, or takes it out", number("amount", "סכום", "The price"), flag("remove", "להוריד מע\"מ", "true when the price already includes VAT")) {
            val amount = it.number("amount"); val remove = it.flag("remove")
            val result = Sums.show(((if (remove) amount / (1 + VAT / 100.0) else amount * (1 + VAT / 100.0)) * 100).let(Math::round) / 100.0)
            if (remove) done("לפני מע\"מ: $result. חישבתי לפי $VAT אחוז.", "Before VAT: $result. I used $VAT percent.") else done("עם מע\"מ: $result. חישבתי לפי $VAT אחוז.", "With VAT: $result. I used $VAT percent.")
        },
        action("word_play", "משחק עם מילה", "The gematria of a Hebrew word, Morse code, a word backwards, or how many letters it has", text("text", "מילה", "The word or words"), text("what", "מה", "gematria, morse, backwards or count")) {
            val said = it.text("text").trim().trim('?')
            when (it.text("what")) {
                "gematria" -> WordPlay.gematria(said)?.let { sum -> done("$said בגימטריה: $sum.", "$said in gematria: $sum.") } ?: failed("גימטריה עובדת על אותיות בעברית.", "Gematria works on Hebrew letters.")
                "morse" -> WordPlay.morse(said)?.let { signs -> ActionResult.Done(LocalizedText("$said במורס: $signs", "$said in Morse code: $signs")) } ?: failed("יש שם סימן שאין לו קוד מורס.", "Something there has no Morse code.")
                "backwards" -> said.reversed().let { turned -> done("$turned.", "$turned.") }
                "count" -> said.count(Char::isLetter).let { count -> done("$count אותיות.", if (count == 1) "1 letter." else "$count letters.") }
                else -> ActionResult.NotUnderstood(LocalizedText("לא הבנתי.", "I did not understand."))
            }
        },
        action("opposite_of", "ההפך של מילה", "The opposite of a common word", text("word", "מילה", "The word")) {
            val found = WordPlay.opposites(it.text("word"))
            if (found.isEmpty()) ActionResult.NotUnderstood(LocalizedText("אני לא מכיר את ההפך של ${it.text("word")}.", "I do not know the opposite of ${it.text("word")}."))
            else done("${found.joinToString(" או ")}.", "${found.joinToString(" or ")}.")
        },
        action("animal_sound", "קול של חיה", "Says the sound of an animal", text("animal", "חיה", "The animal. Any animal when left out", required = false)) {
            val wanted = it.textOrNull("animal")
            if (wanted == null) WordPlay.anySound().let { (english, sound, hebrew, hebrewSound) -> ActionResult.Done(LocalizedText("$hebrew: $hebrewSound", "${english.replaceFirstChar(Char::uppercase)}: $sound")) }
            else WordPlay.sound(wanted)?.let { (english, hebrew) -> ActionResult.Done(LocalizedText(hebrew, english)) } ?: ActionResult.NotUnderstood(LocalizedText("אני לא מכיר את הקול הזה.", "I do not know that sound."))
        },
        action("fun_pick", "משהו אקראי", "A proverb, a tongue twister, a question to think about, an idea for food or for something to do, a name for a pet, a challenge, a fortune cookie, a short workout, a friendly tease, a random word, or a yes or no", text("what", "מה", "proverb, twister, rather, ask, meal, todo, pet, dare, fortune, workout, tease, word or magic")) {
            treats.pick(it.text("what"))?.let { said -> ActionResult.Done(said) } ?: ActionResult.NotUnderstood(LocalizedText("לא הבנתי.", "I did not understand."))
        },
        action("color_pick", "צבע אקראי", "Picks a color") { COLORS.random().let { (hebrew, english) -> done("$hebrew.", "$english.") } },
        action("team_split", "חלוקה לקבוצות", "Splits people into teams by luck", text("names", "שמות", "The names, with commas or spaces"), number("teams", "כמה קבוצות", "How many teams, 2 when left out", required = false)) {
            val names = GameActions.names(it.text("names")).let { all -> if (all.size < 3) it.text("names").split(Regex("[\\s,]+")).map { one -> one.trim() }.filter { one -> one.isNotEmpty() && one != "and" }.mapIndexed { i, one -> if (i > 0 && one.length > 2 && one.startsWith("ו-")) one.drop(2) else one } else all }
            val teams = it.numberOrNull("teams")?.toInt() ?: 2
            if (teams !in 2..10 || names.size < teams) return@action ActionResult.NotUnderstood(LocalizedText("צריך לפחות שם אחד לכל קבוצה.", "I need at least one name for each team."))
            val mixed = names.shuffled().withIndex().groupBy({ one -> one.index % teams }, { one -> one.value }).values
            ActionResult.Done(LocalizedText(mixed.mapIndexed { i, one -> "קבוצה ${i + 1}: ${one.joinToString(", ")}." }.joinToString(" "), mixed.mapIndexed { i, one -> "Team ${i + 1}: ${one.joinToString(", ")}." }.joinToString(" ")))
        },
        action("country_list", "מדינות ביבשת", "How many countries are in a continent, all of them, or one by luck", text("continent", "יבשת", "The continent. The whole world when left out", required = false), text("how", "איך", "count, list or one")) {
            val place = it.textOrNull("continent"); val code = place?.let { said -> Countries.continentCode(said) ?: return@action ActionResult.NotUnderstood(LocalizedText("אני לא מכיר את היבשת $said.", "I do not know the continent $said.")) }
            val found = Countries.all.filter { one -> code == null || one.continent == code }
            when (it.text("how")) {
                "one" -> found.random().name.let { name -> done("${name.hebrew}.", "${name.english}.") }
                "list" -> if (code == null) ActionResult.NotUnderstood(LocalizedText("זו רשימה ארוכה מדי.", "That list is too long.")) else ActionResult.Done(LocalizedText(found.map { one -> one.name.hebrew }.sorted().joinToString(", ") + ".", found.map { one -> one.name.english }.sorted().joinToString(", ") + "."))
                else -> if (code == null) done("193 מדינות חברות באו\"ם.", "193 countries are members of the United Nations.") else done("ברשימה שלי יש ${found.size}. המספר תלוי באיך סופרים מדינות שנמצאות בשתי יבשות.", "My list has ${found.size}. It depends on how you count countries that are on two continents.")
            }
        },
        action("count_aloud", "ספירה בקול", "Counts aloud up to a number, or down from it", number("number", "מספר", "Up to 50"), flag("down", "לאחור", "true to count down")) {
            val most = whole(it.number("number"))?.toInt() ?: 0
            if (most !in 1..50) return@action failed("אני סופר עד 50.", "I count up to 50.")
            (if (it.flag("down")) most downTo 1 else 1..most).joinToString(", ").let { said -> done("$said.", "$said.") }
        },
        action("alphabet_say", "אמירת האלף בית", "Says the letters of the Hebrew or the English alphabet", text("language", "שפה", "he or en")) {
            val letters = if (it.text("language") == "he") "אבגדהוזחטיכלמנסעפצקרשת" else "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
            letters.toList().joinToString(", ").let { said -> done("$said.", "$said.") }
        },
    )

    internal companion object {
        /** Since 1 January 2025. The answer always says it, so that a change is noticed. */
        const val VAT = 18
        private val MONTHS = Triple("חודש", "חודשים", "month"); private val WEEKS = Triple("שבוע", "שבועות", "week"); private val DAYS = Triple("יום", "ימים", "day"); private val MINUTES = Triple("דקה", "דקות", "minute"); private val HOURS = Triple("שעה", "שעות", "hour")
        private val COLORS = listOf("אדום" to "Red", "כחול" to "Blue", "ירוק" to "Green", "צהוב" to "Yellow", "כתום" to "Orange", "סגול" to "Purple", "ורוד" to "Pink", "שחור" to "Black", "לבן" to "White", "טורקיז" to "Turquoise", "כסוף" to "Silver", "זהוב" to "Gold", "חום" to "Brown", "בורדו" to "Burgundy")

        fun count(amount: Long, unit: Triple<String, String, String>) = LocalizedText(
            when { amount == 1L -> unit.first + if (unit.first == "יום" || unit.first == "שבוע") " אחד" else " אחת"; amount == 2L && unit.first == "יום" -> "יומיים"; amount == 2L && unit.first == "שבוע" -> "שבועיים"; amount == 2L && unit.first == "שעה" -> "שעתיים"; else -> "$amount ${unit.second}" },
            if (amount == 1L) "1 ${unit.third}" else "$amount ${unit.third}s",
        )

        fun span(minutes: Long, inDays: Boolean = true): LocalizedText {
            val days = if (inDays) minutes / 1_440 else 0; val hours = (minutes - days * 1_440) / 60; val rest = minutes % 60
            val parts = listOf(days to DAYS, hours to HOURS, rest to MINUTES).filter { it.first > 0 }.map { (amount, unit) -> count(amount, unit) }.ifEmpty { listOf(count(0, MINUTES)) }
            fun join(all: List<String>, and: String) = if (all.size == 1) all[0] else all.dropLast(1).joinToString(", ") + and + all.last()
            return LocalizedText(join(parts.map { it.hebrew }, " ו").replace(Regex(" ו(?=\\d)"), " ו-"), join(parts.map { it.english }, " and "))
        }

        fun season(month: Int) = when (month) { 12, 1, 2 -> "חורף" to "winter"; in 3..5 -> "אביב" to "spring"; in 6..8 -> "קיץ" to "summer"; else -> "סתיו" to "autumn" }

        /** "5, 7 and 9", "5 7 ו-9". Empty when something in it is no number. */
        /** "5 ל-9", "5 or 9", "5 to 9". */
        private val BETWEEN = Regex("""(?<!\p{L})(?:ל-?(?=\d)|(?:or|to|או|לבין)(?!\p{L}))""", RegexOption.IGNORE_CASE)
        private fun neat(value: Double) = Math.round(value * 1e10) / 1e10
        fun numbers(said: String): List<Double> = said.replace(Regex("""[,;]\s|\band\b|(?<!\p{L})ו-?(?=\s*\d)"""), " ").trim().split(Regex("\\s+")).map { parseNumber(listOf(it.lowercase().removePrefix("ו"))) ?: parseNumber(listOf(it.lowercase())) ?: return emptyList() }
    }

    /** Hours without a date, such as "9 am" and "17:30". */
    internal object Clock {
        private val TIME = Regex("""(\d{1,2})(?:[:.](\d{2}))?\s*(am|a\.m|pm|p\.m|בבוקר|בצהריים|אחר הצהריים|בערב|בלילה)?""", RegexOption.IGNORE_CASE)
        private fun read(said: String): Pair<Int, Boolean>? {
            val text = said.trim().lowercase().removePrefix("at ").removePrefix("השעה ").trim('.', '?', ' ', '-')
            when (text) { "noon", "midday", "צהריים" -> return 720 to true; "midnight", "חצות" -> return 0 to true }
            val split = words(text).takeIf { !text.first().isDigit() }
            val part = split?.lastOrNull()?.takeIf { it in setOf("am", "pm", "בבוקר", "בערב", "בצהריים", "בלילה") }
            val digits = if (split == null) text else (parseNumber(if (part == null) split else split.dropLast(1))?.toInt() ?: return null).toString() + (part?.let { " $it" } ?: "")
            val (hourText, minuteText, half) = (TIME.matchEntire(digits) ?: return null).destructured
            var hour = hourText.toInt(); val minute = minuteText.toIntOrNull() ?: 0
            if (hour > 24 || minute > 59 || half.isNotEmpty() && hour > 12 && half.first() in "ap") return null
            when {
                half.startsWith("a") || half == "בבוקר" -> if (hour == 12) hour = 0
                half.startsWith("p") || half.startsWith("אחר") || half == "בערב" || half == "בצהריים" -> if (hour < 12 && !(half == "בצהריים" && hour == 11)) hour += 12
                half == "בלילה" -> if (hour == 12) hour = 0 else if (hour in 7..11) hour += 12
            }
            return hour % 24 * 60 + minute to (half.isNotEmpty() || hour > 12 || hour == 0)
        }
        /** Minutes from the first to the second. "From 9 to 5" ends in the afternoon. */
        fun between(from: String, to: String): Int? {
            if (from.isBlank() || to.isBlank()) return null
            val (start, _) = read(from) ?: return null; val (end, sure) = read(to) ?: return null
            val gap = end - start
            return if (gap > 0) gap else if (!sure && gap + 720 > 0) gap + 720 else gap + 1_440
        }
    }
}
