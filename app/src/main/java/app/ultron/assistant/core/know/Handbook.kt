package app.ultron.assistant.core.know

import app.ultron.assistant.core.action.LocalizedText
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Numbers that change slowly, from public tables. Every answer says how sure it is. */
object Handbook {
    private fun lines(file: String) = checkNotNull(javaClass.classLoader?.getResource(file)).readText().lines().filter { it.isNotBlank() && !it.startsWith("#") }
    private val people by lazy { lines("people.txt").single().split(',').associate { it.substringBefore(' ') to it.substringAfter(' ').toInt() } }

    private val areas by lazy { lines("areas.txt").single().split(',').associate { it.substringBefore(' ') to it.substringAfter(' ').toInt() } }

    /** "552,000", three digits at most, because lists differ a little. */
    fun area(country: Countries.Country): String? = areas[country.code]?.let { "%,d".format(java.util.Locale.ENGLISH, java.math.BigDecimal(it).round(java.math.MathContext(3, java.math.RoundingMode.HALF_UP)).toLong()) }

    /** Above 1 when [one] is bigger. Close numbers are no answer, because lists differ by a few percent. */
    fun areaRatio(one: Countries.Country, other: Countries.Country): Double? = areas[one.code]?.let { first -> areas[other.code]?.let { first.toDouble() / it } }
    fun peopleRatio(one: Countries.Country, other: Countries.Country): Double? = people[one.code]?.let { first -> people[other.code]?.let { first.toDouble() / it } }

    /** "1.45 billion", "10 million" or "393 thousand", rounded, in 2024. null when the table has no number. */
    fun people(country: Countries.Country): LocalizedText? = people[country.code]?.let { thousands ->
        fun round(value: Double, digits: Int) = java.math.BigDecimal(value).setScale(digits, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
        when {
            thousands >= 1_000_000 -> round(thousands / 1_000_000.0, 2).let { LocalizedText("$it מיליארד", "$it billion") }
            thousands >= 1_000 -> round(thousands / 1_000.0, if (thousands < 20_000) 1 else 0).let { LocalizedText("$it מיליון", "$it million") }
            else -> LocalizedText("$thousands אלף", "$thousands thousand")
        }
    }

    class Food(val name: LocalizedText, val grams: Double, val hundred: Int, val words: List<String>) { val calories get() = Math.round(grams * hundred / 100).toInt() }
    internal val foods by lazy {
        lines("foods.txt").map { line ->
            val part = line.split('|')
            Food(LocalizedText(part[0], part[1]), part[2].toDouble(), part[3].toInt(), (part[4] + "," + part[5]).split(','))
        }
    }

    private fun plain(said: String) = said.lowercase().trim(' ', '?', '.').removePrefix("an ").removePrefix("a ").removePrefix("the ").replace('׳', '\'').replace('’', '\'')
    /** Only an exact name: a number for another food would be wrong. */
    fun food(said: String): Food? = plain(said).let { name -> foods.find { name in it.words } }

    class Season(val name: LocalizedText, val month: Int, val day: Int)
    /** In the northern half of the world. The first day moves by a day or so between years. */
    private val SEASONS = mapOf(
        "spring" to Season(LocalizedText("האביב", "Spring"), 3, 20), "summer" to Season(LocalizedText("הקיץ", "Summer"), 6, 21),
        "autumn" to Season(LocalizedText("הסתיו", "Autumn"), 9, 23), "winter" to Season(LocalizedText("החורף", "Winter"), 12, 21),
    )

    /** The next beginning of a season, and the days until then. */
    fun season(name: String, today: LocalDate): Triple<Season, LocalDate, Long>? = SEASONS[name]?.let { season ->
        val next = LocalDate.of(today.year, season.month, season.day).let { if (it <= today) it.plusYears(1) else it }
        Triple(season, next, ChronoUnit.DAYS.between(today, next))
    }

    /** null when the shape needs another number, or has none. */
    fun area(shape: String, a: Double, b: Double?): Double? = when {
        a <= 0 || b != null && b <= 0 -> null
        shape == "circle" -> Math.PI * a * a
        shape == "square" -> a * a
        shape == "rectangle" -> b?.let { a * it }
        shape == "triangle" -> b?.let { a * it / 2 }
        else -> null
    }
}
