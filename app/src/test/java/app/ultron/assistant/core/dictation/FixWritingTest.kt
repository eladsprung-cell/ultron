package app.ultron.assistant.core.dictation

import app.ultron.assistant.FakeBrain
import app.ultron.assistant.FakeDevice
import app.ultron.assistant.FakeField
import app.ultron.assistant.FakePreferences
import app.ultron.assistant.FakeTranslator
import app.ultron.assistant.core.brain.Summarizer
import app.ultron.assistant.core.control.Screen
import app.ultron.assistant.core.control.ScreenItem
import app.ultron.assistant.core.control.ScreenView
import app.ultron.assistant.core.settings.SettingsStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** "Fix it" reads what I wrote. What it must never read, and what must never leave the phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class FixWritingTest {
    private val field = FakeField("i will be their at 8")
    private var view: ScreenView? = ScreenView("com.whatsapp", "WhatsApp", listOf(ScreenItem(1, "Dana", clickable = true), ScreenItem(2, "Message", field = true)))
    private val screen = object : Screen {
        override val ready = true
        override fun read() = view
        override fun tap(item: ScreenItem) = error("never taps")
        override fun type(item: ScreenItem, text: String) = error("never types")
        override fun enter(item: ScreenItem) = error("never presses enter")
        override suspend fun picture() = error("never takes a picture")
    }
    private val settings = SettingsStore(FakePreferences()); private val brain = FakeBrain(); private val device = FakeDevice()
    private val fix = FixWriting(field, screen, settings, Summarizer(brain), FakeTranslator(), device)
    private fun make(how: Rewrite = Rewrite.FIX) = runBlocking { fix.make(how) }
    private fun allow() = runBlocking { settings.update { it.copy(fixToCloud = true) } }
    private fun refused(what: String, how: Rewrite = Rewrite.FIX) { val made = make(how); assertTrue("$what: $made", made is Rewritten.No); assertEquals("$what: nothing left the phone", 0, brain.requests.size) }

    @Test fun `Gemini reads it only after it was allowed, and the text changes only later`() {
        refused("not allowed yet"); allow(); brain.script = { emit(app.ultron.assistant.core.brain.BrainEvent.Text("I will be there at 8.")) }
        assertEquals(Rewritten.Text("i will be their at 8", "I will be there at 8."), make()); assertEquals("i will be their at 8", field.before)
    }

    @Test fun `passwords, codes, banks and private screens are never read`() {
        allow()
        field.secret = true; refused("a password field"); field.secret = false
        field.open = false; refused("no field"); field.open = true
        field.before = ""; refused("empty")
        field.before = "my password is hunter22"; refused("a password in the text")
        field.before = "hello there"; field.app = "com.paypal.android.p2pmobile"; refused("a payment app"); field.app = "com.whatsapp"
        val open = view; view = null; refused("an unknown screen"); view = open!!.copy(hasSecret = true); refused("a secret on the screen"); view = open
        field.before = "a".repeat(1_501); refused("too long"); field.before = "hello there"
        device.online = false; refused("no internet")
    }

    @Test fun `translating stays on the phone`() {
        field.before = "בוקר טוב"
        assertEquals(Rewritten.Text("בוקר טוב", "Good morning"), make(Rewrite.ENGLISH)); refused("already Hebrew", Rewrite.HEBREW)
    }
}
