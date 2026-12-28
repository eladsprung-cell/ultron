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
        val calls = FollowUps.read(next, last, now) ?: GoesOn.first(next, last) ?: Corrections.point(engine.parse(FollowUps.withName(next, last), now).ifEmpty { engine.parse(next, now) }, last).ifEmpty { GoesOn.after(next, last, now).orEmpty() }
        return calls.joinToString(" + ") { it.id + it.arguments.toSortedMap() }
    }

    @Test fun `one sentence leads to the next`() {
        listOf(
            ("turn on the flashlight" to "turn it off") to "flashlight_off{}", ("תדליק פנס" to "תכבה אותו") to "flashlight_off{}",
            ("turn off the kitchen lamp" to "turn it back on") to "home_power{device=kitchen lamp, on=true}", ("play songs by queen" to "turn it off") to "music_pause{}",
            ("turn on the kitchen light" to "and the bedroom light") to "home_power{device=bedroom light, on=true}",
            ("louder" to "a bit more") to "volume_up{}", ("תנמיך" to "עוד קצת") to "volume_down{}", ("תוריד בהירות" to "עוד") to "brightness_down{}",
            ("what time is it in tokyo" to "and in london?") to "world_time{city=london}", ("מה השעה בטוקיו" to "ובלונדון?") to "world_time{city=לונדון}",
            ("what is the capital of france" to "what about germany") to "country_fact{place=germany, what=capital}", ("מה הבירה של צרפת" to "ושל גרמניה") to "country_fact{place=גרמניה, what=capital}",
            ("מה הבירה של צרפת" to "ומה עם גרמניה") to "country_fact{place=גרמניה, what=capital}",
            ("add milk to my list" to "and eggs") to "list_add{item=eggs, list=shopping}", ("תוסיף חלב לרשימה" to "וביצים") to "list_add{item=ביצים, list=shopping}", ("תוסיף חלב לרשימה" to "וגם לחם") to "list_add{item=לחם, list=shopping}",
            ("translate good morning to french" to "and in spanish") to "translate{text=good morning, to=spanish}", ("איך אומרים תודה בספרדית" to "ובצרפתית") to "translate{text=תודה, to=צרפתית}",
            ("wake me at 7" to "and at 8") to "alarm_set{time=2026-12-23T08:00}", ("תעיר אותי בשבע" to "וגם בשמונה") to "alarm_set{time=2026-12-23T08:00}",
            // Another question is not about the last command.
            ("add milk to my list" to "and what time is it") to "current_time{}", ("add milk to my list" to "and you?") to "", ("תוסיף חלב לרשימה" to "ומה השעה") to "current_time{}", ("what time is it in tokyo" to "and my mother") to "",
        ).mapNotNull { (said, expected) -> then(said.first, said.second).takeIf { it != expected }?.let { "${said.first} > ${said.second}: $it" } }.let { assertEquals("", it.joinToString("\n")) }
    }

    @Test fun `one more thing for a reminder or a message, and a single cancel`() {
        fun next(first: String, then: String): String? { val last = engine.parse(first, now).last(); return (FollowUps.read(then, last, now) ?: GoesOn.first(then, last) ?: GoesOn.after(then, last, now))?.joinToString { "${it.id} ${it.arguments["text"] ?: it.arguments["contact"] ?: it.arguments["seconds"] ?: it.arguments["item"] ?: it.arguments["time"] ?: ""}".trim() } }
        for ((said, wanted) in mapOf(
            ("תזכיר לי בחמש לקנות חלב" to "וגם לחם") to "reminder_set לקנות לחם", ("תזכיר לי בחמש לקנות חלב" to "וגם להתקשר לאמא") to "reminder_set להתקשר לאמא",
            ("remind me at 5 to buy milk" to "also bread") to "reminder_set buy bread", ("תזכיר לי בחמש לקנות חלב" to "תבטל") to "reminder_cancel",
            ("text dani i'm late" to "and mom") to "message_send mom", ("תשלח לדני אני מאחר" to "ולאמא") to "message_send אמא",
            ("טיימר לעשר דקות" to "תוסיף עוד חמש") to "timer_add 300.0", ("timer for 10 minutes" to "add 5 more") to "timer_add 300.0", ("timer for 10 minutes" to "cancel") to "timer_cancel",
            ("add milk to the shopping list" to "actually no") to "list_remove milk", ("wake me at 7" to "and at 8 too") to "alarm_set 2026-12-23T08:00",
        )) assertEquals(said.toString(), wanted, next(said.first, said.second))
        // New commands and other talk are never taken for a name or a thing.
        for ((first, then) in listOf("text dani i'm late" to "and turn on the light", "תשלח לדני אני מאחר" to "ומה השעה", "timer for 10 minutes" to "add milk", "what's the weather" to "cancel")) assertNull(then, next(first, then))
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

    @Test fun `the last command is corrected`() {
        listOf(
            ("set a timer for 5 minutes" to "no, 7 minutes") to "timer_cancel{} + timer_start{seconds=420.0}", ("תשים טיימר לחמש דקות" to "בעצם שבע") to "timer_cancel{} + timer_start{seconds=420.0}",
            ("set a timer for 5 minutes" to "how much is left") to "timer_status{}", ("set a timer for 5 minutes" to "pause it") to "timer_pause{}", ("תשים טיימר לחמש דקות" to "כמה נשאר") to "timer_status{}",
            ("set a timer for 5 minutes" to "add one more minute") to "timer_add{seconds=60.0}",
            ("wake me up at 7" to "make it 7:30") to "alarm_cancel{time=2026-12-23T07:00} + alarm_set{time=2026-12-23T07:30}",
            ("תעיר אותי בשבע" to "בעצם בשמונה") to "alarm_cancel{time=2026-12-23T07:00} + alarm_set{time=2026-12-23T08:00}",
            ("תעיר אותי בשבע" to "רק בימי חול") to "alarm_cancel{time=2026-12-23T07:00} + alarm_set{days=MONDAY,TUESDAY,WEDNESDAY,THURSDAY,SUNDAY, time=2026-12-23T07:00}",
            ("remind me tomorrow at 9 to buy milk" to "actually at 10") to "reminder_change{name=buy milk, to=2026-12-23T10:00}",
            ("תזכיר לי מחר בתשע לקנות חלב" to "תזיז ליום ראשון") to "reminder_change{name=לקנות חלב, to=2026-12-27T09:00}",
            ("call dani" to "actually mom") to "call_contact{contact=mom}", ("תתקשר לדני" to "בעצם לאמא") to "call_contact{contact=אמא}", ("call dani" to "call him back") to "call_contact{contact=dani}",
            ("navigate to tel aviv" to "how long will it take") to "travel_time{place=tel aviv}", ("נווט לתל אביב" to "בעצם לחיפה") to "navigate{place=חיפה}",
            ("turn up the volume" to "too much") to "volume_down{}", ("תגביר" to "קצת פחות") to "volume_down{}",
            ("תוסיף חלב לרשימת הקניות" to "תוריד את החלב") to "list_remove{item=חלב, list=shopping}", ("add milk to my shopping list" to "remove the milk") to "list_remove{item=milk, list=shopping}",
            ("turn on the living room light" to "make it blue") to "home_color{color=blue, device=living room light}", ("תדליק את האור בסלון" to "לחמישים אחוז") to "home_brightness{device=האור בסלון, percent=50.0}",
            ("תנגן עומר אדם" to "ביוטיוב") to "youtube_search{query=עומר אדם}", ("open youtube" to "search for cats") to "youtube_search{query=cats}", ("open youtube" to "google cats") to "web_search{query=cats}",
            ("how much is 100 dollars in shekels" to "what about 200 euros") to "currency{amount=200.0, from=euros, to=shekels}",
            ("what is the capital of france" to "how many people live there") to "country_fact{place=france, what=population}", ("מה מזג האוויר" to "ובחיפה") to "weather{city=חיפה}",
            // These are something else.
            ("call dani" to "no thanks") to "small_talk{what=never_mind}", ("call dani" to "move it to speaker") to "", ("what's the weather" to "עוד חמש דקות") to "alarm_snooze{seconds=300.0}", ("תוסיף חלב לרשימת הקניות" to "וואטסאפ") to "",
        ).mapNotNull { (said, expected) -> then(said.first, said.second).takeIf { it != expected }?.let { "${said.first} > ${said.second}: $it" } }.let { assertEquals("", it.joinToString("\n")) }
    }

    /** A clear command stays the same command, whatever was said before it. */
    @Test fun `a new command is never taken for a correction`() {
        val topics = listOf("set a timer for 5 minutes", "wake me up at 7", "remind me tomorrow at 9 to buy milk", "call dani", "navigate to tel aviv", "turn up the volume", "add milk to my shopping list",
            "turn on the flashlight", "turn on the living room light", "תנגן עומר אדם", "how much is 100 dollars in shekels", "what's the weather", "what is the capital of france").map { engine.parse(it, now).last() }
        val pointing = Regex("""(?:^|\s)(?:it|that|this|him|her|them|there|לו|לה|אותו|אותה|אותם|זה|שם)(?=\s|$)""", RegexOption.IGNORE_CASE)
        val more = setOf("small_talk", "home_close", "stop_now", "go_back", "alarm_snooze")
        val lines = javaClass.classLoader!!.getResource("offline_sentences.txt")!!.readText().lines().filter { ':' in it && !it.startsWith("#") }.flatMap { line -> line.substringAfter(':').split('|').map(String::trim) }.filter { it.isNotEmpty() && !pointing.containsMatchIn(it) }.distinct()
        val wrong = lines.flatMap { said ->
            val alone = engine.parse(said, now); val text = alone.joinToString { it.id + it.arguments }
            if (alone.isEmpty() || alone[0].id in more) emptyList() else topics.mapNotNull { last -> (FollowUps.read(said, last, now) ?: GoesOn.first(said, last) ?: Corrections.point(alone, last)).joinToString { it.id + it.arguments }.takeIf { it != text }?.let { "${last.id} > $said: $it" } }
        }
        assertEquals("", wrong.joinToString("\n"))
    }
}
