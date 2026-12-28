package app.ultron.assistant.actions

import android.content.Intent
import app.ultron.assistant.FakeAlarmClock
import app.ultron.assistant.FakeContacts
import app.ultron.assistant.FakeDevice
import app.ultron.assistant.FakeListDao
import app.ultron.assistant.FakeNotifier
import app.ultron.assistant.FakePlayers
import app.ultron.assistant.FakeScheduleDao
import app.ultron.assistant.NoScreen
import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.ActionRegistry
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.control.LinkOpener
import app.ultron.assistant.core.info.Place
import app.ultron.assistant.core.info.PlaceFinder
import app.ultron.assistant.core.lists.Lists
import app.ultron.assistant.core.phone.ContactNumber
import app.ultron.assistant.core.phone.ScreenControl
import app.ultron.assistant.core.routine.PlaceBook
import app.ultron.assistant.core.schedule.Kind
import app.ultron.assistant.core.schedule.Scheduler
import app.ultron.assistant.testContext
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = android.app.Application::class)
class HandyActionsTest {
    private val device = FakeDevice()
    private fun registry(group: ActionGroup) = ActionRegistry(group.actions.toSet(), device)
    private fun ActionResult.english() = when (this) { is ActionResult.Done -> message!!.english; is ActionResult.Failed -> reason.english; else -> toString() }
    private fun lastIntent(): Intent? = shadowOf(testContext() as android.app.Application).nextStartedActivity

    @Test fun `money and numbers`() = runTest {
        val math = registry(MathActions())
        suspend fun say(id: String, vararg values: Pair<String, Any>) = math.run(id, mapOf(*values)).english()
        assertEquals("36", say("percent_of", "percent" to 15.0, "amount" to 240.0))
        assertEquals("5 for 30 is cheaper: 6 each, against 6.67.", say("price_compare", "count1" to 3.0, "price1" to 20.0, "count2" to 5.0, "price2" to 30.0))
        assertEquals("The price is the same: 2 each.", say("price_compare", "count1" to 1.0, "price1" to 2.0, "count2" to 2.0, "price2" to 4.0))
        assertEquals("149.70 in all.", say("price_total", "count" to 3.0, "price" to 49.9))
        assertEquals("The change is 36.50.", say("change_due", "paid" to 100.0, "price" to 63.5)); assertEquals("5 is missing.", say("change_due", "paid" to 5.0, "price" to 10.0))
        assertEquals("It adds up to 7200, without interest.", say("savings_plan", "amount" to 200.0, "years" to 3.0)); assertEquals("It adds up to 1000, without interest.", say("savings_plan", "amount" to 100.0, "months" to 10.0))
        assertEquals("About 20 liters, which cost 140.", say("fuel_need", "km" to 300.0, "per_liter" to 15.0, "price" to 7.0))
        assertEquals("80 after the discount. You save 20.", say("discount_price", "percent" to 20.0, "price" to 100.0))
        assertEquals("66 each. 264 in all with the tip.", say("bill_split", "amount" to 240.0, "people" to 4.0, "tip" to 10.0))
        assertEquals("33.33 each.", say("bill_split", "amount" to 100.0, "people" to 3.0))
        assertEquals("Between how many people?", say("bill_split", "amount" to 100.0, "people" to 0.0))
        assertEquals("This sum has no answer. Nothing can be divided by zero, and a negative number has no square root.", say("calculate", "expression" to "5 / 0"))
        assertEquals("5 miles is 8.05 kilometres.", say("unit_convert", "amount" to 5.0, "from" to "miles", "to" to "km"))
        repeat(200) { assertTrue(say("random_number", "from" to 3.0, "to" to 5.0).toInt() in 3..5) }
        repeat(30) { assertTrue(say("pick_one", "options" to "פיצה או סושי") in listOf("פיצה", "סושי")) }
        repeat(30) { assertTrue(say("pick_one", "options" to "tea, coffee or water") in listOf("tea", "coffee", "water")) }
    }

    @Test fun `parking is saved and found, and nothing is sent by itself`() = runTest {
        val opened = mutableListOf<String>()
        val people = FakeContacts(ContactNumber("Dani", "050-1111111", "Mobile", false))
        val tools = registry(PhoneToolActions(testContext(), people, PlaceFinder { Place("", 32.1, 34.8) }, PlaceBook(testContext()), LinkOpener { address, _ -> opened += address; true }, NoScreen(), ScreenControl(), app.ultron.assistant.FakeCallPhone(), FakeDevice()))
        assertTrue(tools.run("parking_find").english().startsWith("I have no parking place saved"))
        tools.run("parking_note", mapOf("note" to "floor 3")); assertEquals("without a location only the words", "You said the car is parked: floor 3.", tools.run("parking_find").english()); assertTrue(opened.isEmpty())
        tools.run("parking_save")
        tools.run("parking_find")
        assertEquals("https://www.google.com/maps/dir/?api=1&destination=32.1,34.8&travelmode=walking", opened.last())
        assertEquals("Dani: 050-1111111", tools.run("contact_number", mapOf("contact" to "danis")).english())
        assertTrue((tools.run("contact_number", mapOf("contact" to "dani")) as ActionResult.Done).isPrivate)

        tools.run("emergency_dial", mapOf("service" to "ambulance"))
        lastIntent()!!.let { assertEquals(Intent.ACTION_DIAL, it.action); assertEquals("tel:101", it.dataString) }
        tools.run("email_write", mapOf("text" to "Hi & bye"))
        lastIntent()!!.let { assertEquals(Intent.ACTION_SENDTO, it.action); assertEquals("mailto:?subject=&body=Hi%20%26%20bye", it.dataString) }
        tools.run("share_location")
        assertEquals(Intent.ACTION_CHOOSER, lastIntent()!!.action)

        // Only a real address is opened, and only over https.
        assertTrue(tools.run("open_website", mapOf("site" to "javascript:alert(1)")) is ActionResult.NotUnderstood)
        tools.run("open_website", mapOf("site" to "ynet נקודה co נקודה il"))
        assertEquals("https://ynet.co.il", opened.last())
        // The AI has to ask before it picks up or hangs up. The user does not.
        assertTrue(tools.run("call_end") is ActionResult.ConfirmationRequired)
        assertEquals("There is no phone call now.", tools.run("call_end", byUser = true).english())
        assertEquals("No call is coming in.", tools.run("call_answer", byUser = true).english())
    }

    @Test fun `everything on a list can be marked at once, and nothing is deleted`() = runTest {
        val lists = Lists(FakeListDao()); val actions = registry(ListActions(lists, testContext()))
        actions.run("list_add", mapOf("list" to "shopping", "item" to "milk and bread"))
        assertEquals("Marked everything as done: 2.", actions.run("list_check", mapOf("list" to "shopping", "item" to "everything")).english())
        assertEquals("The shopping list has 0 open items.", actions.run("list_count", mapOf("list" to "shopping")).english())
        assertTrue(actions.run("list_check", mapOf("list" to "shopping", "item" to "הכל")) is ActionResult.Failed)
        actions.run("list_uncheck", mapOf("list" to "shopping", "item" to "milk"))
        assertEquals("The shopping list has 1 open items.", actions.run("list_count", mapOf("list" to "shopping")).english())
    }

    @Test fun `lists move, count and are renamed`() = runTest {
        val lists = Lists(FakeListDao()); val actions = registry(ListActions(lists, testContext()))
        lists.create("trip")
        lists.add(Lists.SHOPPING, "milk, eggs and bread")
        assertEquals("The shopping list has 3 open items.", actions.run("list_count", mapOf("list" to "shopping")).english())
        actions.run("list_move", mapOf("item" to "eggs", "list" to "shopping", "to" to "trip"))
        assertEquals(listOf("eggs"), lists.itemsOf("trip").map { it.text })
        actions.run("list_rename", mapOf("list" to "trip", "name" to "camping"))
        assertEquals(listOf("eggs"), lists.itemsOf("camping").map { it.text })
        assertTrue("trip" !in lists.names())
        assertTrue(actions.run("list_rename", mapOf("list" to "shopping", "name" to "x")).english().contains("fixed name"))
        actions.run("list_check", mapOf("list" to "shopping", "item" to "milk"))
        val ask = actions.run("list_clear_done", mapOf("list" to "shopping"), byUser = true) as ActionResult.ConfirmationRequired
        assertEquals("Delete 1 done items from the shopping list?", ask.pending.question.english)
        assertEquals(2, lists.itemsOf("shopping").size)
        actions.confirm(ask.pending)
        assertEquals(listOf("bread"), lists.itemsOf("shopping").map { it.text })
        assertTrue(actions.run("list_find", mapOf("list" to "shopping", "item" to "bread")).english().startsWith("Yes"))
        assertTrue(actions.run("list_find", mapOf("list" to "shopping", "item" to "milk")).english().startsWith("No"))
    }

    @Test fun `alarms and reminders move, and a timer starts again`() = runTest {
        var now = LocalDateTime.of(2026, 12, 22, 10, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val clock = FakeAlarmClock()
        val scheduler = Scheduler(FakeScheduleDao(), clock, FakeNotifier()) { now }
        val alarms = registry(AlarmActions(testContext(), scheduler, app.ultron.assistant.core.schedule.Ringing())); val timers = registry(TimerActions(scheduler) { now })
        scheduler.plan(Kind.ALARM, LocalDateTime.of(2026, 12, 23, 7, 0))
        scheduler.plan(Kind.ALARM, LocalDateTime.of(2026, 12, 23, 9, 0))
        assertTrue(alarms.run("alarm_change", mapOf("to" to "2026-12-23T08:00")) is ActionResult.ChoiceRequired)
        assertEquals("only the hour was said", "The alarm will ring tomorrow at 8:00.", alarms.run("alarm_change", mapOf("time" to "2026-12-23T07:00", "to" to "~08:00")).english())
        alarms.run("alarm_change", mapOf("time" to "2026-12-23T08:00", "to" to "07:00"))
        assertEquals("The alarm will ring tomorrow at 8:00.", alarms.run("alarm_change", mapOf("time" to "2026-12-23T07:00", "to" to "2026-12-23T08:00")).english())
        assertEquals(listOf(8, 9), scheduler.allNow().filter { it.kind == Kind.ALARM }.map { it.time.hour }.sorted())
        assertTrue(alarms.run("alarm_change", mapOf("time" to "2026-12-23T09:00", "to" to "2026-12-22T08:00")).english().contains("already passed"))
        // The day and the half of the day come from the alarm itself, and an hour that has passed is the next day.
        val friday = scheduler.plan(Kind.ALARM, LocalDateTime.of(2026, 12, 25, 18, 30))!!; val soon = scheduler.plan(Kind.ALARM, LocalDateTime.of(2026, 12, 22, 11, 15))!!
        alarms.run("alarm_change", mapOf("time" to "2026-12-22T18:30", "to" to "~08:00")); alarms.run("alarm_change", mapOf("time" to "2026-12-22T11:15", "to" to "~08:00"))
        assertEquals(LocalDateTime.of(2026, 12, 25, 20, 0), scheduler.find(friday.id)!!.time); assertEquals(LocalDateTime.of(2026, 12, 23, 8, 0), scheduler.find(soon.id)!!.time)
        scheduler.delete(friday.id); scheduler.delete(soon.id)
        timers.run("timer_start", mapOf("seconds" to 600.0, "name" to "pasta"))
        now += 300_000
        timers.run("timer_restart", mapOf("name" to "pasta"))
        assertEquals("pasta: 10 minutes left.", timers.run("timer_status").english())
    }

    @Test fun `jumping in a song stays inside it`() = runTest {
        val jumps = mutableListOf<Long>()
        val players = object : app.ultron.assistant.core.music.Players by FakePlayers() {
            override fun position() = 20_000L to 60_000L
            override fun seek(to: Long) = jumps.add(to)
        }
        val music = registry(MusicActions(players))
        assertEquals("Back 30 seconds.", music.run("music_seek", mapOf("seconds" to 30.0, "back" to true)).english())
        music.run("music_seek", mapOf("seconds" to 90.0)); music.run("music_seek", mapOf("seconds" to 10.0))
        assertEquals(listOf(0L, 60_000L, 30_000L), jumps)
        assertEquals("40 seconds left.", music.run("music_left").english())
        assertTrue(registry(MusicActions(FakePlayers())).run("music_seek", mapOf("seconds" to 30.0)).english().contains("does not allow"))
    }

    @Test fun `an action that breaks does not close the app`() = runTest {
        val broken = app.ultron.assistant.core.action.action("broken", "שבור", "Broken") { error("private words") }
        assertEquals("Something went wrong and I could not do it.", ActionRegistry(setOf(broken), device).run("broken").english())
    }

    private class Page(private vararg val lines: String, private val secret: Boolean = false) : app.ultron.assistant.core.control.Screen by NoScreen() {
        override fun whole() = app.ultron.assistant.core.control.ScreenView("com.news", "News", lines.mapIndexed { i, line -> app.ultron.assistant.core.control.ScreenItem(i, line) }, hasSecret = secret)
    }
    private fun tools(people: FakeContacts = FakeContacts(), screen: app.ultron.assistant.core.control.Screen = NoScreen(), translator: app.ultron.assistant.core.translate.Translator? = null) =
        registry(PhoneToolActions(testContext(), people, PlaceFinder { null }, PlaceBook(testContext()), LinkOpener { _, _ -> true }, screen, ScreenControl(), app.ultron.assistant.FakeCallPhone(), FakeDevice(), translator))

    @Test fun `an email goes to the address of the contact, and is only opened`() = runTest {
        val people = FakeContacts().also { it.addresses = listOf("Dana" to "dana@example.com", "Noa" to "noa@example.com", "Noa" to "noa@work.example.com") }
        val said = tools(people).run("email_write", mapOf("contact" to "Dana", "text" to "hi")).english()
        assertTrue(said, said.contains("press send"))
        lastIntent()!!.let { assertEquals(Intent.ACTION_SENDTO, it.action); assertEquals("mailto:dana@example.com?subject=&body=hi", it.dataString) }
        assertEquals(2, (tools(people).run("email_write", mapOf("contact" to "Noa")) as ActionResult.ChoiceRequired).pending.options.size)
        assertTrue(tools(people).run("email_write", mapOf("contact" to "Zorba", "text" to "hi")).english().contains("found no address for Zorba"))
        assertEquals("mailto:?subject=&body=hi", lastIntent()!!.dataString)
    }

    @Test fun `the screen is translated without its codes, and never a password page`() = runTest {
        val asked = mutableListOf<String>()
        val translator = object : app.ultron.assistant.core.translate.Translator {
            override suspend fun translate(text: String, from: app.ultron.assistant.core.speech.Language, to: app.ultron.assistant.core.speech.Language) = app.ultron.assistant.core.translate.Translated.Text("$to:$text").also { asked += text }
            override suspend fun language(text: String) = "en"
        }
        val result = tools(screen = Page("Good morning", "Your code is 482913", "12:30"), translator = translator).run("screen_translate", emptyMap()) as ActionResult.Done
        assertEquals("HEBREW:Good morning", result.message!!.english); assertTrue(result.isPrivate); assertEquals(listOf("Good morning"), asked)
        assertTrue(tools(screen = Page("Good morning"), translator = translator).run("screen_translate", mapOf("to" to "English")).english().contains("already in that language"))
        asked.clear()
        assertTrue(tools(screen = Page("Sign in", secret = true), translator = translator).run("screen_translate", emptyMap()) is ActionResult.Failed); assertTrue(asked.isEmpty())
    }

    @Test fun `hours elsewhere, the year and shapes`() = runTest {
        val zone = ZoneId.of("Asia/Jerusalem"); val before = java.util.TimeZone.getDefault(); java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone(zone))
        try {
            val clock = object : app.ultron.assistant.core.schedule.Now { override fun millis() = LocalDateTime.of(2026, 12, 22, 10, 0).atZone(zone).toInstant().toEpochMilli() }
            val dates = registry(KnowActions(clock, app.ultron.assistant.core.know.Fun()))
            assertEquals("When it is 21:00 in london, it is 23:00 here.", dates.run("time_here", mapOf("time" to "2026-12-22T21:00", "city" to "london what time is it here")).english())
            assertEquals("When it is 21:00 in new york, it is 4:00 here, on the next day.", dates.run("time_here", mapOf("time" to "9 pm", "city" to "new york")).english())
            assertEquals("Today is day 356 of the year. 9 more days are left.", dates.run("year_day").english())
            val shapes = registry(WonderActions(clock, app.ultron.assistant.core.know.Fun()))
            suspend fun say(what: String, vararg more: Pair<String, Any>) = shapes.run("number_work", mapOf("what" to what, *more)).english()
            assertEquals("96.", say("double", "number" to 48.0)); assertEquals("31.42.", say("circumference", "number" to 5.0))
            assertEquals("20.", say("perimeter", "numbers" to "4 על 6")); assertEquals("20.", say("perimeter", "number" to 5.0)); assertEquals("6.", say("gcd", "numbers" to "12 ו18"))
        } finally { java.util.TimeZone.setDefault(before) }
    }
}
