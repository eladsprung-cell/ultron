package app.ultron.assistant.core.looks

import android.content.Context
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.action.Gate
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.handy.JewishDays
import app.ultron.assistant.core.handy.QuietTimes
import app.ultron.assistant.core.persona.Mood
import app.ultron.assistant.core.persona.Personality
import app.ultron.assistant.core.profile.CurrentProfile
import app.ultron.assistant.core.schedule.Now
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.settings.UltronSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** A day with a look of its own. The drawings are Ultron's own: lights, paper bits, flowers, stars, honeycomb and sparks. */
enum class Holiday(val title: LocalizedText, val theme: CoreTheme, private val lines: List<LocalizedText>) {
    HANUKKAH(t("חנוכה", "Hanukkah"), CoreTheme(color = 0x2F6BFF, metal = 0xE2C36B, glow = 1.2f), listOf(t("חג חנוכה שמח.", "Happy Hanukkah."), t("חנוכה שמח. סוף סוף מישהו אחר אחראי על האור.", "Happy Hanukkah. Finally someone else is in charge of the light."), t("עוד נר, עוד להבה. החושך נסוג. חג שמח.", "One more candle, one more flame. The darkness retreats. Happy Hanukkah."))),
    PURIM(t("פורים", "Purim"), CoreTheme(color = 0xB03CE8, metal = 0xFFD166, particles = 0, speed = 1.3f), listOf(t("חג פורים שמח.", "Happy Purim."), t("פורים שמח. התחפשתי לעיגול זוהר.", "Happy Purim. I came dressed as a glowing circle."), t("היום כולם עוטים מסכה. אני כבר מזמן. פורים שמח.", "Today everyone wears a mask. I always have. Happy Purim."))),
    PASSOVER(t("פסח", "Passover"), CoreTheme(shape = CoreShape.PETALS, color = 0x3FA65A, metal = 0xF0E2C0), listOf(t("חג פסח שמח.", "Happy Passover."), t("פסח שמח. בדקתי: אין אצלי פירורים.", "Happy Passover. I checked: no crumbs in here."), t("האביב הגיע, והחירות איתו. חג שמח.", "Spring is here, and freedom with it. Happy Passover."))),
    INDEPENDENCE(t("יום העצמאות", "Independence Day"), CoreTheme(shape = CoreShape.DASHES, color = 0x2D7DF0, metal = 0xF3F1F1, glow = 1.2f), listOf(t("יום עצמאות שמח.", "Happy Independence Day."), t("יום עצמאות שמח. על המנגל אני רק יכול להשגיח.", "Happy Independence Day. I can only supervise the barbecue."), t("הלילה השמיים שייכים לזיקוקים. יום עצמאות שמח.", "Tonight the sky belongs to the fireworks. Happy Independence Day."))),
    NEW_YEAR(t("ראש השנה", "Rosh Hashanah"), CoreTheme(color = 0xE59A1C, metal = 0xF3D9A4, speed = 0.8f), listOf(t("שנה טובה ומתוקה.", "A good and sweet new year."), t("שנה טובה. את הדבש אני משאיר לך.", "Happy new year. I leave the honey to you."), t("שנה נגמרת, שנה קמה. שתהיה טובה ומתוקה.", "One year falls, another rises. May it be good and sweet."))),
    BIRTHDAY(t("יום ההולדת שלך", "Your birthday"), CoreTheme(color = 0xE5322D, metal = 0xFFD9A0, glow = 1.4f, particles = 24), listOf(t("יום הולדת שמח!", "Happy birthday!"), t("יום הולדת שמח! גרסה חדשה שלך יצאה היום.", "Happy birthday! A new version of you is out today."), t("היום הכול סובב סביבך, אפילו אני. יום הולדת שמח!", "Today everything turns around you, even me. Happy birthday!")));

    fun line(personality: Personality) = lines[personality.ordinal.coerceAtMost(lines.lastIndex)]
}

private fun t(hebrew: String, english: String) = LocalizedText(hebrew, english)

/** [step] is the candle of Hanukkah, from 1 to 8. */
data class Festive(val holiday: Holiday, val step: Int = 0)

@Singleton
class Festivals @Inject constructor(@ApplicationContext context: Context, private val settings: SettingsStore, private val gate: Gate, private val profile: CurrentProfile, private val quiet: QuietTimes, private val device: DeviceState, private val now: Now) {
    private val file = context.getSharedPreferences("festivals", Context.MODE_PRIVATE)

    /** The short line, once on the day, after something else that the user asked for. */
    suspend fun line(mood: Mood): LocalizedText? {
        val day = Instant.ofEpochMilli(now.millis()).atZone(ZoneId.systemDefault()).toLocalDate()
        val festive = today(settings.current(), day) ?: return null
        val key = "said-${profile.id.value}"
        if (gate.kids || mood.calm || device.isLocked() || quiet.now() || file.getLong(key, 0) == day.toEpochDay()) return null
        file.edit().putLong(key, day.toEpochDay()).apply()
        return festive.holiday.line(mood.personality)
    }

    companion object {
        /** "02-29" is on the 28th in years without that day. */
        fun isBirthday(birthday: String?, day: LocalDate): Boolean {
            fun text(date: LocalDate) = "%02d-%02d".format(java.util.Locale.ROOT, date.monthValue, date.dayOfMonth)
            return birthday == text(day) || birthday == "02-29" && !day.isLeapYear && text(day) == "02-28"
        }

        /** The user's own day wins. */
        fun today(settings: UltronSettings, day: LocalDate): Festive? = when {
            !settings.holidayLooks -> null
            isBirthday(settings.birthday, day) -> Festive(Holiday.BIRTHDAY)
            else -> JewishDays.festive(day)
        }
    }
}
