package app.ultron.assistant.core.wake

import java.time.LocalTime

private val START = Regex(
    """^\s*(?:(?:hey|hay|hi|hei|הי|היי|הייי|האי|אי)[\s,]+(?:ultra(?: one| own)?|altra|altran|ultram|ultrun|all tron|el tron|אולטרה|אלטרה|אולטרו|אולטרום|אולטראון|אל טרון|עולטרון|הולטרון)(?=$|[\s,.!?])[\s,.!?]*|(?:(?:hey|hay|hi|hei|הי|היי|הייי|האי|אי)[\s,]+)?(?:ultron|altron|ultra on|ultran|tron|אולטרון|אולטרן|אלטרון|אולתרון|טרון|רון)(?=$|[\s,.!?])[\s,.!?]*)""",
    RegexOption.IGNORE_CASE,
)

/** The sound given to the recognizer can still hold the end of the wake word. It is not part of the command. */
internal fun withoutWakeWord(text: String): String = text.replaceFirst(START, "").ifBlank { text }

/** Why Ultron is not listening for the wake word right now. */
enum class PauseReason { USER, CALL, BUSY, CHARGING, QUIET_HOURS, BATTERY, MICROPHONE }

internal fun inQuietHours(now: LocalTime, from: Int, to: Int): Boolean = when {
    from == to -> false
    from < to -> now.hour in from until to
    else -> now.hour >= from || now.hour < to
}
