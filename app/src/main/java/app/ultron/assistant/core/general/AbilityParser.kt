package app.ultron.assistant.core.general

import app.ultron.assistant.core.action.ActionCall
import app.ultron.assistant.core.command.tokenize

/** Finds "from now on, when I say 'study mode', turn on Do Not Disturb and start a timer". */
object AbilityParser {
    private val START = Regex(
        """^\s*(?:(?:from now on|starting now)[\s,]+)?when(?:ever)? i say[\s,:]+|^\s*(?:(?:מעכשיו|מהיום|מהיום והלאה)[\s,]+)?(?:כשאני|כש אני|כאשר אני|מתי שאני|בכל פעם שאני) (?:אומר|אומרת|אגיד)[\s,:]+""",
        RegexOption.IGNORE_CASE,
    )
    private val QUOTED = Regex("""^["'“”„«׳״](.{1,40}?)["'“”»׳״]\s*[,:]?\s*(.+)$""", RegexOption.DOT_MATCHES_ALL)
    private val COMMA = Regex("""^([^,:]{1,40})[,:]\s*(.+)$""", RegexOption.DOT_MATCHES_ALL)
    /** "When I say X, I mean Y" is about words and not about actions. */
    private val MEANS = Regex("""^(.{1,80}?)[\s,:]+(?:i mean|אני מתכוונת|אני מתכוון)[\s,:]+(.+)$""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private const val MOST_WORDS = 5

    private fun bare(text: String) = text.trim().trim('"', '\'', '“', '”', '„', '«', '»', ' ', ',', '.')

    fun parse(text: String, understand: (String) -> List<ActionCall>): ActionCall? {
        val rest = text.substring((START.find(text) ?: return null).range.last + 1).trim()
        MEANS.find(rest)?.let { return ActionCall("shortcut_create", mapOf("said" to bare(it.groupValues[1]), "means" to bare(it.groupValues[2]))).also { call -> call.said = text } }
        fun ability(name: String, commands: String) = commands.takeIf { name.isNotBlank() }
            ?.let { ActionCall("ability_create", mapOf("name" to name.trim(' ', ',', '.'), "commands" to it.trim())).also { call -> call.said = text } }
        QUOTED.find(rest)?.let { return ability(it.groupValues[1], it.groupValues[2]) }
        // Speech has no quotes: the shortest name that leaves a real command behind it.
        val tokens = tokenize(rest)
        for (cut in 1 until minOf(tokens.size, MOST_WORDS + 1)) {
            val commands = rest.substring(tokens[cut].start)
            if (understand(commands).isNotEmpty()) return ability(rest.substring(0, tokens[cut - 1].end), commands)
        }
        return COMMA.find(rest)?.let { ability(it.groupValues[1], it.groupValues[2]) }
    }
}
