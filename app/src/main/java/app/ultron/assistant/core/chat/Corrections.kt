package app.ultron.assistant.core.chat

import app.ultron.assistant.core.action.ActionCall
import app.ultron.assistant.core.command.WakeHours
import app.ultron.assistant.core.command.parseDays
import app.ultron.assistant.core.command.parseDuration
import app.ultron.assistant.core.command.parseNumber
import app.ultron.assistant.core.command.words
import app.ultron.assistant.core.info.Rates
import java.time.LocalDateTime

/** "No, 7 minutes", "actually to Haifa", "a little less", "only on weekdays": the last command, but a little different. Read on the phone. */
internal object Corrections {
    private val FIX = Regex("""^(?:(?:no|nope|actually|wait|sorry|oops|i mean|i meant|i said|make that|make it|rather|לא|בעצם|רגע|סליחה|אופס|התכוונתי|אמרתי|כלומר)[, ]+)+(?=\S)""", RegexOption.IGNORE_CASE)
    private val MOVE = Regex("""^(?:(?:move|change|push|set|switch) (?:it|that) (?:to|for) |(?:תזיז|תזיזי|תעביר|תעבירי|תדחה|תדחי|תקדים|תקדימי|תשנה|תשני)(?: (?:את זה|אותו|אותה))? (?=ל))""", RegexOption.IGNORE_CASE)
    private val POLITE = Regex("""[, ]+(?:please|now|instead|בבקשה|עכשיו|במקום)$""", RegexOption.IGNORE_CASE)

    private val TIMERS = setOf("timer_start", "timer_add", "timer_change", "timer_status", "timer_pause", "timer_resume", "timer_restart")
    private val MUSIC = setOf("music_play", "music_search", "music_next", "music_previous", "music_restart")
    private val PAUSE = Regex("""(?:pause|hold|freeze)(?: (?:it|that))?|(?:תעצור|תעצרי|עצור|תשהה|תשהי|תקפיא) (?:אותו|אותה|את זה)(?: רגע| לרגע)?""", RegexOption.IGNORE_CASE)
    private val RESUME = Regex("""(?:resume|continue|unpause)(?: (?:it|that))?|(?:תמשיך|תמשיכי|המשך)(?: (?:אותו|אותה|את זה))?""", RegexOption.IGNORE_CASE)
    private val LEFT = Regex("""(?:how (?:much|long)(?: time)?(?: is)?(?: left| to go)|(?:ו)?כמה (?:עוד |זמן )?(?:נשאר|נותר)(?: לו)?|כמה עוד)""", RegexOption.IGNORE_CASE)
    private val ADD = Regex("""(?:and |ו)?(?:add|give (?:it|me)|תוסיף|תוסיפי)(?: (?:it|to it|לו))?(?: another| one more)? (.+)|(?:another|one more) (.+)|עוד (.+)""", RegexOption.IGNORE_CASE)
    private val LESS = Regex("""(?:(?:ok|okay|no|לא|אוקיי)[, ]+)?(?:too (?:much|loud|bright)|(?:a )?(?:bit |little )?(?:bit )?less|(?:קצת |טיפה )?פחות|יותר מדי|קצת יותר מדי)""", RegexOption.IGNORE_CASE)
    private val OPPOSITE = mapOf("volume_up" to "volume_down", "volume_down" to "volume_up", "brightness_up" to "brightness_down", "brightness_down" to "brightness_up")
    private val REMOVE = Regex("""(?:remove|delete|take off|take out|cross off)(?: the)? (.+)|(?:תוריד|תורידי|תמחק|תמחקי|תסיר|תסירי) (?:את )?(.+)""", RegexOption.IGNORE_CASE)
    private val READ_IT = Regex("""(?:read|show me|say) (?:it|the list)(?: to me)?|what['’]?s on it|(?:תקריא|תקריאי|תראה|תראי)(?: לי)? (?:אותה|אותו|את זה)|מה יש (?:בה|שם)""", RegexOption.IGNORE_CASE)
    private val CLOSE_IT = Regex("""(?:close|exit|leave) (?:it|that)|(?:תסגור|תסגרי|סגור|תצא|תצאי) (?:אותו|אותה|את זה|מזה|משם)""", RegexOption.IGNORE_CASE)
    private val OFF = Regex("""off|turn off|תכבה|תכבי|כבה|כבי|כיבוי""", RegexOption.IGNORE_CASE)
    private val WHO_SINGS = Regex("""who(?: is|['’]?s) (?:this|singing|that)|who sings(?: this| it)?|what(?: is|['’]?s) this(?: song)?|מי (?:שר|שרה|זה|זאת)(?: את זה)?|איזה שיר זה|מה זה השיר הזה""", RegexOption.IGNORE_CASE)
    private val NEXT = Regex("""(?:the )?next(?: one| song)?|something else|another one|הבא|הבאה|משהו אחר|שיר אחר""", RegexOption.IGNORE_CASE)
    private val YOUTUBE = Regex("""(?:on|in) youtube|ביוטיוב""", RegexOption.IGNORE_CASE)
    private val HOW_LONG = Regex("""how (?:long|far)(?: (?:is it|will it take|does it take|will that take|is that))?|(?:ו)?(?:כמה זמן|תוך כמה זמן|מתי)(?: זה)?(?: ייקח| יקח| לוקח| נגיע| אגיע)?(?: להגיע)?|כמה זה רחוק""", RegexOption.IGNORE_CASE)
    private val AGAIN = Regex("""(?:call |try )?again|try (?:him|her|them) again|once more|שוב|עוד פעם|(?:תנסה|תנסי) (?:שוב|עוד פעם)""", RegexOption.IGNORE_CASE)
    private val PERCENT = Regex("""\s*(?:%|percent|אחוז|אחוזים)$""", RegexOption.IGNORE_CASE)
    private val ONLY = Regex("""^(?:and |ו)?(?:(?:only|just|but only|רק|אבל רק) )?|(?: only| בלבד)$""", RegexOption.IGNORE_CASE)
    private val MONEY = Regex("""(?:and|what about|how about|ו|ומה עם|מה עם)\s*-?\s*(\d[\d,.]*)(?:\s+(\S.*))?""", RegexOption.IGNORE_CASE)
    private val IN_CITY = Regex("""(?:and )?in (\p{L}{3,}(?: \p{L}+)?)|וב-?(\p{L}{3,}(?: \p{L}+)?)""", RegexOption.IGNORE_CASE)
    private val NO_CITY = Regex("""(?:the|a|an|that|this|case|fact|general|my) .*|general|hebrew|english|celsius|fahrenheit|עברית|אנגלית|כלל|בקשה|סדר|עצם|אמת|בית|חוץ|פנים|ערב|בוקר|צהריים|צהרים|לילה""", RegexOption.IGNORE_CASE)
    private val IT = setOf("it", "that", "them", "this", "אותו", "אותה", "אותם", "זה", "את זה")
    private val YOUTUBE_APP = setOf("youtube", "יוטיוב", "you tube")
    private val COLORS = setOf("red", "green", "blue", "yellow", "orange", "purple", "violet", "pink", "white", "אדום", "ירוק", "כחול", "צהוב", "כתום", "סגול", "ורוד", "לבן")

    private fun clean(text: String) = text.trim().trimEnd('?', '.', '!', ' ').replace(POLITE, "")

    /** These words alone would be read as something else, so they are read before the commands. */
    fun first(text: String, last: ActionCall): List<ActionCall>? {
        val said = clean(text)
        fun only(id: String, vararg arguments: Pair<String, Any>) = listOf(ActionCall(id, mapOf(*arguments)))
        return when {
            last.id in TIMERS && PAUSE.matches(said) -> only("timer_pause")
            last.id == "timer_pause" && RESUME.matches(said) -> only("timer_resume")
            last.id in MUSIC && PAUSE.matches(said) -> only("music_pause")
            last.id == "open_app" && CLOSE_IT.matches(said) -> only("go_home")
            else -> null
        }
    }

    /** Read only when the sentence is no command by itself. */
    fun after(text: String, last: ActionCall, now: LocalDateTime): List<ActionCall>? {
        val said = clean(text)
        val fixed = FIX.containsMatchIn(said) || MOVE.containsMatchIn(said)
        // "Move it to ..." is for an hour. Nobody is called instead with it.
        val named = FIX.containsMatchIn(said)
        val rest = said.replace(FIX, "").replace(MOVE, "")
        fun only(id: String, vararg arguments: Pair<String, Any>) = listOf(ActionCall(id, mapOf(*arguments)))
        fun again(vararg change: Pair<String, Any>) = listOf(ActionCall(last.id, last.arguments + change))
        val at = (last.arguments["time"] as? String)?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }
        return when (last.id) {
            in TIMERS -> when {
                LEFT.matches(said) -> only("timer_status")
                RESUME.matches(said) -> only("timer_resume")
                fixed && last.id == "timer_start" -> {
                    val before = (last.arguments["seconds"] as? Number)?.toLong() ?: return null
                    val unit = if (before % 3_600 == 0L) 3_600 else if (before % 60 == 0L) 60 else 1
                    val spoken = words(rest.replace(Regex("""^(?:to|for) """, RegexOption.IGNORE_CASE), ""))
                    val seconds = parseDuration(spoken)?.toDouble() ?: parseNumber(spoken)?.let { it * unit } ?: return null
                    if (seconds <= 0) null else only("timer_cancel") + again("seconds" to seconds)
                }
                else -> ADD.matchEntire(said)?.let { found ->
                    val more = found.groupValues.drop(1).first { it.isNotEmpty() }
                    parseDuration(words(more))?.let { only("timer_add", "seconds" to it.toDouble()) }
                }
            }
            "alarm_set" -> when {
                at == null -> null
                days(rest) != null -> only("alarm_cancel", "time" to at.toString()) + again("days" to days(rest)!!)
                fixed -> WakeHours.near(rest, at, now)?.let { only("alarm_cancel", "time" to at.toString()) + again("time" to it.toString()) }
                else -> null
            }
            // The reminder is moved. It keeps its words, and it is found by them.
            "reminder_set" -> if (!fixed || at == null) null else WakeHours.near(rest, at, now)?.let { time ->
                only("reminder_change", *listOfNotNull("to" to time.toString(), last.arguments["text"]?.let { "name" to it }).toTypedArray())
            }
            // The question before the call shows the name.
            "call_contact" -> when {
                AGAIN.matches(said) -> again()
                named && words(rest).size <= 3 -> name(rest)?.let { again("contact" to it) }
                else -> null
            }
            "navigate", "travel_time" -> when {
                HOW_LONG.matches(said) -> last.arguments["place"]?.let { only("travel_time", "place" to it) }
                named -> name(rest, needsTo = true)?.let { again("place" to it) }
                else -> null
            }
            in OPPOSITE -> if (LESS.matches(said)) listOf(ActionCall(OPPOSITE.getValue(last.id), last.arguments)) else null
            "list_read" -> removed(said, last)
            "list_add" -> if (READ_IT.matches(said)) last.arguments["list"]?.let { only("list_read", "list" to it) } else removed(said, last)
            "flashlight_on" -> if (OFF.matches(said)) only("flashlight_off") else null
            "home_power", "home_brightness", "home_color" -> {
                val device = last.arguments["device"] ?: return null
                val color = rest.lowercase().removePrefix("ב")
                val number = PERCENT.takeIf { it.containsMatchIn(rest) }?.let { parseNumber(words(rest.replace(it, "").replace(Regex("""^(?:to |ל-?)"""), ""))) }
                when {
                    OFF.matches(said) -> only("home_power", "on" to false, "device" to device)
                    number != null && number in 1.0..100.0 -> only("home_brightness", "device" to device, "percent" to number)
                    color in COLORS -> only("home_color", "device" to device, "color" to color)
                    else -> null
                }
            }
            in MUSIC -> when {
                WHO_SINGS.matches(said) -> only("music_status")
                NEXT.matches(said) -> only("music_next")
                YOUTUBE.matches(said) -> listOfNotNull(last.arguments["artist"], last.arguments["query"]).joinToString(" ").takeIf { it.isNotBlank() }?.let { only("youtube_search", "query" to it) }
                else -> null
            }
            "currency" -> MONEY.matchEntire(said)?.let { found ->
                val amount = found.groupValues[1].replace(",", "").toDoubleOrNull() ?: return null
                val from = found.groupValues[2]
                if (from.isEmpty()) again("amount" to amount) else if (Rates.code(from) != null) again("amount" to amount, "from" to from) else null
            } ?: Regex("""(?:in|to) (.+)|ב(.{2,})""", RegexOption.IGNORE_CASE).matchEntire(said)?.let { found ->
                found.groupValues.drop(1).first { it.isNotEmpty() }.takeIf { Rates.code(it) != null }?.let { again("to" to it) }
            }
            "weather" -> IN_CITY.matchEntire(said)?.let { found -> found.groupValues.drop(1).first { it.isNotEmpty() }.takeIf { !NO_CITY.matches(it) }?.let { again("city" to it) } }
            else -> null
        }
    }

    /** "Dim it" and "search for cats" are commands, but only the last one says which lamp or which app. */
    fun point(calls: List<ActionCall>, last: ActionCall?): List<ActionCall> {
        if (last == null) return calls
        // "תוריד את החלב" is also said about blinds. Right after a list, it is the milk.
        if (last.id in LISTS) calls.singleOrNull()?.takeIf { it.id == "home_close" && !BLINDS.containsMatchIn(it.said) }?.let { call -> removed(clean(call.said), last)?.let { return it } }
        return calls.map { call ->
            val device = last.arguments["device"]
            when {
                device != null && (call.arguments["device"] as? String)?.lowercase() in IT -> ActionCall(call.id, call.arguments + ("device" to device)).also { it.said = call.said }
                call.id == "web_search" && calls.size == 1 && !GOOGLE.containsMatchIn(call.said) && last.id == "open_app" && last.arguments["app"].toString().lowercase() in YOUTUBE_APP -> ActionCall("youtube_search", mapOf("query" to call.arguments["query"].toString())).also { it.said = call.said }
                else -> call
            }
        }
    }

    private val GOOGLE = Regex("""google|web|internet|online|גוגל|תגגל|אינטרנט|ברשת""", RegexOption.IGNORE_CASE)
    private val LISTS = setOf("list_add", "list_read")
    private val BLINDS = Regex("""תריס|ו+ילו|שער|דלת|חלון|פרגולה|סוכך|blind|curtain|shutter|gate|door|window""", RegexOption.IGNORE_CASE)
    private val NO_ITEM = Regex("""\b(?:from|list|alarm|timer|reminder|event|meeting|message|notification|app)|רשימ|מהקניות|מהמשימות|שעון|תזכורת|טיימר|אזעקה|השתק|^ה?שיר$|צליל|השכמה|התרא|פגיש|הודע|אפליקצי""", RegexOption.IGNORE_CASE)

    /** "Remove the milk". The question before something is deleted shows the item. */
    private fun removed(said: String, last: ActionCall): List<ActionCall>? {
        val list = last.arguments["list"] ?: return null
        val item = REMOVE.matchEntire(said)?.groupValues?.drop(1)?.first { it.isNotEmpty() } ?: return null
        if (item.lowercase() in IT || words(item).size > 3 || NO_ITEM.containsMatchIn(item)) return null
        val plain = item.removePrefix("ה")
        return listOf(ActionCall("list_remove", mapOf("list" to list, "item" to if (plain == last.arguments["item"]) plain else item)))
    }

    /** "Every day", "only on weekdays". */
    private fun days(text: String): String? = parseDays(words(text.replace(ONLY, "")))?.takeIf { it.isNotEmpty() }?.sorted()?.joinToString(",")

    private val NOT_A_NAME = setOf("it", "that", "this", "him", "her", "them", "nothing", "stop", "cancel", "yes", "no", "never mind", "thanks", "thank you", "speaker", "רמקול", "problem", "worries", "good", "ok", "okay", "way", "משנה", "חשוב", "צריך", "צריכה", "רוצה", "יודע", "יודעת", "תודה", "עכשיו", "כלום", "עזוב", "עזבי", "די")

    private fun name(rest: String, needsTo: Boolean = false): String? {
        val hebrew = rest.any { it in 'א'..'ת' }
        val name = if (hebrew) rest.takeIf { it.startsWith("ל") }?.removePrefix("ל")?.removePrefix("-") else Regex("""^(?:to|call|not .+ but) """, RegexOption.IGNORE_CASE).let { to -> if (needsTo && !to.containsMatchIn(rest)) null else rest.replace(to, "") }
        return name?.trim()?.takeIf { it.length > 1 && it.lowercase() !in NOT_A_NAME && it.lowercase().substringBefore(' ') !in NOT_A_NAME && (!hebrew || " ל" !in it) }
    }
}
