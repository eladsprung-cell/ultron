package app.ultron.assistant.core.command

import app.ultron.assistant.core.action.ActionCall
import java.time.LocalDateTime

/** Two commands in one sentence, where the second one leaves out words that the first one already said. [one] understands a single command. */
internal object Pairs {
    fun find(text: String, now: LocalDateTime, one: (String) -> ActionCall?): List<ActionCall>? =
        (twoTimes(text, now, one) ?: twoReminders(text, now, one) ?: timers(text, one) ?: manyTimers(text, one) ?: manyAlarms(text, one) ?: listAndRead(text, one) ?: days(text, one) ?: twoPeople(text, one) ?: sameVerb(text, one) ?: twoQuestions(text, one))?.onEach { it.said = text }

    /** "Ask Mom when dinner is": the question goes on as it was said. With "he" or "if" it would need other words, so that is left to the AI. */
    fun question(text: String): ActionCall? {
        val found = ASK.matchEntire(text.trim().trimEnd('?', '.', '!'))?.groupValues ?: return null
        val name = found[1] + found[2]; val words = found[3]
        if (ABOUT_THEM.containsMatchIn(words) || name.lowercase().substringBefore(' ') in setOf("me", "us", "him", "her", "them", "yourself", "google", "gemini", "for", "גוגל", "גימיני", "ג'ימיני", "ג׳ימיני")) return null
        return ActionCall("message_send", mapOf("contact" to name, "message" to "$words?")).also { it.said = text }
    }

    /** "Remind me every day at 8 am and 8 pm to take my pill": two reminders with the same words. */
    private fun twoTimes(text: String, now: LocalDateTime, one: (String) -> ActionCall?): List<ActionCall>? {
        for (joint in AND.findAll(text)) {
            val before = text.substring(0, joint.range.first).split(' '); val after = text.substring(joint.range.last + 1).trim().split(' ')
            // "בשבע ועשרים" is one hour. A second one has its own "ב".
            if (after[0].any { it in 'א'..'ת' } && !after[0].startsWith("ב")) continue
            fun hour(words: List<String>) = readTime(words(words.joinToString(" ")), now)?.takeIf { !it.onlyDay } != null
            val first = (minOf(4, before.size - 1) downTo 1).firstOrNull { hour(before.takeLast(it)) } ?: continue
            val second = (minOf(4, after.size) downTo 1).firstOrNull { hour(after.take(it)) } ?: continue
            val start = before.dropLast(first); val end = after.drop(second)
            val at = if (after[0].any { it in 'א'..'ת' } || after[0].lowercase() == "at" || start.lastOrNull()?.lowercase() == "at") "" else "at "
            val calls = listOf(before.takeLast(first), after.take(second)).mapIndexed { i, time -> one((start + (if (i == 1) at else "") + time + end).filter { it.isNotBlank() }.joinToString(" ") { it.trim() }) ?: return@mapIndexed null }
            if (calls.any { it == null || it.id !in setOf("reminder_set", "alarm_set") || "time" !in it.arguments }) continue
            val (a, b) = calls.filterNotNull()
            if (a.id == b.id && a.arguments["text"] == b.arguments["text"] && a.arguments["days"] == b.arguments["days"] && a.arguments["time"] != b.arguments["time"]) {
                // "Tomorrow at 9 am and at 5 pm": the day was said once, for both.
                val day = LocalDateTime.parse(a.arguments["time"].toString()); val later = LocalDateTime.parse(b.arguments["time"].toString())
                return listOf(a, if ("days" !in a.arguments && later < day) b.copy(arguments = b.arguments + ("time" to day.toLocalDate().atTime(later.toLocalTime()).toString())) else b)
            }
        }
        return null
    }

    /** "Remind me at 5 to call Dan and at 6 to leave". The day may be said once, for both. */
    private fun twoReminders(text: String, now: LocalDateTime, one: (String) -> ActionCall?): List<ActionCall>? {
        for (joint in AND.findAll(text)) {
            val before = text.substring(0, joint.range.first); val rest = text.substring(joint.range.last + 1).trim()
            val hebrew = rest.firstOrNull() in 'א'..'ת'
            // "To call Mom at 5 and to buy milk at 6": both halves have words of their own and an hour of their own.
            if (TO_DO.containsMatchIn(rest)) {
                val first = one(before)?.takeIf(::whole)
                val day = if (DAY.containsMatchIn(rest)) "" else DAY.find(before)?.value?.trim().orEmpty()
                val second = if (first == null) null else one((if (hebrew) "תזכיר לי " else "remind me ") + rest)?.takeIf(::whole)?.let { _ -> one(listOf(if (hebrew) "תזכיר לי" else "remind me", day, rest).filter { it.isNotEmpty() }.joinToString(" "))?.takeIf(::whole) }
                if (first != null && second != null) return listOf(first, second)
            }
            // "ובקבוק" is no hour, and "ובשש" is.
            if (!(if (hebrew) AT_HE else AT_EN).containsMatchIn(rest)) continue
            val words = rest.split(' ')
            if ((1..minOf(4, words.size - 1)).none { count -> readTime(words(words.take(count).joinToString(" ")), now) != null }) continue
            val first = one(before)?.takeIf(::whole) ?: continue
            val day = if (DAY.containsMatchIn(rest)) "" else DAY.find(before)?.value?.trim().orEmpty()
            val second = one(listOf(if (hebrew) "תזכיר לי" else "remind me", day, rest).filter { it.isNotEmpty() }.joinToString(" "))?.takeIf(::whole) ?: continue
            return listOf(first, second)
        }
        return null
    }

    private fun whole(call: ActionCall) = call.id == "reminder_set" && "time" in call.arguments && call.arguments["text"].toString().lowercase() !in setOf("null", "תזכורת", "reminder")

    /** "טיימר לביצים 6 דקות וטיימר לפסטה 10 דקות". */
    private fun timers(text: String, one: (String) -> ActionCall?): List<ActionCall>? {
        ANOTHER.matchEntire(text.trim().trimEnd('.', '!'))?.destructured?.let { (first, long) ->
            val unit = Regex("""(?:seconds?|minutes?|hours?|שניות|דקות|שעות)$""", RegexOption.IGNORE_CASE).find(first)?.value.orEmpty()
            val time = if (long.all { it.isDigit() || it == ' ' } || ' ' !in long && unit.isNotEmpty() && one("timer for $long") == null && one("טיימר $long") == null) "$long $unit" else long
            return listOf(first, if (time.any { it in 'א'..'ת' }) "טיימר $time" else "timer for $time").map { one(it) ?: return@let }.takeIf { both -> both.all { it.id == "timer_start" && "seconds" in it.arguments } }
        }
        val (first, second) = TIMERS.matchEntire(text)?.destructured ?: return null
        return listOf(first, second).map { one(it) ?: return null }.takeIf { both -> both.all { it.id == "timer_start" && "seconds" in it.arguments } }
    }

    /** "Set two timers for 5 and 10 minutes", and "שים שני טיימרים, 5 דקות ו-10 דקות". The unit may be said once, at the end. */
    private fun manyTimers(text: String, one: (String) -> ActionCall?): List<ActionCall>? {
        val rest = MANY.matchEntire(text.trim().trimEnd('.', '!', '?'))?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() } ?: return null
        val parts = rest.split(Regex(""",\s*(?:and |ו-?)?| and | ו-?(?=\S)""", RegexOption.IGNORE_CASE)).map { it.trim().replace(ONE_FOR, "") }.filter { it.isNotEmpty() }
        val unit = parts.lastOrNull().orEmpty().substringAfter(' ', "")
        if (parts.size !in 2..5 || unit.isEmpty()) return null
        val hebrew = unit.any { it in 'א'..'ת' }
        return parts.map { part -> (if (' ' in part) part else "$part $unit").let { time -> one(if (hebrew) "טיימר $time" else "timer for $time") }?.takeIf { it.id == "timer_start" && "seconds" in it.arguments } ?: return null }
    }

    /** "Set alarms at 7 and 7:30", "שני שעונים, בשבע ובשמונה". */
    private fun manyAlarms(text: String, one: (String) -> ActionCall?): List<ActionCall>? {
        val rest = ALARMS.matchEntire(text.trim().trimEnd('.', '!', '?'))?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() } ?: return null
        val hebrew = rest.any { it in 'א'..'ת' }
        // "שבע וחצי" is one hour.
        val parts = rest.split(Regex(""",\s*(?:and |ו-?(?!חצי|רבע))?|\s+and\s+|\s+ו-?(?=\S)(?!חצי|רבע|עשר|עשרים|חמישה|חמש דקות)""", RegexOption.IGNORE_CASE)).map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size !in 2..6) return null
        return parts.map { part -> one(if (hebrew) "תעיר אותי ב" + part.removePrefix("ב").removePrefix("ל").removePrefix("-") else "wake me at " + part.removePrefix("at ").removePrefix("for "))?.takeIf { it.id == "alarm_set" && "time" in it.arguments && "name" !in it.arguments } ?: return null }
            .distinctBy { it.arguments["time"] }.takeIf { it.size > 1 }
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
            val second = one((if (rest.any { it in 'א'..'ת' }) "תעיר אותי " else if (rest[0].isDigit()) "wake me at " else "wake me ") + rest)?.takeIf { it.id == "alarm_set" && "time" in it.arguments && "name" !in it.arguments } ?: continue
            if (first.arguments["time"] != second.arguments["time"]) return listOf(first, second)
        }
        return null
    }

    /** "תשלח לרון ולדני שאני מאחר": the same words to both, and each one is asked about. "ול" is never inside a name. */
    private fun twoPeople(text: String, one: (String) -> ActionCall?): List<ActionCall>? {
        if (" ול" !in text) return null
        val sent = one(text)?.takeIf { it.id == "message_send" && "message" in it.arguments } ?: return null
        val names = sent.arguments["contact"].toString().split(Regex(" ול-?")).map { it.trim() }.filter { it.isNotEmpty() }
        return names.takeIf { it.size in 2..4 }?.map { name -> ActionCall(sent.id, sent.arguments + ("contact" to name)) }
    }

    /** "תוריד את הווליום ל-20 ואת הבהירות ל-30", and "turn off the wifi and the bluetooth". Devices at home keep their own words. */
    private fun sameVerb(text: String, one: (String) -> ActionCall?): List<ActionCall>? {
        val (verb, first, second) = (VERB_HE.matchEntire(text) ?: VERB.matchEntire(text))?.destructured ?: return null
        // "Cancel the timer and stop the music" has a verb of its own.
        if (verb.equals("cancel", ignoreCase = true) && !Regex("""(?:the|my|all) .+""", RegexOption.IGNORE_CASE).matches(second)) return null
        return listOf("$verb $first", "$verb $second").map { said -> one(said)?.takeUnless { it.id.startsWith("home_") || it.id == "open_app" || it.id == "message_send" } ?: return null }.takeIf { it[0] != it[1] }
    }

    /** "What's the time and the weather", "מה השעה והתאריך". */
    private fun twoQuestions(text: String, one: (String) -> ActionCall?): List<ActionCall>? {
        val (ask, first, second) = (QUESTIONS.matchEntire(text.trim().trimEnd('?', '.')) ?: QUESTIONS_HE.matchEntire(text.trim().trimEnd('?', '.')))?.destructured ?: return null
        return listOf(first, second).map { said -> one("$ask $said")?.takeIf { it.id in ASKED } ?: return null }.takeIf { it[0].id != it[1].id }
    }

    private val QUESTIONS = Regex("""((?:what['’]?s|what is|tell me|give me) the) (.+?) and (?:the )?(.+)""", RegexOption.IGNORE_CASE)
    private val QUESTIONS_HE = Regex("""(מה) (ה\S+) ו(ה\S+|מזג .+)""")
    private val ASKED = setOf("current_time", "current_date", "weather", "hebrew_date", "battery_status", "news")

    private val ASK = Regex("""(?:ask (\S+(?: \S+)?)|(?:תשאל|תשאלי|שאל|שאלי) את (\S+(?: \S+)?)) ((?:when|where|what|why|how|which|who|מתי|איפה|מה|למה|איך|כמה|איזה|איזו|מי)(?: .+)?)""", RegexOption.IGNORE_CASE)
    private val ABOUT_THEM = Regex("""(?<!\p{L})(?:he|she|they|his|her|their|him|them|i|הוא|היא|הם|הן|שלו|שלה|שלהם|לו|לה|להם)(?!\p{L})""", RegexOption.IGNORE_CASE)
    private val TIMERS = Regex("""(.*(?:timer|טיימר).*?),? (?:and |ו)((?:a |another )?(?:[\p{L}]+ )?(?:timer|טיימר) .+)""", RegexOption.IGNORE_CASE)
    private val ALARMS = Regex("""(?:please )?(?:(?:set|make|put|create|give) (?:me )?)?(?:(?:two|three|four|\d|some|a few|several) )?alarms (?:at|for) (.+)|(?:(?:תשים|תשימי|שים|שימי|תכוון|תכווני|כוון|תפעיל|תפעילי|תגדיר|תעשה|תעשי) (?:לי )?)?(?:(?:שני|שתי|שלושה|שלוש|ארבעה|כמה|\d) )?(?:שעונים מעוררים|שעונים|השכמות|אזעקות),? (.+)""", RegexOption.IGNORE_CASE)
    /** "Two timers, one for 5 and one for 10 minutes". */
    private val ONE_FOR = Regex("""^(?:(?:the )?(?:one|another|another one|other|second|first|third) (?:for|of|is) |(?:אחד|אחת|השני|שני|עוד אחד|הראשון) (?:של |ל-?))""", RegexOption.IGNORE_CASE)
    private val MANY = Regex("""(?:(?:set|start|make|create|put) )?(?:me )?(?:two|three|four|2|3|4) timers,? (?:for |of |at )?(.+)||(?:(?:שים|שימי|תשים|תשימי|תפעיל|תפעילי|הפעל|הפעילי) )?(?:לי )?(?:שני|שלושה|שתי|ארבעה|2|3|4) טיימרים,? (?:של |ל-?)?(.+)""", RegexOption.IGNORE_CASE)
    private val READ_IT = Regex(""",? (?:and (?:then )?read (?:it|the list|it back)(?: to me)?|ו(?:אז )?(?:תקרא|תקראי|תקריא|תקריאי) (?:לי )?(?:אותה|את הרשימה)(?: לי)?)[.!]?$""", RegexOption.IGNORE_CASE)
    private val AND = Regex(""",? and |,? ו(?:גם )?(?=[א-ת\d])""", RegexOption.IGNORE_CASE)
    private val WHEN = Regex("""^(?:at |on |\d{1,2}(?::\d\d)?(?: ?[ap]m)? (?:on|every) |tomorrow|the day after|מחר|מחרתיים|ביום |יום |ב-?\d|ב\p{L}+(?: וחצי| ורבע)? (?:ב|כל ))""", RegexOption.IGNORE_CASE)
    private val TO_DO = Regex("""^(?:to \p{L}|ל\p{L}{2,} )""", RegexOption.IGNORE_CASE)
    private val AT_HE = Regex("""^(?:ב|מחר|בעוד|עוד |כל |יום )""")
    private val AT_EN = Regex("""^(?:at |in |on |tomorrow|every |tonight|next )""", RegexOption.IGNORE_CASE)
    private val DAY = Regex("""(?<!\p{L})(?:tomorrow|on (?:sun|mon|tues|wednes|thurs|fri|satur)day|מחרתיים|מחר|ביום (?:ראשון|שני|שלישי|רביעי|חמישי|שישי|שבת)|בשבת)(?!\p{L})""", RegexOption.IGNORE_CASE)
    private val ANOTHER = Regex("""(.*(?:timer|טיימר).*?),? (?:and |ו)(?:another one|another|one more|עוד טיימר|עוד אחד|אחד נוסף|אחד) (?:for |of |של |ל-?)(.+)""", RegexOption.IGNORE_CASE)
    private val VERB_HE = Regex("""(ת\p{L}+) (את \S.*?) ו(את \S.*)""")
    private val VERB = Regex("""((?:turn|switch) (?:on|off)|set|open|cancel) (\S.*?) and (\S+(?: \S+){0,4})""", RegexOption.IGNORE_CASE)
}
