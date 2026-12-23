package app.ultron.assistant.core.calls

import app.ultron.assistant.FakeAlertBox
import app.ultron.assistant.FakeAlerts
import app.ultron.assistant.FakeCallPhone
import app.ultron.assistant.FakeDevice
import app.ultron.assistant.FakeEars
import app.ultron.assistant.FakeFriendHardware
import app.ultron.assistant.FakePreferences
import app.ultron.assistant.FakeSpeaker
import app.ultron.assistant.actions.DriveActions
import app.ultron.assistant.core.Navigator
import app.ultron.assistant.core.action.ActionRegistry
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.Preparation
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.chat.AndroidSpokenTexts
import app.ultron.assistant.core.drive.Driving
import app.ultron.assistant.core.drive.DrivingState
import app.ultron.assistant.core.handy.ShabbatMode
import app.ultron.assistant.core.messages.Alert
import app.ultron.assistant.core.messages.AlertLine
import app.ultron.assistant.core.schedule.Now
import app.ultron.assistant.core.settings.LockedReading
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.SpeechEvent
import app.ultron.assistant.testContext
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class CallsAndDrivingTest {
    private val phone = FakeCallPhone()
    private val speaker = FakeSpeaker()
    private val settings = SettingsStore(FakePreferences())
    private val device = FakeDevice()
    private val state = DrivingState()
    private val box = FakeAlertBox()
    private val alerts = FakeAlerts()
    private var said: String? = null
    private var spokeWhileListening = false
    /** Noon on a Wednesday. */
    private val now = Now { LocalDateTime.of(2026, 12, 23, 12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() }
    private val shabbat = ShabbatMode(testContext(), settings, { null }, { error("no") }, device, now)
    private val ears = FakeEars().also { it.next = flow { if (speaker.speaking.value) spokeWhileListening = true; said?.let { word -> emit(SpeechEvent.Final(word)) } } }
    private lateinit var driving: Driving
    private lateinit var registry: ActionRegistry

    private fun TestScope.caller(): Caller {
        val answer = action("call_answer", "מענה", "Answers", confirm = true, prepare = { Preparation.Ready(emptyMap(), clear = true) }) { phone.answer(); done("עניתי.", "Answered.") }
        val tap = action("screen_tap", "לחיצה", "Taps") { done("כן", "Yes") }
        registry = ActionRegistry(setOf(answer, tap) + DriveActions({ driving }, phone, settings, Navigator(), { error("no caller here") }).actions, device, driving = state)
        return Caller(phone, speaker, ears, settings, { registry }, device, state, shabbat, box, AndroidSpokenTexts(testContext()), now, { error("no chat here") }, backgroundScope)
    }
    private fun ring(caller: Caller, scope: TestScope, who: String = "Mom", key: String = "a") { phone.done.clear(); phone.rings = true; speaker.said.clear(); caller.seen(Ring(key, "com.samsung.android.incallui", who)); scope.advanceTimeBy(40_000); caller.seen(null); phone.rings = false; scope.advanceTimeBy(100_000) }

    @Test fun `it says who, and does only what was said`() = runTest {
        settings.update { it.copy(callerMode = CallerMode.ALWAYS) }
        val caller = caller()
        for ((word, done) in listOf("Answer" to "answer", "ענה" to "answer", "Decline!" to "decline", "תדחה" to "decline", "שקט" to "silent")) {
            said = word; ring(caller, this)
            assertEquals("Mom is calling. Answer, decline or silence?", speaker.said.first())
            assertTrue("$word: ${phone.done}", done in phone.done)
            assertEquals("$word: only that: ${phone.done}", 1, phone.done.count { it in listOf("answer", "decline", "silent") })
            assertEquals("the ringtone comes back", "loud", phone.done.last())
        }
        // Talk in the room is not an answer.
        for (word in listOf("I will answer him later", "אל תענה עכשיו", null)) { said = word; ring(caller, this); assertTrue("$word ${phone.done}", phone.done.none { it in listOf("answer", "decline", "silent") }) }
        assertFalse(spokeWhileListening)
    }

    @Test fun `it does not listen before its own voice is over`() = runTest {
        settings.update { it.copy(callerMode = CallerMode.ALWAYS) }
        val caller = caller(); said = "answer"; speaker.speaking.value = true; phone.rings = true
        caller.seen(Ring("a", "x", "Answer")); advanceTimeBy(5_000)
        assertEquals(0, ears.asked); assertTrue("answer" !in phone.done)
        speaker.speaking.value = false; advanceTimeBy(2_000)
        assertTrue("answer" in phone.done)
    }

    @Test fun `it stays quiet when it should`() = runTest {
        val caller = caller(); said = null
        suspend fun quiet(why: String) { ring(caller, this@runTest); assertTrue(why, speaker.said.isEmpty()); assertTrue(why, phone.done.none { it == "quiet" }) }
        quiet("off")
        settings.update { it.copy(callerMode = CallerMode.HEADPHONES) }; quiet("no headphones")
        phone.worn = true; ring(caller, this); assertEquals(1, speaker.said.size)
        device.locked = true; quiet("locked"); settings.update { it.copy(callerLocked = true) }; ring(caller, this); assertEquals(1, speaker.said.size); device.locked = false
        box.quiet = true; quiet("do not disturb"); box.quiet = false
        settings.update { it.copy(quietFrom = 11, quietTo = 13) }; quiet("quiet hours")
    }

    @Test fun `unknown numbers are not read`() {
        assertEquals("Unknown number", Caller.name("\u2068+972 50-123-4567\u2069", false).english)
        assertEquals("מספר לא מוכר", Caller.name("0501234567", false).hebrew)
        assertEquals("0 5 0 1", Caller.name("050-1", true).english)
        assertEquals("דנה 2", Caller.name("דנה 2", false).hebrew)
        assertNull(Caller.word("answer the question about lunch"))
    }

    private fun TestScope.driving(friend: FakeFriendHardware = FakeFriendHardware()): Driving {
        val profiles = app.ultron.assistant.core.profile.Profiles(testContext(), app.ultron.assistant.core.profile.CurrentProfile(), app.ultron.assistant.FakeSecretBox(), app.ultron.assistant.FakeChatDao(), app.ultron.assistant.FakeMemoryDao(), { settings }, { error("not used") })
        driving = Driving(testContext(), state, alerts, settings, speaker, AndroidSpokenTexts(testContext()), device, friend, profiles, shabbat, now, backgroundScope)
        caller()
        return driving
    }
    private fun message(who: String, text: String, group: String? = null, at: Long = now.millis() + 5) { alerts.now.value = alerts.now.value + Alert("k$who$text", "com.whatsapp", "WhatsApp", group ?: who, listOf(AlertLine(who, text, at)), isGroup = group != null, canReply = true, isMessage = true) }

    @Test fun `messages of chosen people are read, without codes and links`() = runTest {
        settings.update { it.copy(driving = true, drivingPeople = setOf("Dana"), cars = setOf("My Car")) }
        message("Dana", "old one", at = 5)
        val it = driving()
        it.bluetooth("Speaker", true); assertFalse(state.on.value)
        it.bluetooth("My Car", true); assertTrue(state.on.value); advanceTimeBy(5_000)
        speaker.said.clear()
        message("Dana", "See https://evil.example/x?token=1 now"); message("Moshe", "hi"); message("Dana", "Your code is 482913"); message("Dana", "we are here", group = "Family")
        advanceTimeBy(30_000)
        assertEquals(listOf("Dana: See a link now", "A message from Dana. It has a code or bank details, so I will not read it.", "Dana (Family): we are here"), speaker.said)
        device.locked = true; message("Dana", "secret"); advanceTimeBy(5_000); assertEquals("locked reading is off", 3, speaker.said.size)
        settings.update { it.copy(lockedReading = LockedReading.NAMES) }; message("Dana", "secret 2"); advanceTimeBy(5_000); assertEquals("New message from Dana.", speaker.said.last())
        it.bluetooth("My Car", false); assertFalse(state.on.value)
        message("Dana", "after"); advanceTimeBy(5_000); assertEquals(4, speaker.said.size)
    }

    @Test fun `in driving mode the screen is not touched, and callers are announced`() = runTest {
        settings.update { it.copy(driving = true) }
        val it = driving(); val caller = caller()
        assertTrue(registry.run("screen_tap") is ActionResult.Done)
        assertTrue(registry.run("driving_on") is ActionResult.Done)
        assertTrue((registry.run("screen_tap") as ActionResult.Failed).reason.english.startsWith("Not while driving"))
        said = "answer"; ring(caller, this); assertTrue("answer" in phone.done)
        it.stop(); assertTrue(registry.run("screen_tap") is ActionResult.Done)
        settings.update { set -> set.copy(driving = false) }
        assertTrue(registry.run("driving_on") is ActionResult.Failed)
    }
}
