package app.ultron.assistant.core.command

import app.ultron.assistant.core.action.ActionCall

/**
 * "Ask Dani if he is coming" is a message that says "are you coming?". Only what can be turned around with certainty. Everything
 * else is left for the AI. The question before sending shows the exact words.
 */
internal object Asking {
    private const val WHAT_EN = "if|whether|what|when|where|why|how|which|who"
    private const val WHAT_HE = "אם|האם|מה|מתי|איפה|למה|איך|כמה|איזה|איזו|לאן|מאיפה|מי"
    private val EN = Regex("""^(?:please |can you |could you )?(?:ask|(?:send|text|message|whatsapp) (?:a message to )?(?=.* (?:asking|and ask)(?: (?:him|her|them))? (?:$WHAT_EN)(?!\p{L}))) ?((?!me |us |google|gemini|chatgpt|siri|alexa|ultron|him |her |them )\p{L}+(?: \p{L}+){0,2}?)(?: (?:on|in|by|with) (whats ?app|telegram|sms))?(?: (?:a message )?(?:asking|and ask)(?: (?:him|her|them))?)? ((?:$WHAT_EN)(?!\p{L}).*)$""", RegexOption.IGNORE_CASE)
    private val HE = Regex("""^(?:(?:תשאל|תשאלי|שאל|שאלי) (?:את |ל)|(?:תשלח|תשלחי|שלח|שלחי|תכתוב|תכתבי) (?:הודעה )?ל(?=.* ו?(?:תשאל|תשאלי) (?:אותו|אותה|אותם) ))((?!ג'?ימיני|גוגל|עצמך)\p{L}+(?: (?!$WHAT_HE)\p{L}+){0,2}?)(?: ב(וואטסאפ|ווטסאפ|וואצאפ|טלגרם|סמס|הודעה))?(?:,? (?:הודעה )?ו?(?:תשאל|תשאלי) (?:אותו|אותה|אותם))? ((?:$WHAT_HE)(?!\p{L}).*)$""")

    fun read(text: String): ActionCall? {
        val said = text.trim().trimEnd('.', '?', '!')
        val hebrew = HE.matchEntire(said); val (who, app, question) = (hebrew ?: EN.matchEntire(said))?.destructured ?: return null
        val words = (if (hebrew != null) hebrew(question) else english(question)) ?: return null
        val with = when { app.isEmpty() -> null; app.startsWith("t", true) || app == "טלגרם" -> "telegram"; app.equals("sms", true) || app == "סמס" -> "sms"; app == "הודעה" -> null; else -> "whatsapp" }
        return ActionCall("message_send", buildMap { put("contact", who.removePrefix("my ")); put("message", "$words?"); with?.let { put("app", it) } })
    }

    /**
     * "Tell Dani that he is late" is a message to Dani: "you are late". Left as it was said when "he" is certainly somebody else
     * ("tell Mom that he is late"), when two people are in it, and when the words were not told on ("write to Dani: he is late").
     * The question before sending shows the exact words.
     */
    fun told(call: ActionCall, text: String): ActionCall {
        if (call.id !in TELLS) return call
        val message = (call.arguments["message"] as? String)?.trim() ?: return call
        val (he, hebrew) = when {
            message.startsWith("הוא ") && "שהוא " in text -> true to true
            message.startsWith("היא ") && "שהיא " in text -> false to true
            THAT_HE.containsMatchIn(text) && message.startsWith("he", true) && HE_EN.containsMatchIn(message) -> true to false
            THAT_HE.containsMatchIn(text) && SHE_EN.containsMatchIn(message) -> false to false
            else -> return call
        }
        val name = (call.arguments["contact"] as? String).orEmpty().trim().lowercase().removePrefix("my ")
        if (if (he) isWoman(name) else name in MEN) return call
        val words = (if (hebrew) hebrew("אם $message") else statement(message)) ?: return call
        return call.copy(arguments = call.arguments + ("message" to words)).also { it.said = call.said }
    }

    private val TELLS = setOf("message_send", "message_reply", "voice_note_send", "send_text")
    private val THAT_HE = Regex("""\b(?:that|saying|says) (?:s?he)(?=['’ ])""", RegexOption.IGNORE_CASE)
    private val HE_EN = Regex("""^he(?=['’ ])""", RegexOption.IGNORE_CASE); private val SHE_EN = Regex("""^she(?=['’ ])""", RegexOption.IGNORE_CASE)
    private val WOMEN = setOf("אמא", "אימא", "אמא שלי", "אחותי", "אחות שלי", "סבתא", "סבתא שלי", "אשתי", "אישתי", "דודה", "דודה שלי", "הבת שלי", "בתי", "החברה שלי", "mom", "mum", "mother", "sister", "grandma", "wife", "aunt", "daughter", "girlfriend")
    private val MEN = setOf("אבא", "אבא שלי", "אחי", "אח שלי", "סבא", "סבא שלי", "בעלי", "דוד שלי", "הבן שלי", "החבר שלי", "dad", "father", "brother", "grandpa", "husband", "uncle", "son", "boyfriend")
    /** Men's names that end like most women's names. */
    private val MEN_TOO = setOf("משה", "יהודה", "אריה", "שלמה", "יונה", "עזרא", "ירמיה", "ישעיה", "נחמיה", "אליה", "joshua", "luca", "ezra", "elisha", "yehuda", "jonah", "noah", "micah", "elijah", "isaiah", "jeremiah")
    private fun isWoman(name: String): Boolean {
        val first = name.substringBefore(' ')
        return name in WOMEN || first !in MEN_TOO && name !in MEN && first.length > 2 && (first.endsWith("ה") || first.endsWith("ית") || first.endsWith("a") || first.endsWith("ah"))
    }

    private val OTHER = Regex("""\b(?:his|her)\b""", RegexOption.IGNORE_CASE)
    private val SAYS = Regex("""^s?he (?:(really|also|just|always|never|still|only) )?(\p{L}+)(?= |$)(.*)$""", RegexOption.IGNORE_CASE)
    private fun statement(message: String): String? {
        // "He likes her" is about somebody else too, and "she forgot her bag" is not.
        val she = message.startsWith("she", true)
        fun mine(end: String) = end.replace(Regex(if (she) """\bher\b""" else """\bhis\b""", RegexOption.IGNORE_CASE), "your").takeIf { !PERSON.containsMatchIn(it) && !OTHER.containsMatchIn(it) }
        IS.matchEntire(message)?.let { return mine(it.groupValues[1])?.let { end -> "you are$end" } }
        WILL.matchEntire(message)?.let { return mine(it.groupValues[1])?.let { end -> "you will $end" } }
        val (often, verb, rest) = SAYS.matchEntire(message)?.destructured ?: return null
        val yours = when (val said = verb.lowercase()) {
            "is" -> "are"; "was" -> "were"; "has" -> "have"; "does" -> "do"; "goes" -> "go"; "doesn" -> return null
            "always", "this", "less", "pass", "miss" -> said
            else -> if (said.endsWith("ies") && said.length > 4) said.dropLast(3) + "y" else if (Regex("(?:sh|ch|ss|x|zz)es$").containsMatchIn(said)) said.dropLast(2) else if (said.endsWith("s") && !said.endsWith("ss")) said.dropLast(1) else said
        }
        return mine(rest)?.let { listOf("you", often, yours + it).filter(String::isNotEmpty).joinToString(" ") }
    }

    // English: "if he's coming" is "are you coming".
    private val IS = Regex("""^(?:he|she|they)(?:['’]s|['’]re| is| are|s|re)(?= |$)(.*)$""", RegexOption.IGNORE_CASE)
    private val HELPER = Regex("""^(?:he|she|they) (can|could|will|would|should|did|was|were)(?= |$)(.*)$""", RegexOption.IGNORE_CASE)
    private val WILL = Regex("""^(?:he|she|they)['’]ll (.*)$""", RegexOption.IGNORE_CASE)
    private val DOES = Regex("""^(?:he|she|they) (wants?|needs?|likes?|knows?|thinks?|has|have|feels?|works?|remembers?|prefers?|lives?|eats?)(?= |$)(.*)$""", RegexOption.IGNORE_CASE)
    private val PERSON = Regex("""\b(?:he|she|they|him|them|hers|theirs)\b""", RegexOption.IGNORE_CASE)

    private fun english(question: String): String? {
        val (what, rest) = question.split(' ', limit = 2).let { it[0].lowercase() to (it.getOrNull(1) ?: return null) }
        // "What time he is coming", "how many people he needs".
        val at = Regex("""(?:^| )(?=(?:he|she|they)(?:['’]|s\b|re\b| ))""", RegexOption.IGNORE_CASE).find(rest) ?: return null
        val lead = rest.take(at.range.first).trim(); val from = rest.substring(at.range.last + 1).trim()
        if (lead.split(' ').size > 3) return null
        fun mine(end: String) = end.replace(Regex("""\b(?:his|their|her)\b""", RegexOption.IGNORE_CASE), "your").takeIf { !PERSON.containsMatchIn(it) }
        val turned = IS.matchEntire(from)?.let { mine(it.groupValues[1])?.let { end -> "are you$end" } }
            ?: HELPER.matchEntire(from)?.let { mine(it.groupValues[2])?.let { end -> "${it.groupValues[1].lowercase().replace("was", "were")} you$end" } }
            ?: WILL.matchEntire(from)?.let { mine(it.groupValues[1])?.let { end -> "will you $end" } }
            ?: DOES.matchEntire(from)?.let { mine(it.groupValues[2])?.let { end -> "do you ${it.groupValues[1].lowercase().let { verb -> if (verb == "has") "have" else verb.removeSuffix("s") }}$end" } }
            ?: return null
        val open = what == "if" || what == "whether"
        return listOf(if (open) "" else what, lead, turned).filter { it.isNotEmpty() }.joinToString(" ").takeUnless { open && lead.isNotEmpty() }
    }

    // Hebrew: "אם הוא בא" is "אתה בא", "אם היא קנתה חלב" is "קנית חלב".
    private val PAST = mapOf(
        "קנה" to "קנית", "קנתה" to "קנית", "הגיע" to "הגעת", "הגיעה" to "הגעת", "שמע" to "שמעת", "שמעה" to "שמעת", "אכל" to "אכלת", "אכלה" to "אכלת", "ראה" to "ראית", "ראתה" to "ראית", "סיים" to "סיימת", "סיימה" to "סיימת",
        "היה" to "היית", "הייתה" to "היית", "עשה" to "עשית", "עשתה" to "עשית", "שכח" to "שכחת", "שכחה" to "שכחת", "דיבר" to "דיברת", "דיברה" to "דיברת", "שלח" to "שלחת", "שלחה" to "שלחת", "קיבל" to "קיבלת", "קיבלה" to "קיבלת",
        "לקח" to "לקחת", "לקחה" to "לקחת", "יצא" to "יצאת", "יצאה" to "יצאת", "התקשר" to "התקשרת", "התקשרה" to "התקשרת", "חזר" to "חזרת", "חזרה" to "חזרת", "אמר" to "אמרת", "אמרה" to "אמרת", "הלך" to "הלכת", "הלכה" to "הלכת",
        "מצא" to "מצאת", "מצאה" to "מצאת", "סגר" to "סגרת", "סגרה" to "סגרת", "נעל" to "נעלת", "נעלה" to "נעלת", "הזמין" to "הזמנת", "הזמינה" to "הזמנת", "שילם" to "שילמת", "שילמה" to "שילמת",
        "צדק" to "צדקת", "צדקה" to "צדקת", "טעה" to "טעית", "טעתה" to "טעית", "איחר" to "איחרת", "איחרה" to "איחרת", "ניצח" to "ניצחת", "ניצחה" to "ניצחת", "הפסיד" to "הפסדת", "הפסידה" to "הפסדת", "הצליח" to "הצלחת", "הצליחה" to "הצלחת",
        "נתן" to "נתת", "נתנה" to "נתת", "כתב" to "כתבת", "כתבה" to "כתבת", "הביא" to "הבאת", "הביאה" to "הבאת", "הבטיח" to "הבטחת", "הבטיחה" to "הבטחת", "השאיר" to "השארת", "השאירה" to "השארת", "גמר" to "גמרת", "גמרה" to "גמרת",
        "עבר" to "עברת", "עברה" to "עברת", "זכה" to "זכית", "זכתה" to "זכית", "נרדם" to "נרדמת", "נרדמה" to "נרדמת",
    )
    /** The present and what looks like the future but is not. */
    private val NOW = setOf("יכול", "יודע", "יוצא", "ישן", "יושב", "יורד", "יפה", "יקר", "יחד", "ילד", "תקוע", "תקועה", "תופסת", "יותר", "יחיד", "יהודי", "ישראלי", "ירוק", "יבש", "ישר", "יצירתי", "ידידותי", "ילדותי", "תמיד", "תותחית", "תמימה", "תלמידה", "תינוקת")
    private val MINE = mapOf("לו" to "לך", "לה" to "לך", "שלו" to "שלך", "שלה" to "שלך", "אצלו" to "אצלך", "אצלה" to "אצלך", "איתו" to "איתך", "איתה" to "איתך", "שלומו" to "שלומך", "שלומה" to "שלומך", "בשבילו" to "בשבילך", "בשבילה" to "בשבילך")
    private val ENDS = mapOf('ך' to 'כ', 'ם' to 'מ', 'ן' to 'נ', 'ף' to 'פ', 'ץ' to 'צ')
    private val OTHERS = setOf("הוא", "היא", "הם", "הן", "אותו", "אותה", "אותם", "להם", "שלהם")

    private fun hebrew(question: String): String? {
        val words = question.split(' ').filter { it.isNotEmpty() }
        val open = words[0] == "אם" || words[0] == "האם"
        val rest = (if (open) words.drop(1) else words).map { MINE[it] ?: it }.toMutableList()
        if (rest.size < 2) return null
        val at = rest.indexOfFirst { it == "הוא" || it == "היא" }
        if (at >= 0) {
            // "הוא לא יבוא" is "לא תבוא".
            val next = if (rest.getOrNull(at + 1) == "לא") at + 2 else at + 1
            val he = rest[at] == "הוא"; val verb = rest.getOrNull(next)
            when {
                verb == null -> rest[at] = if (he) "אתה" else "את"
                verb in PAST -> { rest[next] = PAST.getValue(verb); rest.removeAt(at) }
                // "הוא יבוא" is "תבוא", and "היא תבוא" is "תבואי".
                he && verb.length > 2 && verb[0] == 'י' && verb !in NOW -> { rest[next] = "ת" + verb.drop(1); rest.removeAt(at) }
                !he && verb.length > 2 && verb[0] == 'ת' && verb !in NOW -> { rest[next] = verb.removeSuffix("ה").let { it.dropLast(1) + (ENDS[it.last()] ?: it.last()) } + "י"; rest.removeAt(at) }
                else -> rest[at] = if (he) "אתה" else "את"
            }
        } else if (rest[0] in PAST) rest[0] = PAST.getValue(rest[0]) else if (!open && rest.getOrNull(1) in PAST) rest[1] = PAST.getValue(rest[1])
        // Two people in one question: nobody knows who is who.
        return rest.joinToString(" ").takeIf { rest.none { word -> word in OTHERS } }
    }
}
