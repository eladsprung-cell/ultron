package app.ultron.assistant.core.dictation

import app.ultron.assistant.FakeDevice
import app.ultron.assistant.FakeEars
import app.ultron.assistant.FakeField
import app.ultron.assistant.FakePreferences
import app.ultron.assistant.FakeSender
import app.ultron.assistant.actions.DictationActions
import app.ultron.assistant.core.action.ActionRegistry
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.permission.PermissionManager
import app.ultron.assistant.core.phone.ScreenControl
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.SpeechEvent
import app.ultron.assistant.core.wake.Wake
import app.ultron.assistant.testContext
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = android.app.Application::class)
class DictationSessionTest {
    private val scope = TestScope(UnconfinedTestDispatcher())
    private val field = FakeField()
    private val ears = FakeEars()
    private val wake = Wake(testContext()) { error("not used") }
    private val dictation = Dictation(field, ears, SettingsStore(FakePreferences()), wake, PermissionManager(testContext()), scope).apply { blocked = { null } }

    private fun hear(vararg events: SpeechEvent, then: suspend FlowCollector<SpeechEvent>.() -> Unit = {}) {
        ears.next = flow {
            events.forEach { emit(it) }
            then()
            awaitCancellation()
        }
        dictation.start()
        scope.runCurrent()
    }

    private fun partial(text: String) = SpeechEvent.Partial(text)
    private fun said(text: String) = SpeechEvent.Final(text)

    @Test fun `text appears while speaking, at the cursor, and nothing else changes`() = scope.runTest {
        field.before = "Hi Dani,"
        field.after = " Bye"
        hear(partial("I am"), partial("I am coming"), said("I am coming"), said("period"))
        assertEquals("Hi Dani, I am coming. Bye", field.before + field.after)
        assertTrue("Hi Dani, I am Bye" in field.seen)
        assertTrue(field.seen.all { it.startsWith("Hi Dani,") && it.endsWith(" Bye") })
        dictation.close()
    }

    @Test fun `delete all removes only what was dictated now`() = scope.runTest {
        field.before = "Old text."
        hear(said("new words"), said("delete all"))
        assertEquals("Old text.", field.before)
        dictation.edit(Edit.DeleteWord)
        assertEquals("Old text.", field.before)
        dictation.edit(Edit.Undo)
        assertEquals("Old text.", field.before.take(9))
        dictation.close()
    }

    @Test fun `typing by hand in the middle is respected`() = scope.runTest {
        hear(said("one two")) {
            field.before += " typed"
            emit(said("three"))
            emit(said("delete all"))
        }
        assertEquals("One two typed", field.before)
        dictation.close()
    }

    @Test fun `an app that changes the text does not double it`() = scope.runTest {
        hear(partial("hello")) {
            field.before = "HELLO!"
            emit(partial("hello world"))
            emit(said("hello world"))
        }
        assertEquals("HELLO! World", field.before)
        dictation.close()
    }

    @Test fun `never in password fields`() = scope.runTest {
        field.secret = true
        hear(said("my secret"))
        assertEquals("", field.before)
        assertEquals(DictationProblem.PASSWORD, dictation.state.value.problem)
        field.secret = false
        hear(said("ok")) {
            field.secret = true
            emit(said("secret"))
        }
        assertEquals("Ok", field.before)
        dictation.close()
    }

    @Test fun `it stops when another app comes to the front`() = scope.runTest {
        hear(said("ok")) {
            field.app = "com.other"
            field.before = ""
            emit(said("wrong place"))
        }
        assertEquals("", field.before)
        assertFalse(dictation.state.value.listening)
        dictation.close()
    }

    @Test fun `done closes, send asks the registry, and the wake word gets the microphone back`() = scope.runTest {
        var sends = 0
        dictation.onSend = { sends++ }
        hear(said("on my way Ultron send"))
        assertEquals("On my way", field.before)
        assertEquals(1, sends)
        hear(said("done"))
        assertFalse(dictation.state.value.open)
        assertFalse(wake.testing.value)
    }

    // ---- sending

    private val sender = FakeSender()
    private val device = FakeDevice()
    private val registry = ActionRegistry(
        DictationActions(testContext(), DictationStarter(dictation, ScreenControl(), { error("not used") }, scope), sender).actions.toSet(), device,
    )

    @Test fun `only the user, only in an open chat, sends without a question`() = scope.runTest {
        sender.result = SendCheck.Ready("com.whatsapp", chat = true)
        assertTrue(registry.run("send_text") is ActionResult.ConfirmationRequired) // The AI chose it.
        assertEquals(0, sender.pressed)
        assertTrue(registry.run("send_text", byUser = true) is ActionResult.Done)
        assertEquals(1, sender.pressed)
        sender.result = SendCheck.Ready("com.google.android.gm", chat = false)
        assertTrue(registry.run("send_text", byUser = true) is ActionResult.ConfirmationRequired)
        assertEquals(1, sender.pressed)
        listOf(SendCheck.Empty, SendCheck.NoButton, SendCheck.NoField, SendCheck.Secret, SendCheck.Payment).forEach {
            sender.result = it
            assertTrue(registry.run("send_text", byUser = true) is ActionResult.Failed)
        }
        assertEquals(1, sender.pressed)
    }

    private fun spot(id: String, label: String = "", left: Int = 900, top: Int = 2000, clickable: Boolean = true) = Spot(id, label, clickable, true, left, top, left + 100, top + 100)
    private val entry = spot("entry", left = 100)

    @Test fun `the send button is found by name, and never guessed`() {
        assertEquals("send", SendButton.find(entry, listOf(entry, spot("send"), spot("emoji"), spot("camera_btn", "Camera")))?.id)
        assertEquals("שליחה", SendButton.find(entry, listOf(entry, spot("", "שליחה")))?.label)
        assertEquals(null, SendButton.find(entry, listOf(entry, spot("voice_note_btn", "Voice message"), spot("x", "Send money"), spot("y", "Resend code"))))
        assertEquals(null, SendButton.find(entry, listOf(entry, spot("send"), spot("send_button", top = 2010))))
        assertEquals(2000, SendButton.find(entry, listOf(entry, spot("send"), spot("send", top = 200)))?.top)
    }

    @Test fun `comments and email are not a chat`() {
        val send = spot("send")
        assertTrue(SendButton.isOpenChat("com.whatsapp", entry, send))
        assertFalse(SendButton.isOpenChat("com.whatsapp", spot("caption", left = 100), send))
        assertFalse(SendButton.isOpenChat("com.google.android.gm", entry, send))
        assertFalse(SendButton.isOpenChat("com.instagram.android", spot("layout_comment_thread_edittext", left = 100), send))
        assertTrue(SendButton.isOpenChat("com.instagram.android", spot("row_thread_composer_edittext", left = 100), send))
        assertFalse(SendButton.isOpenChat("com.whatsapp", entry, spot("send", top = 100)))
    }

    @Test fun `money apps are recognized`() {
        assertTrue(isMoneyApp("com.bankhapoalim.app") && isMoneyApp("com.paypal.android") && isMoneyApp("com.bnhp.payments.paymentsapp"))
        assertFalse(isMoneyApp("com.whatsapp") || isMoneyApp("com.android.chrome"))
    }
}
