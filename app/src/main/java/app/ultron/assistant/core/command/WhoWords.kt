package app.ultron.assistant.core.command

import app.ultron.assistant.core.action.ActionCall

/**
 * A name takes every word up to the end, so "תשלח וואטסאפ לאמא אני כבר בא" would look for a person called "אמא אני כבר בא".
 * The question before sending shows the name and the words, so a wrong cut is seen before anything is sent.
 */
internal object WhoWords {
    private val WHATSAPP = Regex("""\s+(?:(?:on|in|by|with|via|over) whats\s?app|whats\s?app|ב?(?:ווטסאפ|וואטסאפ|וואצאפ|ווצאפ|ווטצאפ))$""", RegexOption.IGNORE_CASE)
    private val TELEGRAM = Regex("""\s+(?:(?:on|in|by|with|via|over) telegram|ב?טלגרם)$""", RegexOption.IGNORE_CASE)
    private val FAMILY = setOf("אמא", "אבא", "סבא", "סבתא", "mom", "dad", "mum", "grandma", "grandpa")
    /** After these words the name goes on: "אמא של דני", "mom and dad". */
    private val GOES_ON = setOf("של", "שלי", "and", "&", "או", "or", "s", "new", "work", "mobile", "home")

    private val BEGINS = Regex("""\s+(?:i['’]?m|i am|i['’]?ll|i will|i['’]?ve|we['’]?re|we are|are you|where are you|can you|call me|happy birthday|good morning|good night|אני|אנחנו|איפה אתה|איפה את|מתי אתה|מתי את|תתקשר אליי|תתקשרי אליי|מזל טוב|בוקר טוב|לילה טוב|when|where|what|why|how|please|thanks|thank you|sorry|okay|ok|yes|don['’]?t|do you|did you|let['’]?s|come|bring|buy|it['’]?s|he is|she is|you are|there is|אתה|את (?:באה|יכולה|רוצה|בבית|ערה)|הוא|היא|אפשר|תבואי?|תביאי?|תחזור|תחזרי|תקנה|תקני|תפתח|תפתחי|תענה|תעני|מה|מתי|איפה|למה|כמה|כן|לא|תודה|סליחה|היי|בסדר|אוקיי|הגעתי|יצאתי|סיימתי|בדרך|מחר|היום|יש|אין|צריך|צריכה)(?=\s|$)""", RegexOption.IGNORE_CASE)

    private val OF_SOMEONE = Regex("""(\S+ של \S+(?: \S+)?) ש(\p{L}{2,}(?: .*)?)""")
    /** "Dani, tell him that I am late". */
    private val TELL_THEM = Regex("""^(?:,? ?(?:and )?(?:tell (?:him|her|them)|say)(?: that)?|(?:ו?(?:תגיד|תגידי|תאמר|תכתוב|תכתבי) (?:לו|לה|להם)))\s+(?:ש(?=\p{L}{2}))?""", RegexOption.IGNORE_CASE)
    private val TELL = Regex("""\s+(?=(?:and )?(?:tell (?:him|her|them)|say)(?:\s|$)|ו?(?:תגיד|תגידי|תאמר|תכתוב|תכתבי) (?:לו|לה|להם)(?:\s|$))""", RegexOption.IGNORE_CASE)

    /** The words can also be cut too late: "אבא אני אאחר בחצי שעה" has a ש in it, and that is no "that". */
    private fun cutLate(call: ActionCall, name: String, text: String): Pair<String, String>? {
        if ("message" !in call.arguments) return null
        val end = (TELL.find(name) ?: BEGINS.find(name))?.range?.first?.takeIf { it > 0 } ?: return null
        val at = text.indexOf(name, ignoreCase = true).takeIf { it >= 0 } ?: return null
        return name.substring(0, end).trim() to text.substring(at + end).trim().replace(TELL_THEM, "")
    }

    fun fix(found: Grammar.Match, text: String = ""): Grammar.Match {
        val call = found.call
        if (call.id != "message_send" && call.id != "call_contact") return found
        val said = (call.arguments["contact"] as? String)?.trim() ?: return found
        // "אמא של דני" was cut at the ש of "של", as if it began the message.
        (call.arguments["message"] as? String)?.takeIf { call.id == "message_send" && it.startsWith("ל ") }
            ?.let { rest ->
                val whole = "$said ש$rest"
                // "אמא של דני שאני מאחר": the second ש is the one that begins the message.
                val (who, words) = OF_SOMEONE.matchEntire(whole)?.destructured ?: return found.with(call.copy(arguments = call.arguments - "message" + ("contact" to whole)).also { it.said = call.said })
                return found.with(call.copy(arguments = call.arguments + mapOf("contact" to who, "message" to words)).also { it.said = call.said })
            }
        val more = mutableMapOf<String, Any>()
        var name = said
        if (call.id == "message_send") listOf(WHATSAPP to "whatsapp", TELEGRAM to "telegram").forEach { (words, app) ->
            words.find(name)?.takeIf { it.range.first > 0 }?.let { name = name.substring(0, it.range.first); if ("app" !in call.arguments) more["app"] = app }
        }
        // "WhatsApp Dan I'm late": nobody is called "Dan I'm late".
        if (call.id == "message_send") cutLate(call, name, text)?.let { (who, words) -> name = who; more["message"] = words }
        if (call.id == "message_send" && "message" !in call.arguments && "message" !in more) TELL.find(name)?.takeIf { it.range.first > 0 }?.let { more["message"] = name.substring(it.range.first).trim().replace(TELL_THEM, ""); name = name.substring(0, it.range.first).trim() }
        if (call.id == "message_send" && "message" !in call.arguments && "message" !in more) BEGINS.find(name)?.let { more["message"] = name.substring(it.range.first).trim(); name = name.substring(0, it.range.first).trim() }
        if (name.startsWith("my ", ignoreCase = true) && name.drop(3).lowercase() in FAMILY) name = name.drop(3)
        val parts = name.split(' ')
        if (parts.first().lowercase() in FAMILY) when {
            parts.size == 2 && parts[1] == "שלי" -> name = parts[0]
            call.id == "message_send" && "message" !in call.arguments && parts.size >= 3 && parts[1].lowercase() !in GOES_ON && !parts[1].startsWith("ו") -> { name = parts[0]; more["message"] = parts.drop(1).joinToString(" ").trim('"', '“', '”', '״') }
        }
        return if (name == said && more.isEmpty()) found else found.with(call.copy(arguments = call.arguments + more + ("contact" to name)).also { it.said = call.said })
    }
}
