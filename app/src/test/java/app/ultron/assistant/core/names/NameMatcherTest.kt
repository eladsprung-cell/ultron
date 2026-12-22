package app.ultron.assistant.core.names

import org.junit.Assert.assertEquals
import org.junit.Test

class NameMatcherTest {
    private fun find(wanted: String, vararg names: String) = NameMatcher.find(wanted, names.toList()) { listOf(it) }

    @Test fun `finds names across Hebrew and English`() {
        val people = arrayOf("Dani Cohen", "Moshe", "Yossi", "Rachel", "Sarah Levi", "David", "Michal", "Noa", "Avi", "Shlomi", "Itzik", "Tomer", "Yael", "Chen")
        mapOf(
            "דני" to "Dani Cohen", "משה" to "Moshe", "יוסי" to "Yossi", "רחל" to "Rachel", "שרה לוי" to "Sarah Levi", "דוד" to "David",
            "מיכל" to "Michal", "נועה" to "Noa", "אבי" to "Avi", "שלומי" to "Shlomi", "איציק" to "Itzik", "תומר" to "Tomer", "יעל" to "Yael", "חן" to "Chen",
        ).forEach { (hebrew, english) ->
            assertEquals(hebrew, listOf(english), find(hebrew, *people))
        }
        assertEquals(listOf("משה כהן"), find("Moshe Cohen", "משה כהן", "דוד לוי", "מאיה"))
        assertEquals(listOf("ספוטיפיי"), find("Spotify", "ספוטיפיי", "וואטסאפ", "יוטיוב"))
        assertEquals(listOf("WhatsApp"), find("וואטסאפ", "WhatsApp", "Waze", "Wolt"))
    }

    @Test fun `asks when several fit equally`() {
        assertEquals(setOf("Dani Cohen", "Dani Levi"), find("Dani", "Dani Cohen", "Dani Levi", "Dana").toSet())
    }

    @Test fun `an exact name wins and strangers do not match`() {
        assertEquals(listOf("Dan"), find("Dan", "Dan", "Dana", "Dani"))
        assertEquals(emptyList<String>(), find("your mind", "WhatsApp", "Camera", "YouTube", "Clock", "Maps"))
        assertEquals(emptyList<String>(), find("הלב", "WhatsApp", "גלריה", "YouTube", "שעון"))
    }
}
