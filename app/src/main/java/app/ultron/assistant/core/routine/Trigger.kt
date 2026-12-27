package app.ultron.assistant.core.routine

import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.command.parseDays
import app.ultron.assistant.core.command.parseNumber
import app.ultron.assistant.core.command.readTime
import app.ultron.assistant.core.speech.Say
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import org.json.JSONObject

enum class TriggerKind { TIME, CHARGING, UNPLUGGED, BATTERY, CONNECTED, DISCONNECTED, ARRIVE, LEAVE }

/** What starts a routine. [name] is a Bluetooth device or a saved place. */
data class Trigger(val kind: TriggerKind, val time: LocalTime? = null, val days: Set<DayOfWeek> = DayOfWeek.entries.toSet(), val level: Int = 20, val name: String = "", val once: Boolean = false) {
    fun describe(): LocalizedText = when (kind) {
        TriggerKind.TIME -> Say.days(days).let { LocalizedText("${it.hebrew} ב-$time", "${it.english} at $time".replaceFirstChar(Char::uppercase)) }
        TriggerKind.CHARGING -> LocalizedText("כשהטלפון מתחיל להיטען", "When the phone starts charging")
        TriggerKind.UNPLUGGED -> LocalizedText("כשמנתקים את המטען", "When the charger is unplugged")
        TriggerKind.BATTERY -> LocalizedText("כשהסוללה יורדת ל-$level אחוז", "When the battery drops to $level percent")
        TriggerKind.CONNECTED -> LocalizedText("כשהטלפון מתחבר אל $name", "When the phone connects to $name")
        TriggerKind.DISCONNECTED -> LocalizedText("כשהטלפון מתנתק מ-$name", "When the phone disconnects from $name")
        TriggerKind.ARRIVE -> LocalizedText("בהגעה אל $name", "When arriving at $name")
        TriggerKind.LEAVE -> LocalizedText("ביציאה מ-$name", "When leaving $name")
    }

    fun toJson(): String = JSONObject().put("kind", kind.name).put("time", time?.toString()).put("days", days.sorted().joinToString(",") { it.name }).put("level", level).put("name", name).put("once", once).toString()

    companion object {
        fun from(json: String): Trigger = JSONObject(json).let { j ->
            Trigger(
                TriggerKind.valueOf(j.getString("kind")), j.optString("time").takeIf { it.isNotEmpty() }?.let(LocalTime::parse),
                j.optString("days").split(',').filter { it.isNotEmpty() }.map(DayOfWeek::valueOf).toSet(), j.optInt("level", 20), j.optString("name"), j.optBoolean("once"),
            )
        }

        private val DAY_PART = mapOf("every morning" to "morning", "every evening" to "evening", "every night" to "night", "כל בוקר" to "בוקר", "כל ערב" to "ערב", "כל לילה" to "לילה")

        /** Reads "every morning at 7", "כשאני מגיע הביתה". Null when it is anything else. */
        fun read(words: List<String>): Trigger? {
            if (words.isEmpty()) return null
            at(words)?.let { return it }
            val text = words.joinToString(" ")
            PATTERNS.forEach { (pattern, kind) ->
                val found = pattern.matchEntire(text) ?: return@forEach
                val value = found.groupValues.getOrNull(1).orEmpty()
                if (kind == TriggerKind.BATTERY) return parseNumber(value.split(' '))?.toInt()?.takeIf { it in 1..99 }?.let { Trigger(kind, level = it) }
                return Trigger(kind, name = value)
            }
            return null
        }

        private fun at(words: List<String>): Trigger? {
            // From midnight, so that a plain 7 is the morning.
            val midnight = LocalDate.now().atStartOfDay()
            fun time(said: List<String>): LocalTime? = readTime(said, midnight)?.takeIf { it.time <= midnight.plusDays(1) }?.time?.toLocalTime()
            for (cut in 1..words.size) {
                val days = parseDays(words.take(cut))
                if (days != null) {
                    val part = DAY_PART[words.take(cut).joinToString(" ")]
                    val rest = words.drop(cut).let { if (it.firstOrNull() in setOf("at", "ב", "בשעה")) it.drop(1) else it }
                    if (rest.isEmpty() && part == null) continue
                    (time(listOfNotNull(part) + rest) ?: time(rest.ifEmpty { continue }))?.let { return Trigger(TriggerKind.TIME, it, days.toSet()) }
                }
                val late = parseDays(words.drop(cut)) ?: continue
                time(words.take(cut).let { if (it[0] in setOf("at", "ב", "בשעה")) it.drop(1) else it }.ifEmpty { continue })?.let { return Trigger(TriggerKind.TIME, it, late.toSet()) }
            }
            return null
        }

        private const val EN = "(?:when|whenever|every time|each time|if)"
        private const val HE = "(?:כש|כאשר |מתי ש|כל פעם ש|אם )"
        private val PATTERNS: List<Pair<Regex, TriggerKind>> = listOf(
            "$EN (?:i (?:plug in|connect|start charging|charge)(?: (?:the|my))?(?: (?:phone|charger))?|(?:the|my) phone (?:starts charging|is charging|is plugged in)|charging starts)" to TriggerKind.CHARGING,
            "$HE(?:אני )?(?:מחבר|מחברת|מכניס|מכניסה|שם|שמה)(?: את)?(?: ה)?(?:טלפון )?(?:ה)?(?:ל?מטען|לטעינה|בטעינה)|$HE(?:ה)?טלפון (?:בטעינה|נטען|מתחיל להיטען|מחובר למטען)" to TriggerKind.CHARGING,
            "$EN (?:i (?:unplug|disconnect)(?: (?:the|my))?(?: (?:phone|charger))?|(?:the|my) phone (?:stops charging|is unplugged)|charging stops)" to TriggerKind.UNPLUGGED,
            "$HE(?:אני )?(?:מנתק|מנתקת|מוציא|מוציאה)(?: את)?(?: ה)?(?:טלפון )?(?:מ)?(?:ה)?(?:מטען|טעינה)|$HE(?:ה)?טלפון (?:מפסיק להיטען|מתנתק מהמטען)" to TriggerKind.UNPLUGGED,
            "$EN (?:the |my )?battery (?:drops below|drops to|is below|is under|goes below|goes under|falls below|falls to|gets to|reaches|is at) ([\\w ]+?)(?: percent| %|%)?" to TriggerKind.BATTERY,
            "$HE(?:ה)?סוללה (?:יורדת מתחת ל|יורדת ל|מתחת ל|מגיעה ל|פחות מ|על )[- ]?([\\w\\u05D0-\\u05EA ]+?)(?: אחוז| אחוזים| %|%)?" to TriggerKind.BATTERY,
            "$EN (?:i connect to|(?:my|the) phone connects to|i connect my phone to) (?:the |my )?(.+)" to TriggerKind.CONNECTED,
            "$HE(?:(?:אני )?(?:מתחבר|מתחברת)|(?:ה)?טלפון מתחבר) ל(.+)" to TriggerKind.CONNECTED,
            "$EN (?:i disconnect from|(?:my|the) phone disconnects from) (?:the |my )?(.+)" to TriggerKind.DISCONNECTED,
            "$HE(?:(?:אני )?(?:מתנתק|מתנתקת)|(?:ה)?טלפון מתנתק) מ(.+)" to TriggerKind.DISCONNECTED,
            "$EN i (?:arrive|get|come|come back|get back)(?: (?:at|to))? (?:the )?(.+)" to TriggerKind.ARRIVE,
            "$HE(?:אני )?(?:מגיע|מגיעה|חוזר|חוזרת|אגיע|אחזור|נגיע|נחזור) (?:אל |ל)?(.+)" to TriggerKind.ARRIVE,
            "$EN i leave (?:the )?(.+)" to TriggerKind.LEAVE,
            "$HE(?:אני )?(?:יוצא|יוצאת|עוזב|עוזבת|אצא|אעזוב|נצא) (?:את |מ)?(.+)" to TriggerKind.LEAVE,
        ).map { Regex(it.first) to it.second }
    }
}
