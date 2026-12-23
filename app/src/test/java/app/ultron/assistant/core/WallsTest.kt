package app.ultron.assistant.core

import app.ultron.assistant.core.profile.KID_CHOICES
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Rules about which part of the app may know which. Whoever breaks one breaks a promise to the user. */
class WallsTest {
    private val code = File("src/main/java/app/ultron/assistant")
    private fun imports(folder: String) = File(code, folder).walk().filter { it.extension == "kt" }.flatMap { file -> file.readLines().filter { "app.ultron.assistant." in it }.map { "${file.name}: $it" } }.toList()

    @Test fun `a friend's message cannot reach commands, the chat or the AI`() {
        val bad = Regex("""ChatEngine|CommandEngine|ActionRegistry|Routines|AppTasks|core\.(?:brain|control|teach)\b""")
        val found = imports("core/friends").filter { bad.containsMatchIn(it) }
        assertTrue(imports("core/friends").isNotEmpty())
        assertEquals(emptyList<String>(), found)
    }

    @Test fun `text from the screen, pictures and saved things cannot run actions`() {
        val found = (imports("core/look") + imports("core/saved") + listOf("OfferRules.kt", "HelperMemory.kt").flatMap { name -> File(code, "core/helper/$name").readLines().filter { "app.ultron.assistant." in it } })
            .filter { Regex("""ActionRegistry|CommandEngine|ChatEngine|AppTasks""").containsMatchIn(it) }
        assertEquals(emptyList<String>(), found)
    }

    @Test fun `Kids Mode has nothing that sends, reads private things, or costs money`() {
        val bad = Regex("""send|call|sms|whatsapp|message|delete|memory|remember|saved|screen|taught|teach|friend|own_app|look|helper|transit|bus|train|taxi|ride|buy|pay|lock|hub|contact|calendar|clipboard|note""")
        assertEquals(emptyList<String>(), KID_CHOICES.filter { bad.containsMatchIn(it) })
    }
}
