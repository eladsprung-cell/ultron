package app.ultron.assistant.core.command

import app.ultron.assistant.core.action.ActionCall

/**
 * "תגיד לדני שאני מאחר": the ש before the message is only "that", and does not belong to it. But "תגיד לדני שלום" is a word that
 * begins with ש, and without this Ultron would write "לום". Nothing in the letters tells the two apart, so the usual words are listed.
 */
internal object That {
    private val WORDS = (
        "שלום שבת שבוע שבועות שבועיים שעה שעתיים שעות שוב שנה שנים שנתיים שמח שמחה שמחים שמחות שמעת שמעתי שמענו שכחת שכחתי שכחנו שלחת שלחתי שלחנו שולח שולחת שולחים שאלה שאלת שאלתי שאלות שתיתי שתית " +
            "שתיים שתי שני שניים שלוש שלושה שלושים שש שישה שישים שבע שבעה שבעים שמונה שמונים שקט שלך שלכם שלי שלו שלה שלהם שלנו שיר שירים שיעור שיעורים שינה שינוי שמור שמרי שמרת שמרתי שומר שומרת שים שימי שימו שב שבי שמתי שמת " +
            "שווה שחור שטויות שקל שקלים שכן שכנה שכנים שער שוקולד שולחן שמש שלג שלט שגיאה שמיים שירה שישי שיחה שיחת שלמה שטיפה שילמתי שילמת שילמנו שוחה שותה שותים שר שרה שומע שומעת שומעים שואל שואלת שיהיה שתהיה שיהיו"
        ).split(' ').toSet()
    private val BEFORE = Regex("""^ש(?=(?:אני|אנחנו|אתה|הוא|היא|הם|הן|אין|יש|זה|לא|כן|כבר|הכל|הכול|אולי|עוד|תיכף|מחר|היום|אחזור|אגיע|אבוא|נגיע|נבוא|נדבר)(?:[\s,.!?]|$))""")
    private val WORD = Regex("""^\p{L}+""")

    /** [value] with its ש back, when that letter is a part of the first word. [said] is the whole sentence. */
    fun whole(said: String, value: String): String {
        val first = WORD.find(value)?.value ?: return value
        return if ("ש$first" in WORDS && Regex("""(?:^|\s)ש""" + Regex.escape(value)).containsMatchIn(said)) "ש$value" else value
    }

    /** "תענה לו שאני בדרך" is answered with "אני בדרך". */
    fun bare(value: String) = BEFORE.replace(value, "")

    fun fix(match: Grammar.Match, said: String): Grammar.Match {
        val found = WhoWords.fix(match, said)
        val call = found.call
        val key = (if (call.id == "email_write") listOf("text") else listOf("message", "about")).find { call.arguments[it] is String } ?: return found
        val value = call.arguments[key] as String
        val right = if (call.id == "message_reply") bare(whole(said, value)) else whole(said, value)
        return if (right == value) found else found.with(ActionCall(call.id, call.arguments + (key to right)).also { it.said = call.said })
    }
}
