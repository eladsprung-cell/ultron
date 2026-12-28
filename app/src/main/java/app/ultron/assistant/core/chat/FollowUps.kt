package app.ultron.assistant.core.chat

import app.ultron.assistant.core.command.WakeHours
import app.ultron.assistant.core.action.ActionCall
import app.ultron.assistant.core.command.parseDuration
import app.ultron.assistant.core.command.parseNumber
import app.ultron.assistant.core.command.parseTime
import app.ultron.assistant.core.command.words
import java.time.LocalDateTime

/** Short sentences that only make sense after the last command: "and tomorrow?", "make it 10", "cancel that". */
object FollowUps {
    private val ABOUT = Regex("""^(?:(?:ok(?:ay)?|and|so)[, ]+)*(?:what|how) about (.+)$|^and (?:on |in )?(.+)$|^ו?מה (?:עם|לגבי|בקשר ל|בנוגע ל)\s*(.+)$|^ו(?:ב|ל)?(?=[א-ת]{2})(.+)$""", RegexOption.IGNORE_CASE)
    private val MAKE_IT = Regex(
        """^(?:(?:no|actually|wait|sorry|לא|בעצם|רגע)[, ]+)*(?:(?:make|change|set) (?:it|that)(?: to| for)? (.+)|(?:תעשה|תעשי|תשנה|תשני|שנה|שני|תשים|תשימי|שים|שימי|עשה|עשי) (?:את )?(?:זה|אותו|אותה) (?:ל ?-?)?(.+))$""",
        RegexOption.IGNORE_CASE,
    )
    private val CANCEL = Regex("""^(?:(?:no|actually|wait|לא|בעצם|רגע)[, ]+)*(?:(?:cancel|undo|scratch|forget|delete|remove) (?:that|it|this)|undo|never ?mind that|(?:תבטל|תבטלי|בטל|בטלי|תמחק|תמחקי) (?:את )?(?:זה|אותו|אותה)|עזוב את זה|עזבי את זה)$""", RegexOption.IGNORE_CASE)
    private val AGAIN_AND_AGAIN = setOf(
        "joke_tell", "fun_fact", "riddle_tell", "trivia", "truth_or_dare", "kind_word", "coin_flip", "dice_roll", "random_number", "random_letter", "pick_one", "fun_pick", "color_pick", "team_split", "animal_sound",
    )
    /** "Another one", after a joke or a throw of the dice. */
    private val MORE = Regex(
        """^(?:(?:ok(?:ay)?|yes|haha|lol|אוקיי|כן|חחח*|יאללה)[, ]+)*(?:(?:tell me |give me )?(?:another|one more|another one|one more time|more|next|next one|again|do it again|flip again|roll again)|(?:תן לי |תני לי |ספר |ספרי )?(?:עוד|עוד אחת|עוד אחד|עוד פעם|שוב|הבאה?|אחת נוספת|אחרת?))(?:[, ]+(?:please|בבקשה))?$""",
        RegexOption.IGNORE_CASE,
    )
    private val PRONOUN_EN = Regex("""\b(call|phone|ring|text|message|tell|whatsapp|to) (?:him|her|them)\b""", RegexOption.IGNORE_CASE)
    private val PRONOUN_HE = Regex("""(?<=\s)(?:אליו|אליה|לו|לה)(?=\s|$)""")
    private val ASKS = Regex("""^(?:and |so )?(?:how|what|which|who|do|is)\b|^ו?(?:כמה|מה|איזה|איזו|באיזה|מי|איך)(?=\s)""", RegexOption.IGNORE_CASE)
    /** "Send a message to Noa, tell her that ..." already says who "her" is. */
    private val NAMED = Regex("""^(?:tell|text|message|whatsapp|write|remind) (?!him\b|her\b|them\b)\p{L}+ .*\b(?:him|her|them)\b|\bto (?!him\b|her\b|them\b|me\b)\p{L}+ .*\b(?:him|her|them)\b|(?:^|\s)ל(?!ו\s|ה\s|י\s|הם\s)\p{L}{2,} .*\s(?:לו|לה|אליו|אליה)(?=\s|$)""", RegexOption.IGNORE_CASE)
    /** "Five more minutes" is no day for the weather. */
    private val SOON = Regex("""\b(?:minutes?|hours?|seconds?)\b|דקות|דקה|שעה|שעות|שעתיים|שניות""", RegexOption.IGNORE_CASE)
    private val BACK = Regex("""\b(?:call|phone|ring) (?:him|her|them) back\b""", RegexOption.IGNORE_CASE)
    private val THERE_EN = Regex("""\bthere(?=[?.! ]*$)""", RegexOption.IGNORE_CASE)
    private val THERE_HE = Regex("""(?<=\s)שם(?=[?.! ]*$)""")
    private val WITH_CONTACT = setOf("call_contact", "call_whatsapp", "message_send", "contact_number")

    /** Null when the sentence stands on its own. An empty list means that it points at something Ultron cannot take back. */
    fun read(text: String, last: ActionCall?, now: LocalDateTime = LocalDateTime.now()): List<ActionCall>? {
        val said = text.trim().trimEnd('?', '.', '!', ' ')
        if (CANCEL.matches(said)) return last?.let(::undo) ?: emptyList()
        if (last == null) return null
        // The answer to "for what time?" and "for how long?".
        if (last.id == "alarm_set" && last.arguments["time"] == null) parseTime(words(said.removePrefix("ב").takeIf { parseTime(words(it), now) != null } ?: said.removePrefix("at ").removePrefix("for ")), now)
            ?.let { time -> return listOf(ActionCall("alarm_set", last.arguments + ("time" to WakeHours.answer(time, said, now).withSecond(0).withNano(0).toString()))) }
        if (last.id == "timer_start" && last.arguments["seconds"] == null) parseDuration(words(said.removePrefix("for ").removePrefix("ל").takeIf { parseDuration(words(it)) != null } ?: said))
            ?.let { seconds -> return listOf(ActionCall("timer_start", last.arguments + ("seconds" to seconds.toDouble()))) }
        // The answer to "what should I write?". It is still shown and asked about before it is sent.
        if (last.id == "message_send" && last.arguments["message"] == null) return listOf(ActionCall("message_send", last.arguments + ("message" to text.trim())))
        if (last.id in AGAIN_AND_AGAIN && MORE.matches(said)) return listOf(ActionCall(last.id, last.arguments))
        MAKE_IT.find(said)?.let { found -> change(found.rest(), last, now)?.let { return it } }
        val about = ABOUT.find(said)?.rest()
        val day = (about ?: said).removePrefix("on ")
        val isDay = parseTime(words(day), now) != null && !SOON.containsMatchIn(day)
        return when (last.id) {
            "weather" -> when {
                isDay -> listOf(ActionCall("weather", last.arguments + ("day" to day)))
                // "And ..." begins many sentences, so only the clear forms can be a city.
                about != null && Regex("""about|מה (?:עם|לגבי|בקשר|בנוגע)""").containsMatchIn(said) && words(about).size <= 3 && about.lowercase() !in PEOPLE -> listOf(ActionCall("weather", last.arguments + ("city" to about.removePrefix("in "))))
                else -> null
            }
            "calendar_read" -> if (isDay) listOf(ActionCall("calendar_read", mapOf("day" to day))) else null
            else -> null
        }
    }

    /** "Tell him that ..." after a call to Dan. The question before sending says the name. */
    fun withName(text: String, last: ActionCall?): String {
        // "How many people live there", after a question about a country.
        if (last?.id == "country_fact" && ASKS.containsMatchIn(text)) return last.arguments["place"]?.let { place -> text.replace(THERE_EN, "in $place").replace(THERE_HE, "ב$place") } ?: text
        val name = last?.takeIf { it.id in WITH_CONTACT }?.arguments?.get("contact") as? String ?: return text
        if (NAMED.containsMatchIn(text)) return text
        return PRONOUN_HE.replace(PRONOUN_EN.replace(BACK.replace(text, "call $name")) { "${it.groupValues[1]} $name" }, "ל$name")
    }

    private val PEOPLE = setOf("him", "her", "them", "it", "me", "you", "that", "איתו", "איתה", "זה", "אותו", "אותה")
    private fun MatchResult.rest() = groupValues.drop(1).first { it.isNotEmpty() }.trim()

    private fun change(value: String, last: ActionCall, now: LocalDateTime): List<ActionCall>? {
        val words = words(value)
        val number = parseNumber(words)
        return when (last.id) {
            "timer_start" -> {
                val before = (last.arguments["seconds"] as? Number)?.toLong() ?: return null
                val unit = if (before % 3_600 == 0L) 3_600 else if (before % 60 == 0L) 60 else 1
                val seconds = parseDuration(words)?.toDouble() ?: number?.let { it * unit } ?: return null
                listOf(ActionCall("timer_cancel", emptyMap()), ActionCall("timer_start", last.arguments + ("seconds" to seconds)))
            }
            "alarm_set" -> {
                val time = (last.arguments["time"] as? String)?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }?.let { WakeHours.near(value, it, now) } ?: parseTime(words, now) ?: return null
                listOf(ActionCall("alarm_cancel", listOfNotNull(last.arguments["time"]?.let { "time" to it }).toMap()), ActionCall("alarm_set", last.arguments + ("time" to time.withNano(0).toString())))
            }
            "volume_set", "volume_up", "volume_down" -> number?.let { listOf(ActionCall("volume_set", last.arguments.filterKeys { it == "stream" } + ("percent" to it))) }
            "brightness_set", "brightness_up", "brightness_down" -> number?.let { listOf(ActionCall("brightness_set", mapOf("percent" to it))) }
            else -> null
        }
    }

    internal fun undo(last: ActionCall): List<ActionCall> = when (last.id) {
        "timer_start", "timer_add", "timer_change", "timer_status", "timer_pause", "timer_resume", "timer_restart" -> ActionCall("timer_cancel", emptyMap())
        "alarm_set" -> if (last.arguments["time"] == null) null else ActionCall("alarm_cancel", listOfNotNull(last.arguments["time"]?.let { "time" to it }).toMap())
        "reminder_set" -> ActionCall("reminder_cancel", emptyMap())
        "list_add" -> ActionCall("list_remove", last.arguments)
        "flashlight_on" -> ActionCall("flashlight_off", emptyMap())
        "music_play" -> ActionCall("music_pause", emptyMap())
        "screen_save" -> ActionCall("saved_undo", emptyMap())
        "wake_pause" -> ActionCall("wake_on", emptyMap())
        else -> null
    }.let(::listOfNotNull)

    private val SEARCH_IT = Regex(
        """^(?:(?:ok(?:ay)?|yes|so|please|אוקיי|כן|אז|טוב)[, ]+)*(?:(?:search|google|look)(?: up)?(?: (?:it|that|this))?(?: up)?(?: (?:on|in) (?:the (?:web|internet)|google)| online)?|search (?:the web|the internet|online)|""" +
            """(?:תחפש|תחפשי|חפש|חפשי|תבדוק|תבדקי)(?: לי)?(?: את זה)?(?: (?:בגוגל|באינטרנט|ברשת))?|תגגל(?:י)?(?: את זה)?)(?:[, ]+(?:please|בבקשה))?$""", RegexOption.IGNORE_CASE,
    )
    private val AGAIN = Regex("""^(?:(?:ok(?:ay)?|yes|אוקיי|כן|אז|טוב)[, ]+)*(?:(?:try|ask)(?: it| that)? again|retry|(?:תנסה|תנסי|נסה|נסי) (?:שוב|עוד פעם)|עוד פעם|שוב)(?:[, ]+(?:please|בבקשה))?$""", RegexOption.IGNORE_CASE)

    /** After a question that got no answer: look for it on the web, or ask again. */
    enum class Instead { SEARCH, AGAIN }
    fun instead(text: String): Instead? = text.trim().trimEnd('?', '.', '!', ' ').let { said -> if (SEARCH_IT.matches(said)) Instead.SEARCH else if (AGAIN.matches(said)) Instead.AGAIN else null }

    private val TO_ULTRON = Regex("""ultron|אולטרון""", RegexOption.IGNORE_CASE)
    private val OPENS = Regex(
        """^(?:(?:and|but|so|ok|okay|no|yes|ו|אז|אבל|לא|כן|רגע)[ ,]+)?(?:what|what's|whats|who|who's|where|when|why|how|which|is|are|can|could|do|does|did|will|would|should|tell|explain|give|show|find|say|write|i want|i need|please|""" +
            """ו?(?:מה|מי|איפה|מתי|למה|איך|כמה|איזה|איזו|האם|אפשר|תגיד|תגידי|ספר|ספרי|תספר|תספרי|תסביר|תסבירי|תכתוב|תכתבי|תן|תני|תראה|תראי|תמצא|תמצאי|יש|אני רוצה|אני צריך|אני צריכה|בבקשה))(?![\p{L}\p{N}])""",
        RegexOption.IGNORE_CASE,
    )

    /** Without a wake word, a television and other people are heard too. What does not look like a request ends the talk quietly. */
    fun isForUltron(text: String): Boolean {
        val count = words(text).size
        return count <= 25 && (TO_ULTRON.containsMatchIn(text) || OPENS.containsMatchIn(text.trim()) || count <= 3 && AND.containsMatchIn(text.trim()))
    }
    /** "And Einstein?" */
    private val AND = Regex("""^(?:and |ו[א-ת]{2})""", RegexOption.IGNORE_CASE)
}
