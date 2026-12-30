package app.ultron.assistant.ui.settings

import app.ultron.assistant.testContext
import app.ultron.assistant.ui.nav.ALL_SCREENS
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class SettingsSearchTest {
    private val context = testContext()
    private val search = SettingsSearch(context)
    private val screens = File("src/main/java/app/ultron/assistant/ui")
    private fun name(id: Int) = context.resources.getResourceEntryName(id)

    @Test fun `settings are found in both languages, whatever the app speaks`() {
        for ((asked, wanted) in mapOf(
            "permissions" to "permissions", "הרשאות" to "permissions", "driving" to "driving_title", "נהיגה" to "driving_title", "learn my contacts" to "people_title", "אנשי הקשר" to "people_title",
            "own voice" to "ownvoice_title", "backup" to "backup", "גיבוי" to "backup", "SPARKS" to "sparks_title",
        )) assertTrue("$asked: ${search.find(asked).take(5).map { name(it.name) }}", search.find(asked).take(3).any { name(it.name) == wanted })
        assertTrue(search.find("qzxv").isEmpty()); assertTrue(search.find("  ").isEmpty())
    }

    @Test fun `every result opens a page that exists`() {
        assertEquals(emptySet<String>(), SETTINGS_INDEX.map { it.route }.toSet() - ALL_SCREENS.toSet() - setOf("catch_up", "look", "saved"))
    }

    @Test fun `the index knows every switch`() {
        val known = SETTINGS_INDEX.map { name(it.name) }.toSet()
        val switches = screens.walk().filter { it.extension == "kt" }.flatMap { Regex("""\bSwitchRow\(\s*R\.string\.(\w+)""").findAll(it.readText()).map { m -> m.groupValues[1] } }.toSet()
        assertTrue(switches.size > 100)
        assertEquals("Run python3 tools/settings/make_index.py", emptySet<String>(), switches - known - NOT_SETTINGS)
    }

    /** On 2.17.2 the button for permissions had a wrong name, and closed the whole app. */
    @Test fun `every button that opens a page has the name of a page`() {
        val pages = ALL_SCREENS + listOf("catch_up", "look", "saved", "lists", "messages", "mind", "chat", "settings", "smart_hub")
        val wrong = screens.walk().filter { it.extension == "kt" }.flatMap { file -> Regex("""\b(?:open|openPage|go)\("([a-z_/]+)"\)""").findAll(file.readText()).map { file.name to it.groupValues[1] } }.filter { it.second !in pages }.toList()
        assertEquals(emptyList<Pair<String, String>>(), wrong)
    }

    private companion object { /** These belong to the devices in the Home tab. */ val NOT_SETTINGS = setOf("hub_show_all", "hub_favourite", "hub_switcher", "hub_demo") }
}
