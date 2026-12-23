package app.ultron.assistant.core.phonetest

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.ultron.assistant.core.command.CommandEngine
import app.ultron.assistant.ui.nav.ALL_SCREENS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = android.app.Application::class)
class PhoneTestTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun `every sentence that the user is asked to say is a command`() {
        val commands = CommandEngine()
        PHONE_TESTS.filter { it.say != null }.forEach { test ->
            listOf(test.say!!.hebrew, test.say.english).forEach { assertEquals("${test.id}: $it", listOf(test.action), commands.parse(it).map { call -> call.id }) }
        }
    }

    @Test fun `the list is well made`() {
        assertEquals(PHONE_TESTS.size, PHONE_TESTS.map { it.id }.toSet().size)
        assertEquals(102, PHONE_TESTS.count { !it.long })
        PHONE_TESTS.mapNotNull { it.route }.forEach { assertTrue(it, it in ALL_SCREENS) }
        // The Hebrew and the English must both be there.
        PHONE_TESTS.flatMap { listOf(it.title, it.todo, it.expect) }.forEach { assertTrue(it.hebrew.any { c -> c in 'א'..'ת' } && it.english.none { c -> c in 'א'..'ת' }) }
    }

    @Test fun `answers are kept for the next time`() {
        PhoneTestBook(context).answer("widget", TestAnswer.BROKEN, "  too small ")
        val later = PhoneTestBook(context)
        assertEquals(TestAnswer.BROKEN to "too small", later.results.value.getValue("widget").let { it.answer to it.note })
        later.startOver()
        assertTrue(PhoneTestBook(context).results.value.isEmpty())
    }
}
