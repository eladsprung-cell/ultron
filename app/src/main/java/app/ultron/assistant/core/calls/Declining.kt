package app.ultron.assistant.core.calls

import app.ultron.assistant.core.action.ActionCall
import app.ultron.assistant.core.action.LocalizedText

/** "Decline and tell him I'll call back": the call is declined at once, and the message waits here for the usual question before sending. */
object Declining {
    private var next: ActionCall? = null
    fun leave(contact: String, message: String) { next = ActionCall("message_send", mapOf("contact" to contact, "message" to message, "app" to "sms")) }
    fun take(): ActionCall? = next.also { next = null }

    val Ready = LocalizedText("אי אפשר לדבר עכשיו. אחזור אליך בהקדם.", "I can't talk now. I'll call you back soon.")

    private val HEBREW = listOf("אליו" to "אליך", "אליה" to "אליך", "אליהם" to "אליכם", "לו" to "לך", "לה" to "לך", "להם" to "לכם", "אותו" to "אותך", "אותה" to "אותך", "אותם" to "אתכם", "איתו" to "איתך", "איתה" to "איתך")
    private val ENGLISH = Regex("""\b(?:him|her|them)\b""", RegexOption.IGNORE_CASE)
    /** The words as the caller should read them. The user hears them before anything is sent. */
    fun words(said: String): String = HEBREW.fold(ENGLISH.replace(said.trim(), "you")) { text, (from, to) -> Regex("(?<![א-ת])$from(?![א-ת])").replace(text, to) }.trimEnd('.').replaceFirstChar(Char::uppercase)

    /** A whole command that begins with declining and goes on with words. "Decline" alone is not one. */
    val COMMAND = Regex("""^(?:ultron[, ]+|אולטרון[, ]+)?(?:(?:decline|reject|dont answer|don't answer)\b.*\b(?:tell|text|say|write|send|message)\b|(?:תדחה|תדחי|דחה|דחי|לדחות|תסרב|תסרבי)(?![א-ת]).*(?<![א-ת])ו?(?:תגיד|תגידי|תכתוב|תכתבי|תשלח|תשלחי|להגיד|לשלוח)(?![א-ת])).*""", RegexOption.IGNORE_CASE)
}
