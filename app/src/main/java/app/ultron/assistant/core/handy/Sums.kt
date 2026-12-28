package app.ultron.assistant.core.handy

import app.ultron.assistant.core.action.ActionCall
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.command.parseNumber
import java.math.BigDecimal
import java.math.MathContext
import kotlin.math.pow

/** Sums and units that are said in ordinary words. No internet and no AI, so the answer is exact. */
object Sums {
    private val WORDS = listOf(
        """divided by|חלקי|מחולק ב|÷""" to "/", """multiplied by|times|כפול|×""" to "*", """to the power of|בחזקת""" to "^", """squared|בריבוע""" to "^ 2", """cubed|בשלישית""" to "^ 3",
        """(?:the )?square root of|(?:השורש|שורש)(?: הריבועי| ריבועי)?(?: של)?|√""" to "√", """plus|ועוד|פלוס""" to "+", """minus|less|פחות|מינוס""" to "-",
    ).map { (words, sign) -> Regex("(?<![\\p{L}])(?:$words)(?![\\p{L}])" + if (sign == "*") "|(?<=\\d ?)x(?= ?\\d)" else "", RegexOption.IGNORE_CASE) to sign }
    private val ASK = Regex("""^\s*(?:what'?s|what is|how much is|how tall is|how long is|how heavy is|how far is|calculate|work out|כמה זה|כמה הם|כמה עושה|כמה יוצא|תחשב לי|תחשבי לי|תחשב|תחשבי|חשב|חשבי|מה זה|מה|מהו)\s+""", RegexOption.IGNORE_CASE)
    /** "5 feet 10 in cm". */
    private val FEET = Regex("""(?:convert |תמיר |תמירי )?([\d.]+|\p{L}+) (?:feet|foot|ft|רגל|פיט) (?:and |ו-?)?([\d.]+|\p{L}+)(?: inches| inch| in| אינץ'?)? (?:in|to|into|ב) ?(\p{L}[\p{L}"״'’]*)""", RegexOption.IGNORE_CASE)
    private val PART = Regex("""\s*([-+*/^()√]|[^-+*/^()√]+)""")

    /** The value of "15 times 7" or "(3 + 4) * 2". Null when it is not a sum. */
    fun value(text: String): Double? {
        var plain = text.trim().trimEnd('?', '=', '.', '!')
        // "200 plus 17 percent" is a price with the tax, not 217.
        PLUS_PERCENT.matchEntire(plain)?.destructured?.let { (base, percent) ->
            fun one(said: String) = parseNumber(said.lowercase().replace(",", "").trim().split(Regex("\\s+")))
            return (one(base) ?: return null) * (1 + (one(percent) ?: return null) / 100)
        }
        WORDS.forEach { (words, sign) -> plain = plain.replace(words, " $sign ") }
        // "ב-" and "10-" keep their hyphen only between numbers or brackets.
        val parts = PART.findAll(plain).map { it.groupValues[1].trim() }.filter { it.isNotEmpty() }.toList()
        if (parts.none { it in setOf("+", "-", "*", "/", "^", "√") }) return null
        var at = 0
        fun number(word: String): Double? = parseNumber(word.lowercase().split(Regex("\\s+")))
        fun sum(): Double? {
            fun factor(): Double? {
                val part = parts.getOrNull(at++) ?: return null
                val value = when (part) {
                    "-" -> factor()?.let { -it }
                    "√" -> factor()?.let { kotlin.math.sqrt(it) }
                    "(" -> sum().also { if (parts.getOrNull(at++) != ")") return null }
                    else -> number(part)
                } ?: return null
                if (parts.getOrNull(at) == "^") { at++; return value.pow(factor() ?: return null) }
                return value
            }
            fun product(): Double? {
                var value = factor() ?: return null
                while (parts.getOrNull(at) == "*" || parts.getOrNull(at) == "/") {
                    val sign = parts[at++]
                    val next = factor() ?: return null
                    value = if (sign == "*") value * next else value / next
                }
                return value
            }
            var value = product() ?: return null
            while (parts.getOrNull(at) == "+" || parts.getOrNull(at) == "-") {
                val sign = parts[at++]
                val next = product() ?: return null
                value = if (sign == "+") value + next else value - next
            }
            return value
        }
        return sum().takeIf { at == parts.size }
    }

    /** At most 10 digits, without the noise of computer fractions. */
    fun show(value: Double): String = when {
        value.isNaN() || value.isInfinite() -> "?"
        else -> BigDecimal(value).round(MathContext(10)).stripTrailingZeros().toPlainString()
    }

    /** Finds sums and unit questions in what was said, before the ordinary phrases. */
    fun parse(text: String): ActionCall? {
        val asked = ASK.find(text)
        val rest = if (asked != null) text.substring(asked.range.last + 1) else text
        val inWords = WORDS.any { it.first.containsMatchIn(rest) }
        if ((asked != null || inWords || TYPED.matches(rest.trim()) || BRACKETS.matches(rest.trim())) && value(rest) != null) return ActionCall("calculate", mapOf("expression" to rest.trim())).also { it.said = text }
        perOne(rest.trim().trimEnd('?', '.'), asked != null)?.let { return it.also { call -> call.said = text } }
        FEET.matchEntire(rest.trim().trimEnd('?', '.'))?.let { height ->
            val (feet, inches, to) = height.destructured
            val whole = (parseNumber(feet.lowercase().split(' ')) ?: return null) + (parseNumber(inches.lowercase().split(' ')) ?: return null) / 12
            if (Units.find(to)?.kind == UnitKind.LENGTH) return ActionCall("unit_convert", mapOf("amount" to whole, "from" to "feet", "to" to to)).also { it.said = text }
        }
        // "קילו וחצי בגרמים".
        AND_HALF.matchEntire(rest.trim().trimEnd('?', '.'))?.destructured?.let { (from, to) ->
            if (Units.find(from)?.kind == (Units.find(to)?.kind ?: return@let)) return ActionCall("unit_convert", mapOf("amount" to 1.5, "from" to from, "to" to to)).also { it.said = text }
        }
        // "כמה גרם זה קילו", "how many days is a week".
        IS_ONE.matchEntire(rest.trim().trimEnd('?', '.'))?.destructured?.let { (to, from) ->
            if (Units.find(from)?.kind == (Units.find(to)?.kind ?: return@let)) return ActionCall("unit_convert", mapOf("amount" to 1.0, "from" to from, "to" to to)).also { it.said = text }
        }
        ROMAN.matchEntire(text.trim())?.let { found -> if (app.ultron.assistant.core.know.WrittenNumbers.fromRoman(found.groupValues[1]) != null) return ActionCall("number_work", mapOf("what" to "roman", "numbers" to found.groupValues[1])).also { it.said = text } }
        val unit = CONVERT.matchEntire(rest.trim().trimEnd('?', '.')) ?: return null
        val amount = unit.groupValues[1].let { parseNumber(it.lowercase().split(' ')) } ?: return null
        val from = Units.find(unit.groupValues[2]); val to = Units.find(unit.groupValues[3])
        if (from == null || to == null || from.kind != to.kind) return null
        return ActionCall("unit_convert", mapOf("amount" to amount, "from" to unit.groupValues[2], "to" to unit.groupValues[3])).also { it.said = text }
    }

    /** "כמה דקות יש בשעה", "how many metres are there in 3 miles", and "a mile in km" after "how much is". */
    private fun perOne(said: String, asked: Boolean): ActionCall? {
        val found = IS_SO_MANY.matchEntire(said)?.takeIf { Units.find(it.groupValues[1]) != null } ?: IN_ONE.matchEntire(said)
        val (to, amount, from) = when {
            found != null -> found.groupValues.drop(1).let { (to, amount, from) -> Triple(to, amount, from) }
            asked -> ONE_IN.matchEntire(said)?.groupValues?.let { Triple(it[2], "", it[1]) } ?: return null
            else -> return null
        }
        val first = Units.find(from); val second = Units.find(to)
        if (first == null || second == null || first.kind != second.kind) return null
        return ActionCall("unit_convert", mapOf("amount" to (if (amount.isBlank()) 1.0 else parseNumber(amount.trim().lowercase().split(' ')) ?: return null), "from" to from, "to" to to))
    }
    /** "12 / 4", as it is typed. "12/4" without spaces is a date, and "050-1234567" a phone number. */
    private val TYPED = Regex("""[\d.,]+(?:(?: ?[+*×÷^] ?| [-/] )[\d.,]+)+ ?=?\??|(?:3[2-9]|[4-9]\d|\d{3,}) ?/ ?\d{1,6} ?=?\??""")
    /** "(5+3)*2". A phone number has brackets too, but nothing to add or multiply. */
    private val BRACKETS = Regex("""(?=.*\()(?=.*[+*×÷^])[\d.,()+*×÷^/ -]+=?\??""")
    /** "How many days is 72 hours", "כמה קילו זה 150 פאונד". */
    private val IS_SO_MANY = Regex("""(?:how many|כמה) ([\p{L}'"״׳ ]+?) (?:is|are|זה|הם|יש ב) ?(\d[\d.,]*) ([\p{L}'"״׳ ]+)""", RegexOption.IGNORE_CASE)
    private val IS_ONE = Regex("""(?:how many|כמה) ([\p{L}'"״׳ ]+?) (?:is|are|זה|הם) (?:an? |one )?([\p{L}'"״׳ ]+)""", RegexOption.IGNORE_CASE)
    /** Only capital letters, with an I, a V or an X: "what is XIV". */
    private val ROMAN = Regex("""(?:[Ww]hat(?:'s| is) |מה זה |כמה זה )?((?=[A-Z]*[IVX])[IVXLCDM]{2,})\??""")
    private val IN_ONE = Regex("""(?:how many|כמה) ([\p{L}'"״׳ ]+?)(?: are there| are| is| יש| נכנסים| נכנסות)? (?:in |ב-?)(?:an? |one )?(\d[\d.,]* )?([\p{L}'"״׳ ]+)""", RegexOption.IGNORE_CASE)
    private val ONE_IN = Regex("""(?:an? |one )?([\p{L}'"״׳ ]+?) (?:in |to |ב-?)([\p{L}'"״׳ ]+)""", RegexOption.IGNORE_CASE)

    private val PLUS_PERCENT = Regex("""(.+?) ?(?:\+|plus|ועוד|פלוס) ?(.+?) ?(?:%|percent|אחוז|אחוזים)""", RegexOption.IGNORE_CASE)
    private val AND_HALF = Regex("""([\p{L}'"״׳]+) וחצי ב-?([\p{L}'"״׳]+)""")
    private val CONVERT = Regex("""(?:convert |תמיר |תמירי |המר |המירי )?(\d[\d.,]*|[\p{L}]+) ([\p{L}/ '"״׳]+?) (?:in |into |to |ב-?|ל-?)([\p{L}/ '"״׳]+)""", RegexOption.IGNORE_CASE)
}

enum class UnitKind { LENGTH, WEIGHT, VOLUME, SPEED, AREA, TEMPERATURE, DATA, TIME }

/** [factor] is how many basic units are in one: metres, kilograms, litres, km/h, square metres, megabytes or seconds. */
class MeasureUnit(val kind: UnitKind, val factor: Double, val name: LocalizedText, val words: Set<String>)

object Units {
    private fun unit(kind: UnitKind, factor: Double, hebrew: String, english: String, vararg words: String) = MeasureUnit(kind, factor, LocalizedText(hebrew, english), (words.toList() + hebrew + english).toSet())
    private val all = listOf(
        unit(UnitKind.LENGTH, 0.001, "מילימטר", "millimetres", "mm", "millimeter", "millimeters", "millimetre", "מילימטרים", "ממ"),
        unit(UnitKind.LENGTH, 0.01, "סנטימטר", "centimetres", "cm", "centimeter", "centimeters", "centimetre", "סנטימטרים", "סמ", "סנטים"),
        unit(UnitKind.LENGTH, 1.0, "מטר", "metres", "m", "meter", "meters", "metre", "מטרים"),
        unit(UnitKind.LENGTH, 1000.0, "קילומטר", "kilometres", "km", "kilometer", "kilometers", "kilometre", "קילומטרים", "קמ"),
        unit(UnitKind.LENGTH, 0.0254, "אינץ'", "inches", "inch", "אינץ", "אינצים"),
        unit(UnitKind.LENGTH, 0.3048, "רגל", "feet", "foot", "ft", "רגליים", "פיט"),
        unit(UnitKind.LENGTH, 0.9144, "יארד", "yards", "yard", "יארדים"),
        unit(UnitKind.LENGTH, 1609.344, "מייל", "miles", "mile", "מיילים"),
        unit(UnitKind.WEIGHT, 0.001, "גרם", "grams", "g", "gram", "גרמים"),
        unit(UnitKind.WEIGHT, 1.0, "קילוגרם", "kilograms", "kg", "kilo", "kilos", "kilogram", "קילו", "קג"),
        unit(UnitKind.WEIGHT, 1000.0, "טון", "tonnes", "ton", "tons", "tonne", "טונות"),
        unit(UnitKind.WEIGHT, 0.45359237, "פאונד", "pounds", "pound", "lb", "lbs", "ליברות", "ליברה", "פאונדים"),
        unit(UnitKind.WEIGHT, 0.028349523125, "אונקיה", "ounces", "ounce", "oz", "אונקיות", "אונקייה"),
        unit(UnitKind.VOLUME, 0.001, "מיליליטר", "millilitres", "ml", "milliliter", "milliliters", "millilitre", "מל", "מיליליטרים"),
        unit(UnitKind.VOLUME, 1.0, "ליטר", "litres", "l", "liter", "liters", "litre", "ליטרים"),
        unit(UnitKind.VOLUME, 0.2365882365, "כוס אמריקאית", "US cups", "cup", "cups", "כוס", "כוסות"),
        unit(UnitKind.VOLUME, 0.01478676478, "כף", "tablespoons", "tablespoon", "tbsp", "כפות"),
        unit(UnitKind.VOLUME, 0.00492892159, "כפית", "teaspoons", "teaspoon", "tsp", "כפיות"),
        unit(UnitKind.VOLUME, 3.785411784, "גלון אמריקאי", "US gallons", "gallon", "gallons", "גלון", "גלונים"),
        unit(UnitKind.SPEED, 1.0, "קמ\"ש", "km/h", "kmh", "kilometers per hour", "kilometres per hour", "kph", "קמש", "קילומטר לשעה"),
        unit(UnitKind.SPEED, 1.609344, "מייל לשעה", "mph", "miles per hour", "מיילים לשעה"),
        unit(UnitKind.SPEED, 3.6, "מטר לשנייה", "m/s", "meters per second", "metres per second", "מטרים לשנייה"),
        unit(UnitKind.AREA, 1.0, "מטר רבוע", "square metres", "square meters", "square meter", "sqm", "מטרים רבועים", "מר"),
        unit(UnitKind.AREA, 1000.0, "דונם", "dunams", "dunam", "דונמים"),
        unit(UnitKind.AREA, 4046.8564224, "אקר", "acres", "acre", "אקרים"),
        unit(UnitKind.AREA, 10000.0, "הקטר", "hectares", "hectare", "הקטרים"),
        unit(UnitKind.AREA, 0.09290304, "רגל רבועה", "square feet", "square foot", "sqft", "רגליים רבועות"),
        unit(UnitKind.TEMPERATURE, 1.0, "מעלות צלזיוס", "degrees Celsius", "celsius", "c", "degrees celsius", "צלזיוס"),
        unit(UnitKind.TEMPERATURE, 0.0, "מעלות פרנהייט", "degrees Fahrenheit", "fahrenheit", "f", "degrees fahrenheit", "פרנהייט"),
        unit(UnitKind.DATA, 1.0, "מגה-בייט", "megabytes", "mb", "megabyte", "מגה", "מגהבייט"),
        unit(UnitKind.DATA, 1000.0, "גיגה-בייט", "gigabytes", "gb", "gigabyte", "גיגה", "גיגהבייט"),
        unit(UnitKind.DATA, 1_000_000.0, "טרה-בייט", "terabytes", "tb", "terabyte", "טרה", "טרהבייט"),
        unit(UnitKind.TIME, 1.0, "שניות", "seconds", "second", "sec", "שנייה", "שניה"),
        unit(UnitKind.TIME, 60.0, "דקות", "minutes", "minute", "min", "דקה"),
        unit(UnitKind.TIME, 3600.0, "שעות", "hours", "hour", "שעה"),
        unit(UnitKind.TIME, 86_400.0, "ימים", "days", "day", "יום", "יממה", "יממות"),
        unit(UnitKind.TIME, 604_800.0, "שבועות", "weeks", "week", "שבוע"),
    )
    private fun plain(word: String) = word.lowercase().replace(Regex("['’\"״׳-]"), "").trim()
    private val byWord = all.flatMap { unit -> unit.words.map { plain(it) to unit } }.toMap()
    fun find(word: String): MeasureUnit? = plain(word).let { byWord[it] ?: byWord[it.removePrefix("ה")] }

    fun convert(amount: Double, from: MeasureUnit, to: MeasureUnit): Double? = when {
        from.kind != to.kind -> null
        from.kind != UnitKind.TEMPERATURE -> amount * from.factor / to.factor
        from === to -> amount
        from.factor == 1.0 -> amount * 9 / 5 + 32
        else -> (amount - 32) * 5 / 9
    }
}
