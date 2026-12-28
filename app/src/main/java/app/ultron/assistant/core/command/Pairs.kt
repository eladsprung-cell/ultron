package app.ultron.assistant.core.command

import app.ultron.assistant.core.action.ActionCall

/** Two commands in one sentence, where the second one leaves out words that the first one already said. [one] understands a single command. */
internal object Pairs {
    fun find(text: String, one: (String) -> ActionCall?): List<ActionCall>? =
        (timers(text, one) ?: listAndRead(text, one) ?: days(text, one) ?: sameVerb(text, one))?.onEach { it.said = text }

    /** "טיימר לביצים 6 דקות וטיימר לפסטה 10 דקות". */
    private fun timers(text: String, one: (String) -> ActionCall?): List<ActionCall>? {
        val (first, second) = TIMERS.matchEntire(text)?.destructured ?: return null
        return listOf(first, second).map { one(it) ?: return null }.takeIf { both -> both.all { it.id == "timer_start" && "seconds" in it.arguments } }
    }

    /** "Add milk to the list and read it to me". */
    private fun listAndRead(text: String, one: (String) -> ActionCall?): List<ActionCall>? {
        val added = one(READ_IT.find(text)?.let { text.substring(0, it.range.first) } ?: return null)?.takeIf { it.id == "list_add" } ?: return null
        return listOf(added, ActionCall("list_read", added.arguments.filterKeys { it == "list" }))
    }

    /** "Wake me tomorrow at 7 and on Thursday at 8". */
    private fun days(text: String, one: (String) -> ActionCall?): List<ActionCall>? {
        for (joint in AND.findAll(text)) {
            val rest = text.substring(joint.range.last + 1).trim()
            if (!WHEN.containsMatchIn(rest)) continue
            val first = one(text.substring(0, joint.range.first))?.takeIf { it.id == "alarm_set" && "time" in it.arguments } ?: continue
            val second = one((if (rest.any { it in 'א'..'ת' }) "תעיר אותי " else "wake me ") + rest)?.takeIf { it.id == "alarm_set" && "time" in it.arguments && "name" !in it.arguments } ?: continue
            if (first.arguments["time"] != second.arguments["time"]) return listOf(first, second)
        }
        return null
    }

    /** "תוריד את הווליום ל-20 ואת הבהירות ל-30", and "turn off the wifi and the bluetooth". Devices at home keep their own words. */
    private fun sameVerb(text: String, one: (String) -> ActionCall?): List<ActionCall>? {
        val (verb, first, second) = (VERB_HE.matchEntire(text) ?: VERB.matchEntire(text))?.destructured ?: return null
        return listOf("$verb $first", "$verb $second").map { said -> one(said)?.takeUnless { it.id.startsWith("home_") || it.id == "open_app" || it.id == "message_send" } ?: return null }.takeIf { it[0] != it[1] }
    }

    private val TIMERS = Regex("""(.*(?:timer|טיימר).*?),? (?:and |ו)((?:a |another )?(?:[\p{L}]+ )?(?:timer|טיימר) .+)""", RegexOption.IGNORE_CASE)
    private val READ_IT = Regex(""",? (?:and (?:then )?read (?:it|the list|it back)(?: to me)?|ו(?:אז )?(?:תקרא|תקראי|תקריא|תקריאי) (?:לי )?(?:אותה|את הרשימה)(?: לי)?)[.!]?$""", RegexOption.IGNORE_CASE)
    private val AND = Regex(""",? and |,? ו(?:גם )?(?=[א-ת\d])""", RegexOption.IGNORE_CASE)
    private val WHEN = Regex("""^(?:at |on |tomorrow|the day after|מחר|מחרתיים|ביום |יום |ב-?\d)""", RegexOption.IGNORE_CASE)
    private val VERB_HE = Regex("""(ת\p{L}+) (את \S.*?) ו(את \S.*)""")
    private val VERB = Regex("""((?:turn|switch) (?:on|off)|set|open) (\S.*?) and (\S+(?: \S+){0,4})""", RegexOption.IGNORE_CASE)
}
