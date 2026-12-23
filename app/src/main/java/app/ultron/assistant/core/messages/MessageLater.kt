package app.ultron.assistant.core.messages

import app.ultron.assistant.core.command.tokenize
import app.ultron.assistant.core.routine.LaterParser
import java.time.LocalDateTime

/**
 * "Send Dani happy birthday at midnight." [who] is empty when only the contacts can tell where the name ends: then [text] begins with it.
 * [open] means that the time stood at the end, where it may also belong to the message: "send Dani see you at 5". [whole] is the text with it.
 */
data class SaidMessage(val who: String, val text: String, val whole: String, val app: ChatApp?, val time: LocalDateTime, val open: Boolean)

object MessageLater {
    private fun r(text: String) = Regex(text, RegexOption.IGNORE_CASE)
    private const val APPS = "whatsapp|whats app|sms|telegram|וואטסאפ|ווטסאפ|וואצאפ|סמס|טלגרם"
    private val POLITE = r("""^(?:please |can you |could you |בבקשה |תוכל |תוכלי )""")
    private val ENGLISH = r("""^(send|text|message|whatsapp|write|tell)(?: (?:an? )?(?:($APPS|text) ?)?(?:message )?(?:to )?| )(?!(?:my|the|this|that|these|it|a|an|me|him|her|them|to)\b)(.+)$""")
    private val HEBREW = r("""^(תשלח|תשלחי|שלח|שלחי|לשלוח|תכתוב|תכתבי|כתוב|כתבי|תגיד|תגידי)(?: (?:הודעה|הודעת))?(?: ?ב?-?($APPS))? ל-?(.+)$""")
    private val APP_AFTER = r("""^(.+?) (?:on|by|via|with|in|ב|ב-|דרך)[ ]?($APPS)(?= |:|$)""")
    private val JOIN = r("""\s*(?::| saying | that says | that )\s*""")
    private val TELLS = setOf("tell", "תגיד", "תגידי")

    fun read(said: String, now: LocalDateTime): SaidMessage? {
        val text = POLITE.replace(said.trim().trimEnd('.'), "")
        val words = tokenize(text)
        if (words.size !in 4..60) return null
        // The time first: "at midnight send Dani happy birthday". It cannot belong to the message.
        for (cut in minOf(words.size - 3, 7) downTo 1) {
            val time = LaterParser.time(text.substring(0, words[cut - 1].end), now) ?: continue
            return parts(text.substring(words[cut].start).trim(' ', ','))?.let { (_, app, who, message) -> if (message.isBlank()) null else SaidMessage(who, message, message, app, time, false) }
        }
        val (verb, app, who, message) = parts(text) ?: return null
        // "Send Dani at midnight: happy birthday".
        if (who.isNotEmpty()) {
            val names = tokenize(who)
            for (cut in 1 until names.size) LaterParser.time(who.substring(names[cut].start), now)?.let { return SaidMessage(who.substring(0, names[cut - 1].end), message, message, app, it, false) }
        }
        // "Tell Dani that I am coming at 8" is a message and nothing else.
        if (verb.lowercase() in TELLS) return null
        val rest = tokenize(message)
        for (cut in maxOf(if (who.isEmpty()) 2 else 1, rest.size - 7) until rest.size) {
            val time = LaterParser.time(message.substring(rest[cut].start), now) ?: continue
            return SaidMessage(who, message.substring(0, rest[cut - 1].end).trim(' ', ','), message, app, time, true)
        }
        return null
    }

    private data class Parts(val verb: String, val app: ChatApp?, val who: String, val message: String)

    private fun parts(text: String): Parts? {
        val found = ENGLISH.find(text) ?: HEBREW.find(text) ?: return null
        val (verb, first, tail) = found.destructured
        var app = ChatApp.named(if (verb.equals("whatsapp", true)) verb else first.replace(" ", ""))
        var rest = tail.trim()
        APP_AFTER.find(rest)?.let { if (it.groupValues[1].count { c -> c == ' ' } < 3) { app = ChatApp.named(it.groupValues[2].replace(" ", "")); rest = it.groupValues[1] + rest.substring(it.range.last + 1) } }
        // A joining word right after a short name: "Dani: happy birthday". Later in the text it is part of the message.
        val join = JOIN.find(rest)?.takeIf { it.range.first > 0 && rest.substring(0, it.range.first).count { c -> c == ' ' } < 6 }
        return if (join == null) Parts(verb, app, "", rest) else Parts(verb, app, rest.substring(0, join.range.first).trim(), rest.substring(join.range.last + 1).trim())
    }
}
