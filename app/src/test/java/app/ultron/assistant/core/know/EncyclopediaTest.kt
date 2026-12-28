package app.ultron.assistant.core.know

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EncyclopediaTest {
    @Test fun `the thing that is meant is found`() {
        val wrong = mapOf(
            "gravity" to "Gravity", "Einstein" to "Albert Einstein", "a black hole" to "Black hole", "penguins" to "Penguin", "the moon" to "Moon",
            "Leonardo da Vinci" to "Leonardo da Vinci", "Mozart" to "Wolfgang Amadeus Mozart",
            "אלברט איינשטיין" to "אלברט איינשטיין", "חור שחור" to "חור שחור", "הכבידה" to "כבידה", "דוד בן גוריון" to "דוד בן-גוריון",
            "כלב" to "כלב הבית", "הר געש" to "הר געש", "מוצרט" to "וולפגנג אמדאוס מוצרט", "פיצה" to "פיצה",
        ).mapNotNull { (said, title) -> Encyclopedia.find(said)?.title.let { found -> "$said -> $found, expected $title".takeIf { found != title } } }
        assertEquals("", wrong.joinToString("\n"))
        assertEquals("אלברט איינשטיין", Encyclopedia.find("איינשטיין")?.let { if (it.title.startsWith("אריק")) it.other else it.title })
        for (nothing in listOf("asdkjh", "קשקושבלבוש", "x", "", "this", "it", "my day", "הרעש הזה", "הפגישה שלי")) assertNull(nothing, Encyclopedia.find(nothing))
    }

    @Test fun `it is quick`() {
        Encyclopedia.find("nothing at all")
        val start = System.nanoTime()
        Encyclopedia.find("קשקושבלבוש")
        val took = (System.nanoTime() - start) / 1_000_000
        println("whole file: $took ms")
        assertTrue("$took ms", took < 1500)
    }
}
