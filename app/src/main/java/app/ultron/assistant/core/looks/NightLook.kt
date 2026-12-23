package app.ultron.assistant.core.looks

import app.ultron.assistant.core.handy.Dates
import app.ultron.assistant.core.handy.JewishDays
import app.ultron.assistant.core.handy.QuietTimes
import app.ultron.assistant.core.settings.UltronSettings
import java.time.LocalDateTime

/** Dim red on black for the hours of the night. */
object NightLook {
    /** The shape stays the user's own. Only the colors and the glow change, through the same rules that keep every look readable. */
    fun dim(theme: CoreTheme?) = (theme ?: CoreTheme()).copy(color = 0xA3211B, metal = 0x8A4A44, glow = 0.5f, particles = 0, states = emptyMap())

    fun now(settings: UltronSettings, time: LocalDateTime): Boolean {
        if (!settings.nightLook) return false
        if (settings.nightBySun) {
            // The user's city when it is known without internet, otherwise Jerusalem. The difference is a few minutes.
            val place = settings.city?.let(JewishDays::city) ?: JewishDays.JERUSALEM
            val (rise, set) = Dates.sun(time.toLocalDate(), place.latitude, place.longitude, place.zone) ?: return false
            return time.toLocalTime() < rise || time.toLocalTime() >= set
        }
        return if (settings.quietFrom == settings.quietTo) time.hour >= 22 || time.hour < 6 else QuietTimes.within(time.hour, settings.quietFrom, settings.quietTo)
    }
}
