package app.ultron.assistant.core.general

import app.ultron.assistant.core.command.CommandEngine
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Requests without a feature of their own. The report says which ones the phone understands alone, and never which ones Gemini would do. */
class RealRequestsTest {
    private val engine = CommandEngine()
    private val combined = listOf(
        "turn on do not disturb and set a timer for 50 minutes" to 2,
        "tell mom that I am late and turn on the flashlight" to 2,
        "add milk to the shopping list and remind me tomorrow at 9 to buy it" to 2,
        "open WhatsApp and turn the volume up" to 2,
        "turn off the flashlight, set an alarm for 7 and turn on do not disturb" to 3,
        "call dad and then add bread to the shopping list" to 2,
        "תפעיל נא לא להפריע ותפעיל טיימר ל-50 דקות" to 2,
        "תגיד לאמא שאני מאחר ותדליק את הפנס" to 2,
        "תוסיף חלב לרשימת הקניות ותזכיר לי מחר ב-9 לקנות אותו" to 2,
        "תפתח וואטסאפ ותגביר את העוצמה" to 2,
        "תכבה את הפנס, תעיר אותי ב-7 ותפעיל נא לא להפריע" to 3,
        "תתקשר לאבא ואז תוסיף לחם לרשימת הקניות" to 2,
    )
    private val abilities = listOf(
        "From now on, when I say study mode, turn on do not disturb and set a timer for 50 minutes" to "study mode",
        "when I say 'leaving', turn off the flashlight and read my shopping list" to "leaving",
        "מעכשיו, כשאני אומר 'מצב לימודים', תפעיל נא לא להפריע ותפעיל טיימר ל-50 דקות" to "מצב לימודים",
        "מהיום כשאני אומרת לילה שקט תכבה את הפנס ותעיר אותי ב-7" to "לילה שקט",
    )
    private val inApps = listOf(
        "sort my gallery by oldest first", "mute the family group in WhatsApp for a week", "change my Spotify playlist cover", "find the cheapest hotel in Eilat in Booking",
        "תשתיק את הקבוצה המשפחתית בוואטסאפ לשבוע", "תסדר את הגלריה לפי תאריך", "תחפש ביד שתיים אופניים עד 500 שקל", "תמצא לי מתכון לעוגה ביוטיוב ותשמור אותו",
    )

    @Test fun `what the phone understands alone`() {
        val report = mutableListOf<String>()
        val wrong = mutableListOf<String>()
        combined.forEach { (text, parts) -> engine.parse(text).map { it.id }.let { report += "$text -> $it"; if (it.size != parts) { wrong += "$text -> $it"; assertTrue("not even planned: $text", it.isEmpty() && engine.looksCombined(text)) } } }
        abilities.forEach { (text, name) -> engine.parse(text).single().let { report += "$text -> ${it.id} ${it.arguments}"; assertEquals(text, "ability_create" to name, it.id to it.arguments["name"]) } }
        inApps.forEach { text -> report += "$text -> ${engine.parse(text).map { it.id + it.arguments }} (needs Gemini when empty)" }
        File("build/real_requests.txt").writeText((report + "" + "Combined but only with Gemini:" + wrong).joinToString("\n"))
    }
}
