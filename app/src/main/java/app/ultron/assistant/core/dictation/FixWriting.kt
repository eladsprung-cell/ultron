package app.ultron.assistant.core.dictation

import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.brain.Secrets
import app.ultron.assistant.core.brain.Summarizer
import app.ultron.assistant.core.control.Screen
import app.ultron.assistant.core.helper.OfferRules
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.translate.Translated
import app.ultron.assistant.core.translate.Translator
import javax.inject.Inject

enum class Rewrite(val wish: String) {
    FIX("Correct only the spelling, the grammar and the punctuation. Keep the words and the style."),
    SHORT("Make it clearly shorter and keep every fact."),
    NICE("Make it warmer and more polite, at about the same length."),
    FUNNY("Make it funnier with a light, friendly joke. Nothing offensive."),
    ENGLISH(""), HEBREW(""),
}

sealed interface Rewritten {
    data class Text(val old: String, val new: String) : Rewritten
    data class No(val why: LocalizedText) : Rewritten
}

/** Rewrites what stands in the open text field. It never sends anything. */
class FixWriting @Inject constructor(
    private val fields: TextFields, private val screen: Screen, private val settings: SettingsStore, private val summarizer: Summarizer, private val translator: Translator, private val device: DeviceState,
) {
    private fun no(hebrew: String, english: String) = Rewritten.No(LocalizedText(hebrew, english))

    suspend fun make(how: Rewrite): Rewritten {
        val field = when (val found = fields.read()) {
            FieldResult.None -> return no("אין כאן שדה טקסט פתוח.", "No text field is open here.")
            FieldResult.Secret -> return no("יש כאן שדה סיסמה או קוד, ואני לא נוגע במסכים כאלה.", "This screen has a password or code field, and I never touch those.")
            is FieldResult.Open -> found.state
        }
        val old = field.before + field.after
        if (old.isBlank()) return no("עוד לא כתוב כאן כלום.", "Nothing is written here yet.")
        if (old.length > MOST) return no("הטקסט ארוך מדי בשבילי. עד $MOST תווים.", "The text is too long for me. Up to $MOST letters.")
        if (isMoneyApp(field.app)) return no("אני לא נוגע באפליקציות של בנקים ותשלומים.", "I do not touch banking or payment apps.")
        val view = screen.whole()
        if (view == null || OfferRules.isPrivate(view, "", settings.current().helperSkipped)) return no("המסך הזה פרטי, אז אני לא קורא אותו.", "This screen is private, so I do not read it.")
        val language = Language.dominant(old) ?: Language.ENGLISH
        val new = when (how) {
            Rewrite.ENGLISH, Rewrite.HEBREW -> {
                val to = if (how == Rewrite.ENGLISH) Language.ENGLISH else Language.HEBREW
                if (language == to) return no("הטקסט כבר בשפה הזו.", "The text is already in that language.")
                // On the phone, so nothing leaves it.
                when (val result = translator.translate(old, language, to)) {
                    is Translated.Text -> result.text
                    Translated.NoModel -> return no("חסר קובץ תרגום, ואי אפשר להוריד אותו עכשיו.", "The translation file is missing and cannot be downloaded now.")
                    Translated.Failed -> return no("התרגום לא הצליח.", "The translation did not work.")
                }
            }
            else -> {
                if (!settings.current().fixToCloud) return no("בשביל זה Gemini צריך לקרוא את הטקסט. מאשרים בהגדרות > תוספות חכמות > תיקון הכתיבה.", "For this Gemini has to read the text. Allow it in Settings > Smart extras > Fix my writing.")
                if (Secrets.hide(old) != old) return no("יש כאן משהו שנראה כמו סיסמה או קוד, אז לא שלחתי את הטקסט.", "Something here looks like a password or a code, so I did not send the text.")
                if (!device.isOnline()) return no("בלי אינטרנט אני לא יכול לשכתב.", "I cannot rewrite without internet.")
                summarizer.rewrite(old, how.wish, language) ?: return no("Gemini לא ענה. אפשר לנסות שוב.", "Gemini did not answer. You can try again.")
            }
        }.trim()
        if (new.isEmpty() || new == old.trim()) return no("אין מה לשנות. הטקסט בסדר.", "Nothing to change. The text is fine.")
        return Rewritten.Text(old, new)
    }

    /** False when the text changed in the meantime or the app refuses. */
    suspend fun put(old: String, new: String) = fields.replace(old, new)

    private companion object { const val MOST = 1_500 }
}
