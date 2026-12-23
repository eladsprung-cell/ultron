package app.ultron.assistant.core.look

import java.math.BigDecimal
import java.math.RoundingMode

data class BillLine(val name: String, val amount: BigDecimal)

/** A bill. Every sum is made here and never by the AI. */
data class Bill(val lines: List<BillLine>, val total: BigDecimal?, val currency: String) {
    val sum: BigDecimal get() = lines.fold(BigDecimal.ZERO) { all, line -> all + line.amount }.setScale(2)
    /** What is written at the bottom, or the sum when nothing is. */
    val toPay: BigDecimal get() = total ?: sum
    /** False when a line was read wrong or left out. The user has to know. */
    val addsUp get() = total == null || lines.isEmpty() || sum.compareTo(total) == 0

    /** Nobody loses a cent: the first ones pay one more when it does not divide evenly. */
    fun split(people: Int, tipPercent: BigDecimal = BigDecimal.ZERO): List<BigDecimal> {
        require(people > 0)
        val cents = withTip(tipPercent).movePointRight(2).longValueExact()
        return List(people) { i -> BigDecimal.valueOf(cents / people + if (i < cents % people) 1 else 0, 2) }
    }

    fun withTip(percent: BigDecimal): BigDecimal = (toPay + toPay * percent / BigDecimal(100)).setScale(2, RoundingMode.HALF_UP)

    companion object {
        private const val AMOUNT = """(\d{1,3}(?:,\d{3})+(?:\.\d{1,2})?|\d+(?:[.,]\d{1,2})?)"""
        private val LINE = Regex("""^(.*\p{L}.*?)[\s.:]*(?:[₪$€£]|NIS|ILS)?\s?$AMOUNT\s?(?:[₪$€£]|NIS|ILS)?$""", RegexOption.IGNORE_CASE)
        private val TOTAL = Regex("""\b(?:grand total|total|amount due|balance due|to pay)\b|סה["״']{0,2}כ|סך הכל|לתשלום""", RegexOption.IGNORE_CASE)
        private val NOT_A_DISH = Regex("""\b(?:sub ?total|vat|tax|cash|change|card|visa|mastercard|table|date|time|invoice|receipt|order|tel|phone|guests?|incl)\b|מע["״']?מ|מזומן|עודף|אשראי|שולחן|תאריך|חשבונית|טלפון|סועדים|ביניים""", RegexOption.IGNORE_CASE)

        /** Null when the text does not look like a bill. */
        fun read(text: String): Bill? {
            var total: BigDecimal? = null
            val lines = mutableListOf<BillLine>()
            text.lines().map { it.trim() }.filter { it.length < 200 }.forEach { line ->
                val found = LINE.find(line) ?: return@forEach
                val amount = number(found.groupValues[2]) ?: return@forEach
                val name = found.groupValues[1].trim(' ', '.', ':', '-')
                when {
                    NOT_A_DISH.containsMatchIn(name) -> Unit
                    TOTAL.containsMatchIn(name) -> total = maxOf(total ?: amount, amount)
                    else -> lines += BillLine(name, amount)
                }
            }
            if (lines.size < 2 && total == null || lines.isEmpty() && total == null) return null
            return Bill(lines, total, currency(text))
        }

        /** The answer of the AI: "name|amount" for each line, and "TOTAL|amount". */
        fun fromAnswer(answer: String): Bill? {
            var total: BigDecimal? = null
            val lines = mutableListOf<BillLine>()
            answer.lines().forEach { line ->
                val parts = line.trim().trimStart('-', '*', ' ').split('|').map(String::trim)
                val amount = parts.takeIf { it.size == 2 }?.let { number(it[1].filter { c -> c.isDigit() || c in ".," }) } ?: return@forEach
                if (parts[0].equals("TOTAL", true)) total = amount else lines += BillLine(parts[0], amount)
            }
            return if (lines.isEmpty() && total == null) null else Bill(lines, total, currency(answer))
        }

        private fun currency(text: String) = Regex("[₪$€£]").find(text)?.value ?: if (Regex("""NIS|ILS|ש["״']?ח""").containsMatchIn(text)) "₪" else ""

        /** "1,234.50" and "12,50" are both written on bills. */
        private fun number(text: String): BigDecimal? {
            val plain = if (Regex("""\d+,\d{1,2}""").matches(text)) text.replace(',', '.') else text.replace(",", "")
            return plain.toBigDecimalOrNull()?.setScale(2, RoundingMode.HALF_UP)
        }
    }
}
