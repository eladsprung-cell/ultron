package app.ultron.assistant.actions

import android.content.Context
import android.content.Intent
import app.ultron.assistant.UltronActivity
import app.ultron.assistant.core.Navigator
import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.ActionParameter
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.ParameterType
import app.ultron.assistant.core.action.Preparation
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.failed
import app.ultron.assistant.core.action.rejected
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.control.Block
import app.ultron.assistant.core.control.LinkOpener
import app.ultron.assistant.core.control.Screen
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.phone.launch
import app.ultron.assistant.core.saved.SavedItem
import app.ultron.assistant.core.saved.SavedItems
import app.ultron.assistant.core.saved.SavedSearch
import app.ultron.assistant.core.saved.SavedSearch.of
import app.ultron.assistant.core.saved.ScreenFacts
import app.ultron.assistant.core.saved.ScreenReader
import app.ultron.assistant.core.settings.SettingsStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

internal fun turnedOff() = rejected("האפשרות הזאת כבויה: הגדרות > תוספות חכמות.", "This is turned off: Settings > Smart extras.")

/** Brings Ultron's own window to the front. */
internal fun Context.openUltron() = launch(Intent(this, UltronActivity::class.java))

/** Saving what stands on the screen, and finding it again. */
class SavedActions @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val screen: Screen,
    private val saved: SavedItems,
    private val settings: SettingsStore,
    private val navigator: Navigator,
    private val links: LinkOpener,
) : ActionGroup {
    override val actions: List<UltronAction> = listOf(
        action(
            "screen_save", "שמירה של מה שעל המסך", "Saves what stands on the screen now, such as a restaurant, link or product. Not for facts the user says",
            ActionParameter("picture", ParameterType.BOOLEAN, LocalizedText("לשמור גם תמונה", "true only when the user asks to keep a picture of the screen"), required = false),
            permissions = setOf(AppPermission.ACCESSIBILITY), unlock = true, prepare = { if (settings.current().saveScreens) Preparation.Ready(it.values) else turnedOff() },
        ) { arguments ->
            val view = screen.whole()
            if (view?.app == context.packageName) return@action failed("קודם פותחים את מה שרוצים לשמור, ואז אומרים: היי אולטרון, תזכור את זה.", "First open what you want to save, then say: Hey Ultron, remember this.")
            when (val facts = view?.let { ScreenReader.read(it, context.packageName, System.currentTimeMillis()) } ?: ScreenFacts.Unreadable) {
                is ScreenFacts.Refused -> if (facts.why == Block.MONEY) failed("זה מסך של בנק או תשלום, ואני לא שומר מסכים כאלה.", "This is a banking or payment screen, and I never save those.") else failed(facts.why.hebrew, facts.why.english)
                ScreenFacts.Unreadable -> failed("האפליקציה הזאת לא נותנת לקרוא את המסך שלה, אז לא שמרתי דבר.", "This app does not let me read its screen, so I saved nothing.")
                is ScreenFacts.Found -> {
                    val wanted = arguments.values["picture"] == true
                    val picture = if (wanted) screen.picture() else null
                    val item = saved.add(facts.item, picture)
                    if (wanted && picture == null) ActionResult.Done(LocalizedText("שמרתי את \"${item.title}\", אבל האפליקציה לא מרשה לצלם את המסך.", "Saved \"${item.title}\", but the app does not allow a picture of the screen."), isPrivate = true)
                    else ActionResult.Done(LocalizedText("שמרתי: ${item.title}.", "Saved: ${item.title}."), isPrivate = true)
                }
            }
        },
        action(
            "saved_find", "חיפוש במה שנשמר מהמסך", "Finds something the user saved from the screen earlier. The content is shown only on the phone", text("query", "מה לחפש", "What to look for, in the user's words"),
            ActionParameter("sure", ParameterType.BOOLEAN, LocalizedText("ביקשו במפורש לחפש בשמורים", "true when the user clearly means saved things"), required = false),
            unlock = true,
            prepare = { arguments ->
                when {
                    !settings.current().saveScreens -> if (arguments.values["sure"] == true) turnedOff() else Preparation.NotUnderstood(nothing)
                    saved.find(arguments.text("query")).isEmpty() -> if (arguments.values["sure"] == true) Preparation.Rejected(nothing) else Preparation.NotUnderstood(nothing)
                    else -> Preparation.Ready(arguments.values)
                }
            },
        ) { arguments ->
            val query = arguments.text("query")
            val found = saved.find(query)
            val best = found.firstOrNull() ?: return@action ActionResult.Failed(nothing)
            saved.searched.value = query
            val part = SavedSearch.read(query, LocalDate.now()).part
            ActionResult.Done(LocalizedText(tell(best, part, found.size - 1, hebrew = true), tell(best, part, found.size - 1, hebrew = false)), isPrivate = true)
        },
        action("saved_open", "פתיחת השמורים", "Opens the screen with everything that was saved from the screen", unlock = true) {
            saved.searched.value = ""
            navigator.open("saved")
            context.openUltron()
            done("הנה מה ששמרת.", "Here is what you saved.")
        },
        action(
            "saved_go", "פתיחת אתר ששמרת", "Opens a website or link that the user saved from the screen earlier", text("query", "איזה אתר", "Words about the saved website. Empty for the last one", required = false), unlock = true,
            prepare = { arguments ->
                when {
                    !settings.current().saveScreens -> turnedOff()
                    site(arguments.textOrNull("query")) == null -> Preparation.Rejected(LocalizedText("לא מצאתי אתר כזה במה ששמרת. כדי לשמור אתר, פותחים אותו ואומרים: היי אולטרון, תזכור את זה.", "I found no such website in what you saved. To save one, open it and say: Hey Ultron, remember this."))
                    else -> Preparation.Ready(arguments.values)
                }
            },
        ) { arguments ->
            val item = site(arguments.textOrNull("query"))
            val link = item?.link?.takeIf { it.startsWith("https://", true) || it.startsWith("http://", true) } ?: return@action ActionResult.Failed(nothing)
            if (links.open(link, emptyList())) ActionResult.Done(LocalizedText("פותח את \"${item.title}\".", "Opening \"${item.title}\"."), isPrivate = true) else failed("לא נמצא דפדפן שפותח את זה.", "There is no browser that opens this.")
        },
        action("saved_undo", "ביטול השמירה האחרונה", "Deletes what was saved from the screen a moment ago", unlock = true) {
            val last = saved.card.value ?: saved.allNow().firstOrNull()?.takeIf { System.currentTimeMillis() - it.savedAt < JUST_NOW }
            if (last == null) failed("לא שמרתי שום דבר בדקות האחרונות.", "I saved nothing in the last few minutes.") else { saved.delete(last); done("ביטלתי את השמירה.", "Removed it.") }
        },
    )

    private suspend fun site(query: String?) = if (query == null) saved.allNow().firstOrNull { it.link != null } else saved.find("link $query").firstOrNull { it.link != null }

    private companion object {
        const val JUST_NOW = 10 * 60_000L
        val nothing = LocalizedText("לא מצאתי דבר כזה במה ששמרת.", "I found nothing like that in what you saved.")

        fun tell(item: SavedItem, part: SavedSearch.Part?, more: Int, hebrew: Boolean): String {
            val day = Instant.ofEpochMilli(item.savedAt).atZone(ZoneId.systemDefault()).toLocalDate()
            val ago = when (day) {
                LocalDate.now() -> if (hebrew) "היום" else "today"
                LocalDate.now().minusDays(1) -> if (hebrew) "אתמול" else "yesterday"
                else -> if (hebrew) "ב-${day.dayOfMonth}.${day.monthValue}" else "on ${day.month.name.lowercase().replaceFirstChar(Char::uppercase)} ${day.dayOfMonth}"
            }
            // The thing that was asked for, or whatever helps most.
            val facts = part?.let { listOf(it.of(item)) } ?: listOf(item.address, item.phone, item.date, item.price)
            val source = if (hebrew) "נשמר $ago מ-${item.appName}" else "saved $ago from ${item.appName}"
            val rest = if (more <= 0) "" else if (hebrew) " יש עוד $more במסך השמורים." else " There are $more more on the Saved screen."
            return "${item.title}, $source." + facts.filterNotNull().joinToString("") { " $it." } + rest
        }
    }
}
