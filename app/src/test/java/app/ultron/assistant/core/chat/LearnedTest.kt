package app.ultron.assistant.core.chat

import app.ultron.assistant.core.action.ActionCall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LearnedTest {
    private val light = ActionCall("flashlight_on")

    @Test fun `the second time is enough, and it survives being saved`() {
        val once = Learned.add(emptyList(), "It's pitch black in here!", light)
        assertNull(Learned.find(once, "it's pitch black in here"))
        val twice = Learned.read(Learned.write(Learned.add(once, "it's pitch black in here", light)))
        assertEquals("flashlight_on", Learned.find(twice, "It's pitch black in here.")?.id)
        assertNull(Learned.find(twice, "it's pitch black in there"))
        assertTrue(Learned.forget(twice, "it's pitch black in here").isEmpty())
        assertTrue(Learned.read("broken").isEmpty())
    }

    @Test fun `another meaning starts again`() {
        val level = { to: Number -> ActionCall("volume_set", mapOf("percent" to to)) }
        val all = listOf(level(30), level(50)).fold(emptyList<Learned.Wording>()) { old, call -> Learned.add(old, "make it cosy tonight", call) }
        assertNull(Learned.find(all, "make it cosy tonight"))
        assertEquals("volume_set", Learned.find(Learned.add(Learned.read(Learned.write(all)), "make it cosy tonight", level(50.0)), "make it cosy tonight")?.id)
    }

    @Test fun `only small things with words that mean the same every time`() {
        fun may(text: String, id: String = "flashlight_on", needsYes: Boolean = false, vararg with: Pair<String, Any>) = Learned.mayLearn(text, ActionCall(id, mapOf(*with)), needsYes)
        for (good in listOf("it's pitch black in here", "אני לא רואה כלום פה", "תעשה פה אווירה")) assertTrue(good, may(good))
        for (bad in listOf("do it again", "and in the kitchen", "וגם במטבח", "ok do that", "תדליק אותו", "yes please", "lights", "my pin is 4821")) assertFalse(bad, may(bad))
        for (id in listOf("message_send", "call_contact", "reminder_set", "alarm_set", "memory_remember", "screen_tap", "app_task", "home_unlock", "clipboard_read")) assertFalse(id, may("let me see the thing", id))
        assertFalse(may("what is it like on sunday", "weather", false, "day" to "2026-12-27"))
        assertFalse(may("open the front door", "open_app", true))
    }

    @Test fun `being told that it was wrong`() {
        for (yes in listOf("That's not what I meant", "wrong", "לא לזה התכוונתי", "טעית.")) assertTrue(yes, Learned.isWrong(yes))
        for (no in listOf("wrong number", "what is wrong with my phone", "לא נכון לעשות את זה")) assertFalse(no, Learned.isWrong(no))
    }
}
