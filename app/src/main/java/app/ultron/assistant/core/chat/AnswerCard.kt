package app.ultron.assistant.core.chat

import app.ultron.assistant.core.action.ActionCall
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.command.saidTime
import java.time.LocalDateTime

enum class CardKind { SUN, CLOUDS, RAIN, SNOW, STORM, TIMER, EVENT, COUNTDOWN, RATE, ROUTINE }

/** A small picture beside an answer. Everything it shows is also in the text of the answer. [at] is the end of a timer or the day of an event. */
data class AnswerCard(val kind: CardKind, val value: String, val at: LocalDateTime? = null) {
    companion object {
        private val DEGREES = Regex("""-?\d+(?=\s?°)""")
        /** "Chance of rain: 10%" is no rain. */
        private val CHANCE = Regex("""rain chance|chance of (?:rain|snow)|will rain|no rain""")
        private val EVENTS = setOf("calendar_add", "calendar_move", "calendar_read")

        /** Null for everything that has no card. */
        fun of(call: ActionCall, result: ActionResult.Done, now: LocalDateTime): AnswerCard? {
            val text = result.message?.english ?: return null
            return when (call.id) {
                "weather" -> AnswerCard(sky(text), DEGREES.find(text)?.let { "${it.value}°" }.orEmpty())
                "timer_start" -> (call.arguments["seconds"] as? Number)?.let { AnswerCard(CardKind.TIMER, "${it.toLong()}", now.plusSeconds(it.toLong())) }
                in EVENTS -> (result.at ?: ((call.arguments["at"] ?: call.arguments["time"] ?: call.arguments["day"]) as? String)?.let { saidTime(it, now)?.time } ?: now.takeIf { call.id == "calendar_read" })?.let { AnswerCard(CardKind.EVENT, "${it.dayOfMonth}", it) }
                "countdown_read", "countdown_add" -> Regex("""(\d+) days?""").find(text)?.takeIf { '\n' !in text }?.let { AnswerCard(CardKind.COUNTDOWN, it.groupValues[1]) }
                "currency" -> AnswerCard(CardKind.RATE, text.lineSequence().first())
                "routine_run" -> AnswerCard(CardKind.ROUTINE, "")
                else -> null
            }
        }

        private fun sky(text: String): CardKind = CHANCE.replace(text.lowercase(), " ").let {
            when {
                "thunder" in it || "storm" in it -> CardKind.STORM
                "snow" in it -> CardKind.SNOW
                Regex("""\b(?:rain|drizzle|showers)\b""").containsMatchIn(it) -> CardKind.RAIN
                "cloud" in it || "fog" in it || "overcast" in it -> CardKind.CLOUDS
                else -> CardKind.SUN
            }
        }
    }
}
