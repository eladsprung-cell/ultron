package app.ultron.assistant.core.persona

import app.ultron.assistant.core.action.ActionCall
import app.ultron.assistant.core.chat.FollowUps
import app.ultron.assistant.core.command.CommandEngine
import app.ultron.assistant.core.speech.Language
import java.time.LocalDateTime
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonaTest {
    private val now = LocalDateTime.of(2026, 12, 22, 10, 0)
    private val engine = CommandEngine()
    private fun ids(said: String) = engine.parse(said, now).map { it.id }
    private fun one(said: String) = engine.parse(said, now).let { it.singleOrNull() ?: error("$said -> $it") }

    @Test fun `the facts stay word for word in every personality`() {
        val texts = PersonaTexts(Random(1))
        for (who in Personality.entries) for (strong in listOf(false, true)) for (language in Language.entries) {
            val all = (1..60).map { texts.done("timer_start", "Timer set for 5 minutes.", language, Mood(who, strong)) }
            assertTrue(all.all { "Timer set for 5 minutes." in it })
            assertTrue("$who repeats itself", all.toSet().size >= 3)
            if (who != Personality.SERIOUS) assertTrue(all.zipWithNext().all { (a, b) -> a != b })
        }
    }

    @Test fun `curses only with strong language, and never when calm`() {
        for (who in Personality.entries) PersonaTexts.all(who, strong = false).forEach { assertFalse(it, Curses.has(it)) }
        for (who in Personality.entries) {
            assertTrue(PersonaTexts.all(who, strong = true).any(Curses::has))
            for (language in Language.entries) assertTrue((1..30).any { Curses.has(PersonaTexts().done("timer_start", "Done.", language, Mood(who, strong = true))) })
        }
        for (language in Language.entries) repeat(30) { assertTrue(PersonaTexts().curse(language).isNotBlank()) }
        assertEquals("fun_pick", one("תקלל אותי").id)
        assertEquals("tease", one("curse me").arguments["what"])
        val calm = Mood(Personality.VILLAIN, strong = true, calm = true)
        repeat(20) { assertEquals("Done.", PersonaTexts().done("timer_start", "Done.", Language.ENGLISH, calm)) }
        assertFalse("villain" in manner(calm))
        assertTrue("1201" in manner(calm))
    }

    @Test fun `a curse belongs to what was said`() {
        val strong = Mood(Personality.SARCASTIC, strong = true)
        // The user was asked how it is going, and heard "There you go, dumbass".
        val told = (1..200).map { PersonaTexts().done("small_talk", "All systems are running. How about you?", Language.ENGLISH, strong, "how") }.toSet()
        assertTrue(told.any(Curses::has)); assertTrue(told.none { "There you go" in it || "do that yourself" in it }); assertTrue(told.all { it.endsWith("How about you?") })
        for (action in listOf("current_time", "timer_status", "music_status", "small_talk", "joke_tell")) repeat(60) { assertEquals("Plain.", PersonaTexts().done(action, "Plain.", Language.ENGLISH, strong, "age")) }
        repeat(100) { assertTrue("neighbors" !in PersonaTexts().done("music_pause", "Paused.", Language.ENGLISH, strong)) }
    }

    @Test fun `long and many-line answers get no jokes`() {
        val list = "Milk\nBread"
        assertEquals(list, PersonaTexts().done("list_read", list, Language.ENGLISH, Mood(Personality.VILLAIN)))
    }

    @Test fun `a curse is emphasis, and the command is the same`() {
        val timer = one("set a timer for 5 minutes")
        listOf("set a fucking timer for 5 minutes", "set a f***ing timer for 5 minutes", "set a f*** timer for 5 minutes", "set a goddamn timer for 5 minutes", "damn it, set a timer for 5 minutes").forEach { assertEquals(it, timer, one(it)) }
        assertEquals(one("תשים טיימר ל-5 דקות"), one("תשים טיימר מזדיין ל-5 דקות"))
        assertEquals(one("תדליק את הפנס"), one("תדליק את הפנס לעזאזל"))
        assertEquals(ids("what time is it"), ids("what the hell time is it"))
    }

    @Test fun `slang is understood`() {
        assertEquals(listOf("music_play"), ids("play something good"))
        assertEquals(listOf("music_play"), ids("שים לי משהו טוב"))
        assertEquals(listOf("flashlight_on"), ids("yo turn on the flashlight bro"))
        assertEquals(listOf("flashlight_on"), ids("יאללה אחי תדליק את הפנס"))
        assertEquals(one("weather"), one("gimme the weather"))
    }

    @Test fun `soon gets a clear time, only for reminders`() {
        val soon = one("תזכיר לי תכף לשתות מים")
        assertEquals("reminder_set", soon.id)
        assertEquals(soon.arguments, one("תזכיר לי עוד 10 דקות לשתות מים").arguments)
        assertEquals("reminder_set", one("remind me in a bit to drink water").id)
    }

    @Test fun `what goes to someone else keeps its curse`() {
        val message = one("send a message to Dani saying this is fucking great")
        assertEquals("message_send", message.id)
        assertTrue(message.arguments.toString(), "fucking" in message.arguments.toString())
    }

    @Test fun `ordinary words are not curses`() {
        listOf("class", "assistant", "pass the grass", "Scunthorpe", "shift", "password", "חרדה", "a good time", "פאקמן", "משיטה").forEach { assertFalse(it, Curses.has(it)); assertEquals(it, Curses.withoutEmphasis(it)) }
        assertEquals("That is great.", Curses.clean("That is fucking great."))
    }

    @Test fun `insults are recognised, requests are not`() {
        listOf("fuck you", "you are an idiot", "shut up", "אתה מטומטם", "סתום את הפה", "you suck").forEach { assertTrue(it, Curses.isInsult(it)) }
        listOf("what is an idiot", "turn off the light", "מה זה אידיוט", "you are great").forEach { assertFalse(it, Curses.isInsult(it)) }
    }

    @Test fun `trouble is noticed`() {
        listOf("I want to die", "my dad died", "I'm having a panic attack", "אני רוצה למות", "עצוב לי", "אבא שלי נפטר", "הייתה תאונה").forEach { assertTrue(it, Distress.seen(it)) }
        listOf("turn on the light", "when did Einstein die", "מתתי מצחוק", "kill the lights", "תשים טיימר").forEach { assertFalse(it, Distress.seen(it)) }
    }

    // ---- follow-up talk

    private val weather = ActionCall("weather", mapOf("day" to "today"))
    private val timer = ActionCall("timer_start", mapOf("seconds" to 300.0))

    @Test fun `for what time, and for how long`() {
        val alarm = ActionCall("alarm_set", emptyMap()); val open = ActionCall("timer_start", emptyMap())
        fun time(said: String) = FollowUps.read(said, alarm, now)?.single()?.arguments?.get("time").toString().takeLast(5)
        listOf("שבע", "בשבע", "7", "at 7", "seven", "בשבע בבוקר").forEach { assertEquals(it, "07:00", time(it)) }
        assertEquals("19:00", time("בשבע בערב"))
        listOf("10 minutes", "for 10 minutes", "עשר דקות", "לעשר דקות").forEach { assertEquals(it, 600.0, FollowUps.read(it, open, now)?.single()?.arguments?.get("seconds")) }
        assertNull(FollowUps.read("what is the capital of France", alarm, now))
        assertEquals(emptyList<ActionCall>(), FollowUps.read("cancel that", alarm, now))
    }

    @Test fun `tomorrow continues the weather`() {
        listOf("and tomorrow?", "what about tomorrow?", "tomorrow").forEach { assertEquals(it, "tomorrow", FollowUps.read(it, weather, now)?.single()?.arguments?.get("day")) }
        listOf("ומחר?", "מה עם מחר?", "ומה לגבי מחר").forEach { assertEquals(it, "מחר", FollowUps.read(it, weather, now)?.single()?.arguments?.get("day")) }
        assertEquals("Haifa", FollowUps.read("what about Haifa?", weather, now)?.single()?.arguments?.get("city"))
        assertNull(FollowUps.read("what about him?", weather, now))
    }

    @Test fun `make it 10 replaces the timer, in the same unit`() {
        val new = FollowUps.read("make it 10", timer, now)!!
        assertEquals(listOf("timer_cancel", "timer_start"), new.map { it.id })
        assertEquals(600.0, new.last().arguments["seconds"])
        assertEquals(600.0, FollowUps.read("תעשה את זה 10", timer, now)!!.last().arguments["seconds"])
        assertEquals(30.0, FollowUps.read("actually make it 30 seconds", timer, now)!!.last().arguments["seconds"])
    }

    @Test fun `cancel that takes back only what can be taken back`() {
        assertEquals("timer_cancel", FollowUps.read("cancel that", timer, now)!!.single().id)
        assertEquals("timer_cancel", FollowUps.read("תבטל את זה", timer, now)!!.single().id)
        assertEquals(emptyList<ActionCall>(), FollowUps.read("cancel that", ActionCall("message_send"), now))
        assertEquals(emptyList<ActionCall>(), FollowUps.read("cancel that", null, now))
        assertNull(FollowUps.read("cancel the timer", timer, now))
    }

    @Test fun `him and her are the last contact`() {
        val last = ActionCall("call_contact", mapOf("contact" to "Dani"))
        assertEquals("text Dani that I am late", FollowUps.withName("text him that I am late", last))
        assertEquals("תתקשר לדני", FollowUps.withName("תתקשר אליו", ActionCall("call_contact", mapOf("contact" to "דני"))))
        assertEquals("text him that I am late", FollowUps.withName("text him that I am late", timer))
    }

    @Test fun `the television does not get an answer`() {
        listOf("the minister said yesterday that the talks will continue", "goal! an amazing goal", "ראש הממשלה אמר אתמול שהשיחות יימשכו", "ואז הוא הלך הביתה לישון").forEach { assertFalse(it, FollowUps.isForUltron(it)) }
        listOf("what is that", "and Einstein?", "ומה איתו?", "תסביר שוב", "ultron, continue").forEach { assertTrue(it, FollowUps.isForUltron(it)) }
    }
}
