package app.ultron.assistant.core.command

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

    private val BEGINS = Regex("""\s+(?:i['’]?m|i am|i['’]?ll|i will|i['’]?ve|we['’]?re|we are|are you|where are you|can you|call me|happy birthday|good morning|good night|אני|אנחנו|איפה אתה|איפה את|מתי אתה|מתי את|תתקשר אליי|תתקשרי אליי|מזל טוב|בוקר טוב|לילה טוב)(?=\s|$)""", RegexOption.IGNORE_CASE)

    fun fix(found: Grammar.Match): Grammar.Match {
        val call = found.call
        if (call.id != "message_send" && call.id != "call_contact") return found
        val said = (call.arguments["contact"] as? String)?.trim() ?: return found
        // "אמא של דני" was cut at the ש of "של", as if it began the message.
        (call.arguments["message"] as? String)?.takeIf { call.id == "message_send" && it.startsWith("ל ") }
            ?.let { rest -> return found.with(call.copy(arguments = call.arguments - "message" + ("contact" to "$said ש$rest")).also { it.said = call.said }) }
        val more = mutableMapOf<String, Any>()
        var name = said
        if (call.id == "message_send") listOf(WHATSAPP to "whatsapp", TELEGRAM to "telegram").forEach { (words, app) ->
            words.find(name)?.takeIf { it.range.first > 0 }?.let { name = name.substring(0, it.range.first); if ("app" !in call.arguments) more["app"] = app }
        }
        // "WhatsApp Dan I'm late": nobody is called "Dan I'm late".
        if (call.id == "message_send" && "message" !in call.arguments) BEGINS.find(name)?.let { more["message"] = name.substring(it.range.first).trim(); name = name.substring(0, it.range.first).trim() }
        if (name.startsWith("my ", ignoreCase = true) && name.drop(3).lowercase() in FAMILY) name = name.drop(3)
        val parts = name.split(' ')
        if (parts.first().lowercase() in FAMILY) when {
            parts.size == 2 && parts[1] == "שלי" -> name = parts[0]
            call.id == "message_send" && "message" !in call.arguments && parts.size >= 3 && parts[1].lowercase() !in GOES_ON && !parts[1].startsWith("ו") -> { name = parts[0]; more["message"] = parts.drop(1).joinToString(" ").trim('"', '“', '”', '״') }
        }
        return if (name == said && more.isEmpty()) found else found.with(call.copy(arguments = call.arguments + more + ("contact" to name)).also { it.said = call.said })
    }
}
