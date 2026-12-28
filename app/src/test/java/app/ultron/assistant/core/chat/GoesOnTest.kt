package app.ultron.assistant.core.chat

import app.ultron.assistant.core.action.ActionCall
import app.ultron.assistant.core.command.CommandEngine
import app.ultron.assistant.core.handy.Sums
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = android.app.Application::class)
class GoesOnTest {
    private val engine = CommandEngine()
    private val now = LocalDateTime.of(2026, 12, 22, 22, 0)
    /** The same order as in the chat. */
    private fun then(first: String, next: String): String {
        val last = engine.parse(first, now).singleOrNull() ?: return "nothing: $first"
        val calls = FollowUps.read(next, last, now) ?: GoesOn.first(next, last) ?: engine.parse(next, now).ifEmpty { GoesOn.after(next, last, now).orEmpty() }
        return calls.joinToString(" + ") { it.id + it.arguments.toSortedMap() }
    }

    @Test fun `one sentence leads to the next`() {
        listOf(
            ("turn on the flashlight" to "turn it off") to "flashlight_off{}", ("תדליק פנס" to "תכבה אותו") to "flashlight_off{}",
            ("turn off the kitchen lamp" to "turn it back on") to "home_power{device=kitchen lamp, on=true}", ("play songs by queen" to "turn it off") to "music_pause{}",
            ("turn on the kitchen light" to "and the bedroom light") to "home_power{device=bedroom light, on=true}",
            ("louder" to "a bit more") to "volume_up{}", ("תנמיך" to "עוד קצת") to "volume_down{}", ("תוריד בהירות" to "עוד") to "brightness_down{}",
            ("what time is it in tokyo" to "and in london?") to "world_time{city=london}", ("מה השעה בטוקיו" to "ובלונדון?") to "world_time{city=לונדון}",
            ("what is the capital of france" to "what about germany") to "country_fact{place=germany, what=capital}", ("מה הבירה של צרפת" to "ושל גרמניה") to "",
            ("מה הבירה של צרפת" to "ומה עם גרמניה") to "country_fact{place=גרמניה, what=capital}",
            ("add milk to my list" to "and eggs") to "list_add{item=eggs, list=shopping}", ("תוסיף חלב לרשימה" to "וביצים") to "list_add{item=ביצים, list=shopping}", ("תוסיף חלב לרשימה" to "וגם לחם") to "list_add{item=לחם, list=shopping}",
            ("translate good morning to french" to "and in spanish") to "translate{text=good morning, to=spanish}", ("איך אומרים תודה בספרדית" to "ובצרפתית") to "translate{text=תודה, to=צרפתית}",
            ("wake me at 7" to "and at 8") to "alarm_set{time=2026-12-23T08:00}", ("תעיר אותי בשבע" to "וגם בשמונה") to "alarm_set{time=2026-12-23T08:00}",
            // Another question is not about the last command.
            ("add milk to my list" to "and what time is it") to "current_time{}", ("add milk to my list" to "and you?") to "", ("תוסיף חלב לרשימה" to "ומה השעה") to "current_time{}", ("what time is it in tokyo" to "and my mother") to "",
        ).mapNotNull { (said, expected) -> then(said.first, said.second).takeIf { it != expected }?.let { "${said.first} > ${said.second}: $it" } }.let { assertEquals("", it.joinToString("\n")) }
    }

    @Test fun `a sum goes on from its result`() {
        val last = engine.parse("how much is 5 plus 3", now).single()
        for ((said, result) in mapOf("times 2" to 16.0, "and minus 1" to 7.0, "חלקי 4" to 2.0, "כפול 10" to 80.0))
            assertEquals(said, result, Sums.value(GoesOn.first(said, last)!!.single().arguments["expression"].toString())!!, 0.0001)
        assertEquals(null, GoesOn.first("times 2", ActionCall("weather", emptyMap())))
    }

    @Test fun `another one, after something that is new every time`() {
        for (said in listOf("another one", "עוד אחת", "one more", "haha, another one", "תספר לי עוד אחת")) assertEquals(said, "joke_tell", GoesOn.first(said, ActionCall("joke_tell", emptyMap()))?.single()?.id)
        assertEquals("compliment", GoesOn.first("again", ActionCall("kind_word", mapOf("what" to "compliment")))?.single()?.arguments?.get("what"))
        for (id in listOf("message_send", "call_contact", "list_add", "alarm_set")) assertNull(id, GoesOn.first("another one", ActionCall(id, emptyMap())))
        assertNull(GoesOn.first("another one", null)); assertNull(GoesOn.first("another one bites the dust", ActionCall("joke_tell", emptyMap())))
    }
}
