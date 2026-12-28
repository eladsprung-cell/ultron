package app.ultron.assistant.core.chat

import app.ultron.assistant.core.action.ActionCall
import app.ultron.assistant.core.command.WakeHours
import app.ultron.assistant.core.command.parseDuration
import app.ultron.assistant.core.command.parseNumber
import app.ultron.assistant.core.command.parseTime
import app.ultron.assistant.core.command.words
import app.ultron.assistant.core.handy.Dates
import app.ultron.assistant.core.handy.Units
import app.ultron.assistant.core.info.Rates
import app.ultron.assistant.core.know.Countries
import app.ultron.assistant.core.know.Handbook
import java.time.LocalDateTime

/** More short sentences about the last command: "turn it off", "times 2", "and in London?", "and eggs". Everything is read on the phone. */
object GoesOn {
    private val SWITCH = Regex(
        """(?:(?:and|now|ok|okay|please|then|thanks|thank you|great|עכשיו|אז|אוקיי|בבקשה|תודה|יופי|מעולה)[, ]+)*(?:(?:turn|switch|shut) (?:it|that|them) (?:back )?(on|off)|(?:turn|switch|shut) (?:back )?(on|off) (?:it|that|them)|ו?(תדליק|תדליקי|הדלק|תפעיל|תפעילי|תכבה|תכבי|כבה|כבי) """ +
            """(?:את זה|אותו|אותה|אותם|אותן)(?: חזרה| בחזרה| שוב)?)(?: again| now| please| עכשיו| בבקשה)*""", RegexOption.IGNORE_CASE,
    )
    private val MORE = Regex("""(?:(?:and|ok|okay|yes|please|כן|אוקיי)[, ]+)*(?:(?:a )?(?:bit|little|little bit) more|even more|more|again|some more|עוד|עוד קצת|עוד טיפה|עוד פעם|עוד יותר|יותר|שוב)(?: please| בבקשה)?""", RegexOption.IGNORE_CASE)
    private val STEPS = setOf("volume_up", "volume_down", "brightness_up", "brightness_down", "home_temperature_change", "home_brightness_change", "music_next", "music_previous", "music_seek")
    /** "Another one", after something that is different every time. */
    private val ANOTHER = Regex("""(?:(?:and|ok|okay|yes|please|haha|lol|great|כן|אוקיי|חחח*|יופי|יאללה)[, ]+)*(?:another|another one|one more|one more time|again|next|next one|tell me another(?: one)?|give me another(?: one)?|do it again|עוד אח[דת]|עוד|שוב|עוד פעם|הבא|הבאה|(?:תן|תני|תספר|תספרי|תגיד|תגידי) (?:לי )?עוד(?: אח[דת])?)(?: please| בבקשה)?""", RegexOption.IGNORE_CASE)
    private val NEW_EACH_TIME = setOf("joke_tell", "riddle_tell", "fun_fact", "fun_pick", "kind_word", "coin_flip", "dice_roll", "random_number", "random_letter", "card_pick")
    private val SUM = Regex("""(?:(?:and|then|now|ו?עכשיו|ואז)[, ]+)*ו?-?(plus|minus|times|multiplied by|divided by|פלוס|ועוד|מינוס|פחות|כפול|חלקי|[-+*/×÷])\s*(-?\d[\d,.]*)""", RegexOption.IGNORE_CASE)
    private val SIGNS = mapOf("plus" to "+", "minus" to "-", "times" to "*", "multiplied by" to "*", "divided by" to "/", "פלוס" to "+", "ועוד" to "+", "מינוס" to "-", "פחות" to "-", "כפול" to "*", "חלקי" to "/", "×" to "*", "÷" to "/")
    private val AND = Regex("""(?:(?:and|also|plus) (?:also )?|(?:and )?(?:what|how) about |ו?מה (?:עם|לגבי) |ו?גם |ועוד |ו(?=[א-ת])(?!ו|ידאו|ידיאו|יטמי|רוד|ניל|פל|ודקה|יסקי|רד|ילון))(.+)""", RegexOption.IGNORE_CASE)
    /** A new question or a word about people, and no thing to add or to look up. */
    private val OTHER = setOf(
        "what", "whats", "who", "how", "why", "when", "where", "which", "is", "are", "can", "could", "do", "does", "you", "i", "we", "he", "she", "they", "then", "now", "so", "that", "this", "it", "him", "her", "them", "me", "tell", "show",
        "מה", "מי", "איך", "למה", "מתי", "איפה", "כמה", "איזה", "אתה", "את", "אני", "אנחנו", "הוא", "היא", "הם", "עכשיו", "אז", "זה", "איתו", "איתה", "איתי", "איתך", "לך", "לי", "כן", "לא", "היום", "מחר",
    )
    private const val MOST_WORDS = 5
    private val SET = setOf("timer_start", "alarm_set", "reminder_set", "list_add")
    private val NEVER_MIND = Regex("""cancel|(?:actually|wait|oh)[, ]+(?:no|cancel|don'?t)|no[, ]+(?:actually|cancel)|on second thought[, ]+(?:no|don'?t)|take it (?:off|back)|תבטל|תבטלי|בטל|בטלי|(?:בעצם|רגע)[, ]+(?:לא|תבטל|תבטלי|אל)|לא[, ]+(?:בעצם|תבטל|תבטלי)|(?:תוריד|תורידי|תוציא|תוציאי) (?:את זה|אותו|אותה)""", RegexOption.IGNORE_CASE)
    private val ADD = Regex("""(?:(?:and|ok|now|אוקיי|עכשיו)[, ]+)*(?:add|give (?:it|me)|תוסיף|תוסיפי|תן|תני)(?: another| עוד| לזה עוד| לזה)? (.+?)(?: more)?""", RegexOption.IGNORE_CASE)
    private val TOO = Regex(""",? (?:too|as well|also|גם כן|גם)$""", RegexOption.IGNORE_CASE)
    /** "Remind me to buy milk" and then "also bread": these verbs go with another thing. */
    private val TAKES_A_THING = setOf("buy", "get", "bring", "take", "order", "pack", "call", "pay", "לקנות", "להביא", "לקחת", "להזמין", "לארוז", "להוציא", "לשלם", "להתקשר")
    private val OWN_VERB = Regex("""(?:buy|get|bring|take|order|pack|call|pay|send|clean|wash|water|feed|check|close|open|turn|go|do|make|cook|eat|drink|write|read|fix|return|pick|ask|tell|book|visit|walk) .+|ל\p{L}{2,}ת(?: .+)?|ל(?!חם|ימונ|בנ)\p{L}{2,} (?:את|ל|ב|עם|על).*""", RegexOption.IGNORE_CASE)

    /** Read before anything else, because these words alone would mean something else, or nothing. */
    fun first(text: String, last: ActionCall?): List<ActionCall>? {
        if (last == null || text.length > 80) return null
        val said = text.trim().trimEnd('?', '.', '!', ' ')
        SWITCH.matchEntire(said)?.let { found ->
            val word = found.groupValues.drop(1).first { it.isNotEmpty() }.lowercase()
            return switched(last, on = word == "on" || word.startsWith("תד") || word.startsWith("הד") || word.startsWith("תפ"))?.let(::listOf)
        }
        Corrections.first(text, last)?.let { return it }
        // A single "cancel" right after something was set is about that. A reminder asks before it is deleted.
        if (NEVER_MIND.matches(said) && last.id in SET && (last.id == "list_add" || "time" in last.arguments || "seconds" in last.arguments)) return FollowUps.undo(last).ifEmpty { null }
        if (last.id == "timer_start" || last.id == "timer_add") ADD.matchEntire(said)?.let { found ->
            val before = (last.arguments["seconds"] as? Number)?.toLong() ?: return@let
            val unit = if (before % 3_600 == 0L) 3_600 else if (before % 60 == 0L) 60 else 1
            val seconds = parseDuration(words(found.groupValues[1]))?.toDouble() ?: parseNumber(words(found.groupValues[1]))?.let { it * unit } ?: return@let
            return listOf(ActionCall("timer_add", mapOf("seconds" to seconds)))
        }
        if (last.id in STEPS && MORE.matches(said)) return listOf(ActionCall(last.id, last.arguments))
        if (last.id in NEW_EACH_TIME && ANOTHER.matches(said)) return listOf(ActionCall(last.id, last.arguments))
        if (last.id == "calculate") SUM.matchEntire(said)?.let { found ->
            val before = last.arguments["expression"]?.toString() ?: return null
            val sign = found.groupValues[1].lowercase()
            return listOf(ActionCall("calculate", mapOf("expression" to "($before) ${SIGNS[sign] ?: sign} ${found.groupValues[2]}")))
        }
        return null
    }

    private fun switched(last: ActionCall, on: Boolean): ActionCall? = when (last.id) {
        "flashlight_on", "flashlight_off" -> ActionCall(if (on) "flashlight_on" else "flashlight_off", emptyMap())
        "music_play", "music_search", "music_next", "music_pause" -> ActionCall(if (on) "music_play" else "music_pause", emptyMap())
        "home_power", "home_brightness", "home_color", "home_temperature", "home_temperature_change" -> last.arguments["device"]?.let { ActionCall("home_power", mapOf("on" to on, "device" to it)) }
        else -> null
    }

    /** Read only when the sentence is no command by itself. What is looked up has to be known, so another question is never taken for it. */
    fun after(text: String, last: ActionCall?, now: LocalDateTime = LocalDateTime.now()): List<ActionCall>? {
        if (last == null || text.length > 80) return null
        val said = text.trim().trimEnd('?', '.', '!', ' ')
        Corrections.after(text, last, now)?.let { return it }
        val rest = AND.matchEntire(said)?.groupValues?.get(1)?.replace(TOO, "")?.trim() ?: return null
        val spoken = words(rest)
        if (spoken.isEmpty() || spoken.size > MOST_WORDS || spoken[0] in OTHER) return null
        fun new(vararg change: Pair<String, Any>) = listOf(ActionCall(last.id, last.arguments + change))
        fun <T : Any> known(find: (String) -> T?) = bare(rest).reversed().firstOrNull { find(it) != null }
        val into = Regex("""(?:in|to|into) .+|ב.{2,}|ל.{2,}""", RegexOption.IGNORE_CASE).matches(rest)
        return when (last.id) {
            "world_time" -> known(Dates::zone)?.let { new("city" to it) }
            "country_fact" -> known(Countries::find)?.let { new("place" to it) }
            "food_calories" -> known(Handbook::food)?.let { new("food" to it) }
            "currency" -> known(Rates::code)?.let { if (into) new("to" to it) else new("from" to it) }
            "unit_convert" -> known(Units::find)?.takeIf { into }?.let { new("to" to it) }
            "translate" -> if (into && spoken.size <= 2) new("to" to bare(rest)[1]) else null
            "list_add" -> new("item" to rest)
            // "Also bread" keeps the verb and the time of the reminder before it.
            "reminder_set" -> if ("time" !in last.arguments) null else (last.arguments["text"] as? String)?.let { before ->
                val verb = before.substringBefore(' ')
                if (OWN_VERB.matches(rest)) new("text" to rest) else if (verb.lowercase() in TAKES_A_THING && ' ' in before && parseTime(spoken, now) == null) new("text" to "$verb $rest") else null
            }
            // "And mom": the same words to one more person. The question before sending shows the name and the words.
            "message_send" -> bare(rest).last().takeIf { spoken.size <= 2 && "message" in last.arguments && (rest.none { it in 'א'..'ת' } || rest.startsWith("ל") && rest.length > 2) }
                ?.let { name -> listOf(ActionCall("message_send", last.arguments - "number" + ("contact" to name.removePrefix("my ")))) }
            "home_power" -> bare(rest).last().let { new("device" to it) }
            "alarm_set" -> parseTime(words(rest.removePrefix("another ").removePrefix("one ").removePrefix("at ").removePrefix("for ").removePrefix("אחד ").removePrefix("ב").removePrefix("ל")), now)
                ?.let { time ->
                    val before = (last.arguments["time"] as? String)?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }
                    val right = before?.let { WakeHours.near(rest.removePrefix("another ").removePrefix("one ").removePrefix("אחד "), it, now) } ?: WakeHours.answer(time, rest, now)
                    listOf(ActionCall("alarm_set", mapOf("time" to right.withSecond(0).withNano(0).toString())))
                }
            else -> null
        }
    }

    /** The words as they are, and then without "in the" and its Hebrew letters. */
    private fun bare(rest: String): List<String> {
        val english = rest.replace(Regex("""^(?:in|on|at|for|to|into|of) """, RegexOption.IGNORE_CASE), "").replace(Regex("""^(?:the|a|an) """, RegexOption.IGNORE_CASE), "")
        val letter = english.removePrefix("את ").removePrefix("של ").let { if (Regex("""[בל][א-ת]{2,}.*""").matches(it)) it.drop(1) else it }
        return listOf(rest, letter)
    }
}
