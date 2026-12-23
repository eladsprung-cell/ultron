package app.ultron.assistant.core.brain

/**
 * Hides passwords, codes, card numbers and keys in text on its way to the cloud. It works on patterns,
 * so it cannot find every secret. The chat on the phone still shows what the user wrote.
 */
object Secrets {
    const val HIDDEN = "•••"

    private val CARD = Regex("""(?<![\d+])\d(?:[ -]?\d){12,18}(?!\d)""")
    private val IBAN = Regex("""\b[A-Z]{2}\d{2}(?: ?[A-Z0-9]{4}){3,7}(?: ?[A-Z0-9]{1,3})?\b""")
    private val KEY = Regex("""\b(?:AIza[\w-]{30,}|sk-[\w-]{20,}|gh[pousr]_\w{30,}|github_pat_\w{30,}|xox[abprs]-[\w-]{10,}|eyJ[\w-]{10,}\.[\w-]{10,}\.[\w-]{5,})""")
    private const val NAMES = """\b(?:password|passcode|pass code|pin(?: code)?|otp|cvv|(?:one[- ]time|verification|security|login|access|door|alarm) code)\b|(?<![א-ת])(?:ה|וה)?(?:סיסמה|סיסמא|סיסמת|פין|קוד(?=\s+(?:סודי|חד|אימות|כניסה|גישה|האימות|הכניסה|הגישה|הסודי|האזעקה|הדלת)))"""
    /** "My wifi password is X", "the password: X", "הסיסמה שלי היא X". */
    private val NAMED = Regex("""($NAMES)((?:\s+[^\s:=]+){0,4}?\s*(?:[:=]|\s(?:is|was|הוא|היא|זה|זו)\s)\s*)([^\s,]+)""", RegexOption.IGNORE_CASE)
    /** "Password X1234", without "is". Only when it has a digit, because "password manager" is not a secret. */
    private val NEXT = Regex("""($NAMES)(\s+)(?=[^\s,]*\d)([^\s,]+)""", RegexOption.IGNORE_CASE)
    /** "Your code is 482913", "482913 is your WhatsApp code", "הקוד שלך: 482913". On a screen these are one-time codes. */
    private val CODE = Regex("""((?:\bcode|(?<![א-ת])(?:ה|וה)?קוד)(?:\s+(?:is|הוא|שלך|שלך הוא))?\s*:?\s+)(\d{3}[- ]?\d{3}|\d{4,8})(?!\d)""", RegexOption.IGNORE_CASE)
    private val CODE_FIRST = Regex("""(?<!\d)(\d{3}[- ]?\d{3}|\d{4,8})((?:\s+is|\s+הוא)?\s+(?:your|the|הקוד)\b[^.\n]{0,40}?(?:code|שלך))""", RegexOption.IGNORE_CASE)
    private val HARMLESS = setOf("not", "wrong", "incorrect", "the", "a", "an", "too", "very", "secure", "safe", "weak", "strong", "required", "expired", "לא", "חלשה", "חזקה", "שגויה", "נכונה")

    fun hide(text: String): String = text
        .replace(KEY, HIDDEN)
        .replace(CARD) { if (isCard(it.value)) HIDDEN else it.value }
        .replace(IBAN, HIDDEN)
        .replace(NAMED) { if (it.groupValues[3].lowercase().trim('.', '?', '!') in HARMLESS) it.value else it.groupValues[1] + it.groupValues[2] + HIDDEN }
        .replace(CODE) { it.groupValues[1] + HIDDEN }
        .replace(CODE_FIRST) { HIDDEN + it.groupValues[2] }
        .replace(NEXT) { it.groupValues[1] + it.groupValues[2] + HIDDEN }

    /** Every card number has a check digit, which phone and order numbers rarely match. */
    private fun isCard(text: String): Boolean {
        val digits = text.filter(Char::isDigit).map { it - '0' }
        return digits.reversed().mapIndexed { i, digit -> if (i % 2 == 0) digit else (digit * 2).let { if (it > 9) it - 9 else it } }.sum() % 10 == 0
    }
}
