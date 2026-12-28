package app.ultron.assistant.core.info

import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.speech.Language
import java.net.URLEncoder
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt
import org.json.JSONObject

data class Place(val name: String, val latitude: Double, val longitude: Double)
data class DayWeather(val date: LocalDate, val code: Int, val low: Int, val high: Int, val rain: Int?)
data class Forecast(val measured: LocalDateTime, val degrees: Int, val feels: Int, val code: Int, val wind: Int, val days: List<DayWeather>)

/** Weather from Open-Meteo: free for non-commercial use, no key. The data is CC BY 4.0, so its name is always shown. */
class Weather @Inject constructor(private val cache: InfoCache) {
    suspend fun find(city: String, language: Language): Place? = cache.load(
        "https://geocoding-api.open-meteo.com/v1/search?name=${URLEncoder.encode(city, "UTF-8")}&count=1&language=${if (language == Language.HEBREW) "he" else "en"}&format=json", 60 * 24 * 30, ::readPlace,
    )?.value

    suspend fun forecast(place: Place): Fetched<Forecast>? = cache.load(
        // Two decimals are about a kilometre: enough for the weather, and it does not give away an address.
        String.format(Locale.US, "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f", place.latitude, place.longitude) +
            "&current=temperature_2m,apparent_temperature,weather_code,wind_speed_10m" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max&timezone=auto&forecast_days=7",
        20, ::readForecast,
    )

    companion object {
        const val SOURCE = "Open-Meteo.com"

        internal fun readPlace(bytes: ByteArray): Place? {
            val first = JSONObject(bytes.decodeToString()).optJSONArray("results")?.optJSONObject(0) ?: return null
            return Place(first.getString("name"), first.getDouble("latitude"), first.getDouble("longitude"))
        }

        internal fun readForecast(bytes: ByteArray): Forecast {
            val all = JSONObject(bytes.decodeToString())
            val now = all.getJSONObject("current")
            val daily = all.getJSONObject("daily")
            fun whole(name: String, i: Int) = daily.getJSONArray(name).getDouble(i).roundToInt()
            return Forecast(
                LocalDateTime.parse(now.getString("time")), now.getDouble("temperature_2m").roundToInt(), now.getDouble("apparent_temperature").roundToInt(),
                now.getInt("weather_code"), now.getDouble("wind_speed_10m").roundToInt(),
                List(daily.getJSONArray("time").length()) { i ->
                    val rain = daily.getJSONArray("precipitation_probability_max")
                    DayWeather(
                        LocalDate.parse(daily.getJSONArray("time").getString(i)), whole("weather_code", i), whole("temperature_2m_min", i), whole("temperature_2m_max", i),
                        if (rain.isNull(i)) null else rain.getDouble(i).roundToInt(),
                    )
                },
            )
        }

        /** The weather codes of the World Meteorological Organization that Open-Meteo uses. */
        fun describe(code: Int): LocalizedText = when (code) {
            0 -> LocalizedText("בהיר", "clear")
            1, 2 -> LocalizedText("מעונן חלקית", "partly cloudy")
            3 -> LocalizedText("מעונן", "cloudy")
            45, 48 -> LocalizedText("ערפל", "fog")
            in 51..57 -> LocalizedText("טפטוף", "drizzle")
            in 61..67 -> LocalizedText("גשם", "rain")
            in 71..77 -> LocalizedText("שלג", "snow")
            in 80..82 -> LocalizedText("ממטרים", "showers")
            85, 86 -> LocalizedText("ממטרי שלג", "snow showers")
            in 95..99 -> LocalizedText("סופות רעמים", "thunderstorms")
            else -> LocalizedText("לא ידוע", "unknown")
        }

        /** The names follow the Beaufort scale, in km/h. */
        fun wind(speed: Int): LocalizedText = when {
            speed < 6 -> LocalizedText("כמעט אין רוח עכשיו", "There is almost no wind now")
            speed < 20 -> LocalizedText("יש רוח קלה עכשיו", "There is a light wind now")
            speed < 39 -> LocalizedText("יש רוח בינונית עכשיו", "There is a moderate wind now")
            speed < 62 -> LocalizedText("יש רוח חזקה עכשיו", "There is a strong wind now")
            else -> LocalizedText("יש סערה עכשיו. עדיף להישאר בפנים", "It is stormy now. Better to stay inside")
        }.let { LocalizedText("${it.hebrew}, $speed קמ\"ש.", "${it.english}, $speed km/h.") }
    }
}
