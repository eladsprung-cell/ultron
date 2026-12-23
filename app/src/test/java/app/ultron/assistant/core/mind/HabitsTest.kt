package app.ultron.assistant.core.mind

import app.ultron.assistant.core.speech.Language
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HabitsTest {
    private val zone = ZoneId.systemDefault()
    private fun habit(vararg times: String, places: List<String> = times.map { "" }) =
        Habit(command = "open Spotify", times = times.joinToString(",") { LocalDateTime.parse(it).atZone(zone).toInstant().toEpochMilli().toString() }, places = places.joinToString("\n"))

    @Test fun `three days at about the same time is a habit`() {
        assertNull(Habits.pattern(habit("2026-12-20T08:00", "2026-12-21T08:10")))
        assertEquals(Pattern(LocalTime.of(8, 10)), Habits.pattern(habit("2026-12-20T08:00", "2026-12-21T08:10", "2026-12-22T08:20")))
        assertNull("the same morning three times", Habits.pattern(habit("2026-12-20T08:00", "2026-12-20T08:15", "2026-12-20T08:30")))
        assertNull(Habits.pattern(habit("2026-12-20T08:00", "2026-12-21T14:00", "2026-12-22T20:00")))
        assertEquals("around midnight", Pattern(LocalTime.of(0, 0)), Habits.pattern(habit("2026-12-19T23:50", "2026-12-21T00:00", "2026-12-22T00:10")))
    }

    @Test fun `or at the same place`() = assertEquals(Pattern(place = "Gym"), Habits.pattern(habit("2026-12-20T08:00", "2026-12-21T14:00", "2026-12-22T20:00", places = listOf("Gym", "Gym", "Gym"))))

    @Test fun `events the user tells about, in both languages`() {
        val now = LocalDateTime.of(2026, 12, 23, 12, 0) // Wednesday
        fun read(text: String) = Happenings.find(text)?.let { (word, rest) -> word.shown to Happenings.time(rest, now)?.time?.toLocalDate()?.dayOfMonth }
        for ((text, expected) in listOf(
            "I have a test tomorrow" to ("test" to 24), "i have a math test on Thursday at 10" to ("test" to 24), "remember the job interview on Sunday" to ("interview" to 27), "Tomorrow I have a game with Danny" to ("game" to 24),
            "יש לי מבחן מחר" to ("test" to 24), "מחר יש לי ראיון עבודה" to ("interview" to 24), "יש לי טיול ביום ראשון עם הכיתה" to ("trip" to 27), "תזכור שיש לי פגישה מחר בעשר" to ("meeting" to 24),
        )) assertEquals(text, expected, read(text))
        for (text in listOf("do I have a test tomorrow?", "I don't have a test tomorrow", "האם יש לי מבחן מחר", "אין לי מבחן מחר", "I had a test yesterday", "test the flashlight", "what is a wedding", "היה לי מבחן אתמול")) assertNull(text, read(text))
        assertEquals(null, read("I have a test")?.second)
    }
}
