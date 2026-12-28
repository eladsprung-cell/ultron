package app.ultron.assistant.core.command

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class DayInsideTest {
    private val engine = CommandEngine()
    private val now = LocalDateTime.of(2026, 12, 22, 10, 0)
    private fun read(said: String) = engine.parse(said, now).joinToString { "${it.id} ${it.arguments["time"]} ${it.arguments["text"] ?: ""}".trim() }

    /** All of these rang tonight, or had no time at all. */
    @Test fun `a day in the middle of the sentence counts`() {
        for ((said, wanted) in mapOf(
            "תזכיר לי שיש לי מחר רופא בשמונה" to "reminder_set 2026-12-23T08:00 שיש לי רופא",
            "שים תזכורת שיש לי מחר רופא בשמונה" to "reminder_set 2026-12-23T08:00 שיש לי רופא",
            "תשים לי תזכורת על מחר בשמונה שיש לי רופא" to "reminder_set 2026-12-23T08:00 שיש לי רופא",
            "תזכיר לי שביום ראשון יש לי טסט בעשר" to "reminder_set 2026-12-27T10:00 שיש לי טסט",
            "תזכיר לי שאני צריך מחר לקנות חלב" to "reminder_set 2026-12-23T09:00 שאני צריך לקנות חלב",
            "תזכיר לי לקנות מחר חלב" to "reminder_set 2026-12-23T09:00 לקנות חלב",
            "תזכיר לי לשלוח מחר בעשר את המייל" to "reminder_set 2026-12-23T10:00 לשלוח את המייל",
            "תזכיר לי להיות מחר בבית בחמש" to "reminder_set 2026-12-23T17:00 להיות בבית",
            "תזכיר לי ללכת מחר בחמש" to "reminder_set 2026-12-23T17:00 ללכת",
            "remind me that tomorrow i have a meeting at 10" to "reminder_set 2026-12-23T10:00 i have a meeting",
            "remind me i have a test on sunday" to "reminder_set 2026-12-27T09:00 i have a test",
        )) assertEquals(said, wanted, read(said))
    }

    @Test fun `what comes is said first, and then what to do about it`() {
        for ((said, wanted) in mapOf(
            "יש לי מחר רופא בשמונה תזכיר לי" to "reminder_set 2026-12-23T08:00 שיש לי רופא",
            "i have a doctor's appointment tomorrow at 8, remind me an hour before" to "reminder_set 2026-12-23T07:00 i have a doctor's appointment",
            "יש לי טיסה ביום ראשון בשש בבוקר תעיר אותי בשלוש" to "alarm_set 2026-12-27T03:00",
            "i have a flight on sunday at 6 am wake me up at 3" to "alarm_set 2026-12-27T03:00",
            "יש לי מבחן מחר תזכיר לי הערב" to "reminder_set 2026-12-22T19:00 שיש לי מבחן",
            "יש לי פגישה מחר בעשר תעיר אותי שעתיים לפני" to "alarm_set 2026-12-23T08:00",
        )) assertEquals(said, wanted, read(said))
        for (said in listOf("יש לי שאלה", "i have a question remind me later")) assertEquals(said, false, read(said).startsWith("reminder_set 2026"))
    }

    @Test fun `people do not talk like a manual`() {
        for ((said, wanted) in mapOf(
            "אולטרון בבקשה תוכל אולי להדליק לי את הפנס" to "flashlight_on", "תגיד אתה יכול לשים לי טיימר לעשר דקות" to "timer_start", "רגע לא תשים שעון לשבע וחצי" to "alarm_set",
            "can you maybe set an alarm for 7 please" to "alarm_set", "אני רוצה לדעת מה מזג האוויר" to "weather", "מה הולך עם מזג האוויר" to "weather", "אפשר לדעת מה השעה" to "current_time",
            "אם אתה יכול תדליק את האור בסלון" to "home_power", "היי מה קורה תעיר אותי בשבע" to "alarm_set", "שכחתי מה השעה" to "current_time", "תבדוק כמה סוללה יש לי" to "battery_status",
            "check the weather for tomorrow" to "weather", "תפסיק עם המוזיקה" to "music_pause", "די עם המוזיקה" to "music_pause", "בוא נשמע מוזיקה" to "music_play", "בוא נשים טיימר לחמש דקות" to "timer_start",
            "מה שלומך אולטרון" to "small_talk", "מה נשמע" to "small_talk",
        )) assertEquals(said, wanted, engine.parse(said, now).firstOrNull()?.id)
    }

    /** On a phone in Israel "weekdays" are from Sunday to Thursday, also in English. */
    @Test fun `the working week is the one of the country`() {
        fun days(said: String) = engine.parse(said, now).single().let { assertEquals(said, "alarm_set", it.id); it.arguments["days"].toString().split(",").map { day -> day.take(2) }.sorted().joinToString(" ") }
        val before = homeZone
        try {
            homeZone = { "Asia/Jerusalem" }
            for (said in listOf("wake me at 7 on weekdays", "wake me at 7 except on weekends", "תעיר אותי בשבע בימי חול", "שעון לשבע בימי ראשון עד חמישי", "wake me every day at 7 except on weekends")) assertEquals(said, "MO SU TH TU WE", days(said))
            homeZone = { "Europe/London" }
            for (said in listOf("wake me at 7 on weekdays", "wake me at 7 except on weekends")) assertEquals(said, "FR MO TH TU WE", days(said))
            assertEquals("FR MO SU TH TU WE", days("שעון לשבע בבוקר כל יום חוץ משבת"))
        } finally { homeZone = before }
    }

    @Test fun `two timers with one each, and a nap`() {
        for (said in listOf("שני טיימרים אחד לחמש ואחד לעשר דקות", "two timers one for 5 and one for 10 minutes")) assertEquals(said, listOf(300.0, 600.0), engine.parse(said, now).map { it.arguments["seconds"] })
        assertEquals(600.0, engine.parse("let me sleep 10 more minutes", now).single().arguments["seconds"])
        assertEquals("alarm_set", engine.parse("i'm going to take a nap wake me in 30 minutes", now).single().id)
    }

    /** It rang at nine, with "at 5" in its words. */
    @Test fun `an hour after the words belongs to the day before them`() {
        for ((said, wanted) in mapOf(
            "remind me tomorrow to call mom at 5" to "reminder_set 2026-12-23T17:00 call mom", "תזכיר לי מחר להתקשר לאמא בחמש" to "reminder_set 2026-12-23T17:00 להתקשר לאמא",
            "remind me on sunday to send the report at 10 am" to "reminder_set 2026-12-27T10:00 send the report", "תזכיר לי מחר לקנות חלב בסופר" to "reminder_set 2026-12-23T09:00 לקנות חלב בסופר",
            "can you remind me in like 10 minutes to check the oven" to "reminder_set 2026-12-22T10:10 check the oven",
            // Two things, each with an hour of its own. With one hour they stay one reminder.
            "remind me to call mom at 5 and to buy milk at 6" to "reminder_set 2026-12-22T17:00 call mom, reminder_set 2026-12-22T18:00 buy milk",
            "remind me tomorrow to call mom at 5 and to buy milk at 6" to "reminder_set 2026-12-23T17:00 call mom, reminder_set 2026-12-23T18:00 buy milk",
            "תזכיר לי להתקשר לאמא בחמש ולקנות חלב בשש" to "reminder_set 2026-12-22T17:00 להתקשר לאמא, reminder_set 2026-12-22T18:00 לקנות חלב",
            "תזכיר לי לקנות חלב ולהתקשר לאמא בחמש" to "reminder_set 2026-12-22T17:00 לקנות חלב ולהתקשר לאמא",
            "don't let me sleep past 8" to "alarm_set 2026-12-23T08:00", "אל תתן לי לישון אחרי שמונה" to "alarm_set 2026-12-23T08:00",
        )) assertEquals(said, wanted, read(said))
    }

    @Test fun `the flashlight for a while, and music with a volume`() {
        for (said in listOf("turn on the flashlight for 5 minutes", "תדליק פנס לחמש דקות")) assertEquals(said, 300.0, engine.parse(said, now).single().takeIf { it.id == "flashlight_on" }?.arguments?.get("seconds"))
        assertEquals("flashlight_on", engine.parse("turn on the flashlight for half an hour", now).single().id)
        assertEquals("home_power_minutes", engine.parse("turn on the boiler for half an hour", now).single().id)
        assertEquals(listOf("music_play", "volume_set"), engine.parse("play some music and turn the volume up to 50", now).map { it.id })
    }

    /** What the check of 2026-12-29 got wrong. */
    @Test fun `a room and its lamp, a singer without a song, and the battery until tonight`() {
        fun ids(said: String) = engine.parse(said, now).map { it.id }
        assertEquals(listOf("home_power"), ids("kitchen light on"))
        assertEquals(listOf("open_connection"), ids("turn bluetooth off"))
        for (said in listOf("play something by coldplay", "play some music by coldplay")) assertEquals(said, mapOf("query" to "coldplay"), engine.parse(said, now).single().arguments)
        assertEquals("yellow", engine.parse("play yellow by coldplay", now).single().arguments["query"])
        assertEquals(listOf("battery_status"), ids("מה המצב של הסוללה, תספיק לי עד הערב?"))
        assertEquals(listOf("brightness_up"), ids("המסך חשוך מדי, אני לא רואה כלום"))
    }
}
