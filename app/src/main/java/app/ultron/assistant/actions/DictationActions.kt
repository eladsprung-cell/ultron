package app.ultron.assistant.actions

import android.content.Context
import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.Preparation
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.failed
import app.ultron.assistant.core.action.rejected
import app.ultron.assistant.core.dictation.DictationStarter
import app.ultron.assistant.core.dictation.SendCheck
import app.ultron.assistant.core.dictation.Sender
import app.ultron.assistant.core.permission.AppPermission
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

class DictationActions @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val dictation: DictationStarter,
    private val sender: Sender,
    private val session: app.ultron.assistant.core.dictation.Dictation? = null,
    private val style: app.ultron.assistant.core.mind.WritingStyle? = null,
) : ActionGroup {
    private val needed = setOf(AppPermission.ACCESSIBILITY, AppPermission.MICROPHONE)

    override val actions: List<UltronAction> = listOf(
        action("dictation_start", "הכתבה לשדה הטקסט הפתוח", "Starts writing what the user says into the open text field", permissions = needed, unlock = true) {
            dictation.startWhenQuiet()
            done("אפשר לדבר.", "Go ahead.")
        },
        action("dictation_stop", "סיום ההכתבה", "Ends dictation. The text stays") {
            dictation.stop()
            done("סיימתי להכתיב.", "Dictation is over.")
        },
        action(
            "send_text", "שליחת הטקסט שכתוב", "Presses the send button of the app on the screen. Sends the text that is already written there",
            permissions = setOf(AppPermission.ACCESSIBILITY), unlock = true, confirm = true, prepare = { prepare() },
        ) {
            val dictated = session?.takeSent()
            if (sender.press()) done("שלחתי.", "Sent.").also { if (dictated != null) style?.wrote(dictated) } else failed("לא הצלחתי ללחוץ על כפתור השליחה. לא נשלח דבר.", "I could not press the send button. Nothing was sent.")
        },
    )

    private fun prepare(): Preparation = when (val found = sender.check()) {
        SendCheck.NoField -> rejected("אין כאן שדה טקסט פתוח. לא לחצתי על כלום.", "No text field is open here. I pressed nothing.")
        SendCheck.Empty -> rejected("עוד לא כתוב כאן כלום.", "Nothing is written here yet.")
        SendCheck.Secret -> rejected("יש כאן שדה סיסמה או קוד, ואני לא נוגע במסכים כאלה.", "This screen has a password or code field, and I never touch those.")
        SendCheck.Payment -> rejected("אני לא מפעיל אפליקציות של בנקים ותשלומים.", "I do not control banking or payment apps.")
        SendCheck.NoButton -> rejected("לא מצאתי כאן כפתור שליחה ברור, אז לא לחצתי על כלום.", "I found no clear send button here, so I pressed nothing.")
        is SendCheck.Ready -> {
            val name = runCatching { context.packageManager.run { getApplicationLabel(getApplicationInfo(found.app, 0)).toString() } }.getOrDefault(found.app)
            Preparation.Ready(emptyMap(), LocalizedText("לשלוח את מה שכתוב ב-$name?", "Send what is written in $name?"), clear = found.chat)
        }
    }
}
