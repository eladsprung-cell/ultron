package app.ultron.assistant.actions

import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.failed
import app.ultron.assistant.core.action.flag
import app.ultron.assistant.core.action.number
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.handy.Counters
import app.ultron.assistant.core.phone.Intervals
import app.ultron.assistant.core.phone.Metronome
import javax.inject.Inject

/** Counting by voice, a metronome, and the order of the letters. All without internet. */
class CountActions @Inject constructor(private val counters: Counters, private val metronome: Metronome) : ActionGroup {
    private val named = text("name", "שם", "What is counted, such as push-ups. Left out for the plain counter", required = false)
    private fun said(name: String?, value: Long) = if (name == null) done("המונה על $value.", "The counter is at $value.") else done("$name: $value.", "${name.replaceFirstChar(Char::uppercase)}: $value.")

    override val actions = listOf(
        action("counter_add", "הוספה למונה", "Adds to a counter that the user keeps by voice, or takes from it", named, number("by", "כמה", "1 when left out", required = false), flag("down", "להוריד", "true to take away", required = false)) {
            val name = it.textOrNull("name"); val by = (it.numberOrNull("by") ?: 1.0)
            if (by % 1 != 0.0 || by !in 0.0..1_000_000.0) return@action failed("אני סופר במספרים שלמים, עד מיליון בכל פעם.", "I count in whole numbers, up to a million at a time.")
            if (!counters.known(name) && counters.all().size >= Counters.NAMES) return@action failed("יש כבר ${Counters.NAMES} מונים. אפשר לאפס אחד.", "There are ${Counters.NAMES} counters already. You can reset one.")
            said(name, counters.add(name, if (it.values["down"] == true) -by.toLong() else by.toLong()))
        },
        action("counter_read", "כמה במונה", "Tells what a counter shows. All counters when nothing was counted under that name", named) {
            val name = it.textOrNull("name"); val all = counters.all()
            when {
                counters.known(name) -> said(name, counters.read(name))
                name != null -> ActionResult.NotUnderstood(LocalizedText("עוד לא ספרתי $name.", "I have not counted $name yet."))
                all.isEmpty() -> done("עוד לא ספרתי כלום. אפשר להגיד: תוסיף אחד למונה.", "I have not counted anything yet. You can say: add one to the counter.")
                else -> all.entries.joinToString(", ") { (one, value) -> "$one $value" }.let { list -> done("$list.", "$list.") }
            }
        },
        action("counter_reset", "איפוס מונה", "Sets a counter back to zero", named) {
            val name = it.textOrNull("name")
            if (!counters.known(name)) return@action if (name == null) done("המונה על 0.", "The counter is at 0.") else ActionResult.NotUnderstood(LocalizedText("אין לי מונה בשם $name.", "I have no counter called $name."))
            val before = counters.read(name); counters.forget(name)
            done("איפסתי. היה $before.", "Reset. It was $before.")
        },
        action("metronome_start", "מטרונום", "Starts a metronome, or changes its speed", number("beats", "פעימות בדקה", "Beats in a minute, from 30 to 240. 100 when left out", required = false)) {
            val beats = (it.numberOrNull("beats") ?: 100.0).toInt()
            if (beats !in Metronome.SPEEDS) return@action failed("המטרונום עובד בין 30 ל-240 פעימות בדקה.", "The metronome works between 30 and 240 beats a minute.")
            if (!metronome.start(beats)) return@action failed("הטלפון לא נתן לי להשמיע צליל.", "The phone did not let me play a sound.")
            done("$beats בדקה, עד ${Metronome.MINUTES} דקות. \"עצור\" עוצר.", "$beats a minute, for up to ${Metronome.MINUTES} minutes. \"Stop\" stops it.")
        },
        action(
            "interval_start", "טיימר אימון", "Beeps through a training with work and rest, such as 30 seconds on and 10 off for 8 rounds",
            number("work", "שניות עבודה", "Seconds of work"), number("rest", "שניות מנוחה", "Seconds of rest"), number("rounds", "סיבובים", "How many rounds. 8 when left out", required = false),
        ) {
            val plan = Intervals(it.number("work").toInt(), it.number("rest").toInt(), (it.numberOrNull("rounds") ?: 8.0).toInt())
            if (plan.work < 5 || plan.rest < 3 || plan.rounds !in 1..60) return@action failed("צריך לפחות 5 שניות עבודה, 3 שניות מנוחה, ועד 60 סיבובים.", "It needs at least 5 seconds of work, 3 of rest, and up to 60 rounds.")
            if (plan.seconds > Intervals.MOST) return@action failed("אימון יכול להיות עד שעה.", "A training can be up to an hour.")
            if (!metronome.train(plan)) return@action failed("הטלפון לא נתן לי להשמיע צליל.", "The phone did not let me play a sound.")
            done("${plan.rounds} סיבובים: ${plan.work} שניות עבודה, ${plan.rest} מנוחה. מתחילים בעוד ${Intervals.LEAD} שניות. כדאי להשאיר אותי על המסך.", "${plan.rounds} rounds: ${plan.work} seconds of work, ${plan.rest} of rest. Starting in ${Intervals.LEAD} seconds. Keep me on the screen.")
        },
        action("metronome_stop", "עצירת המטרונום", "Stops the metronome or the training timer") { if (metronome.stop()) done("עצרתי.", "Stopped.") else done("המטרונום וטיימר האימון לא פועלים.", "The metronome and the training timer are not on.") },
        action("letter_next", "האות הבאה", "The letter after or before a letter in the alphabet", text("letter", "אות", "One letter"), flag("before", "לפני", "true for the letter before it", required = false)) {
            val letter = letter(it.text("letter")); val row = ROWS.firstOrNull { row -> letter != null && letter in row }
            val place = row?.indexOf(letter!!) ?: return@action ActionResult.NotUnderstood(LocalizedText("לא הבנתי איזו אות.", "I did not understand which letter."))
            val found = row.getOrNull(place + if (it.values["before"] == true) -1 else 1)
            if (found != null) done("$found.", "$found.") else if (place == 0) done("$letter היא האות הראשונה.", "$letter is the first letter.") else done("$letter היא האות האחרונה.", "$letter is the last letter.")
        },
    )

    internal companion object {
        val ROWS = listOf("אבגדהוזחטיכלמנסעפצקרשת", "ABCDEFGHIJKLMNOPQRSTUVWXYZ")
        private val ENDS = mapOf('ך' to 'כ', 'ם' to 'מ', 'ן' to 'נ', 'ף' to 'פ', 'ץ' to 'צ')
        private val NAMES = "אלף בית גימל דלת הא וו זין חית טית יוד כף למד מם נון סמך עין פא צדי קוף ריש שין תו".split(' ')

        fun letter(said: String): Char? {
            val word = said.trim().trim('?', '.', '\'')
            return if (word.length == 1) word[0].uppercaseChar().let { ENDS[it] ?: it } else NAMES.indexOf(word).takeIf { it >= 0 }?.let { ROWS[0][it] }
        }
    }
}
