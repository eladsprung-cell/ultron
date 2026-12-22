package app.ultron.assistant.core.info

import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import javax.inject.Inject
import org.json.JSONArray
import org.json.JSONObject

/** Shekels for one unit of each currency. */
data class RateTable(val shekels: Map<String, Double>, val source: String, val published: LocalDate) {
    /** How many [to] one [from] is worth, or null for a currency that is not in the table. */
    fun rate(from: String, to: String): Double? {
        fun value(code: String) = if (code == "ILS") 1.0 else shekels[code]
        return (value(from) ?: return null) / (value(to) ?: return null)
    }
}

/** The representative rates of the Bank of Israel. If it does not answer, Frankfurter, which collects the rates of central banks. */
class Rates @Inject constructor(private val cache: InfoCache) {
    suspend fun load(): Fetched<RateTable>? {
        val bank = cache.load(BANK, 60, ::readBank)
        if (bank != null && !bank.old) return bank
        return cache.load(FRANKFURTER, 60, ::readFrankfurter)?.takeIf { bank == null || !it.old } ?: bank
    }

    companion object {
        const val BANK = "https://boi.org.il/PublicApi/GetExchangeRates"
        const val FRANKFURTER = "https://api.frankfurter.dev/v2/rates?base=ILS&quotes=USD,EUR,GBP,JPY,CHF,CAD,AUD"

        private fun JSONArray.objects() = List(length()) { getJSONObject(it) }

        internal fun readBank(bytes: ByteArray): RateTable {
            val rows = JSONObject(bytes.decodeToString()).getJSONArray("exchangeRates").objects()
            // Some currencies are given for 10 or 100 units.
            val table = rows.associate { it.getString("key") to it.getDouble("currentExchangeRate") / it.optDouble("unit", 1.0) }
            check(table.getValue("USD") > 0)
            val time = rows.first { it.getString("key") == "USD" }.getString("lastUpdate")
            return RateTable(table, "Bank of Israel", OffsetDateTime.parse(time).atZoneSameInstant(ZoneId.of("Asia/Jerusalem")).toLocalDate())
        }

        internal fun readFrankfurter(bytes: ByteArray): RateTable {
            val rows = JSONArray(bytes.decodeToString()).objects()
            check(rows.all { it.getString("base") == "ILS" })
            return RateTable(
                rows.associate { it.getString("quote") to 1 / it.getDouble("rate") }.also { check("USD" in it) },
                "Frankfurter", rows.maxOf { LocalDate.parse(it.getString("date")) },
            )
        }

        private val NAMES = mapOf(
            "USD" to "usd|dollar|dollars|us dollar|us dollars|buck|bucks|\$|דולר|דולרים|הדולר|דולר אמריקאי",
            "EUR" to "eur|euro|euros|€|יורו|אירו|היורו|האירו",
            "ILS" to "ils|nis|shekel|shekels|₪|שקל|שקלים|השקל|שח|שקל חדש",
            "GBP" to "gbp|pound|pounds|british pounds|£|ליש\"ט|לישט|פאונד|לירה שטרלינג|פאונדים",
            "JPY" to "jpy|yen|ין|ין יפני", "CHF" to "chf|swiss franc|swiss francs|פרנק|פרנק שוויצרי",
            "CAD" to "cad|canadian dollar|canadian dollars|דולר קנדי", "AUD" to "aud|australian dollar|australian dollars|דולר אוסטרלי",
        ).mapValues { it.value.split('|').toSet() }

        fun code(said: String): String? = said.trim().lowercase().let { word -> NAMES.entries.find { (code, names) -> word == code.lowercase() || word in names || word.removePrefix("ל") in names || word.removePrefix("ב") in names }?.key }
    }
}
