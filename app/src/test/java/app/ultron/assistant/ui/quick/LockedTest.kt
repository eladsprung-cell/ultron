package app.ultron.assistant.ui.quick

import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import app.ultron.assistant.FakeAlerts
import app.ultron.assistant.FakeBrain
import app.ultron.assistant.FakePreferences
import app.ultron.assistant.FakeSecretBox
import app.ultron.assistant.R
import app.ultron.assistant.actions.NotificationActions
import app.ultron.assistant.core.action.ActionRegistry
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.brain.Summarizer
import app.ultron.assistant.core.messages.Alert
import app.ultron.assistant.core.messages.AlertLine
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.security.ApiKeyStore
import app.ultron.assistant.core.settings.LockedReading
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.testContext
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private class LockedPhone(var locked: Boolean = true, var opens: Boolean = true) : DeviceState {
    var asked = 0
    override fun isGranted(permission: AppPermission) = true
    override fun isOnline() = true
    override fun isLocked() = locked
    override suspend fun unlock(): Boolean { asked++; if (opens) locked = false; return opens }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = android.app.Application::class)
class LockedTest {
    private val phone = LockedPhone()
    private val ran = mutableListOf<String>()
    private val settings = SettingsStore(FakePreferences())

    private fun send() = action("send_it", "שליחה", "Sends", text("message", "מה", "What"), unlock = true, confirm = true) { ran += it.text("message"); done("כן", "Yes") }

    @Test fun `after unlocking, the same command continues`() = runTest {
        val registry = ActionRegistry(setOf(send(), action("light", "אור", "Light") { ran += "light"; done("כן", "Yes") }), phone)
        registry.run("light")
        assertEquals(0, phone.asked)
        val ask = registry.run("send_it", mapOf("message" to "hi"), byUser = true) as ActionResult.ConfirmationRequired
        assertEquals(1, phone.asked)
        registry.confirm(ask.pending)
        assertEquals(listOf("light", "hi"), ran)
    }

    @Test fun `a cancelled unlock cancels the action, also between the question and the yes`() = runTest {
        val registry = ActionRegistry(setOf(send()), phone)
        phone.opens = false
        assertEquals(ActionResult.UnlockRequired, registry.run("send_it", mapOf("message" to "hi"), byUser = true))
        phone.locked = false
        val ask = registry.run("send_it", mapOf("message" to "hi"), byUser = true) as ActionResult.ConfirmationRequired
        phone.locked = true
        assertEquals(ActionResult.UnlockRequired, registry.confirm(ask.pending))
        assertTrue(ran.isEmpty())
    }

    @Test fun `reading notifications on a locked phone follows the choice`() = runTest {
        val alerts = FakeAlerts(listOf(Alert("k", "com.whatsapp", "WhatsApp", "Noa", listOf(AlertLine("Noa", "The party is a secret", 5)), canReply = true, isMessage = true)))
        val brain = FakeBrain()
        val registry = ActionRegistry(NotificationActions(alerts, settings, ApiKeyStore(testContext(), FakeSecretBox()), Summarizer(brain), phone).actions.toSet(), phone)
        phone.opens = false
        assertTrue(registry.run("messages_missed", byUser = true) is ActionResult.Failed)
        assertEquals(1, phone.asked)
        settings.update { it.copy(lockedReading = LockedReading.NAMES) }
        for (id in listOf("messages_missed", "messages_read")) {
            val said = (registry.run(id, byUser = true) as ActionResult.Done).message!!.english
            assertTrue(said, "Noa (WhatsApp)" in said && "secret" !in said)
        }
        settings.update { it.copy(lockedReading = LockedReading.FULL) }
        assertTrue("secret" in (registry.run("messages_read", byUser = true) as ActionResult.Done).message!!.english)
        assertTrue(brain.requests.isEmpty())
        // The AI cannot switch the hiding off by itself.
        settings.update { it.copy(lockedReading = LockedReading.NAMES) }
        assertTrue(registry.run("messages_read", mapOf("names" to false)) is ActionResult.InvalidArguments)
    }
}
