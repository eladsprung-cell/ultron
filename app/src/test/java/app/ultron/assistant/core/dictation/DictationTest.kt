package app.ultron.assistant.core.dictation

import org.junit.Assert.assertEquals
import org.junit.Test

class DictationTest {
    private fun say(vararg parts: String, before: String = ""): String {
        val dictated = DictatedText()
        parts.forEach { part -> DictationParser.parse(part).forEach { dictated.apply(it, before) } }
        return dictated.text
    }

    @Test fun `a mark is punctuation at a pause`() {
        assertEquals("נתראה מחר.", say("נתראה מחר", "נקודה"))
        assertEquals("נתראה מחר.", say("נתראה מחר נקודה"))
        assertEquals("שלום, מה שלומך?", say("שלום", "פסיק", "מה שלומך סימן שאלה"))
        assertEquals("See you tomorrow!", say("see you tomorrow", "exclamation mark"))
        assertEquals("I am coming. Wait", say("I am coming full stop", "wait"))
        assertEquals("ראשון\nשני", say("ראשון שורה חדשה", "שני"))
    }

    @Test fun `the same words inside a sentence are text`() {
        listOf(
            "יש לי נקודה חשובה", "יש לי נקודה", "זאת נקודה טובה", "נקודה חשובה", "עוד נקודה", "הפסיק נעלם", "תשים שם סימן שאלה גדול", "בלי סימן קריאה",
            "שורה חדשה של מוצרים", "תמחק מילה מהמסמך שלי", "ביטול העסקה", "סיימתי לאכול", "מחק הכל מהמחשב",
            "This was a long period", "The period ended", "Put a question mark there", "Without a comma", "A new line of products", "Delete all my emails",
            "I am done with work", "Undo the change in the file", "Tell him to send it", "תגיד לו שישלח",
        ).forEach { assertEquals(it, say(it)) }
    }

    @Test fun `a short pause inside one result also counts`() {
        val edits = DictationParser.parse("יש לי שאלה נקודה מה השעה", setOf(3, 4))
        assertEquals(listOf(Edit.Say("יש לי שאלה"), Edit.Mark('.'), Edit.Say("מה השעה")), edits)
        // The same words without pauses.
        assertEquals(1, DictationParser.parse("יש לי שאלה נקודה מה השעה").size)
        val finder = PauseFinder()
        finder.heard("יש לי", 0)
        finder.heard("יש לי שאלה", 200)
        finder.heard("יש לי שאלה נקודה", 1_500)
        finder.heard("יש לי שאלה נקודה מה", 2_700)
        finder.heard("יש לי שאלה נקודה מה השעה", 2_900)
        assertEquals(setOf(3, 4), finder.take())
    }

    @Test fun `deleting and undo touch only this dictation`() {
        assertEquals("אני בדרך", say("אני בדרך הביתה", "מחק מילה", before = "היי"  ).trim())
        assertEquals("One.", say("one", "period", "two three", "delete sentence"))
        assertEquals("One.", say("one", "period", "two three", "period", "delete the last sentence"))
        assertEquals("", say("one two", "delete all", before = "Old text."))
        assertEquals("One two", say("one two", "delete all", "undo"))
        assertEquals("ראשון שני", say("ראשון", "שני", "שלישי", "תבטלי"))
        assertEquals("", say("undo", "delete word", "מחק הכל", before = "Old text"))
    }

    @Test fun `Hebrew and English mix`() {
        assertEquals("תשלח לי את ה-link ב-WhatsApp.", say("תשלח לי את ה-link ב-WhatsApp", "period"))
        assertEquals(" ואז meeting", say("ואז meeting", before = "קודם"))
    }

    @Test fun `spaces and capitals fit the text before the cursor`() {
        assertEquals(" and more", say("and more", before = "Some"))
        assertEquals(" And more", say("and more", before = "Some."))
        assertEquals("and more", say("and more", before = "Some "))
        assertEquals("one two", DictatedText().apply { apply(Edit.Say("one"), "a ") }.with("two", "a "))
    }

    @Test fun `send and done`() {
        assertEquals(listOf(Edit.Say("אני בדרך"), Edit.Send), DictationParser.parse("אני בדרך אולטרון תשלח"))
        assertEquals(listOf(Edit.Send), DictationParser.parse("Ultron, send!"))
        assertEquals(listOf(Edit.Send), DictationParser.parse("אולטרון תשלחי"))
        assertEquals(listOf(Edit.Done), DictationParser.parse("סיימתי"))
        assertEquals(listOf(Edit.Done), DictationParser.parse("I'm done."))
        assertEquals(listOf(Edit.Say("send")), DictationParser.parse("send"))
    }

    @Test fun `one mark replaces the automatic one`() {
        assertEquals("מה שלומך?", say("מה שלומך.", "סימן שאלה"))
    }
}
