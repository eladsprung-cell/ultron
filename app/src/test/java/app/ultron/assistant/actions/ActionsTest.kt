package app.ultron.assistant.actions

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import app.ultron.assistant.FakeAlarmClock
import app.ultron.assistant.FakeAlerts
import app.ultron.assistant.FakeBrain
import app.ultron.assistant.FakeChatMessageDao
import app.ultron.assistant.FakeEars
import app.ultron.assistant.FakeMessageSender
import app.ultron.assistant.FakePreferences
import app.ultron.assistant.FakeSecretBox
import app.ultron.assistant.FakeSpeaker
import app.ultron.assistant.NoRecorder
import app.ultron.assistant.core.brain.Summarizer
import app.ultron.assistant.core.chat.AndroidSpokenTexts
import app.ultron.assistant.core.messages.Alert
import app.ultron.assistant.core.messages.AlertLine
import app.ultron.assistant.core.messages.ChatApp
import app.ultron.assistant.core.messages.VoiceNotes
import app.ultron.assistant.core.security.ApiKeyStore
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.wake.Wake
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import app.ultron.assistant.FakeContacts
import app.ultron.assistant.FakeDevice
import app.ultron.assistant.FakeListDao
import app.ultron.assistant.FakeNotifier
import app.ultron.assistant.FakeScheduleDao
import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.ActionRegistry
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.lists.Lists
import app.ultron.assistant.core.lists.splitItems
import app.ultron.assistant.core.phone.ContactNumber
import app.ultron.assistant.core.phone.ScreenControl
import app.ultron.assistant.core.schedule.Scheduler
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.speech.Say
import app.ultron.assistant.testContext
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = android.app.Application::class)
class ActionsTest {
    private val device = FakeDevice()
    private fun registry(group: ActionGroup) = ActionRegistry(group.actions.toSet(), device)
    private fun ActionResult.english() = when (this) {
        is ActionResult.Done -> message!!.english
        is ActionResult.Failed -> reason.english
        else -> toString()
    }
    private fun lastIntent(): Intent? = shadowOf(testContext() as android.app.Application).nextStartedActivity

    private val people = FakeContacts(
        ContactNumber("Dani Cohen", "050-1111111", "Mobile", false),
        ContactNumber("Dani Levi", "050-2222222", "Mobile", false),
        ContactNumber("אמא", "050-3333333", "נייד", false),
        ContactNumber("אמא", "+972503333333", "עבודה", false),
    )
    private val calls get() = registry(CallActions(testContext(), people, device))

    @Test fun `a call happens only after a yes`() = runTest {
        val asked = calls.run("call_contact", mapOf("contact" to "אמא")) as ActionResult.ConfirmationRequired
        assertNull(lastIntent())
        calls.confirm(asked.pending)
        val intent = lastIntent()!!
        assertEquals(Intent.ACTION_CALL, intent.action)
        assertEquals("tel:050-3333333", intent.dataString!!.replace("%2D", "-"))
    }

    @Test fun `a WhatsApp call asks first, and goes to the row that WhatsApp wrote`() = runTest {
        fun row(name: String, id: Long, kind: String = "voip") = app.ultron.assistant.core.phone.AppCall(name, "97250$id", id, "vnd.android.cursor.item/vnd.com.whatsapp.$kind.call", "com.whatsapp")
        assertTrue(calls.run("call_whatsapp", mapOf("contact" to "אמא")).english().startsWith("WhatsApp has not saved anyone"))
        people.onWhatsApp = listOf(row("אמא", 7), row("אמא", 8, "video"), row("Dani Cohen", 9), row("Dani Levi", 10))
        val asked = calls.run("call_whatsapp", mapOf("contact" to "אמא")) as ActionResult.ConfirmationRequired
        assertEquals("Call אמא on WhatsApp?", asked.pending.question.english)
        assertNull(lastIntent())
        calls.confirm(asked.pending)
        val intent = lastIntent()!!
        assertEquals("content://com.android.contacts/data/7", intent.dataString)
        assertEquals("com.whatsapp", intent.`package`); assertEquals("vnd.android.cursor.item/vnd.com.whatsapp.voip.call", intent.type)
        val video = calls.run("call_whatsapp", mapOf("contact" to "אמא", "video" to true)) as ActionResult.ConfirmationRequired
        assertEquals("Video call אמא on WhatsApp?", video.pending.question.english)
        calls.confirm(video.pending)
        assertEquals("content://com.android.contacts/data/8", lastIntent()!!.dataString)
        assertEquals(2, (calls.run("call_whatsapp", mapOf("contact" to "Dani")) as ActionResult.ChoiceRequired).pending.options.size)
        assertTrue(calls.run("call_whatsapp", mapOf("contact" to "Zorba")).english().contains("could not find Zorba"))
        assertNull(lastIntent())
    }

    @Test fun `calling back asks first, and only with phone history on`() = runTest {
        fun call(name: String?, number: String, kind: app.ultron.assistant.core.calls.CallKind, at: Long) = app.ultron.assistant.core.calls.PastCall(name, number, kind, at, 0)
        val history = app.ultron.assistant.FakeCallHistory(listOf(call(null, "+972503333333", app.ultron.assistant.core.calls.CallKind.MISSED, 5), call("Noa", "050-9", app.ultron.assistant.core.calls.CallKind.OUT, 9)))
        val settings = SettingsStore(FakePreferences())
        val back = registry(CallActions(testContext(), people, device, history, settings))
        assertTrue(back.run("call_back", emptyMap()).english().contains("phone history"))
        settings.update { it.copy(phoneHistory = true) }
        val asked = back.run("call_back", emptyMap()) as ActionResult.ConfirmationRequired
        assertEquals("Call אמא?", asked.pending.question.english); assertNull(lastIntent())
        assertTrue("who called stays off the AI", (back.confirm(asked.pending) as ActionResult.Done).isPrivate); assertEquals("tel", lastIntent()!!.scheme)
        assertEquals("Call Noa?", (back.run("call_back", mapOf("direction" to "out")) as ActionResult.ConfirmationRequired).pending.question.english)
        history.calls = listOf(call(null, "", app.ultron.assistant.core.calls.CallKind.IN, 20))
        assertTrue(back.run("call_back", emptyMap()).english().contains("hidden number"))
    }

    @Test fun `a WhatsApp chat opens without sending`() = runTest {
        people.onWhatsApp = listOf(app.ultron.assistant.core.phone.AppCall("אמא", "972503333333", 7, "vnd.android.cursor.item/vnd.com.whatsapp.voip.call", "com.whatsapp"))
        assertTrue(calls.run("whatsapp_chat", mapOf("contact" to "אמא")) is ActionResult.Done)
        val intent = lastIntent()!!
        assertEquals("https://wa.me/972503333333", intent.dataString); assertEquals("com.whatsapp", intent.`package`)
    }

    @Test fun `two people with the same name are offered`() = runTest {
        val choice = (calls.run("call_contact", mapOf("contact" to "Dani")) as ActionResult.ChoiceRequired).pending
        assertEquals(2, choice.options.size)
        assertNull(lastIntent())
    }

    @Test fun `numbers work without the contacts permission`() = runTest {
        val asked = calls.run("call_contact", mapOf("contact" to "050 123 4567"))
        assertTrue(asked is ActionResult.ConfirmationRequired)
    }

    @Test fun `a locked phone calls only contacts, on the loudspeaker, and shows no numbers`() = runTest {
        device.locked = true
        val allowed = object : app.ultron.assistant.core.action.Gate {
            override fun blocks(id: String) = false
            override fun blocksApp(packageName: String) = false
            override suspend fun openWhileLocked(id: String) = id == "call_contact"
        }
        val open = ActionRegistry(CallActions(testContext(), people, device).actions.toSet(), device, allowed)
        val telecom = shadowOf(testContext().getSystemService(android.telecom.TelecomManager::class.java))
        assertTrue(open.run("call_contact", mapOf("contact" to "1900 123 456")) is ActionResult.Failed)
        val choice = (open.run("call_contact", mapOf("contact" to "Dani")) as ActionResult.ChoiceRequired).pending
        assertTrue(choice.options.none { "050" in it.label.toString() })
        val asked = open.run("call_contact", mapOf("contact" to "אמא")) as ActionResult.ConfirmationRequired
        assertTrue(telecom.allOutgoingCalls.isEmpty())
        open.confirm(asked.pending)
        val call = telecom.allOutgoingCalls.single()
        assertEquals("050-3333333", call.address.schemeSpecificPart)
        assertTrue(call.extras.getBoolean(android.telecom.TelecomManager.EXTRA_START_CALL_WITH_SPEAKERPHONE))
        assertNull(lastIntent())
        // Without the switch nothing happens.
        assertTrue(calls.run("call_contact", mapOf("contact" to "אמא")) is ActionResult.UnlockRequired)
    }

    private val outbox = FakeMessageSender()
    private val alerts = FakeAlerts(listOf(Alert("k", "com.whatsapp", "WhatsApp", "Noa", listOf(AlertLine("Noa", "Coming?", 5)), canReply = true, isMessage = true)))
    private val notes = VoiceNotes(NoRecorder(), FakeSpeaker(), Wake(testContext()) { error("not used") }, ScreenControl(), FakeEars(), SettingsStore(FakePreferences()), AndroidSpokenTexts(testContext()), CoroutineScope(Dispatchers.Unconfined))
    private val basket = app.ultron.assistant.core.lists.Lists(app.ultron.assistant.FakeListDao())
    private val sending get() = registry(SendActions(people, alerts, outbox, FakeChatMessageDao(), notes, device, basket))

    @Test fun `a message is sent only after a yes, with the right words`() = runTest {
        val asked = sending.run("message_send", mapOf("contact" to "אמא", "message" to "אני בדרך", "app" to "sms"), byUser = true)
        val choice = (asked as ActionResult.ConfirmationRequired).pending
        assertEquals("לשלוח ל-אמא ב-SMS: \"אני בדרך\"?", choice.question.hebrew)
        assertTrue(outbox.sent.isEmpty())
        sending.confirm(choice)
        assertEquals(ChatApp.SMS to "אני בדרך", outbox.sent.single().let { it.first to it.third })
    }

    @Test fun `a list is sent only after its words were shown`() = runTest {
        assertTrue(sending.run("list_send", mapOf("contact" to "אמא", "list" to "shopping"), byUser = true).english().contains("empty"))
        basket.add("shopping", "חלב, לחם")
        val asked = sending.run("list_send", mapOf("contact" to "אמא", "list" to "shopping", "app" to "sms"), byUser = true) as ActionResult.ConfirmationRequired
        assertTrue("- חלב\n- לחם" in asked.pending.question.hebrew)
        assertTrue(outbox.sent.isEmpty())
        sending.confirm(asked.pending)
        assertEquals("רשימת קניות:\n- חלב\n- לחם", outbox.sent.single().third)
    }

    @Test fun `a message without words asks what to write, and words that follow the name are the message`() = runTest {
        assertEquals("What should I write to אמא?", sending.run("message_send", mapOf("contact" to "אמא"), byUser = true).english())
        val asked = sending.run("message_send", mapOf("contact" to "אמא אני בדרך", "app" to "whatsapp"), byUser = true)
        assertEquals("לשלוח ל-אמא בוואטסאפ: \"אני בדרך\"?".replace("בוואטסאפ", "ב-וואטסאפ"), (asked as ActionResult.ConfirmationRequired).pending.question.hebrew)
        assertTrue(outbox.sent.isEmpty())
        sending.confirm(asked.pending)
        assertEquals("אני בדרך", outbox.sent.single().third)
    }

    @Test fun `the send button of the open chat needs no question, but the AI always does`() = runTest {
        val values = mapOf("contact" to "אמא", "number" to "050-3333333", "message" to "Hi", "app" to "whatsapp", "in_chat" to true)
        assertTrue(sending.run("message_send", values) is ActionResult.ConfirmationRequired)
        assertTrue(outbox.sent.isEmpty())
        assertEquals("Sent to אמא with WhatsApp.", sending.run("message_send", values, byUser = true).english())
        assertEquals("050-3333333", outbox.sent.single().second.number)
    }

    @Test fun `sms carries no recording`() = runTest {
        assertTrue(sending.run("voice_note_send", mapOf("contact" to "אמא", "app" to "sms")).toString().contains("SMS cannot carry"))
    }

    @Test fun `answers a notification after a yes, and asks once before the cloud`() = runTest {
        val settings = SettingsStore(FakePreferences())
        val keys = ApiKeyStore(testContext(), FakeSecretBox())
        val brain = FakeBrain()
        val group = registry(NotificationActions(alerts, settings, keys, Summarizer(brain), device))
        val asked = group.run("message_reply", mapOf("message" to "Yes")) as ActionResult.ConfirmationRequired
        assertTrue(alerts.replies.isEmpty())
        group.confirm(asked.pending)
        assertEquals("k" to "Yes", alerts.replies.single())

        // Few messages, or no key: read on the phone, with no question.
        assertEquals("WhatsApp:\nNoa wrote: Coming?", group.run("messages_missed").english())
        keys.save("key")
        alerts.now.value = listOf(alerts.now.value[0].copy(lines = List(5) { AlertLine("Noa", "Line $it", it.toLong()) } + AlertLine("Noa", "Your code is 123456", 9)))
        val question = (group.run("messages_missed") as ActionResult.ChoiceRequired).pending
        assertTrue(brain.requests.isEmpty())
        val told = group.choose(question, question.options[0]) as ActionResult.Done
        assertTrue(told.isPrivate)
        assertTrue("Line 4" in brain.requests.single().toString())
        assertTrue("123456" !in brain.requests.single().toString())
        assertEquals(true, settings.current().alertsToCloud)
    }

    @Test fun `codes and passwords in the clipboard are never read`() = runTest {
        val clipboard = testContext().getSystemService(ClipboardManager::class.java)
        val screen = registry(ScreenActions(testContext(), ScreenControl()))
        suspend fun read(text: String): ActionResult {
            clipboard.setPrimaryClip(ClipData.newPlainText("", text))
            return screen.run("clipboard_read")
        }
        listOf("482913", "123-456", "Tr0ub4dor&3x").forEach { secret ->
            val result = read(secret)
            assertTrue(secret, result is ActionResult.Failed && secret !in result.english())
        }
        listOf("Buy milk", "https://example.com/a?b=1", "a@b1.com", "שלום לכולם").forEach { fine ->
            val result = read(fine)
            assertTrue(fine, result is ActionResult.Done && result.isPrivate && fine in result.english())
        }
    }

    @Test fun `lists add several items, tick them and ask before deleting`() = runTest {
        val lists = Lists(FakeListDao())
        val actions = registry(ListActions(lists, androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()))
        actions.run("list_add", mapOf("list" to "shopping", "item" to "חלב, ביצים ולחם"))
        assertEquals(listOf("חלב", "ביצים", "לחם"), lists.itemsOf("shopping").map { it.text })
        actions.run("list_check", mapOf("list" to "shopping", "item" to "ביצים"))
        assertEquals("On the shopping list: חלב and לחם.", actions.run("list_read", mapOf("list" to "shopping")).english())
        val asked = actions.run("list_clear", mapOf("list" to "shopping")) as ActionResult.ConfirmationRequired
        assertEquals(3, lists.itemsOf("shopping").size)
        actions.confirm(asked.pending)
        assertTrue(lists.itemsOf("shopping").isEmpty())
        assertTrue(actions.run("list_add", mapOf("list" to "camping", "item" to "tent")) is ActionResult.NotUnderstood)
    }

    @Test fun `an alarm that repeats is never ended quietly because of tomorrow`() = runTest {
        val today = LocalDateTime.of(2026, 12, 27, 5, 0)
        val clock = today.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val scheduler = Scheduler(FakeScheduleDao(), FakeAlarmClock(), FakeNotifier()) { clock }
        val alarms = registry(AlarmActions(testContext(), scheduler, app.ultron.assistant.core.schedule.Ringing()))
        val engine = app.ultron.assistant.core.command.CommandEngine()
        val sentences = listOf("תבטל את השעון של מחר", "תבטל לי את השעון של מחר", "cancel tomorrow's alarm")
        suspend fun say(sentence: String) = engine.parse(sentence, today).single().let { alarms.run(it.id, it.arguments, byUser = true) }
        // The next ring is today at 6:30, and tomorrow is a later one.
        alarms.run("alarm_set", mapOf("time" to "2026-12-27T06:30", "days" to java.time.DayOfWeek.entries.joinToString(",") { it.name }), byUser = true)
        sentences.forEach { val asked = say(it); assertTrue("$it: $asked", asked is ActionResult.ChoiceRequired); assertTrue(it, scheduler.allNow().single().enabled) }
        // One that rings once, on another day, is left alone.
        scheduler.enable(scheduler.allNow().single(), false)
        alarms.run("alarm_set", mapOf("time" to "2026-12-27T08:00"), byUser = true)
        sentences.forEach { assertTrue(it, say(it) is ActionResult.Failed) }
        alarms.run("alarm_set", mapOf("time" to "2026-12-28T07:00"), byUser = true)
        assertTrue(say(sentences.first()) is ActionResult.Done); assertEquals("2026-12-27T08:00", scheduler.allNow().single { it.enabled }.time.toString())
    }

    @Test fun `timers are found by name`() = runTest {
        var now = 0L
        val scheduler = Scheduler(FakeScheduleDao(), FakeAlarmClock(), FakeNotifier()) { now }
        val timers = registry(TimerActions(scheduler) { now })
        timers.run("timer_start", mapOf("seconds" to 600.0, "name" to "pasta"))
        timers.run("timer_start", mapOf("seconds" to 420.0))
        now = 60_000
        assertEquals("pasta: 9 minutes left. 6 minutes left.", timers.run("timer_status").english())
        assertEquals("pasta: 9 minutes left.", timers.run("timer_status", mapOf("name" to "the pasta")).english())
        assertEquals("an unknown name tells all", "pasta: 9 minutes left. 6 minutes left.", timers.run("timer_status", mapOf("name" to "eggs")).english())
        val reminders = registry(ReminderActions(scheduler))
        assertTrue("What should I remind you of" in reminders.run("reminder_set").english())
        assertTrue("No alarm" in reminders.run("alarm_left").english())
        assertTrue("could not find" in reminders.run("time_shift", mapOf("kind" to "reminder", "seconds" to 60.0)).english())
        val first = scheduler.localNow().plusHours(5)
        val one = scheduler.plan(app.ultron.assistant.core.schedule.Kind.REMINDER, first, emptySet(), "drink")!!
        reminders.run("time_shift", mapOf("kind" to "reminder", "seconds" to 3_600.0)); assertEquals(first.plusHours(1), scheduler.find(one.id)!!.time)
        reminders.run("time_shift", mapOf("kind" to "reminder", "seconds" to 1_800.0, "earlier" to true)); assertEquals(first.plusMinutes(30), scheduler.find(one.id)!!.time)
        assertTrue("already passed" in reminders.run("time_shift", mapOf("kind" to "reminder", "seconds" to 80_000.0, "earlier" to true)).english()); assertEquals(first.plusMinutes(30), scheduler.find(one.id)!!.time)
        scheduler.delete(one.id)
        val month = reminders.run("reminder_months", mapOf("text" to "pay rent", "months" to 1.0, "day" to 10.0)).english()
        assertTrue(month, "every month: pay rent" in month && "10" in month)
        assertTrue("1 to 28" in reminders.run("reminder_months", mapOf("text" to "pay rent", "months" to 1.0, "day" to 31.0)).toString())
        timers.run("timer_change", mapOf("seconds" to 1_200.0, "name" to "pasta"))
        assertTrue("pasta: 20 minutes left" in timers.run("timer_status").english())
        assertTrue(timers.run("timer_cancel") is ActionResult.ChoiceRequired)
        timers.run("timer_cancel", mapOf("name" to "pasta"))
        assertEquals("", scheduler.timers().single().label)
    }

    @Test fun `times and lengths are said naturally`() {
        assertEquals("שעה ו-10 דקות", Say.duration(4_200).hebrew)
        assertEquals("שעתיים, שתי דקות ושנייה", Say.duration(7_321).hebrew)
        assertEquals("1 minute and 30 seconds", Say.duration(90).english)
        val today = LocalDate.of(2026, 12, 22)
        assertEquals("tomorrow at 7:05", Say.moment(LocalDateTime.of(2026, 12, 23, 7, 5), today).english)
        assertEquals("ביום חמישי ב-7:05", Say.moment(LocalDateTime.of(2026, 12, 24, 7, 5), today).hebrew)
        assertEquals("חלב ולחם", Say.list(listOf("חלב", "לחם"), Language.HEBREW))
    }

    @Test fun `items are split only where a new one starts`() {
        assertEquals(listOf("milk", "eggs", "bread"), splitItems("milk, eggs and bread"))
        assertEquals(listOf("גלידה", "וניל"), splitItems("גלידה, וניל"))
    }
}
