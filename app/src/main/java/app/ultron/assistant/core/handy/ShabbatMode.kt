package app.ultron.assistant.core.handy

import android.content.Context
import androidx.core.content.edit
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.info.InfoTexts
import app.ultron.assistant.core.info.PlaceFinder
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.schedule.Now
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Language
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** From candle lighting to the end of Shabbat or a holiday, Ultron does not start talking. Alarms are not touched. */
@Singleton
class ShabbatMode @Inject constructor(
    @ApplicationContext context: Context, private val settings: SettingsStore, private val places: PlaceFinder, private val info: dagger.Lazy<InfoTexts>, private val device: DeviceState, private val now: Now,
) {
    private val file = context.getSharedPreferences("shabbat", Context.MODE_PRIVATE)

    /** [guessed] is true when nothing is known, and Jerusalem is used. */
    class Found(val place: SkyPlace, val guessed: Boolean)

    /** Where to count for: the city that was named, else here, else the city from Settings, else Jerusalem. Null for an unknown city. */
    suspend fun place(city: String? = null): Found? {
        if (city != null) return (JewishDays.city(city) ?: info.get().place(city, Language.of(city) ?: Language.ENGLISH)?.let { sky(it.name.ifEmpty { city }, it.latitude, it.longitude, Dates.zone(city)) })?.let { Found(it, false) }
        if (device.isGranted(AppPermission.LOCATION)) places.here()?.let { here ->
            // On Shabbat itself the phone may not find itself, so the last place is kept. Rounded, about a kilometre.
            val latitude = Math.round(here.latitude * 100) / 100.0; val longitude = Math.round(here.longitude * 100) / 100.0
            file.edit { putString("place", "$latitude,$longitude") }
            return Found(sky("", latitude, longitude, null), false)
        }
        return Found(last() ?: JewishDays.JERUSALEM, last() == null)
    }

    private suspend fun last(): SkyPlace? = settings.current().city?.let(JewishDays::city)
        ?: file.getString("place", null)?.takeIf { device.isGranted(AppPermission.LOCATION) }?.split(',')?.map { it.toDouble() }?.let { sky("", it[0], it[1], null) }

    private fun sky(name: String, latitude: Double, longitude: Double, zone: ZoneId?) = SkyPlace(LocalizedText(name, name), latitude, longitude, zone ?: ZoneId.systemDefault())

    fun time(place: SkyPlace): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(now.millis()), place.zone)

    /** The rest that is now or comes next, when the mode is on, in the phone's own time zone. It does not wait for the GPS. */
    suspend fun next(): RestTime? {
        if (!settings.current().shabbatMode) return null
        val place = last() ?: JewishDays.JERUSALEM
        fun here(at: LocalDateTime) = at.atZone(place.zone).withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime()
        return JewishDays.rest(time(place), place)?.let { it.copy(candles = here(it.candles), end = here(it.end)) }
    }
    suspend fun active(): Boolean = next()?.let { it.candles <= LocalDateTime.ofInstant(Instant.ofEpochMilli(now.millis()), ZoneId.systemDefault()) } == true
}
