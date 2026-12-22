package app.ultron.assistant.core

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Android reads patterns with ICU, and these tests run on desktop Java. Java accepts a closing brace or
 * bracket without a backslash, and Android refuses it with an exception. In 1.0.1 that closed the app at
 * the first command, and no other test could notice.
 */
class AndroidPatternsTest {
    private val pattern = Regex("(?:Regex|Pattern\\.compile)\\(\\s*(\"\"\"[\\s\\S]*?\"\"\"+|\"(?:\\\\.|[^\"\\\\])*\")")

    /** Null when the braces are fine. [text] is the pattern itself, after Kotlin read it. */
    private fun problem(text: String): String? {
        var inside = false
        var i = 0
        while (i < text.length) {
            when {
                text[i] == '\\' -> { if (text.getOrNull(i + 1) in listOf('p', 'P') && text.getOrNull(i + 2) == '{') i = text.indexOf('}', i) else i++ }
                inside -> if (text[i] == ']') inside = false else if (text[i] == '[') return "[ inside [ ] at $i"
                text[i] == '[' -> { inside = true; if (text.getOrNull(i + 1) == '^') i++; if (text.getOrNull(i + 1) == ']') return "] first inside [ ] at $i" }
                text[i] == '{' -> i += (Regex("""^\{\d+(,\d*)?\}""").find(text.substring(i)) ?: return "{ at $i").value.length - 1
                text[i] == '}' || text[i] == ']' -> return "${text[i]} at $i"
            }
            i++
        }
        return null
    }

    @Test fun `every pattern in the app also works on Android`() {
        assertEquals("} at 13", problem("""\{(\w+):(\w+)}"""))
        assertEquals(null, problem("""\{(\w+):(\w+)\}[\p{L}{]{2,3}"""))
        var seen = 0
        val bad = File("src/main/java").walk().filter { it.extension == "kt" }.flatMap { file ->
            pattern.findAll(file.readText()).mapNotNull { found ->
                seen++
                val raw = found.groupValues[1]
                val text = if (raw.startsWith("\"\"\"")) raw.removeSurrounding("\"\"\"") else raw.removeSurrounding("\"").replace("\\\\", "\\").replace("\\\"", "\"")
                // What Kotlin puts in by itself, such as ${'$'} or $words.
                problem(text.replace(Regex("""\$\{[^}]*\}"""), "x"))?.let { "${file.name}: $it in $text" }
            }
        }.toList()
        assertTrue("Found only $seen patterns", seen > 60)
        assertEquals(emptyList<String>(), bad)
    }
}
