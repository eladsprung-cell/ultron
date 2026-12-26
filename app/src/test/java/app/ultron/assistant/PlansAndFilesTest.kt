package app.ultron.assistant

import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.day.Bound
import app.ultron.assistant.core.day.DayItem
import app.ultron.assistant.core.day.DayPlans
import app.ultron.assistant.core.day.Wish
import app.ultron.assistant.core.files.FileKind
import app.ultron.assistant.core.files.FileRules
import app.ultron.assistant.core.files.FileWish
import app.ultron.assistant.core.guide.HelpTopics
import app.ultron.assistant.core.looks.Festivals
import app.ultron.assistant.core.looks.Holiday
import app.ultron.assistant.core.messages.ChatApp
import app.ultron.assistant.core.names.UsualApp
import app.ultron.assistant.core.names.UsualApps
import app.ultron.assistant.core.phone.Trail
import app.ultron.assistant.core.settings.UltronSettings
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Plans, files, habits of writing and the way back: rules that are only code. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class PlansAndFilesTest {
    private val now = LocalDateTime.of(2026, 12, 23, 18, 0)
    private val today = now.toLocalDate()
    private val tomorrow = today.plusDays(1)
    private fun meeting(name: String, hour: Int, minutes: Long, travels: Boolean = false) = DayItem(name, tomorrow.atTime(hour, 0), minutes, Bound.FIXED, travels)

    @Test fun `wishes are put around the meetings, and an hour that was said stays`() {
        val plan = DayPlans.arrange(tomorrow, now, listOf(meeting("Doctor", 10, 60, travels = true)), listOf(Wish("clean", 60), Wish("study", 120), Wish("run", 30, tomorrow.atTime(7, 0)), Wish("film", 90, tomorrow.atTime(22, 0))))
        assertEquals(emptyList<Wish>(), plan.left)
        fun at(name: String) = plan.items.single { it.name == name }.start.toLocalTime().toString()
        assertEquals("07:00", at("run")); assertEquals("22:00", at("film")); assertEquals("08:00", at("clean")); assertEquals("11:30", at("study"))
        assertEquals(plan.items.sortedBy { it.start }, plan.items)
        plan.items.zipWithNext().forEach { (a, b) -> assertTrue("${a.name} and ${b.name}", a.end <= b.start) }
    }

    @Test fun `what does not fit is said, and today begins now`() {
        val full = DayPlans.arrange(tomorrow, now, listOf(meeting("Work", 8, 14 * 60)), listOf(Wish("clean", 60)))
        assertEquals(listOf("clean"), full.left.map { it.name }); assertTrue("There was no room for: clean." in full.words().english)
        val evening = DayPlans.arrange(today, now.plusMinutes(7), emptyList(), listOf(Wish("clean", 60)))
        assertEquals(today.atTime(18, 15), evening.items.single().start)
    }

    @Test fun `one sentence becomes several wishes`() {
        fun wishes(text: String) = DayPlans.wishes(text, now, tomorrow).map { Triple(it.name, it.minutes, it.at?.toLocalTime()?.toString()) }
        assertEquals(listOf(Triple("go to the post office", 45L, null), Triple("study", 120L, null)), wishes("I need to go to the post office and study for 2 hours"))
        assertEquals(listOf(Triple("run", 45L, "07:00"), Triple("clean the kitchen", 30L, null)), wishes("run at 7 am, clean the kitchen for 30 minutes"))
        assertEquals(listOf("קנות חלב", "למוד"), wishes("אני צריך לקנות חלב וללמוד שעתיים").map { it.first.removePrefix("ל") })
        assertEquals(120L, wishes("אני צריך לקנות חלב וללמוד שעתיים").last().second)
    }

    @Test fun `a file is asked for by its day and its name`() {
        fun wish(text: String) = FileWish.read(FileKind.PDF, text, now)
        wish("the pdf from yesterday").let { assertEquals(today.minusDays(1).atStartOfDay(), it.from); assertEquals(today.atStartOfDay(), it.to); assertEquals("", it.name) }
        wish("the contract from last week").let { assertEquals(now.minusDays(7), it.from); assertEquals("contract", it.name) }
        wish("the day before yesterday").let { assertEquals(today.minusDays(2).atStartOfDay(), it.from); assertEquals(today.minusDays(1).atStartOfDay(), it.to) }
        wish("החוזה מאתמול").let { assertEquals(today.minusDays(1).atStartOfDay(), it.from); assertTrue(it.name.endsWith("חוזה")) }
        wish("my last pdf").let { assertNull(it.from); assertEquals("", it.name) }
    }

    @Test fun `hidden folders, banks and payment apps are never searched`() {
        assertTrue(FileRules.allowed("DCIM/Camera/", "a.jpg", "com.sec.android.app.camera"))
        for ((path, name, owner) in listOf(Triple("DCIM/.thumbs/", "a.jpg", null), Triple("DCIM/Secure Folder/", "a.jpg", null), Triple("Download/", ".a.jpg", null), Triple("Pictures/Leumi Bank/", "a.jpg", null), Triple("Pictures/", "a.jpg", "com.paybox"), Triple("כספת/", "a.jpg", null)))
            assertFalse("$path $name $owner", FileRules.allowed(path, name, owner))
    }

    @Test fun `the usual app is known after two messages, and never when two are equal`() {
        assertNull(UsualApp("Dani", counts = mapOf(ChatApp.WHATSAPP to 1)).app)
        assertEquals(ChatApp.WHATSAPP, UsualApp("Dani", counts = mapOf(ChatApp.WHATSAPP to 3, ChatApp.SMS to 2)).app)
        assertNull(UsualApp("Dani", counts = mapOf(ChatApp.WHATSAPP to 2, ChatApp.SMS to 2)).app)
        val all = listOf(UsualApp("Dani Cohen", ChatApp.SMS, mapOf(ChatApp.WHATSAPP to 3)), UsualApp("אמא"))
        assertEquals(all, UsualApps.read(UsualApps.write(all)))
        assertEquals(emptyList<UsualApp>(), UsualApps.read("broken\nDani\tX")); assertEquals(null, UsualApps.read("Dani\tNOTHING\tWHATSAPP:x,y").single().app)
    }

    @Test fun `next app goes forward only after going back`() {
        val trail = Trail(3)
        listOf("maps", "chat", "bank").forEach(trail::opened); assertNull(trail.next())
        trail.opened("chat"); assertEquals("bank", trail.next()); trail.opened("maps"); assertEquals("chat", trail.next())
        // Another app begins a new way, and the list stays short.
        trail.opened("mail"); assertNull(trail.next()); listOf("a", "b", "c").forEach(trail::opened); trail.opened("b"); trail.opened("a"); assertEquals("b", trail.next())
        trail.clear(); assertNull(trail.next())
    }

    @Test fun `a birthday on February 29 is on the 28th in other years`() {
        val set = UltronSettings(holidayLooks = true, birthday = "02-29")
        assertEquals(Holiday.BIRTHDAY, Festivals.today(set, LocalDate.of(2028, 2, 29))?.holiday); assertNull(Festivals.today(set, LocalDate.of(2028, 2, 28)))
        assertEquals(Holiday.BIRTHDAY, Festivals.today(set, LocalDate.of(2027, 2, 28))?.holiday)
        assertNull(Festivals.today(set.copy(holidayLooks = false), LocalDate.of(2028, 2, 29)))
    }

    @Test fun `questions about Ultron find their help, and questions about the world do not`() {
        for (yes in listOf("what can you do in my free time", "how does the qr thing work", "why is a barcode opened only after a question", "איך משחקים", "איך עובד הברקוד")) assertTrue(yes, HelpTopics.find(yes) != null)
        for (no in listOf("how do I boil an egg", "who was Napoleon", "איך מבשלים אורז", "")) assertNull(no, HelpTopics.find(no))
    }

    @Test fun `the plan is told in both languages`() {
        val words = DayPlans.arrange(tomorrow, now, listOf(meeting("Doctor", 10, 60, travels = true)), emptyList(), noCalendar = true).words()
        assertEquals(LocalizedText("• 10:00-11:00 Doctor (השארתי זמן לדרך)\nאין לי הרשאה ליומן, אז הוא לא כאן.", "• 10:00-11:00 Doctor (with time to get there)\nI have no permission for the calendar, so it is not here."), words)
    }
}
