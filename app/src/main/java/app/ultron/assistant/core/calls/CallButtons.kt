package app.ultron.assistant.core.calls

import app.ultron.assistant.core.action.ActionCall
import app.ultron.assistant.core.dictation.Spot

/** The buttons of the phone app during a call, by the names they have in English and Hebrew. */
enum class CallButton(private val called: Regex, private val not: Regex = Regex("""$^""")) {
    SPEAKER(Regex("""\bspeaker(?:phone)?\b|רמקול""", RegexOption.IGNORE_CASE)),
    MUTE(Regex("""\b(?:un)?mute\b|השתק""", RegexOption.IGNORE_CASE), Regex("""ring|צלצול""", RegexOption.IGNORE_CASE)),
    HOLD(Regex("""\bhold\b|\bresume\b|המתנה|החזק(?:ה|ת)?(?:\s|$)""", RegexOption.IGNORE_CASE));

    fun fits(label: String) = label.length < 60 && called.containsMatchIn(label) && !not.containsMatchIn(label)
    /** Whether the name itself says that it is on: a button "Unmute" is there only while muted. Null when it does not say. */
    fun isOn(label: String): Boolean? = if (when (this) { SPEAKER -> OFF.containsMatchIn(label); MUTE -> UNMUTE.containsMatchIn(label); HOLD -> RESUME.containsMatchIn(label) }) true else null

    /** Two that fit equally well count as none. */
    fun find(all: List<Spot>): Spot? = all.filter { it.enabled && it.clickable && it.right > it.left && fits(it.label.trim()) }.distinct().singleOrNull()
}

private val OFF = Regex("""\bspeaker(?:phone)? off\b|\bturn off\b|כבה|כיבוי""", RegexOption.IGNORE_CASE)
private val UNMUTE = Regex("""\bunmute\b|בטל|ביטול""", RegexOption.IGNORE_CASE)
private val RESUME = Regex("""\bresume\b|\bunhold\b|\boff hold\b|המשך|חידוש|בטל""", RegexOption.IGNORE_CASE)

enum class Pressed { DONE, ALREADY, UNSURE, NOT_FOUND }

/** Short words that mean the call, but only during one. "Mute" at another time is the volume. */
object CallWords {
    private fun call(id: String, on: Boolean? = null) = ActionCall(id, if (on == null) emptyMap() else mapOf("on" to on))
    private val ALL: Map<String, () -> ActionCall> = buildMap {
        listOf("speaker", "speaker on", "on speaker", "רמקול", "על רמקול", "תעביר לרמקול", "תעבירי לרמקול").forEach { put(it) { call("call_speaker", true) } }
        listOf("speaker off", "בלי רמקול", "תוריד מרמקול", "תורידי מרמקול").forEach { put(it) { call("call_speaker", false) } }
        listOf("mute", "mute me", "השתק", "השתיקי", "תשתיק", "תשתיקי", "תשתיק אותי", "תשתיקי אותי").forEach { put(it) { call("call_mute", true) } }
        listOf("unmute", "unmute me", "בטל השתקה", "תבטל השתקה", "תבטלי השתקה").forEach { put(it) { call("call_mute", false) } }
        listOf("hold", "put on hold", "המתנה", "תשים בהמתנה", "תשימי בהמתנה").forEach { put(it) { call("call_hold", true) } }
        listOf("resume", "unhold", "תמשיך את השיחה", "תמשיכי את השיחה").forEach { put(it) { call("call_hold", false) } }
        listOf("hang up", "נתק", "נתקי", "תנתק", "תנתקי").forEach { put(it) { call("call_end") } }
    }
    fun read(text: String) = ALL[text.lowercase().filter { it.isLetter() || it == ' ' }.trim().removePrefix("ultron ").removePrefix("אולטרון ")]?.invoke()
}
