package app.ultron.assistant.core.control

import app.ultron.assistant.FakeBrain
import app.ultron.assistant.FakeDevice
import app.ultron.assistant.FakePreferences
import app.ultron.assistant.FakeSpeaker
import app.ultron.assistant.actions.SettingActions
import app.ultron.assistant.core.action.ActionRegistry
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.failed
import app.ultron.assistant.core.action.number
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.chat.AndroidSpokenTexts
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.testContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A pretend settings app. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class PhoneSettingsTest {
    private val settings = SettingsStore(FakePreferences())
    private val device = FakeDevice()
    private val tapped = mutableListOf<String>()
    private var view = page()
    private var works = true
    private val screen = object : Screen {
        override var ready = true
        override fun read() = view
        override fun tap(item: ScreenItem): Boolean {
            tapped += item.label
            if (works) view = view.copy(items = view.items.map { if (it.number == item.number && it.checked != null) it.copy(checked = !it.checked) else it })
            return true
        }
        override fun type(item: ScreenItem, text: String): Boolean { view = page(ScreenItem(1, text, field = true, top = 10, bottom = 90), ScreenItem(2, "Screen lock, Lock screen", clickable = true, top = 100), ScreenItem(3, "Sleep, Modes and Routines", clickable = true, top = 200)); return true }
        override fun enter(item: ScreenItem) = true
        override suspend fun picture() = null
    }
    private fun page(vararg items: ScreenItem, app: String = "com.android.settings") = ScreenView(app, "Settings", items.toList())
    private fun row(number: Int, label: String, on: Boolean?, top: Int = number * 100) = ScreenItem(number, label, clickable = true, checked = on, top = top, bottom = top + 90, right = 1000)

    private lateinit var tasks: AppTasks
    private lateinit var registry: ActionRegistry
    private fun TestScope.begin(): ActionRegistry {
        val tap = action("screen_tap", "לחיצה", "Taps", number("number", "מספר", "Number"), text("name", "שם", "Name")) { arguments ->
            val item = view.items.first { it.number == arguments.number("number").toInt() }
            when (val verdict = Safety.tap(view, item, "app.ultron.assistant")) { is Verdict.Blocked -> failed(verdict.why.hebrew, verdict.why.english); else -> { screen.tap(item); done("כן", "Yes") } }
        }
        val type = action("screen_type", "כתיבה", "Types", number("number", "מספר", "Number"), text("text", "טקסט", "Text")) { arguments -> screen.type(view.items.first { it.number == arguments.number("number").toInt() }, arguments.text("text")); done("כן", "Yes") }
        tasks = AppTasks({ registry }, screen, FakeBrain(), { _, _ -> true }, settings, FakeSpeaker(), AndroidSpokenTexts(testContext()), backgroundScope, NoTaught)
        registry = ActionRegistry(setOf(tap, type) + SettingActions(testContext(), { tasks }, screen, settings).actions, device)
        return registry
    }
    private suspend fun TestScope.switch(kind: String, on: Boolean): String {
        val result = registry.run("phone_switch", mapOf("kind" to kind, "on" to on))
        if (result is ActionResult.ConfirmationRequired) registry.confirm(result.pending)
        advanceTimeBy(60_000)
        return tasks.state.value.result?.english.orEmpty()
    }

    @Test fun `a switch is pressed once, and only believed when it moved`() = runTest {
        settings.update { it.copy(settingsByVoice = true) }; begin()
        view = page(ScreenItem(1, "Bluetooth", top = 10, bottom = 60), row(2, "On", true), row(3, "Dana's earbuds", null))
        assertEquals("Bluetooth is off.", switch("bluetooth", false)); assertEquals(listOf("On"), tapped)
        assertEquals("Bluetooth is already off.", switch("bluetooth", false)); assertEquals(1, tapped.size)
        works = false
        assertTrue(switch("bluetooth", true), "cannot see that" in tasks.state.value.result!!.english)
        view = page(row(1, "Wi-Fi", null), row(2, "Airplane mode", false)); works = true
        assertEquals("Airplane mode is on.", switch("airplane", true))
        view = page(row(1, "Something else", true)); tapped.clear()
        assertTrue(switch("dark_mode", true).startsWith("I did not find")); assertTrue(tapped.isEmpty())
    }

    @Test fun `it asks before what can cut the user off`() = runTest {
        settings.update { it.copy(settingsByVoice = true) }; begin()
        suspend fun asks(kind: String, on: Boolean) = registry.run("phone_switch", mapOf("kind" to kind, "on" to on)) is ActionResult.ConfirmationRequired
        for ((kind, on) in listOf("airplane" to true, "airplane" to false, "wifi" to false, "mobile_data" to false, "hotspot" to true)) assertTrue(kind, asks(kind, on))
        for ((kind, on) in listOf("wifi" to true, "bluetooth" to false, "dark_mode" to true)) assertFalse(kind, asks(kind, on))
        // Off in Smart extras: only the page opens, and the finger of the user decides.
        settings.update { it.copy(settingsByVoice = false) }; tapped.clear()
        assertFalse(asks("airplane", true)); advanceTimeBy(20_000); assertTrue(tapped.isEmpty())
    }

    @Test fun `security settings are never touched`() = runTest {
        settings.update { it.copy(settingsByVoice = true) }; begin()
        for (name in listOf("Screen lock type", "סוג נעילת מסך", "Developer options", "Factory data reset", "Accounts and backup", "Fingerprints", "Permission manager", "אפשרויות מפתח", "נגישות", "Accessibility")) {
            assertTrue(name, Safety.tap(page(row(1, name, null)), row(1, name, null), "x") is Verdict.Blocked)
            assertTrue(name, registry.run("setting_find", mapOf("query" to name)) is ActionResult.Failed)
        }
        // The page itself, also when its switches have innocent names.
        view = page(ScreenItem(1, "Developer options", top = 10, bottom = 60), row(2, "On", true))
        assertTrue(Safety.tap(view, view.items[1], "x") is Verdict.Blocked)
        for (name in listOf("Bluetooth", "Dark mode", "Modes and Routines", "Sleep")) assertEquals(name, Verdict.Fine, Safety.tap(page(row(1, name, false)), row(1, name, false), "x"))
        // The same words in another app are no settings.
        assertEquals(Verdict.Fine, Safety.tap(page(row(1, "Accessibility", null), app = "org.wikipedia"), row(1, "Accessibility", null), "x"))
    }

    @Test fun `search finds the page and skips the lock`() = runTest {
        settings.update { it.copy(settingsByVoice = true) }; begin()
        view = page(ScreenItem(1, "", field = true, top = 10, bottom = 90))
        assertTrue(registry.run("setting_find", mapOf("query" to "sleep screen")) is ActionResult.Done)
        advanceTimeBy(60_000)
        assertEquals("Here it is: Sleep.", tasks.state.value.result?.english); assertEquals(listOf("Sleep, Modes and Routines"), tapped)
    }
}
