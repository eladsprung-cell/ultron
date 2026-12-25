package app.ultron.assistant.actions

import android.content.Context
import app.ultron.assistant.core.Navigator
import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.Choice
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.Preparation
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.failed
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.command.saidTime
import app.ultron.assistant.core.guide.HelpTopics
import app.ultron.assistant.core.handy.Countdowns
import app.ultron.assistant.core.handy.KeptDate
import app.ultron.assistant.core.handy.KeptDates
import app.ultron.assistant.core.memory.MemoryRepository
import app.ultron.assistant.core.persona.CallName
import app.ultron.assistant.core.persona.Personality
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.ui.nav.SettingsRoute
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

private fun off(hebrew: String, english: String) = ActionResult.Failed(LocalizedText("קודם מפעילים את \"$hebrew\" בהגדרות > תוספות חכמות.", "First turn on \"$english\" in Settings > Smart extras."))

/** Questions about Ultron himself, dates that come back every year, and what he calls the user. */
class AskActions @Inject constructor(
    @param:ApplicationContext private val context: Context, private val settings: SettingsStore, private val dates: KeptDates, private val names: CallName, private val device: DeviceState, private val navigator: Navigator,
) : ActionGroup {
    private val DatesOff = off("תאריכים שחוזרים כל שנה", "Dates that come back every year")
    private val NamesOff = off("איך לקרוא לי", "What he calls me")
    private val Birthday = Regex("birthday|יום ה?הולדת", RegexOption.IGNORE_CASE)

    override val actions: List<UltronAction> = listOf(
        action("did_you_mean", "שאלה בין שתי משמעויות", "Use this in place of guessing, when the user's request can mean two different things that you can do. Shows both as buttons", text("first", "הראשונה", "The most likely meaning, as a short command in the user's language and words"), text("second", "השנייה", "The other meaning, in the same way")) {
            // The engine shows the two meanings. Here nobody can be asked.
            ActionResult.NotUnderstood(LocalizedText("למה הכוונה?", "What do you mean?"))
        },
        action("help_about", "איך משתמשים באולטרון", "Explains one of Ultron's own features, says what is missing for it, and opens its page", text("what", "על מה", "The feature, in the user's words"), unlock = true) {
            val unknown = ActionResult.NotUnderstood(LocalizedText("אני לא מכיר אצלי דבר כזה. אפשר לשאול: מה אתה יודע לעשות?", "I do not know such a thing in me. You can ask: what can you do?"))
            val set = settings.current()
            if (!set.askHelp) return@action unknown
            val topic = HelpTopics.find(it.text("what")) ?: return@action unknown
            val said = topic.texts.map { id -> HelpTopics.text(context, id) } + listOfNotNull(topic.extra)
            val missing = topic.needs?.takeIf { need -> !device.isGranted(need) }
            val state = listOfNotNull(
                missing?.let { need -> HelpTopics.text(context, need.title).let { name -> LocalizedText("חסרה ההרשאה: ${name.hebrew}.", "The permission is missing: ${name.english}.") } },
                if (topic.on?.invoke(set) == false) LocalizedText("זה כבוי עכשיו.", "It is off now.") else null,
                LocalizedText("פתחתי את המסך המתאים.", "I opened the right screen."),
            )
            navigator.open(if (missing != null) SettingsRoute.PERMISSIONS else topic.route)
            context.packageManager.getLaunchIntentForPackage(context.packageName)?.let { open -> runCatching { context.startActivity(open) } }
            (said.map { l -> LocalizedText(whole(l.hebrew), whole(l.english)) } + state).let { all -> done(all.joinToString(" ") { l -> l.hebrew }, all.joinToString(" ") { l -> l.english }) }
        },
        action(
            "date_keep", "תאריך שחוזר כל שנה", "Keeps a date that comes back every year, such as an anniversary or someone's birthday, when the user tells it", text("name", "מה", "What happens on it, such as \"Mom's birthday\""),
            text("date", "מתי", "The day and month as the user said it, also a day of the Hebrew calendar, or as yyyy-MM-dd"), text("kind", "סוג", "Leave out", required = false),
            prepare = prepare@{ said ->
                if (!settings.current().datesOn) return@prepare Preparation.NotUnderstood(DatesOff.reason)
                val name = named(said.text("name"), said.textOrNull("kind"))
                if (MemoryRepository.looksSecret(name)) return@prepare Preparation.Rejected(LocalizedText("את זה אני לא שומר.", "I do not keep that."))
                val text = said.text("date")
                val jewish = KeptDates.hebrewDay(text)
                val day = if (jewish != null) null else saidTime(text, dates.moment())?.takeIf { it.onlyDay }?.time?.toLocalDate() ?: return@prepare Preparation.NotUnderstood(LocalizedText("באיזה תאריך?", "On what date?"))
                val one = KeptDate(name, jewish != null, jewish?.first ?: day!!.monthValue, jewish?.second ?: day!!.dayOfMonth, remind = false, count = false)
                val shown = KeptDates.shown(one, dates.moment().toLocalDate())
                fun way(hebrew: String, english: String, remind: Boolean, count: Boolean) = Choice(LocalizedText(hebrew, english), mapOf("name" to name, "date" to KeptDates.write(listOf(one.copy(remind = remind, count = count)))))
                Preparation.Choose(
                    LocalizedText("$name: ${shown.hebrew}. לשמור ולהזכיר כל שנה?", "$name: ${shown.english}. Keep it and remind you every year?"),
                    listOf(way("כן, 3 ימים לפני וביום עצמו", "Yes, 3 days before and on the day", true, false), way("כן, וגם ספירה לאחור", "Yes, with a countdown", true, true), way("רק לשמור", "Only keep it", false, false)),
                )
            },
        ) {
            val one = KeptDates.read(it.text("date")).firstOrNull() ?: return@action failed("לא הבנתי את התאריך.", "I did not understand the date.")
            dates.save(one)
            if (one.count && !settings.current().countdownsOn) settings.update { now -> now.copy(countdownsOn = true) }
            if (one.remind) done("שמרתי. אזכיר 3 ימים לפני וביום עצמו.", "Kept. I will remind you 3 days before and on the day.") else done("שמרתי.", "Kept.")
        },
        action("date_when", "מתי התאריך", "Tells when a kept date is, such as the anniversary. Without a name, all of them", text("name", "איזה", "Which one", required = false), text("kind", "סוג", "Leave out", required = false)) {
            val asked = it.textOrNull("name")
            // A question like this can also be about the world.
            if (!settings.current().datesOn) return@action if (asked == null) DatesOff else ActionResult.NotUnderstood(DatesOff.reason)
            val now = dates.moment(); val today = now.toLocalDate()
            fun tell(one: KeptDate) = KeptDates.shown(one, today).let { day -> Countdowns.left(one.next(today).atStartOfDay(), now).let { left -> LocalizedText("${one.name}: ${day.hebrew}, ${left.hebrew}.", "${one.name}: ${day.english}, ${left.english}.") } }
            val found = if (asked == null) dates.allNow().sortedBy { one -> one.next(today) } else listOfNotNull(dates.find(named(asked, it.textOrNull("kind"))))
            if (found.isEmpty()) return@action if (asked == null) done("עוד אין תאריכים. אפשר לומר: יום השנה שלנו ב-3 במרץ.", "There are no dates yet. You can say: our anniversary is March 3.") else ActionResult.NotUnderstood(LocalizedText("אין אצלי תאריך כזה.", "I have no such date."))
            ActionResult.Done(found.take(15).map(::tell).let { lines -> LocalizedText(lines.joinToString("\n") { l -> l.hebrew }, lines.joinToString("\n") { l -> l.english }) }, isPrivate = true)
        },
        action("date_forget", "שכחת תאריך", "Removes a kept date", text("name", "איזה", "Which one"), text("kind", "סוג", "Leave out", required = false)) {
            val one = dates.find(named(it.text("name"), it.textOrNull("kind"))) ?: return@action ActionResult.NotUnderstood(LocalizedText("אין אצלי תאריך כזה.", "I have no such date."))
            dates.remove(one.name); done("שכחתי את \"${one.name}\".", "I forgot \"${one.name}\".")
        },
        action("call_me", "איך לקרוא לך", "Sets what Ultron calls the user, now and then", text("name", "השם", "The name or nickname"), text("personality", "באיזו אישיות", "Only for one personality: serious, sarcastic or villain", required = false)) {
            val name = CallName.fit(it.text("name")) ?: return@action ActionResult.NotUnderstood(LocalizedText("זה לא נשמע כמו שם.", "That does not sound like a name."))
            if (!settings.current().callNames) return@action NamesOff
            val who = it.textOrNull("personality")?.let { said -> Personality.entries.find { one -> one.name.equals(said, true) } }
            names.save(name, who)
            if (who == null) done("בסדר, $name.", "All right, $name.") else done("בסדר, $name. רק באישיות \"${who.title.hebrew}\".", "All right, $name. Only as \"${who.title.english}\".")
        },
        action("call_me_reset", "חזרה לשם הרגיל", "Stops using the nickname for the user", text("old", "הכינוי", "Leave out", required = false)) { names.reset(); done("בסדר, בלי כינויים.", "All right, no more nicknames.") },
    )

    /** "mom's" with the kind "birthday" is "Mom's birthday". */
    private fun named(said: String, kind: String?): String {
        val who = said.trim().trimEnd('?', '.').replace(Regex("\\s+"), " ").take(50)
        val hebrew = who.any { it in 'א'..'ת' }
        return when {
            kind == null || Birthday.containsMatchIn(who) -> who
            hebrew -> "יום ההולדת של ${who.removePrefix("של ")}"
            else -> (if (Regex("['’]s$|s['’]$").containsMatchIn(who)) who else if (who.endsWith("s")) "${who.dropLast(1)}'s" else "$who's") + " birthday"
        }.replaceFirstChar(Char::titlecase)
    }

    /** Texts of a screen stand alone there. Next to each other, each needs an end. */
    private fun whole(text: String) = text.trim().let { if (it.isEmpty() || it.last() in ".!?:") it else "$it." }
}
