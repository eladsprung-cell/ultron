package app.ultron.assistant.core.command

import app.ultron.assistant.actions.HomeActions
import app.ultron.assistant.core.action.ActionCall

/** "Make the bedroom lights blue" and "set the AC to 22" have the same words as a colour, but mean something else. */
internal object HomeWords {
    private val WARMTH = Regex("""\b(?:ac|a c|air ?con\w*|air conditioner|thermostat|heating|heater|boiler)\b|מזגן|תרמוסטט|חימום|דוד""", RegexOption.IGNORE_CASE)
    private val LIGHT = Regex("""\b(?:lights?|lamps?)\b|(?<!\p{L})[הו]?(?:אור|אורות|מנורה|מנורת|תאורה|תאורת)(?!\p{L})""", RegexOption.IGNORE_CASE)
    private val NAMES = HomeActions.COLORS.keys.flatten().toSet()

    fun fix(found: Grammar.Match): Grammar.Match {
        val call = found.call
        val device = call.arguments["device"] as? String ?: return found
        fun new(id: String, vararg values: Pair<String, Any>) = found.with(ActionCall(id, mapOf("device" to device) + values).also { it.said = call.said })
        if (call.id == "home_temperature" && LIGHT.containsMatchIn(device)) return new("home_brightness", "percent" to (call.arguments["degrees"] ?: return found))
        if (call.id != "home_color") return found
        val color = (call.arguments["color"] as? String)?.trim() ?: return found
        color.removeSuffix("%").trim().toDoubleOrNull()?.let { number ->
            return when { WARMTH.containsMatchIn(device) -> new("home_temperature", "degrees" to number); LIGHT.containsMatchIn(device) -> new("home_brightness", "percent" to number); else -> found }
        }
        val last = color.substringAfterLast(' ')
        if (color.lowercase() in NAMES || last == color || last.lowercase() !in NAMES) return found
        return found.with(ActionCall(call.id, call.arguments + mapOf("device" to "$device ${color.substringBeforeLast(' ')}", "color" to last)).also { it.said = call.said })
    }
}
