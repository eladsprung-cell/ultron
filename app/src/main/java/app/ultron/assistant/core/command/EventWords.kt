package app.ultron.assistant.core.command

import java.time.LocalDateTime

/**
 * "Schedule a meeting with Dan tomorrow at 3": the exact word "at" makes the grammar cut there, and then "tomorrow" stays in
 * the name and the meeting is written for today. The day belongs to the time, so the name ends where a time can begin.
 */
internal object EventWords {
    private val SMALL = Regex("""\s+(?:on|for|at|in)$""", RegexOption.IGNORE_CASE)

    private val DAY = Regex("""today|tonight|tomorrow|next|this|(?:sun|mon|tues|wednes|thurs|fri|satur)day|(?:january|february|march|april|may|june|july|august|september|october|november|december)|ב?יום|היום|הערב|מחר|מחרתיים""", RegexOption.IGNORE_CASE)

    fun fix(found: Grammar.Match, said: String, now: LocalDateTime): Grammar.Match {
        val call = found.call
        if (call.id != "calendar_add") return found
        val title = call.arguments["title"] as? String ?: return found
        val start = said.indexOf(title).takeIf { it >= 0 } ?: return found
        val after = said.substring(start + title.length).trim(' ', '.', '!', '?')
        if (after.isEmpty()) return found
        val words = title.split(' ')
        for (first in 1 until words.size) {
            // "ארוחת ערב" and "a morning run" are names. Only a day can be the start of the time.
            if (!DAY.matches(words[first])) continue
            val time = saidTime(words.drop(first).joinToString(" ") + " " + after, now) ?: continue
            val name = words.take(first).joinToString(" ").replace(SMALL, "")
            return found.with(call.copy(arguments = call.arguments + mapOf("title" to name, "time" to if (time.onlyDay) time.time.toLocalDate().toString() else time.time.toString())).also { it.said = call.said })
        }
        // "A dentist visit for monday morning".
        return title.replace(SMALL, "").let { if (it == title) found else found.with(call.copy(arguments = call.arguments + ("title" to it)).also { fixed -> fixed.said = call.said }) }
    }
}
