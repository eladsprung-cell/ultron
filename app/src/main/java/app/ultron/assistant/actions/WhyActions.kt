package app.ultron.assistant.actions

import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.command.CommandEngine
import app.ultron.assistant.core.mind.Deed
import app.ultron.assistant.core.mind.Mind
import app.ultron.assistant.core.mind.ThoughtKind
import javax.inject.Inject

/** "Why did you do that?" Told from the history of the Brain tab, which never holds a secret. */
class WhyActions @Inject constructor(private val mind: Mind, private val commands: CommandEngine) : ActionGroup {
    override val actions: List<UltronAction> = listOf(
        action("mind_why", "למה עשית את זה", "Explains the last thing Ultron did: what he heard, what he understood, which rule or setting caused it, and how to change it. Use it when the user asks why Ultron did something", unlock = true) {
            val deed = mind.lastDeed()
            val before = mind.before
            val steps = before.steps
            when {
                // Something that happened without a command, after the last one.
                deed != null && deed.byItself && deed.at > (steps.lastOrNull()?.at ?: 0) -> byItself(deed)
                steps.isEmpty() -> deed?.let(::old) ?: done("עוד לא עשיתי כלום, אז אין מה להסביר.", "I have not done anything yet, so there is nothing to explain.")
                else -> {
                    val shown = steps.filter { it.kind != ThoughtKind.WHERE || steps.none { other -> other.kind == ThoughtKind.UNDERSTOOD } }.map { it.text }
                    val own = commands.shortcuts?.invoke(mind.saidBefore) != null
                    val asked = steps.any { it.kind == ThoughtKind.ANSWER }
                    val rule = when {
                        own -> LocalizedText("אלה מילים שלימדת אותי. משנים אותן בהגדרות > המילים שלי.", "These are words you taught me. Change them in Settings > My words.")
                        steps.none { it.kind == ThoughtKind.UNDERSTOOD } -> LocalizedText("זו לא הייתה פקודה של הטלפון, אז עניתי בשיחה.", "This was not a phone command, so I answered in the chat.")
                        asked -> LocalizedText("שאלתי קודם, כי דבר כזה דורש אישור שלך.", "I asked first, because this needs your yes.")
                        else -> LocalizedText("המשפט התאים לפקודה הזאת, והיא לא דורשת אישור.", "The sentence fits this command, and it does not need a yes.")
                    }
                    val change = change(deed?.takeIf { !it.byItself }?.action)
                    ActionResult.Done(LocalizedText((shown.map { it.hebrew } + rule.hebrew + change.hebrew).joinToString("\n"), (shown.map { it.english } + rule.english + change.english).joinToString("\n")), isPrivate = true)
                }
            }
        },
    )

    private fun byItself(deed: Deed): ActionResult {
        val why = deed.why ?: LocalizedText("שגרה שהגדרת הפעילה את זה. משנים אותה בהגדרות > שגרות.", "A routine that you made started this. Change it in Settings > Routines.")
        return ActionResult.Done(LocalizedText("${deed.hebrew}: ${deed.resultHebrew}\n${why.hebrew}", "${deed.english}: ${deed.resultEnglish}\n${why.english}"), isPrivate = true)
    }

    private fun old(deed: Deed) = if (deed.byItself) byItself(deed) else change(deed.action).let { ActionResult.Done(LocalizedText("ביקשת ממני: ${deed.hebrew}. ${deed.resultHebrew}\n${it.hebrew}", "You asked me: ${deed.english}. ${deed.resultEnglish}\n${it.english}"), isPrivate = true) }

    private fun change(action: String?): LocalizedText = when {
        action == null -> LocalizedText("אם לא לזה התכוונת, אפשר להגיד: לא לזה התכוונתי.", "If this is not what you meant, say: that's not what I meant.")
        action.startsWith("message_") || action.startsWith("call_") -> LocalizedText("אף הודעה או שיחה לא יוצאת בלי אישור שלך. כדי לשנות מי מתאים לשם, משנים את השם באנשי הקשר.", "No message or call goes out without your yes. To change who a name means, change the name in your contacts.")
        action.startsWith("music_") || action.startsWith("play") -> LocalizedText("אפשר להגיד את שם האפליקציה בפקודה, למשל: בספוטיפיי.", "You can name the app in the command, for example: on Spotify.")
        action.startsWith("home_") -> LocalizedText("שמות של מכשירים משנים במסך הבית החכם.", "Names of devices are changed in the smart home screen.")
        action.startsWith("app_") || action.startsWith("taught_") -> LocalizedText("משימות שלימדת משנים בהגדרות > משימות.", "Tasks you taught are changed in Settings > Tasks.")
        else -> LocalizedText("אם לא לזה התכוונת, אפשר להגיד \"לא לזה התכוונתי\", או ללמד אותי מילים משלך בהגדרות > המילים שלי.", "If this is not what you meant, say \"that's not what I meant\", or teach me your own words in Settings > My words.")
    }
}
