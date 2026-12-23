package app.ultron.assistant.actions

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
import app.ultron.assistant.core.action.number
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.command.saidTime
import app.ultron.assistant.core.control.SideBySide
import app.ultron.assistant.core.music.Sleep
import app.ultron.assistant.core.music.SleepTimer
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.phone.AppFinder
import app.ultron.assistant.core.schedule.toMillis
import app.ultron.assistant.core.settings.AnswerLength
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Say
import java.time.LocalDateTime
import javax.inject.Inject

private fun off(hebrew: String, english: String) = ActionResult.Failed(LocalizedText("קודם מפעילים את \"$hebrew\" בהגדרות > תוספות חכמות.", "First turn on \"$english\" in Settings > Smart extras."))

/** How long the answers are, the sleep timer, and two apps on one screen. */
class EveningActions @Inject constructor(
    private val settings: SettingsStore, private val sleep: SleepTimer, private val apps: AppFinder, private val pair: SideBySide, private val device: DeviceState,
) : ActionGroup {
    private val touch = setOf(AppPermission.ACCESSIBILITY)
    private val SleepOff = off("טיימר שינה", "Sleep timer")
    private val PairOff: ActionResult.Failed = off("שתי אפליקציות זו לצד זו", "Two apps side by side")
    private val NoSplit = ActionResult.Failed(LocalizedText("המסך לא מפוצל עכשיו.", "The screen is not split now."))

    override val actions: List<UltronAction> = listOf(
        action("answer_length", "אורך התשובות", "How long Ultron's answers are from now on", text("length", "short, long, only או normal", "short, long, only (just the answer) or normal")) {
            val length = AnswerLength.entries.find { one -> one.name.equals(it.text("length"), ignoreCase = true) } ?: return@action failed("קצר, ארוך, רק התשובה או רגיל?", "Short, long, just the answer, or normal?")
            settings.update { now -> now.copy(answerLength = length) }
            when (length) {
                AnswerLength.SHORT -> done("אענה קצר יותר.", "I will answer shorter.")
                AnswerLength.LONG -> done("מעכשיו אסביר יותר.", "From now on I will explain more.")
                AnswerLength.ONLY -> done("רק התשובה, בלי תוספות.", "Just the answer, nothing more.")
                AnswerLength.NORMAL -> done("חוזר לאורך הרגיל.", "Back to the usual length.")
            }
        },
        action(
            "sleep_timer_set", "טיימר שינה", "Stops the music or closes an app after some time, or at a time. The sound fades out",
            number("seconds", "בעוד כמה שניות", "After how many seconds", required = false), text("time", "באיזו שעה", "Or at what time", required = false),
            text("app", "איזו אפליקציה", "An app to close. Everything that plays is only paused when left out", required = false),
            prepare = prepare@{ said ->
                if (!settings.current().sleepTimer) return@prepare Preparation.Rejected(SleepOff.reason)
                val now = LocalDateTime.now()
                val at = said.numberOrNull("seconds")?.let { System.currentTimeMillis() + (it * 1_000).toLong() }
                    ?: said.textOrNull("time")?.let { saidTime(it, now) }?.takeIf { !it.onlyDay }?.time?.toMillis()
                if (at == null || at <= System.currentTimeMillis()) return@prepare Preparation.NotUnderstood(LocalizedText("לא הבנתי מתי לעצור.", "I did not understand when to stop."))
                if (at > System.currentTimeMillis() + 24 * 3_600_000L) return@prepare Preparation.Rejected(LocalizedText("טיימר שינה הוא עד 24 שעות.", "A sleep timer is up to 24 hours."))
                val values = said.values + ("at" to at.toDouble()) - "seconds" - "time"
                val wanted = said.textOrNull("app") ?: return@prepare Preparation.Ready(values)
                if (!settings.current().closeApps) return@prepare Preparation.Rejected(LocalizedText("בשביל לסגור אפליקציה מפעילים גם את \"סגירת אפליקציות בקול\" בתוספות חכמות.", "To close an app, also turn on \"Close apps by voice\" in Smart extras."))
                if (!device.isGranted(AppPermission.ACCESSIBILITY)) return@prepare Preparation.Rejected(LocalizedText("בשביל לסגור אפליקציה צריך את הרשאת הנגישות: הגדרות > הרשאות.", "Closing an app needs the accessibility permission: Settings > Permissions."))
                val found = apps.find(wanted)
                when (found.size) {
                    0 -> Preparation.NotUnderstood(LocalizedText("לא מצאתי אפליקציה בשם $wanted.", "I could not find an app called $wanted."))
                    1 -> Preparation.Ready(values + mapOf("app" to found[0].packageName, "name" to found[0].name))
                    else -> Preparation.Choose(LocalizedText("איזו אפליקציה לסגור?", "Which app should I close?"), found.take(6).map { Choice(it.name, values + mapOf("app" to it.packageName, "name" to it.name)) })
                }
            },
        ) {
            val one = Sleep(it.number("at").toLong(), it.textOrNull("app").orEmpty(), it.textOrNull("name").orEmpty())
            sleep.set(one)
            val left = Say.duration((one.at - System.currentTimeMillis() + 500) / 1_000)
            if (one.app.isEmpty()) done("אעצור את מה שמתנגן בעוד ${left.hebrew}.", "I will stop what is playing in ${left.english}.") else done("אסגור את ${one.name} בעוד ${left.hebrew}.", "I will close ${one.name} in ${left.english}.")
        },
        action("sleep_timer_cancel", "ביטול טיימר השינה", "Cancels the sleep timer") { if (sleep.cancel()) done("ביטלתי את טיימר השינה.", "The sleep timer is cancelled.") else done("אין טיימר שינה.", "There is no sleep timer.") },
        action("sleep_timer_left", "כמה נשאר לטיימר השינה", "How long is left until the sleep timer ends") {
            val one = sleep.now() ?: return@action done("אין טיימר שינה.", "There is no sleep timer.")
            Say.duration(((one.at - System.currentTimeMillis()) / 1_000).coerceAtLeast(0)).let { left -> done("נשארו ${left.hebrew}.", "${left.english} left.") }
        },
        action(
            "pair_open", "שתי אפליקציות זו לצד זו", "Opens two apps on one split screen", text("first", "הראשונה", "The first app"), text("second", "השנייה", "The second app"), permissions = touch, unlock = true,
            prepare = prepare@{ said ->
                if (!settings.current().sideBySide) return@prepare Preparation.Rejected(PairOff.reason)
                val found = listOf("first", "second").associateWith { apps.find(said.text(it)) }
                found.entries.firstOrNull { it.value.isEmpty() }?.let { return@prepare Preparation.NotUnderstood(LocalizedText("לא מצאתי אפליקציה בשם ${said.text(it.key)}.", "I could not find an app called ${said.text(it.key)}.")) }
                val (first, second) = found.values.map { it.first() }
                if (first.packageName == second.packageName) return@prepare Preparation.Rejected(LocalizedText("צריך שתי אפליקציות שונות.", "I need two different apps."))
                Preparation.Ready(mapOf("first" to first.name, "second" to second.name))
            },
        ) {
            val first = apps.find(it.text("first")).firstOrNull(); val second = apps.find(it.text("second")).firstOrNull()
            if (first == null || second == null) return@action NotOpened
            if (pair.open(first, second)) done("${first.name} ו-${second.name}, זו לצד זו.", "${first.name} and ${second.name}, side by side.")
            else failed("הטלפון לא נתן לי לפצל את המסך עם שתיהן. יש אפליקציות שלא תומכות בזה.", "The phone did not let me split the screen with these two. Some apps do not support it.")
        },
        action("pair_close", "סגירת המסך המפוצל", "Ends split screen", permissions = touch, unlock = true) {
            if (!settings.current().sideBySide) ActionResult.NotUnderstood(PairOff.reason) else if (!pair.on) ActionResult.NotUnderstood(NoSplit.reason) else if (pair.close()) done("סגרתי את הפיצול.", "Split screen is closed.") else failed("הטלפון לא סגר את הפיצול. אפשר לגרור את הקו שבאמצע לקצה.", "The phone did not close it. You can drag the line in the middle to the edge.")
        },
        action("pair_swap", "החלפה בין שני החצאים", "Swaps the two apps of a split screen", permissions = touch, unlock = true) {
            if (!settings.current().sideBySide) PairOff else if (!pair.on) NoSplit else if (pair.swap()) done("החלפתי ביניהן.", "Swapped.") else failed("זה לא הצליח. נגיעה כפולה בקו שבאמצע מחליפה ביניהן.", "That did not work. Tap the line in the middle twice to swap them.")
        },
    )
}
