package app.ultron.assistant.core.command

import java.io.File
import java.time.LocalDateTime
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Not a check but a tool, for `tools/sentences/survey.sh`: writes how the phone alone understands each sentence of a file. */
class SentenceSurvey {
    @Test fun survey() {
        val sentences = System.getenv("SENTENCES")
        assumeTrue(sentences != null)
        val engine = CommandEngine()
        val now = LocalDateTime.of(2026, 12, 22, 10, 0)
        File(System.getenv("MEANINGS")!!).writeText(
            File(sentences!!).readLines().filter { it.isNotBlank() }.joinToString("\n") { line ->
                val calls = engine.parse(line, now).joinToString(" + ") { "${it.id}${it.arguments}" }
                "$line  =>  " + calls.ifEmpty { engine.guess(line, now)?.let { "~${if (it.sure) "" else "?"}${it.call.id}${it.call.arguments}" } ?: "-----" }
            },
        )
    }
}
