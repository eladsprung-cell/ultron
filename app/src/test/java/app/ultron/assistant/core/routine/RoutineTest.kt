package app.ultron.assistant.core.routine

import kotlinx.coroutines.launch
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import app.ultron.assistant.FakeAlertBox
import app.ultron.assistant.FakeCalendar
import app.ultron.assistant.FakeChatDao
import app.ultron.assistant.FakeDevice
import app.ultron.assistant.FakeEarbuds
import app.ultron.assistant.FakeMemoryDao
import app.ultron.assistant.FakeOwnerCheck
import app.ultron.assistant.FakePreferences
import app.ultron.assistant.FakeRoutineHardware
import app.ultron.assistant.FakeSecretBox
import app.ultron.assistant.FakeSpeaker
import app.ultron.assistant.FakeVoicePrints
import app.ultron.assistant.actions.PeopleActions
import app.ultron.assistant.actions.RoutineActions
import app.ultron.assistant.core.Navigator
import app.ultron.assistant.core.action.ActionRegistry
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.number
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.backup.Backup
import app.ultron.assistant.core.backup.BackupFile
import app.ultron.assistant.core.calendar.CalendarEvent
import app.ultron.assistant.core.chat.AndroidSpokenTexts
import app.ultron.assistant.core.command.CommandEngine
import app.ultron.assistant.core.command.tokenize
import app.ultron.assistant.core.control.LinkOpener
import app.ultron.assistant.core.data.Memory
import app.ultron.assistant.core.data.UltronDatabase
import app.ultron.assistant.core.info.Place
import app.ultron.assistant.core.messages.Alert
import app.ultron.assistant.core.messages.AlertLine
import app.ultron.assistant.core.info.PlaceFinder
import app.ultron.assistant.core.lists.ListItem
import app.ultron.assistant.core.lists.UserList
import app.ultron.assistant.core.profile.CurrentProfile
import app.ultron.assistant.core.profile.GUEST
import app.ultron.assistant.core.profile.OWNER
import app.ultron.assistant.core.profile.ProfileKind
import app.ultron.assistant.core.profile.Profiles
import app.ultron.assistant.core.profile.WhoSpeaks
import app.ultron.assistant.core.schedule.Now
import app.ultron.assistant.core.schedule.toMillis
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.testContext
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = android.app.Application::class)
class RoutineTest {
    private val database = Room.inMemoryDatabaseBuilder<UltronDatabase>(testContext()).setDriver(AndroidSQLiteDriver()).build()
    private val engine = CommandEngine().apply { thinking = kotlinx.coroutines.Dispatchers.Unconfined }
    private val hardware = FakeRoutineHardware()
    private val speaker = FakeSpeaker()
    private val phone = FakeDevice()
    private val texts = AndroidSpokenTexts(testContext())
    private val current = CurrentProfile()
    private val preferences = FakePreferences()
    private val settings = SettingsStore(preferences, current)
    private val chats = FakeChatDao()
    private val people = FakeMemoryDao()
    private val savedItems by lazy { app.ultron.assistant.core.saved.SavedItems(testContext(), database.saved(), current, app.ultron.assistant.FakeTranslator(), app.ultron.assistant.FakeDevice(online = false), kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined)) }
    private val profiles = Profiles(testContext(), current, FakeSecretBox(), chats, people, { settings }, { savedItems })
    private val check = FakeOwnerCheck()
    private val earbuds = FakeEarbuds()
    private val links = mutableListOf<String>()
    private val places = PlaceBook(testContext())
    private var moment = LocalDateTime.of(2026, 12, 22, 10, 0)
    private val now = Now { moment.toMillis() }
    private val ran = mutableListOf<String>()

    private lateinit var registry: ActionRegistry
    private val routines = Routines(database.routines(), hardware, engine, { registry }, speaker, texts, now)
    init {
        fun simple(id: String, confirm: Boolean = false, unlock: Boolean = false) = action(id, "א", id, confirm = confirm, unlock = unlock) { ran += id; done("בוצע $id", "Did $id") }
        val actions: Set<UltronAction> = setOf(
            simple("flashlight_on"), simple("news"), simple("list_clear", confirm = true), simple("alarm_cancel_all"), simple("memory_list", unlock = true),
            action("message_send", "א", "send", text("contact", "א", "a"), text("message", "א", "a"), text("app", "א", "a", required = false), confirm = true) { ran += "SENT"; done("נשלח", "Sent") },
            action("reminder_set", "א", "remind", text("text", "א", "a"), text("time", "א", "a", required = false)) { ran += "remind ${it.text("text")} ${it.textOrNull("time")}"; done("תזכורת", "Reminder") },
            action("timer_start", "א", "timer", number("seconds", "א", "a"), text("name", "א", "a", required = false)) { ran += "timer_start"; done("טיימר", "Timer") },
        )
        val groups = RoutineActions(routines, places, PlaceFinder { Place("", 32.1, 34.8) }, Navigator()).actions + PeopleActions(profiles, check, Navigator(), settings, earbuds, LinkOpener { address, _ -> links.add(address) }).actions
        registry = ActionRegistry(actions + groups, phone, profiles)
    }

    @After fun close() { database.close(); listOf("profiles", "places", "proactive", "secrets").forEach { testContext().getSharedPreferences(it, 0).edit().clear().commit() } }

    private fun trigger(text: String) = Trigger.read(tokenize(text).map { it.word })
    private fun routine(text: String) = engine.parse(text, moment).singleOrNull()?.takeIf { it.id == "routine_create" }?.arguments

    // ---- understanding

    @Test fun `moments are understood in both languages`() {
        val all = DayOfWeek.entries.toSet()
        assertEquals(Trigger(TriggerKind.TIME, LocalTime.of(7, 0)), trigger("every morning at 7"))
        assertEquals(Trigger(TriggerKind.TIME, LocalTime.of(7, 0)), trigger("כל בוקר ב-7"))
        assertEquals(Trigger(TriggerKind.TIME, LocalTime.of(22, 30)), trigger("every day at 22:30"))
        assertEquals(Trigger(TriggerKind.TIME, LocalTime.of(21, 0)), trigger("כל ערב בשעה 9"))
        assertEquals(Trigger(TriggerKind.TIME, LocalTime.of(8, 0), setOf(DayOfWeek.SUNDAY)), trigger("כל יום ראשון ב-8"))
        assertNull(trigger("every day"))
        for (said in listOf("when I connect the charger", "when the phone starts charging", "כשאני מחבר את המטען", "כשהטלפון בטעינה")) assertEquals(said, TriggerKind.CHARGING, trigger(said)?.kind)
        for (said in listOf("when I unplug the phone", "כשאני מנתקת את המטען")) assertEquals(said, TriggerKind.UNPLUGGED, trigger(said)?.kind)
        assertEquals(Trigger(TriggerKind.BATTERY, level = 20), trigger("when the battery drops below 20 percent"))
        assertEquals(Trigger(TriggerKind.BATTERY, level = 15), trigger("כשהסוללה יורדת מתחת ל-15 אחוז"))
        assertEquals("car", trigger("when I connect to the car")?.name)
        assertEquals(TriggerKind.CONNECTED to "רכב", trigger("כשאני מתחבר לרכב")?.let { it.kind to it.name })
        assertEquals(TriggerKind.ARRIVE to "home", trigger("when I get home")?.let { it.kind to it.name })
        assertEquals(TriggerKind.ARRIVE, trigger("כשאני מגיעה הביתה")?.kind)
        assertEquals(TriggerKind.LEAVE to "work", trigger("whenever I leave work")?.let { it.kind to it.name })
        assertEquals(all, trigger("כל לילה בחצות")?.days)
        assertNull(trigger("when will it rain"))
        TriggerKind.entries.forEach { kind -> Trigger(kind, LocalTime.NOON.takeIf { kind == TriggerKind.TIME }, name = "x").let { assertEquals(it, Trigger.from(it.toJson())) } }
    }

    @Test fun `a whole sentence becomes a routine`() {
        assertEquals(mapOf("when" to "Every morning at 7", "commands" to "turn on the flashlight and read the news"), routine("Every morning at 7 turn on the flashlight and read the news"))
        assertEquals(mapOf("when" to "כל בוקר ב-7", "commands" to "תדליק את הפנס ותקרא את החדשות"), routine("כל בוקר ב-7 תדליק את הפנס ותקרא את החדשות"))
        assertEquals("when I get home", routine("when I get home, turn on the flashlight")?.get("when"))
        assertEquals("כשאני מתחבר לרכב", routine("כשאני מתחבר לרכב תפתח וויז")?.get("when"))
        assertEquals("every day at 23:00", routine("turn off the flashlight every day at 23:00")?.get("when"))
        // These repeat by themselves, or are only questions.
        listOf("remind me every day at 8 to drink water", "set an alarm every day at 7:30", "wake me up every day at 7", "when is my next meeting", "תזכיר לי כל יום ב-8 לשתות מים", "תעיר אותי כל יום ב-7", "what time is it").forEach { assertNull(it, routine(it)) }
    }

    @Test fun `a new routine is read back, and saved only after a yes`() = runBlocking {
        val call = engine.parse("Every morning at 7 turn on the flashlight and read the news").single()
        val asked = registry.run(call.id, call.arguments, byUser = true) as ActionResult.ConfirmationRequired
        assertEquals("Every day at 07:00: turn on the flashlight, read the news. Save this routine?", asked.pending.question.english)
        assertTrue(routines.allNow().isEmpty())
        registry.confirm(asked.pending)
        val saved = routines.allNow().single()
        assertEquals(LocalDateTime.of(2026, 12, 23, 7, 0).toMillis(), hardware.times[saved.id])
        routines.enable(saved, false)
        assertTrue(hardware.times.isEmpty())
        val place = registry.run("routine_create", mapOf("when" to "when I get home", "commands" to "turn on the flashlight"))
        assertTrue("$place", (place as ActionResult.Failed).reason.english.contains("Save this place as home"))
        registry.run("place_save", mapOf("name" to "home"))
        assertTrue(registry.run("routine_create", mapOf("when" to "כשאני מגיע הביתה", "commands" to "turn on the flashlight")) is ActionResult.ConfirmationRequired)
        assertTrue(registry.run("routine_create", mapOf("when" to "every day at 7", "commands" to "exit kids mode")) is ActionResult.Failed)
    }

    @Test fun `a reminder for a place comes there, and only once`() = runBlocking {
        val home = mapOf("when" to "when I get home", "commands" to "remind me to call mom")
        assertEquals(home, routine("remind me to call mom when I get home"))
        assertEquals(home, routine("remind me when I get home to call mom"))
        assertEquals(home, routine("remind me to call mom as soon as I get home"))
        assertEquals("when I leave work", routine("please remind me to buy milk when I leave work")?.get("when"))
        val hebrew = mapOf("when" to "כשאני מגיע הביתה", "commands" to "תזכיר לי להתקשר לאמא")
        assertEquals(hebrew, routine("תזכיר לי להתקשר לאמא כשאני מגיע הביתה"))
        assertEquals(hebrew, routine("תזכיר לי כשאני מגיע הביתה להתקשר לאמא"))
        assertEquals(hebrew, routine("כשאני מגיע הביתה תזכיר לי להתקשר לאמא"))
        assertEquals("reminder_set", engine.parse("remind me tomorrow at 8 to call mom", moment).single().id)
        assertEquals("reminder_set", engine.parse("remind me to ask when it opens", moment).single().id)

        registry.run("place_save", mapOf("name" to "home"))
        val asked = registry.run("routine_create", home, byUser = true) as ActionResult.ConfirmationRequired
        assertEquals("Once, when arriving at home: remind me to call mom. Save this routine?", asked.pending.question.english)
        registry.confirm(asked.pending)
        val saved = routines.allNow().single()
        routines.happened(saved)
        assertEquals(listOf("remind call mom 2026-12-22T10:00:02"), ran)
        assertTrue("it was only for once", routines.allNow().isEmpty())
        assertTrue("the reminder speaks for itself", speaker.said.isEmpty())

        val always = registry.run("routine_create", home + ("when" to "every time I get home"), byUser = true) as ActionResult.ConfirmationRequired
        assertEquals("When arriving at home: remind me to call mom. Save this routine?", always.pending.question.english)
        registry.confirm(always.pending)
        routines.happened(routines.allNow().single())
        assertEquals(1, routines.allNow().size)
    }

    // ---- running

    @Test fun `it prepares but never sends, deletes or unlocks by itself`() = runBlocking {
        val id = routines.save(Routine(name = "r", trigger = Trigger(TriggerKind.CHARGING).toJson(), steps = "turn on the flashlight\nsend a message to Dana saying good night\ncancel all alarms\nblah blah\nread the news"))
        assertTrue(hardware.watching)
        val run = routines.run(routines.find(id)!!)
        assertEquals(listOf("flashlight_on", "news"), ran)
        assertFalse(run.ok)
        assertEquals(listOf("send a message to Dana saying good night", "cancel all alarms", null), hardware.told.map { it.second })
        assertEquals(listOf("Did flashlight_on", "Did news"), speaker.said)
        assertEquals(1, routines.runs.first().size)
        // Nobody is there to unlock the phone, so it is not asked for.
        phone.locked = true
        routines.run(Routine(name = "x", trigger = Trigger(TriggerKind.CHARGING).toJson(), steps = "what do you remember"))
        assertFalse("memory_list" in ran)
        routines.delete(id)
        assertFalse(hardware.watching)
        assertTrue(routines.runs.first().isEmpty())
    }

    // ---- proactive

    private val alerts = FakeAlertBox()
    private fun proactive(vararg events: CalendarEvent) = Proactive(testContext(), settings, FakeCalendar(*events), phone, alerts, speaker, texts, profiles, now)
    private fun event(id: Long, title: String, start: LocalDateTime) = CalendarEvent(id, title, start, start.plusHours(1), false)

    @Test fun `smart quiet holds what can wait, lets the rest through, and tells once`() = runBlocking {
        fun note(key: String, from: String, who: String, text: String, message: Boolean = true, urgent: Boolean = false) = Alert(key, from, from.substringAfterLast('.'), who, listOf(AlertLine(who, text, 1)), isMessage = message, urgent = urgent)
        val phoneAlerts = app.ultron.assistant.FakeAlerts()
        val quiet = app.ultron.assistant.core.messages.SmartQuiet(testContext(), phoneAlerts, settings, profiles, now)
        val it = Proactive(testContext(), settings, FakeCalendar(), phone, alerts, speaker, texts, profiles, now, quiet = { quiet })
        val dani = note("1", "com.whatsapp", "Dani", "lol"); val sale = note("2", "com.shop", "Sale", "50% off", message = false)
        phoneAlerts.now.value = listOf(dani, sale)
        assertFalse("off by default", quiet.seen(phoneAlerts.now.value)); assertTrue(phoneAlerts.holding.isEmpty())
        settings.update { it.copy(smartQuiet = true, quietPeople = setOf("Mom"), quietApps = setOf("com.work")) }
        phoneAlerts.now.value += listOf(note("3", "com.whatsapp", "Mom", "hi"), note("4", "com.work", "Boss", "now"), note("5", "com.phone", "Call", "ringing", urgent = true), note("6", "com.sms", "Google", "Your code is 482913"))
        assertTrue(quiet.seen(phoneAlerts.now.value)); it.look()
        assertEquals(setOf("1", "2"), phoneAlerts.holding.keys.map { it.key }.toSet())
        assertEquals("Android brings it back a minute after the summary, by itself", setOf(121 * 60_000L), phoneAlerts.holding.values.toSet())
        assertTrue(alerts.shown.isEmpty()); assertEquals(moment.plusHours(1).toMillis(), alerts.next)
        moment = moment.plusMinutes(90); it.look(); assertEquals("exactly at the summary", moment.plusMinutes(30).toMillis() to true, alerts.next to alerts.exact)
        phoneAlerts.now.value += note("7", "com.whatsapp", "Dana", "?"); assertFalse("the same waiting time", quiet.seen(phoneAlerts.now.value)); assertEquals(31 * 60_000L, phoneAlerts.holding.values.last())
        moment = moment.plusMinutes(30); it.look(); it.look()
        assertEquals(listOf("3 notifications waited. whatsapp: Dani 1, Dana 1. shop: 1"), alerts.shown.map { it.first }); assertEquals("held", alerts.opens.last())
        phoneAlerts.comeBack(); moment = moment.plusMinutes(1)
        assertFalse("what came back stays", quiet.seen(phoneAlerts.now.value)); assertTrue(phoneAlerts.holding.isEmpty())
        assertEquals(setOf("1", "2", "7"), quiet.list().map { it.key }.toSet())
    }

    @Test fun `a late phone still tells what waited, and a new message starts a new wait`() = runBlocking {
        val phoneAlerts = app.ultron.assistant.FakeAlerts(); val quiet = app.ultron.assistant.core.messages.SmartQuiet(testContext(), phoneAlerts, settings, profiles, now)
        fun note(text: String) = app.ultron.assistant.core.messages.Alert("1", "com.whatsapp", "WhatsApp", "Dani", listOf(app.ultron.assistant.core.messages.AlertLine("Dani", text, 1)), isMessage = true)
        settings.update { it.copy(smartQuiet = true, quietEvery = 30) }
        phoneAlerts.now.value = listOf(note("a")); quiet.seen(phoneAlerts.now.value)
        moment = moment.plusMinutes(50); phoneAlerts.comeBack()
        assertFalse("not held again before the summary", quiet.seen(phoneAlerts.now.value))
        assertEquals("1 notification waited. WhatsApp: Dani 1", quiet.due()!!.english); assertNull(quiet.due())
        phoneAlerts.now.value = listOf(note("b")); assertTrue(quiet.seen(phoneAlerts.now.value))
        settings.update { it.copy(smartQuiet = false) }; moment = moment.plusMinutes(31); assertNull("turned off", quiet.due()); assertEquals(0L, quiet.next)
    }

    @Test fun `meetings are announced once, and exactly on time`() = runBlocking {
        val it = proactive(event(1, "Dentist", moment.plusMinutes(40)))
        it.look()
        assertTrue(alerts.shown.isEmpty())
        assertEquals(moment.plusMinutes(30).toMillis() to true, alerts.next to alerts.exact)
        moment = moment.plusMinutes(30)
        it.look(); it.look()
        assertEquals(listOf("In 10 minutes: Dentist" to true), alerts.shown)
        assertTrue("Aloud only when the user turned it on", speaker.said.isEmpty())
    }

    @Test fun `on Shabbat he says so once before, and then nothing until it ends`() = runBlocking {
        phone.granted = true
        settings.update { it.copy(shabbatMode = true, alertsAloud = true, city = "Jerusalem") }
        val shabbat = app.ultron.assistant.core.handy.ShabbatMode(testContext(), settings, { null }, { error("Jerusalem is known") }, phone, now)
        val candles = app.ultron.assistant.core.handy.JewishDays.rest(LocalDateTime.of(2026, 12, 24, 12, 0), app.ultron.assistant.core.handy.JewishDays.JERUSALEM)!!
        val israel = java.time.ZoneId.of("Asia/Jerusalem")
        fun at(time: LocalDateTime) { moment = time.atZone(israel).withZoneSameInstant(java.time.ZoneId.systemDefault()).toLocalDateTime() }
        at(candles.candles.minusMinutes(20))
        val it = Proactive(testContext(), settings, FakeCalendar(event(1, "Dentist", moment.plusMinutes(60))), phone, alerts, speaker, texts, profiles, now, shabbat)
        it.look(); it.look()
        assertEquals(1, alerts.shown.size); assertEquals(1, speaker.said.size)
        assertTrue(alerts.shown.single().first, "Shabbat starts at" in alerts.shown.single().first)
        assertFalse(shabbat.active())
        at(candles.candles.plusMinutes(35)); alerts.battery = 3
        it.look()
        assertTrue(shabbat.active()); assertEquals("quiet on Shabbat", 1, alerts.shown.size)
        assertEquals(candles.end.plusMinutes(1).atZone(israel).toInstant().toEpochMilli(), alerts.next)
        at(candles.end.plusMinutes(2)); it.look()
        assertFalse(shabbat.active()); assertTrue(alerts.shown.any { "battery" in it.first })
    }

    @Test fun `quiet hours, switches and a slowly moving battery`() = runBlocking {
        val it = proactive(event(1, "Flight LY315 to London", moment.toLocalDate().plusDays(1).atTime(6, 30)))
        it.look()
        assertTrue(alerts.shown.isEmpty())
        moment = moment.withHour(19)
        settings.update { it.copy(quietFrom = 18, quietTo = 8, alertsAloud = true) }
        it.look()
        assertEquals(listOf("There is a flight tomorrow at 6:30: Flight LY315 to London" to false), alerts.shown)
        assertTrue(speaker.said.isEmpty())
        settings.update { it.copy(quietFrom = 0, quietTo = 0) }
        for (level in listOf(20, 19, 21, 18)) { alerts.battery = level; it.look() }
        assertEquals(1, alerts.shown.count { "battery" in it.first })
        alerts.battery = null; it.look(); alerts.battery = 15; it.look()
        assertEquals(2, alerts.shown.count { "battery" in it.first })
        settings.update { it.copy(alertBattery = false) }
        alerts.battery = null; it.look(); alerts.battery = 5; it.look()
        assertEquals(2, alerts.shown.count { "battery" in it.first })
        assertFalse(isFlight(event(2, "Team meeting", moment)))
        listOf("טיסה ללונדון", "Boarding 14:00").forEach { title -> assertTrue(title, isFlight(event(3, title, moment))) }
    }

    @Test fun `a meeting added at the last moment is not missed, and nothing wakes the phone when all is off`() = runBlocking {
        val calendar = FakeCalendar()
        val it = Proactive(testContext(), settings, calendar, phone, alerts, speaker, texts, profiles, now)
        val watching = kotlinx.coroutines.GlobalScope.launch { it.keepWatch() }
        suspend fun until(done: () -> Boolean) = kotlinx.coroutines.withTimeout(10_000) { while (!done()) kotlinx.coroutines.delay(20) }
        until { alerts.next == moment.plusHours(1).toMillis() && alerts.changes.subscriptionCount.value > 0 }
        calendar.all += event(1, "Dentist", moment.plusMinutes(40))
        alerts.changes.emit(Unit)
        until { alerts.next == moment.plusMinutes(30).toMillis() }
        settings.update { now -> now.copy(alertMeetings = false, alertBattery = false, alertFlights = false) }
        until { alerts.next == 0L }
        watching.cancel()
    }

    // ---- earbuds

    @Test fun `the loud sound needs a yes every time`() = runBlocking {
        earbuds.name = "Galaxy Buds"
        val asked = registry.run("find_earbuds", byUser = true) as ActionResult.ConfirmationRequired
        assertTrue(asked.pending.question.english.contains("out of your ears"))
        assertEquals(0, earbuds.rang)
        registry.confirm(asked.pending)
        assertEquals(1, earbuds.rang)
        earbuds.name = null
        assertTrue(registry.run("find_earbuds") is ActionResult.Failed)
        earbuds.seen = app.ultron.assistant.core.phone.SeenEarbuds("Galaxy Buds", moment.toMillis(), Place("", 32.0, 34.0))
        assertTrue((registry.run("find_earbuds") as ActionResult.Done).isPrivate)
        assertEquals("geo:32.0,34.0?q=32.0,34.0", links.single())
    }

    // ---- people

    @Test fun `each person has their own memories and voice, and a guest leaves nothing`() = runBlocking {
        val dana = profiles.add("Dana")
        val memories = app.ultron.assistant.core.memory.MemoryRepository(people, current)
        memories.remember("the owner's secret garden")
        settings.update { it.copy(speechRate = 1.5f, shareMemories = true) }
        assertTrue(registry.run("profile_switch", mapOf("name" to "דנה")) is ActionResult.Done)
        assertEquals(dana.id, current.id.value)
        assertTrue(memories.allNow().isEmpty())
        assertEquals(1f to false, settings.current().let { it.speechRate to it.shareMemories })
        registry.run("profile_switch", mapOf("name" to "guest"))
        memories.remember("guest thing")
        registry.run("profile_switch", mapOf("name" to "me"))
        assertEquals(listOf("the owner's secret garden"), people.everyone().map { it.text })
        assertEquals(1.5f, settings.current().speechRate)
    }

    @Test fun `an unsure voice is a guest, and a voice never leaves Kids Mode`() = runBlocking {
        val dana = profiles.add("Dana")
        val who = WhoSpeaks(profiles, FakeVoicePrints())
        fun sound(voice: Int) = listOf(shortArrayOf(voice.toShort()))
        assertTrue(who.learn(OWNER, listOf(sound(10), sound(10))))
        assertTrue(who.learn(dana.id, listOf(sound(500))))
        assertTrue("Kept encrypted", testContext().getSharedPreferences("secrets", 0).all.values.none { "1.0,5.0" in it.toString() })
        who.listenTo(sound(500))
        assertEquals("Off until the user turns it on", OWNER, current.id.value)
        profiles.change { it.copy(recognize = true) }
        who.listenTo(sound(500)); assertEquals(dana.id, current.id.value)
        who.listenTo(sound(10)); assertEquals(OWNER, current.id.value)
        who.listenTo(sound(-5)); assertEquals(GUEST, current.id.value)
        who.listenTo(sound(0)); assertEquals(GUEST, current.id.value)
        profiles.appOpened(); assertEquals(OWNER, current.id.value)
        registry.run("kids_on")
        who.listenTo(sound(10))
        assertTrue(profiles.kids)
        profiles.keepVoice(dana.id, null)
        assertNull(profiles.voice(dana.id))
    }

    @Test fun `Kids Mode blocks everything that was not allowed`() = runBlocking {
        check.possible = false
        assertTrue(registry.run("kids_on") is ActionResult.Failed)
        check.possible = true
        assertTrue(registry.run("kids_on") is ActionResult.Done)
        val open = registry.definitions.map { it.id }.filterNot(profiles::blocks)
        assertEquals(setOf("flashlight_on", "timer_start", "kids_off"), open.toSet())
        for (id in listOf("message_send", "memory_list", "routine_create", "profile_switch", "backup_open")) assertTrue(id, profiles.blocks(id))
        assertEquals("This is not available in Kids Mode.", (registry.run("news", byUser = true) as ActionResult.Failed).reason.english)
        // Even a damaged or edited list cannot open a dangerous action.
        profiles.change { it.copy(kidActions = it.kidActions + "message_send") }
        assertTrue(profiles.blocks("message_send"))
        assertTrue(profiles.blocksApp("com.whatsapp"))
        assertTrue(registry.run("kids_off") is ActionResult.Failed)
        assertTrue(profiles.kids)
        assertTrue("A restart does not help", Profiles(testContext(), CurrentProfile(), FakeSecretBox(), chats, people, { settings }, { savedItems }).kids)
        check.yes = true
        assertTrue(registry.run("kids_off") is ActionResult.Done)
        assertFalse(profiles.kids)
    }

    // ---- backup

    @Test fun `a backup opens only with its password`() {
        val file = BackupFile.seal("שלום", "correct horse")
        assertEquals("שלום", BackupFile.open(file, "correct horse"))
        assertNull(BackupFile.open(file, "wrong horse"))
        assertNull(BackupFile.open(file.also { it[it.size - 3] = (it[it.size - 3] + 1).toByte() }, "correct horse"))
        assertNull(BackupFile.open("hello".toByteArray(), "correct horse"))
        assertFalse(String(BackupFile.seal("shopping", "correct horse"), Charsets.ISO_8859_1).contains("shopping"))
    }

    @Test fun `everything comes back, by merging or replacing, and without secrets`() = runBlocking {
        val backup = Backup(people, database.lists(), database.routines(), routines, places, profiles, preferences, database.saved(), database.taught(), database.abilities(), database.phrases())
        val dana = profiles.add("Dana")
        profiles.keepVoice(dana.id, floatArrayOf(0.123f, 0.456f))
        people.add(Memory(text = "mine", updatedAt = 1)); people.add(Memory(text = "Dana's", updatedAt = 2, profile = dana.id))
        database.lists().add(UserList("Trip")); database.lists().add(ListItem(list = "Trip", text = "tent", done = true))
        routines.save(Routine(name = "r", trigger = Trigger(TriggerKind.TIME, LocalTime.NOON).toJson(), steps = "read the news", enabled = false))
        places.save(Place("home", 1.5, 2.5))
        settings.update { it.copy(city = "Haifa", speechRate = 1.25f, wakePhrases = setOf("x"), silenceSeconds = 5) }
        database.phrases().add(app.ultron.assistant.core.command.Shortcut(said = "dark", means = "turn off the flashlight", profile = dana.id))
        database.abilities().add(app.ultron.assistant.core.general.Ability(name = "movie", steps = "[]", profile = dana.id))
        testContext().getSharedPreferences("secrets", 0).edit().putString("gemini", "SECRETKEY").putString("hub_ha", "HUBTOKEN").commit()

        val plain = backup.json().toString()
        listOf("SECRETKEY", "HUBTOKEN", "0.123", "0.456").forEach { assertFalse(it, plain.contains(it)) }
        val file = backup.create("a long password")
        assertNull(backup.open(file, "another password"))
        val contents = backup.open(file, "a long password")
        assertNotNull(contents)
        assertEquals(listOf(2, 1, 1, 1, 1, 1), contents!!.let { listOf(it.memories, it.lists, it.items, it.routines, it.places, it.people) })

        // Merge: only what is missing comes back.
        database.lists().itemsNow("Trip").forEach { database.lists().delete(it.id) }
        settings.update { it.copy(city = "Eilat") }
        backup.restore(contents, replace = false)
        assertEquals(listOf("tent" to true), database.lists().itemsNow("Trip").map { it.text to it.done })
        assertEquals(2, people.everyone().size)
        assertEquals("Eilat", settings.current().city)

        // Replace: the phone is as it was, also when Dana gets a new number.
        profiles.delete(dana.id)
        profiles.add("Someone else")
        people.add(Memory(text = "new", updatedAt = 3))
        backup.restore(contents, replace = true)
        assertEquals(setOf("mine", "Dana's"), people.everyone().map { it.text }.toSet())
        assertEquals(listOf("Dana"), profiles.state.value.people.filter { it.kind == ProfileKind.PERSON }.map { it.name })
        assertEquals(profiles.find("Dana")!!.id, people.everyone().first { it.text == "Dana's" }.profile)
        assertEquals(listOf("dark" to profiles.find("Dana")!!.id), database.phrases().everyone().map { it.said to it.profile })
        assertEquals(listOf("movie" to profiles.find("Dana")!!.id), database.abilities().everyone().map { it.name to it.profile })
        assertEquals(listOf(false), routines.allNow().map { it.enabled })
        settings.current().let { assertEquals(listOf<Any?>("Haifa", 1.25f, setOf("x"), 5), listOf(it.city, it.speechRate, it.wakePhrases, it.silenceSeconds)) }
    }

    @Test fun `alarms and reminders move to another phone, and nothing there is deleted`() = runBlocking {
        fun backup(schedule: app.ultron.assistant.core.schedule.Scheduler) = Backup(people, database.lists(), database.routines(), routines, places, profiles, preferences, database.saved(), database.taught(), database.abilities(), database.phrases(), schedule = schedule)
        fun phone(time: java.time.LocalDateTime, clock: app.ultron.assistant.FakeAlarmClock) =
            app.ultron.assistant.core.schedule.Scheduler(app.ultron.assistant.FakeScheduleDao(), clock, app.ultron.assistant.FakeNotifier()) { time.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() }
        val alarm = app.ultron.assistant.core.schedule.Kind.ALARM; val reminder = app.ultron.assistant.core.schedule.Kind.REMINDER
        val day = java.time.LocalDateTime.of(2026, 12, 30, 12, 0) // A Wednesday.
        val old = phone(day, app.ultron.assistant.FakeAlarmClock())
        old.plan(alarm, day.withHour(7), java.time.DayOfWeek.entries.toSet(), "school")
        old.enable(old.plan(alarm, day.plusDays(1).withHour(9), label = "off")!!, false)
        old.plan(reminder, day.plusHours(1), label = "too late"); old.plan(reminder, day.plusDays(5), label = "dentist")
        old.planEvery(3_600, "water"); old.startTimer(600, "eggs"); old.follow("nobody answered", 1, 10)

        val clock = app.ultron.assistant.FakeAlarmClock(); val later = day.plusDays(2); val new = phone(later, clock)
        new.plan(alarm, later.plusHours(3), label = "already here")
        val file = backup(old).create("a long password")
        repeat(2) { backup(new).run { restore(open(file, "a long password")!!, replace = it == 1) } }
        assertEquals(listOf("already here", "dentist", "off", "school", "water"), new.allNow().map { it.label }.sorted())
        val on = new.allNow().filter { it.enabled }
        assertTrue("nothing rings at once", on.all { it.time > later && it.at > later.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() })
        assertEquals(later.plusDays(1).withHour(7), on.first { it.label == "school" }.time)
        assertFalse(new.allNow().first { it.label == "off" }.enabled)
    }

    @Test fun `a locked phone reads personal things only when the user allowed it`() = runBlocking {
        assertFalse(profiles.openWhileLocked("list_read"))
        settings.update { it.copy(lockedPersonal = true) }
        assertTrue(profiles.openWhileLocked("list_read") && profiles.openWhileLocked("calendar_read"))
        // What sends, deletes, opens an app or shows memories still needs an unlocked phone.
        listOf("message_send", "list_remove", "open_app", "memory_list", "contact_number", "home_open", "chat_find", "call_contact").forEach { assertFalse(it, profiles.openWhileLocked(it)) }
        settings.update { it.copy(lockedPersonal = false, lockedCalls = true) }
        assertTrue(profiles.openWhileLocked("call_contact"))
        assertFalse(profiles.openWhileLocked("list_read"))
        profiles.choose(GUEST)
        assertFalse("not for a guest", profiles.openWhileLocked("call_contact"))
    }
}
