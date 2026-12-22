package app.ultron.assistant.core.messages

import app.ultron.assistant.core.dictation.isMoneyApp

/** Finds what must never be read aloud, stored or sent: one-time codes and messages from banks. */
object MessageFilter {
    private val CODE = Regex("""(?<![\d.,₪$€/:-])(?:\d{4,8}|\d{3}[- ]\d{3,4}|[A-Z]-\d{4,8})(?![\d.,]*[₪$€%])(?!\d)""")
    private val CODE_WORDS = Regex(
        """\b(?:code|otp|passcode|password|pin|verification|verify|2fa|one[- ]time|security number|login|log in|sign in)\b|קוד|סיסמ|אימות|חד[- ]פעמי|להתחבר|כניסה ל""",
        RegexOption.IGNORE_CASE,
    )
    private val BANK_WORDS = Regex(
        """\b(?:bank|credit card|debit|account ending|card ending|transaction|balance|withdrawal|iban)\b|בנק|אשראי|כרטיסך|כרטיס המסתיים|חשבונך|עסקה|יתרה|משיכה|זיכוי|חיוב|ויזה|ישראכרט|מקס איט|לאומי|הפועלים|דיסקונט|מזרחי|פועלים""",
        RegexOption.IGNORE_CASE,
    )

    fun hasCode(text: String) = CODE_WORDS.containsMatchIn(text) && CODE.containsMatchIn(text) || text.trim().matches(Regex("""\d{4,8}|\d{3}[- ]\d{3}"""))

    fun isBank(app: String, sender: String, text: String): Boolean =
        // A friend may write the word "bank". A business sends from a name without a chat, or from a short number.
        isMoneyApp(app) || BANK_WORDS.containsMatchIn(sender) || (ChatApp.of(app) == null && isBusinessNumber(sender) && BANK_WORDS.containsMatchIn(text))

    private fun isBusinessNumber(sender: String): Boolean {
        val digits = sender.count(Char::isDigit)
        return sender.isNotBlank() && (digits == 0 && sender.all { it.isLetterOrDigit() || it in " .-_" } && sender.none { it in 'א'..'ת' } && ' ' !in sender.trim() || digits in 3..6 && sender.none(Char::isLetter))
    }

    fun isPrivate(app: String, sender: String, text: String) = hasCode(text) || isBank(app, sender, text)
}
