package app.ultron.assistant.core.handy

import app.ultron.assistant.core.command.CommandEngine
import org.junit.Assert.assertEquals
import org.junit.Test

class ShabbatPhrasesTest {
    @Test fun `questions are understood`() {
        val engine = CommandEngine()
        mapOf(
            "מתי נכנסת שבת?" to "shabbat_times", "When does Shabbat start?" to "shabbat_times", "מתי צאת השבת בחיפה" to "shabbat_times", "havdalah time" to null, "Is tomorrow a holiday?" to "jewish_day",
            "האם מחר חג?" to "jewish_day", "מחר יש חג?" to "jewish_day", "מתי ראש חודש" to "rosh_chodesh", "מתי נגמר הצום" to "fast_times", "when does the fast end" to "fast_times", "מה התאריך העברי היום" to "hebrew_date",
            "מתי החג הבא" to "jewish_holiday", "תפעיל מצב שבת" to "shabbat_mode", "turn off shabbat mode" to "shabbat_mode",
        ).forEach { (text, id) -> if (id != null) assertEquals(text, id, engine.parse(text).singleOrNull()?.id) }
    }
}
