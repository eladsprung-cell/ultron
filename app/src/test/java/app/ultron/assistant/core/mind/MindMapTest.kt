package app.ultron.assistant.core.mind

import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MindMapTest {
    @Test fun `the same person is one dot, and a routine is linked to its app and place`() {
        val dots = MindMap.arrange(listOf(
            Found(DotKind.PERSON, "Dana", 2), Found(DotKind.PERSON, "dana "), Found(DotKind.APP, "Spotify"), Found(DotKind.PLACE, "Home"), Found(DotKind.APP, "Not"),
            Found(DotKind.ROUTINE, "Evening", text = "open Spotify\nHome"), Found(DotKind.ROUTINE, "Another", text = "nothing special"), Found(DotKind.MEMORY, "Dana likes tea"),
        ))
        assertEquals(DotKind.ME, dots[0].kind)
        assertEquals(3, dots.single { it.kind == DotKind.PERSON }.weight)
        fun linked(name: String) = dots.single { it.name == name }.links.map { dots[it].name }.toSet()
        assertEquals(setOf("Spotify", "Home"), linked("Evening")); assertEquals(emptySet<String>(), linked("Another")); assertEquals(setOf("Dana"), linked("Dana likes tea"))
    }

    @Test fun `many dots stay apart and inside`() {
        val dots = MindMap.arrange(DotKind.entries.drop(1).flatMap { kind -> (1..20).map { Found(kind, "$kind $it", it) } })
        assertEquals(1 + 7 * MindMap.MOST_OF_A_KIND, dots.size)
        assertTrue("the most used stay", dots.any { it.name == "PERSON 20" } && dots.none { it.name == "PERSON 1" })
        for (a in dots.indices) { assertTrue(hypot(dots[a].x, dots[a].y) <= 1); for (b in 0 until a) assertTrue("$a $b", hypot(dots[a].x - dots[b].x, dots[a].y - dots[b].y) > 0.08) }
    }
}
