package app.ultron.assistant.core.routine

import app.ultron.assistant.core.command.CommandEngine
import app.ultron.assistant.core.messages.ChatApp
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IfThenTest {
    private val now = LocalDateTime.of(2026, 12, 23, 14, 0)
    private val engine = CommandEngine()
    private fun read(text: String, all: Boolean = true) = IfThenParser.read(text, now, all) { engine.parse(it, now).isNotEmpty() }

    @Test fun `reads who, when and the exact words, in both languages`() {
        for ((text, rule) in listOf(
            "If Dani calls while I'm driving, tell him I'll call back" to SaidRule(WhenKind.CALL, "Dani", driving = true, text = "I'll call back"),
            "אם דני מתקשר כשאני נוהג, תגיד לו שאחזור אליו" to SaidRule(WhenKind.CALL, "דני", driving = true, text = "אחזור אליך"),
            "if mom calls text her that I'm in class" to SaidRule(WhenKind.CALL, "mom", text = "I'm in class"),
            "אם אמא מתקשרת תשלח לה שאני בשיעור" to SaidRule(WhenKind.CALL, "אמא", text = "אני בשיעור"),
            "whenever Dana Levi texts me, reply that I'm busy" to SaidRule(WhenKind.MESSAGE, "Dana Levi", text = "I'm busy", once = false),
            "כל פעם שדנה כותבת לי תענה שאני עסוק" to SaidRule(WhenKind.MESSAGE, "דנה", text = "אני עסוק", once = false),
            "if I get a message from Dani, tell Dana that he wrote" to SaidRule(WhenKind.MESSAGE, "Dani", to = "Dana", text = "He wrote"),
            "until tomorrow, if Dani calls, let him know I'm asleep" to SaidRule(WhenKind.CALL, "Dani", text = "I'm asleep", until = LocalDateTime.of(2026, 12, 24, 23, 59)),
            "for the next 3 hours, if Dani calls, tell him I'm at work" to SaidRule(WhenKind.CALL, "Dani", text = "I'm at work", until = now.plusHours(3)),
            "when I start driving tell mom by sms that I left" to SaidRule(WhenKind.DRIVING, to = "mom", app = ChatApp.SMS, text = "I left"),
            "when I get home, tell Dana I arrived" to SaidRule(WhenKind.OTHER, trigger = Trigger(TriggerKind.ARRIVE, name = "home"), to = "Dana", text = "I arrived"),
            "at 17:00 tell Dana that I'm leaving" to SaidRule(WhenKind.TIME, time = LocalDateTime.of(2026, 12, 23, 17, 0), to = "Dana", text = "I'm leaving"),
            "מחר ב-9 תכתוב לדנה שאני יוצא" to SaidRule(WhenKind.TIME, time = LocalDateTime.of(2026, 12, 24, 9, 0), to = "דנה", text = "אני יוצא"),
            "if Dani calls turn on the flashlight" to SaidRule(WhenKind.CALL, "Dani", command = "turn on the flashlight"),
            "אם דני מתקשר תדליק את הפנס" to SaidRule(WhenKind.CALL, "דני", command = "תדליק את הפנס"),
        )) assertEquals(text, rule, read(text))
    }

    @Test fun `what is no such rule stays what it was`() {
        for (text in listOf("if someone calls, tell them I'm busy", "אם מישהו מתקשר תגיד לו שאני עסוק", "when I get home, tell him I arrived", "when is the next bus", "when the battery is at 20 percent tell me to charge", "tell Dana I'm late", "תגיד לדנה שאני מאחר", "if I was rich what would I do", "אם היה לי כסף", "when I get home turn on the wifi", "remind me at 5 to tell Dana"))
            assertNull(text, read(text))
        assertNull("a place is a routine while this is off", read("when I get home, tell Dana I arrived", all = false))
        assertEquals("routine_create", engine.parse("when I get home, turn on the flashlight", now).single().id)
        assertEquals("if_then_create", engine.parse("If Dani calls while I'm driving, tell him I'll call back", now).single().id)
        for (text in listOf("cancel my rules", "תבטל את הכללים")) assertEquals(text, "if_then_cancel", engine.parse(text, now).single().id)
        for (text in listOf("what rules do i have", "אילו כללים יש")) assertEquals(text, "if_then_list", engine.parse(text, now).single().id)
    }
}
