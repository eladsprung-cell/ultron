package app.ultron.assistant.actions

import android.content.Context
import app.ultron.assistant.core.Navigator
import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.Arguments
import app.ultron.assistant.core.action.Choice
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.Preparation
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.rejected
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.security.ApiKeyStore
import app.ultron.assistant.core.look.PictureTalk
import app.ultron.assistant.core.messages.CatchUp
import app.ultron.assistant.core.messages.GroupReport
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.profile.Profiles
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.chat.SpokenTexts
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject

/** What happened in groups, and questions about a picture. */
class ExtraActions @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val catchUp: CatchUp,
    private val pictures: PictureTalk,
    private val settings: SettingsStore,
    private val profiles: Lazy<Profiles>,
    private val keys: ApiKeyStore,
    private val device: DeviceState,
    private val navigator: Navigator,
    private val texts: SpokenTexts,
) : ActionGroup {
    private suspend fun prepareCatchUp(arguments: Arguments): Preparation {
        val now = settings.current()
        if (!now.groupCatchUp) return turnedOff()
        val group = arguments.textOrNull("group")
        val waiting = catchUp.waiting(group, System.currentTimeMillis())
        if (waiting.isEmpty()) return if (group != null) Preparation.NotUnderstood(LocalizedText("לא קיבלתי הודעות חדשות מקבוצה בשם $group. $MISSING_HE", "I received no new messages from a group called $group. $MISSING_EN"))
        else rejected("לא קיבלתי הודעות חדשות מקבוצות. $MISSING_HE", "I received no new messages from groups. $MISSING_EN")
        val worthIt = waiting.values.sumOf { it.size } > 3 && keys.hasKey.value && device.isOnline()
        if (now.alertsToCloud == null && worthIt) return Preparation.Choose(
            // Asked once, together with the other notifications. Only the user can answer this.
            LocalizedText(
                "לשלוח את ההודעות האלה ל-Gemini כדי לקבל סיכום קצר? קודים והודעות מהבנק לא נשלחים. התשובה תקפה גם לשאר ההתראות, ואפשר לשנות אותה בפרטיות.",
                "Send these messages to Gemini for a short summary? Codes and bank messages are not sent. Your answer also counts for other notifications, and you can change it in Privacy.",
            ),
            listOf(Choice(LocalizedText("כן, לסכם עם Gemini", "Yes, summarize with Gemini"), arguments.values + mapOf("cloud" to true, "answered" to true)), Choice(LocalizedText("לא, רק בטלפון", "No, only on the phone"), arguments.values + mapOf("cloud" to false, "answered" to true))),
        )
        return Preparation.Ready(arguments.values + ("cloud" to (now.alertsToCloud == true && worthIt)))
    }

    override val actions: List<UltronAction> = listOf(
        action(
            "group_catch_up", "מה פספסתי בקבוצה", "Tells what was written in group chats since the user last asked. The content is shown only on the phone",
            text("group", "שם הקבוצה", "The name of the group. Leave out for all groups", required = false),
            permissions = setOf(AppPermission.NOTIFICATION_ACCESS), unlock = true, prepare = ::prepareCatchUp,
        ) { chosen ->
            val cloud = chosen.values["cloud"] == true
            if (chosen.values["answered"] == true) settings.update { it.copy(alertsToCloud = cloud) }
            val now = System.currentTimeMillis()
            val names = listOf(settings.current().myName, profiles.get().state.value.now.name).flatMap { it.split(',') }.map(String::trim).filter { it.isNotEmpty() }.distinct()
            val made = catchUp.tell(catchUp.waiting(chosen.textOrNull("group"), now), names, cloud, texts.screenLanguage, now, LocalDateTime.now())
            navigator.open("catch_up")
            ActionResult.Done(LocalizedText(describe(made, true), describe(made, false)), isPrivate = true)
        },
        action("look_open", "שאלה על תמונה", "Opens the camera, so that the user can ask about what it shows", unlock = true, prepare = { if (settings.current().askPictures) Preparation.Ready(it.values) else turnedOff() }) {
            pictures.clear()
            navigator.open("look")
            context.openUltron()
            done("צלמו, ואז שאלו.", "Take a picture, then ask.")
        },
    )

    companion object {
        const val MISSING_HE = "ייתכן שחסרות הודעות: מקבוצות מושתקות, הודעות שנמחקו ומדיה."
        const val MISSING_EN = "Some may be missing: muted groups, deleted messages and media."

        internal fun describe(reports: List<GroupReport>, hebrew: Boolean): String {
            val language = if (hebrew) Language.HEBREW else Language.ENGLISH
            val groups = reports.joinToString("\n") { report ->
                val first = Instant.ofEpochMilli(report.messages.first().time).atZone(ZoneId.systemDefault())
                val clock = "%d:%02d".format(java.util.Locale.ROOT, first.hour, first.minute) + if (first.toLocalDate() == LocalDate.now()) "" else if (hebrew) " אתמול" else " yesterday"
                val count = report.messages.size
                val head = if (hebrew) "${report.group}: ${if (count == 1) "הודעה אחת" else "$count הודעות"} מאז $clock." else "${report.group}: $count ${if (count == 1) "message" else "messages"} since $clock."
                val points = report.points.take(6).joinToString("") { point ->
                    val who = point.senders.take(3).joinToString(", ")
                    "\n• ${LocalizedText(point.kind.hebrew, point.kind.english).inLanguage(language)}: ${point.text} ($who)"
                }
                // Without a summary, the newest messages are simply shown.
                val plain = if (points.isNotEmpty()) "" else report.messages.takeLast(4).joinToString("") { "\n• ${it.sender}: ${it.text.take(150)}" }
                head + points + plain
            }
            return groups + "\n" + if (hebrew) MISSING_HE else MISSING_EN
        }
    }
}
