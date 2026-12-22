package app.ultron.assistant.core.saved

import app.ultron.assistant.core.control.Block
import app.ultron.assistant.core.control.ScreenItem
import app.ultron.assistant.core.control.ScreenView
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedTest {
    private fun view(vararg labels: String, app: String = "com.instagram.android", name: String = "Instagram", bar: String? = null) = ScreenView(
        app, name, listOfNotNull(bar?.let { ScreenItem(0, it, "url_bar", field = true) }) + labels.mapIndexed { i, label -> ScreenItem(i + 1, label) },
    )
    private fun read(view: ScreenView) = ScreenReader.read(view, "app.ultron.assistant", 1_000)
    private fun found(view: ScreenView) = (read(view) as ScreenFacts.Found).item

    @Test fun `a restaurant is saved with what matters`() {
        val item = found(view("Back", "Cafe Noa", "Follow", "1,234", "4.5", "Best brunch in town", "רחוב דיזנגוף 99, תל אביב", "03-522 1234", "Brunch ₪89", "Share"))
        assertEquals("Cafe Noa", item.title)
        assertEquals("רחוב דיזנגוף 99, תל אביב", item.address)
        assertEquals("03-522 1234", item.phone)
        assertEquals("₪89", item.price)
        assertNull("A rating is not a date", item.date)
        assertFalse(item.text.contains("Share"))
        assertEquals("Instagram", item.appName)
    }

    @Test fun `links, addresses and dates in both languages`() {
        assertEquals("https://ynet.co.il/food/1", found(view("A good article", bar = "ynet.co.il/food/1", app = "com.android.chrome")).link)
        assertEquals("https://example.com/a", found(view("Look at https://example.com/a.")).link)
        assertEquals("12 Baker Street, London", found(view("The museum", "12 Baker Street, London")).address)
        assertEquals("24 בדצמבר 20:30", found(view("הופעה של רותם", "24 בדצמבר 20:30")).date)
        assertEquals("24/12/2026", found(view("Party", "24/12/2026")).date)
    }

    @Test fun `passwords, logins, banks and codes are refused`() {
        assertEquals(ScreenFacts.Refused(Block.SECRET), read(view("Hello").copy(hasSecret = true)))
        assertEquals(ScreenFacts.Refused(Block.SECRET), read(view("Your verification code is 482913")))
        assertEquals(ScreenFacts.Refused(Block.SECRET), read(view("Authenticator", "482 913")))
        assertEquals(ScreenFacts.Refused(Block.SECRET), read(view("קוד האימות שלך הוא 482913")))
        assertEquals(ScreenFacts.Refused(Block.MONEY), read(view("Hello", app = "com.leumi.leumiwallet")))
        assertEquals(ScreenFacts.Unreadable, read(view()))
        assertEquals(ScreenFacts.Unreadable, read(view("Back", "Share", "12")))
        val item = found(view("Notes", "wifi password: hunter22", "key AIzaSyA1234567890123456789012345678901"))
        assertFalse(item.text, item.text.contains("hunter22") || item.text.contains("AIza"))
    }

    private val day = LocalDate.of(2026, 12, 22)
    private fun at(date: LocalDate) = date.atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    private val noa = SavedItem(1, "Cafe Noa", "Best brunch in town", address = "Dizengoff 99", app = "i", appName = "Instagram", savedAt = at(day))
    private val link = SavedItem(2, "Dani", "Look at this\nhttps://example.com/a", link = "https://example.com/a", appName = "WhatsApp", savedAt = at(day.minusDays(1)))
    private val shoes = SavedItem(3, "נעלי ריצה כחולות", "מבצע", price = "₪299", appName = "Chrome", savedAt = at(day.minusDays(3)), translated = "Blue running shoes")
    private fun search(text: String) = SavedSearch.find(text, listOf(noa, link, shoes), day, ZoneOffset.UTC).map { it.id }

    @Test fun `normal words find things, in both languages`() {
        assertEquals(listOf(1L), search("what was that restaurant?"))
        assertEquals(listOf(1L), search("איך קראו למסעדה ההיא"))
        assertEquals(listOf(1L), search("מה הייתה הכתובת ההיא"))
        assertEquals(listOf(2L), search("the link Dani sent"))
        assertEquals(listOf(2L), search("הלינק שדני שלח"))
        assertEquals(listOf(3L), search("the blue shoes"))
        assertEquals(listOf(3L), search("הנעליים הכחולות"))
        assertEquals(listOf(2L), search("what did I save yesterday"))
        assertEquals(listOf(1L), search("קפה נועה"))
    }

    @Test fun `it does not answer with something that does not fit`() {
        assertTrue(search("who won the game").isEmpty())
        assertTrue(search("the phone number").isEmpty())
        assertTrue(search("the link to the hotel").isEmpty())
        assertTrue(search("what was that").isEmpty())
    }
}
