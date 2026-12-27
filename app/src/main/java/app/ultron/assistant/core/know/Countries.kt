package app.ultron.assistant.core.know

import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.speech.Language
import java.util.Currency
import java.util.Locale

/** Capitals, currencies, languages and dialing codes, from countries.txt. The names of all of them come from Android. */
object Countries {
    class Country(val code: String, val capital: LocalizedText, val continent: String, val currency: String, val dialing: String, val languages: List<String>) {
        val name = named { Locale.Builder().setRegion(code).build().getDisplayCountry(it) }
    }

    private fun named(read: (Locale) -> String) = LocalizedText(read(Language.HEBREW.locale), read(Language.ENGLISH.locale))

    val all: List<Country> by lazy {
        checkNotNull(javaClass.classLoader?.getResource("countries.txt")).readText().lines().filter { it.isNotBlank() && !it.startsWith("#") }.map { line ->
            val (code, english, hebrew, continent, currency) = line.split('|')
            val (dialing, languages) = line.split('|').drop(5)
            Country(code, LocalizedText(hebrew, english), continent, currency, dialing, languages.split(',').filter(String::isNotEmpty))
        }
    }

    /** What people say, when it is not Android's name. */
    private val ALSO = mapOf(
        "US" to "usa,us,america,united states of america,the states,ארהב,ארצות הברית,אמריקה", "GB" to "uk,england,britain,great britain,אנגליה,בריטניה,הממלכה המאוחדת", "NL" to "holland,netherlands,הולנד",
        "KR" to "korea,south korea,קוריאה,דרום קוריאה,קוריאה הדרומית", "KP" to "north korea,צפון קוריאה,קוריאה הצפונית", "CZ" to "czech republic,czechia,צכיה", "AE" to "uae,emirates,united arab emirates,האמירויות,איחוד האמירויות,איחוד האמירויות הערביות",
        "TR" to "turkey,turkiye,טורקיה,תורכיה", "CI" to "ivory coast,חוף השנהב", "MM" to "myanmar,burma,מיאנמר,בורמה", "CD" to "congo,dr congo,קונגו", "MK" to "macedonia,מקדוניה", "VA" to "vatican,ותיקן,הוותיקן",
        "BA" to "bosnia,בוסניה", "CV" to "cape verde,כף ורדה", "TL" to "east timor,מזרח טימור", "HK" to "hong kong", "AT" to "אוסטריה", "AU" to "אוסטרליה", "NZ" to "ניו זילנד", "CN" to "סין,סין העממית", "RU" to "russia,רוסיה", "JO" to "ירדן", "SA" to "ערב הסעודית,סעודיה",
    )

    private fun plain(name: String) = name.lowercase().replace(Regex("""["'’‘״׳.?!]"""), "").replace('-', ' ').replace(Regex("""^the |^מדינת """), "").replace(Regex("\\s+"), " ").trim()
    private val byName by lazy { all.flatMap { one -> (listOf(one.name.hebrew, one.name.english) + ALSO[one.code].orEmpty().split(',')).filter(String::isNotEmpty).map { plain(it) to one } }.toMap() }
    private val byCapital by lazy { all.flatMap { one -> listOf(one.capital.hebrew, one.capital.english).map { bare(it) to one } }.toMap() }
    private fun bare(city: String) = java.text.Normalizer.normalize(plain(city), java.text.Normalizer.Form.NFD).replace(Regex("[\\u0300-\\u036f]"), "").removeSuffix(" dc").removeSuffix(" די סי").replace(",", "")

    /** Only an exact name. A name that is only similar is left for whoever can be asked. */
    fun find(name: String): Country? = plain(name).let { byName[it] ?: byName[it.removePrefix("ה")] }
    fun ofCapital(city: String): Country? = byCapital[bare(city)]

    fun currency(country: Country): LocalizedText = Currency.getInstance(country.currency).let { money -> named { money.getDisplayName(it) } }
    fun languages(country: Country): LocalizedText? = country.languages.takeIf { it.isNotEmpty() }?.map { code -> named { Locale.forLanguageTag(code).getDisplayLanguage(it) } }
        ?.let { found -> LocalizedText(found.joinToString(", ") { it.hebrew }, found.joinToString(", ") { it.english }) }
    fun continent(country: Country): LocalizedText = when (country.continent) {
        "EU" -> LocalizedText("אירופה", "Europe"); "AS" -> LocalizedText("אסיה", "Asia"); "AF" -> LocalizedText("אפריקה", "Africa")
        "NA" -> LocalizedText("אמריקה הצפונית", "North America"); "SA" -> LocalizedText("אמריקה הדרומית", "South America"); else -> LocalizedText("אוקיאניה", "Oceania")
    }

    fun continentCode(said: String): String? = when (plain(said)) {
        "europe", "אירופה" -> "EU"; "asia", "אסיה" -> "AS"; "africa", "אפריקה" -> "AF"; "north america", "אמריקה הצפונית", "צפון אמריקה" -> "NA"
        "south america", "אמריקה הדרומית", "דרום אמריקה" -> "SA"; "oceania", "אוקיאניה" -> "OC"; else -> null
    }

    /** The flag as a picture character, made of the two letters of the country. */
    fun flag(country: Country): String = country.code.map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("")

    /** Where one word would be only half of the answer. */
    fun capitalNote(country: Country): LocalizedText? = when (country.code) {
        "ZA" -> LocalizedText("שם הממשלה. הפרלמנט בקייפטאון, ובית המשפט העליון לערעורים בבלומפונטיין.", "The government sits there. Parliament is in Cape Town, and the Supreme Court of Appeal in Bloemfontein.")
        "NL" -> LocalizedText("הממשלה יושבת בהאג.", "The government sits in The Hague.")
        "BO" -> LocalizedText("הממשלה יושבת בלה פאס.", "The government sits in La Paz.")
        "LK" -> LocalizedText("העיר הגדולה היא קולומבו.", "The largest city is Colombo.")
        else -> null
    }
}
