package app.ultron.assistant.actions

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import app.ultron.assistant.FakeAlarmClock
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

    @Test fun `two people with the same name are offered`() = runTest {
        val choice = (calls.run("call_contact", mapOf("contact" to "Dani")) as ActionResult.ChoiceRequired).pending
        assertEquals(2, choice.options.size)
        assertNull(lastIntent())
    }

    @Test fun `numbers work without the contacts permission`() = runTest {
        val asked = calls.run("call_contact", mapOf("contact" to "050 123 4567"))
        assertTrue(asked is ActionResult.ConfirmationRequired)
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
        val actions = registry(ListActions(lists))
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

    @Test fun `timers are found by name`() = runTest {
        var now = 0L
        val scheduler = Scheduler(FakeScheduleDao(), FakeAlarmClock(), FakeNotifier()) { now }
        val timers = registry(TimerActions(scheduler) { now })
        timers.run("timer_start", mapOf("seconds" to 600.0, "name" to "pasta"))
        timers.run("timer_start", mapOf("seconds" to 420.0))
        now = 60_000
        assertEquals("pasta: 9 minutes left. 6 minutes left.", timers.run("timer_status").english())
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
