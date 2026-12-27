package app.ultron.assistant.actions

import android.content.Context
import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.ActionParameter
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.Arguments
import app.ultron.assistant.core.action.Choice
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.ParameterType
import app.ultron.assistant.core.action.Preparation
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.failed
import app.ultron.assistant.core.action.rejected
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.brain.Brain
import app.ultron.assistant.core.brain.KeySentences
import app.ultron.assistant.core.brain.Summarizer
import app.ultron.assistant.core.chat.SpokenTexts
import app.ultron.assistant.core.control.AppSearch
import app.ultron.assistant.core.control.AppTasks
import app.ultron.assistant.core.control.Block
import app.ultron.assistant.core.control.RecipeStep
import app.ultron.assistant.core.control.Recipes
import app.ultron.assistant.core.control.Safety
import app.ultron.assistant.core.control.Screen
import app.ultron.assistant.core.control.ScreenItem
import app.ultron.assistant.core.control.ScreenNumbers
import app.ultron.assistant.core.control.ScreenView
import app.ultron.assistant.core.control.Verdict
import app.ultron.assistant.core.names.NameMatcher
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.phone.launch
import app.ultron.assistant.core.settings.SettingsStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Touching and reading other apps. Each touch passes [Safety], whoever asked for it. */
class ControlActions @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val screen: Screen,
    private val numbers: ScreenNumbers,
    private val tasks: AppTasks,
    private val settings: SettingsStore,
    private val brain: Brain,
    private val summarizer: Summarizer,
    private val device: DeviceState,
    private val texts: SpokenTexts,
    private val players: app.ultron.assistant.core.music.Players? = null,
    private val appFinder: app.ultron.assistant.core.phone.AppFinder? = null, private val autoScroll: app.ultron.assistant.core.control.AutoScroll? = null
) : ActionGroup {
    private val noMusic = rejected("לא מתנגן כלום, או שאין גישה להתראות.", "Nothing is playing, or notification access is off.")
    private val needed = setOf(AppPermission.ACCESSIBILITY)
    private val number = ActionParameter("number", ParameterType.NUMBER, LocalizedText("המספר על המסך", "The number of the item on the screen"), required = false)
    private fun blocked(block: Block) = Preparation.Rejected(LocalizedText(block.hebrew, block.english))
    private val moved = failed("המסך השתנה בינתיים, אז לא נגעתי בכלום.", "The screen changed meanwhile, so I touched nothing.")
    private val noScreen = rejected("אני לא רואה את המסך הזה.", "I cannot see this screen.")
    private val gone = rejected("אני לא רואה את זה על המסך.", "I do not see that on the screen.")

    private fun view(): ScreenView? = screen.read()

    private fun prepareTap(arguments: Arguments): Preparation {
        val view = view() ?: return noScreen
        Safety.screen(view, context.packageName)?.let { return blocked(it) }
        val wanted = arguments.numberOrNull("number")?.toInt()
        val name = arguments.textOrNull("name")
        val item = when {
            wanted != null -> {
                // The number belongs to the picture that was seen. When the screen moved on, it may mean something else.
                val seen = numbers.shown.value?.items?.find { it.number == wanted }
                val now = view.items.find { it.number == wanted } ?: return gone
                val expected = name ?: seen?.label
                if (expected != null && now.label != expected || seen != null && now.id != seen.id) return rejected("המסך השתנה בינתיים, אז לא נגעתי בכלום.", "The screen changed meanwhile, so I touched nothing.")
                now
            }
            name != null -> {
                val buttons = view.items.filter { it.clickable && it.name.isNotBlank() }
                val exact = buttons.filter { it.label.equals(name, true) }
                val matched = exact.ifEmpty { NameMatcher.find(name, buttons) { listOf(it.name) } }.distinctBy { it.left to it.top }
                // A pick from a list is tapped at once, so blocked buttons are not offered and risky ones say what they do.
                val verdicts = matched.associateWith { Safety.tap(view, it, context.packageName) }
                val found = if (matched.size > 1) matched.filter { verdicts[it] !is Verdict.Blocked } else matched
                if (found.isEmpty() && matched.isNotEmpty()) return blocked((verdicts.getValue(matched.first()) as Verdict.Blocked).why)
                if (found.size > 1) {
                    return Preparation.Choose(LocalizedText("במה לגעת?", "Which one?"), found.take(6).map { one -> Choice((verdicts[one] as? Verdict.Ask)?.what ?: one.name, key(view, one)) })
                }
                found.singleOrNull() ?: return Preparation.NotUnderstood(LocalizedText("אני לא רואה כאן \"$name\".", "I do not see \"$name\" here."))
            }
            else -> return gone
        }
        // A recipe names the exact button by its id. A video called "Send me an angel" is not a send button.
        val recipe = arguments.textOrNull("recipe")?.let { Recipes.builtIn.all[it] }
        val byRecipe = recipe != null && recipe.steps.any { step -> step is RecipeStep.Tap && "#${item.id}" in step.names } && !Safety.isRisky(item.copy(label = ""))
        return when (val verdict = if (byRecipe) Verdict.Fine else Safety.tap(view, item, context.packageName)) {
            Verdict.Fine -> Preparation.Ready(key(view, item), harmless = true)
            is Verdict.Ask -> Preparation.Ready(key(view, item), LocalizedText("לגעת ב\"${verdict.what}\" ב-${view.appName}?", "Tap \"${verdict.what}\" in ${view.appName}?"))
            is Verdict.Blocked -> blocked(verdict.why)
        }
    }

    private fun key(view: ScreenView, item: ScreenItem) = mapOf("number" to item.number, "name" to item.label, "app" to view.app, "id" to item.id)

    /** The same thing in the same app as when the user agreed. */
    private fun again(chosen: Arguments): ScreenItem? {
        val view = view()?.takeIf { it.app == chosen.text("app") && Safety.screen(it, context.packageName) == null } ?: return null
        val same = view.items.filter { it.label == chosen.text("name") && it.id == chosen.text("id") }
        return same.find { it.number == chosen.number("number").toInt() } ?: same.singleOrNull()
    }

    private suspend fun askedForCloud(ready: Map<String, Any>, hebrew: String, english: String): Preparation {
        if (!brain.cloudReady) return rejected("בשביל זה צריך מפתח Gemini חינמי: הגדרות > המוח.", "This needs a free Gemini key: Settings > Brain.")
        if (!device.isOnline()) return rejected("בשביל זה צריך אינטרנט.", "This needs internet.")
        return when (settings.current().screenToCloud) {
            true -> Preparation.Ready(ready)
            else -> Preparation.Choose(
                LocalizedText(hebrew, english),
                listOf(Choice(LocalizedText("כן, מותר", "Yes, allow"), ready + ("allowed" to true)), Choice(LocalizedText("לא", "No"), ready + ("allowed" to false))),
            )
        }
    }

    private suspend fun allowed(chosen: Arguments): Boolean {
        val answer = chosen.values["allowed"] as Boolean? ?: return true
        if (answer) settings.update { it.copy(screenToCloud = true) }
        return answer
    }

    private fun recipe(id: String, hebrew: String, english: String, said: LocalizedText, vararg parameters: ActionParameter): UltronAction {
        val recipe = Recipes.builtIn.all.getValue(id)
        val touches = recipe.steps.any { it !is RecipeStep.Link }
        return action(id, hebrew, english, *parameters, permissions = if (touches) needed else emptySet(), unlock = true) { chosen ->
            tasks.runRecipe(recipe, parameters.associate { it.name to chosen.text(it.name) }, said)
            ActionResult.Done(LocalizedText("על זה.", "On it."))
        }
    }

    private val query = text("query", "מה לחפש", "What to look for")
    private val place = text("place", "לאן", "An address or the name of a place")

    override val actions: List<UltronAction> = listOf(
        action(
            "screen_tap", "נגיעה בכפתור על המסך", "Taps something on the screen, by its text or by its number", number,
            text("name", "מה כתוב עליו", "The text on it. Leave out when there is a number", required = false), text("recipe", "מתכון", "Used only inside ready tasks", required = false),
            permissions = needed, unlock = true, confirm = true, prepare = { prepareTap(it) },
        ) { chosen ->
            numbers.hide()
            val item = again(chosen)
            if (item != null && screen.tap(item)) done("נגעתי.", "Tapped.") else moved
        },
        action(
            "screen_type", "כתיבה בשדה טקסט", "Writes into a text field on the screen, or presses the search key of the keyboard", number,
            text("text", "מה לכתוב", "What to write. It replaces what is in the field", required = false),
            ActionParameter("enter", ParameterType.BOOLEAN, LocalizedText("ללחוץ על חיפוש", "true to press the search key after writing"), required = false),
            permissions = needed, unlock = true, confirm = true,
            prepare = prepare@{ arguments ->
                val view = view() ?: return@prepare noScreen
                Safety.screen(view, context.packageName)?.let { return@prepare blocked(it) }
                val wanted = arguments.numberOrNull("number")?.toInt()
                val field = (if (wanted != null) view.items.find { it.number == wanted && it.field } else view.items.singleOrNull { it.field })
                    ?: return@prepare rejected("אין כאן שדה טקסט ברור.", "There is no clear text field here.")
                val written = arguments.textOrNull("text")
                val enter = arguments.values["enter"] == true
                val values = key(view, field) + ("enter" to enter) + (written?.let { mapOf("text" to it) } ?: emptyMap())
                when (val verdict = if (enter) Safety.enter(view, field, written ?: field.label, context.packageName) else Verdict.Fine) {
                    is Verdict.Ask -> Preparation.Ready(values, LocalizedText("לשלוח ${verdict.what} ב-${view.appName}?", "Send ${verdict.what} in ${view.appName}?"))
                    is Verdict.Blocked -> blocked(verdict.why)
                    Verdict.Fine -> Preparation.Ready(values, harmless = true)
                }
            },
        ) { chosen ->
            val field = again(chosen) ?: return@action moved
            val written = chosen.textOrNull("text")
            if (written != null && !screen.type(field, written)) return@action failed("השדה הזה לא נותן לי לכתוב.", "This field does not let me write.")
            if (chosen.values["enter"] == true && !screen.enter(field)) failed("כתבתי, אבל אין כאן מקש חיפוש.", "I wrote it, but there is no search key here.")
            else done("כתבתי.", "Written.")
        },
        action("numbers_show", "הצגת מספרים על המסך", "Puts a number on everything that can be tapped, so the user can say \"tap 7\"", permissions = needed, unlock = true) {
            val view = view()
            val block = view?.let { Safety.screen(it, context.packageName) }
            when {
                view == null -> failed("אני לא רואה את המסך הזה.", "I cannot see this screen.")
                block != null -> failed(block.hebrew, block.english)
                view.items.none { it.clickable } -> failed("אין כאן במה לגעת.", "There is nothing to tap here.")
                else -> { numbers.show(view); done("אפשר להגיד למשל \"תלחץ על 7\".", "Say for example \"tap 7\".") }
            }
        },
        action("numbers_hide", "הסתרת המספרים", "Removes the numbers from the screen") { numbers.hide(); done("הסתרתי.", "Hidden.") },
        action("music_like", "אהבתי את השיר", "Likes the song that is playing now, in the app that plays it", permissions = setOf(AppPermission.NOTIFICATION_ACCESS), unlock = true, prepare = prepare@{ arguments ->
            players?.now() ?: return@prepare noMusic
            // The player's own button for Android needs no screen and no Gemini.
            if (players.like()) return@prepare Preparation.Ready(mapOf("liked" to true))
            if (!device.isGranted(AppPermission.ACCESSIBILITY)) return@prepare rejected("האפליקציה לא מאפשרת את זה מבחוץ. כדי שאלחץ בתוכה צריך את שירות הנגישות.", "The app does not allow this from outside. For me to press it inside the app, I need the accessibility service.")
            askedForCloud(arguments.values, "האפליקציה לא מאפשרת את זה מבחוץ. לחפש את הכפתור על המסך שלה? הטקסט שעל המסך נשלח ל-Gemini, וקודים מוסתרים.", "The app does not allow this from outside. Look for its button on the screen? The text on the screen is sent to Gemini, and codes are hidden.")
        }) { chosen ->
            val now = players?.now()
            if (chosen.values["liked"] == true) return@action done("ביקשתי מ-${now?.app} לסמן: ${now?.title}.", "I asked ${now?.app} to like: ${now?.title}.")
            if (!allowed(chosen)) return@action done("בסדר, לא עשיתי כלום.", "All right, I did nothing.")
            if (now == null || !players.show()) return@action failed("לא הצלחתי לפתוח את הנגן.", "I could not open the player.")
            tasks.runGoal("In ${now.app}, press the like or heart button of the song that is playing now, only if it is not liked yet. Never buy or subscribe.")
            done("מחפש את הכפתור ב-${now.app}.", "Looking for the button in ${now.app}.")
        },
        action("music_save", "שמירת השיר בפלייליסט", "Adds the song that is playing now to one of the user's playlists, inside the app that plays it", text("playlist", "שם הפלייליסט", "The name of the playlist"), permissions = needed + AppPermission.NOTIFICATION_ACCESS, internet = true, unlock = true, prepare = prepare@{ arguments ->
            players?.now() ?: return@prepare noMusic
            askedForCloud(arguments.values, "כדי לשמור בפלייליסט אני לוחץ בתוך האפליקציה, והטקסט שעל המסך נשלח ל-Gemini. קודים מוסתרים. מותר?", "To save to a playlist I press inside the app, and the text on the screen is sent to Gemini. Codes are hidden. Allow this?")
        }) { chosen ->
            if (!allowed(chosen)) return@action done("בסדר, לא עשיתי כלום.", "All right, I did nothing.")
            val now = players?.now()
            if (now == null || !players.show()) return@action failed("לא הצלחתי לפתוח את הנגן.", "I could not open the player.")
            tasks.runGoal("In ${now.app}, add the song that is playing now to my playlist named \"${chosen.text("playlist").replace("\"", "")}\". Do not make a new playlist when this one is missing. Never buy or subscribe.")
            done("על זה. אפשר לעצור בכל רגע.", "On it. You can stop me at any time.")
        },
        action("task_stop", "עצירת המשימה", "Stops the task that Ultron is doing on the screen") { numbers.hide(); tasks.stop(); autoScroll?.stop(); done("עצרתי.", "Stopped.") },
        action(
            "app_task", "משימה בתוך אפליקציה", "Looks at the screen and taps, scrolls or types in the open app, such as: open the second video. Use it when the user wants something done on the screen and no other action fits",
            text("task", "המשימה", "The whole task, in the user's own words"), permissions = needed, internet = true, unlock = true,
            prepare = { arguments ->
                askedForCloud(
                    arguments.values, "כדי לבצע משימה בתוך אפליקציה, הטקסט שעל המסך נשלח ל-Gemini בכל צעד. קודים מוסתרים. מותר?",
                    "To do a task inside an app, the text on the screen is sent to Gemini at every step. Codes are hidden. Allow this?",
                )
            },
        ) { chosen ->
            if (!allowed(chosen)) return@action done("בסדר, לא עשיתי כלום.", "All right, I did nothing.")
            tasks.runGoal(chosen.text("task"))
            done("על זה. אפשר לעצור בכל רגע.", "On it. You can stop me at any time.")
        },
        action(
            "screen_summary", "סיכום המסך", "Sums up what is on the screen now. The result is shown only on the phone", permissions = needed, unlock = true,
            // Without Gemini the phone picks the main sentences itself.
            prepare = { if (!brain.cloudReady || !device.isOnline()) Preparation.Ready(it.values) else askedForCloud(it.values, "כדי לסכם, הטקסט שעל המסך נשלח ל-Gemini. קודים מוסתרים. מותר?", "To sum it up, the text on the screen is sent to Gemini. Codes are hidden. Allow this?") },
        ) { chosen ->
            val cloud = allowed(chosen) && brain.cloudReady && device.isOnline()
            val view = view() ?: return@action failed("אני לא רואה את המסך הזה.", "I cannot see this screen.")
            Safety.screen(view, context.packageName)?.let { return@action failed(it.hebrew, it.english) }
            if (view.items.sumOf { it.label.length } < 20) return@action failed("אין על המסך הזה מספיק טקסט.", "There is not enough text on this screen.")
            val said = (if (!cloud) null else summarizer.summarize("the text of a phone screen", AppTasks.describeScreen(view), texts.screenLanguage))
                ?: KeySentences.of(view.items.joinToString("\n") { it.label })?.let { return@action ActionResult.Done(LocalizedText("${KeySentences.NOTE.hebrew}\n\n$it", "${KeySentences.NOTE.english}\n\n$it"), isPrivate = true) }
                ?: return@action failed("לא הצלחתי לסכם את המסך הזה בלי Gemini.", "I could not sum up this screen without Gemini.")
            ActionResult.Done(LocalizedText(said, said), isPrivate = true)
        },
        action("app_search", "חיפוש בתוך אפליקציה", "Searches inside an app, such as Wolt or Waze, and only shows the results. It never orders, pays or books", text("app", "באיזו אפליקציה", "The name of the app"), text("query", "מה לחפש", "The words to look for"), internet = true, unlock = true, prepare = prepare@{ arguments ->
            if (!settings.current().appSearch) return@prepare rejected("חיפוש בתוך אפליקציות כבוי. הגדרות > תוספות חכמות.", "Searching inside apps is off. Settings > Smart extras.")
            val found = appFinder?.find(arguments.text("app"))
            val app = found?.firstOrNull() ?: return@prepare rejected("לא מצאתי את האפליקציה הזו בטלפון.", "I did not find this app on the phone.")
            val ready = arguments.values + mapOf("package" to app.packageName, "app" to app.name)
            if (AppSearch.link(app.packageName, "") != null) return@prepare Preparation.Ready(ready)
            if (!screen.ready) return@prepare rejected("כדי לחפש באפליקציה הזו צריך את שירות הנגישות: הגדרות > הרשאות.", "To search in this app I need the accessibility service: Settings > Permissions.")
            askedForCloud(ready, "ל${app.name} אין קישור לחיפוש, אז אני מקליד בתוך האפליקציה, והטקסט שעל המסך נשלח ל-Gemini. קודים מוסתרים. מותר?", "${app.name} has no link for searching, so I type inside the app, and the text on the screen is sent to Gemini. Codes are hidden. Allow this?")
        }) { chosen ->
            val query = chosen.text("query"); val name = chosen.text("app"); val id = chosen.text("package")
            AppSearch.link(id, query)?.let { link ->
                return@action if (context.launch(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(link)).setPackage(id))) done("אלה התוצאות ב-$name.", "Here are the results in $name.") else failed("$name לא פתחה את החיפוש.", "$name did not open the search.")
            }
            if (!allowed(chosen)) return@action done("בסדר, לא עשיתי כלום.", "All right, I did nothing.")
            val app = appFinder?.find(name)?.firstOrNull { it.packageName == id }
            if (app == null || !context.launch(app.intent)) return@action failed("לא הצלחתי לפתוח את $name.", "I could not open $name.")
            tasks.runGoal("In the app $name, open its search and search for \"${query.replace("\"", "")}\", and stop when the results are shown. Never order, add to a cart, pay, book or subscribe.")
            done("מחפש ב-$name. אפשר לעצור בכל רגע.", "Searching in $name. You can stop me at any time.")
        },
        recipe("youtube_search", "חיפוש ביוטיוב", "Searches YouTube", LocalizedText("אלה התוצאות.", "Here are the results."), query),
        recipe("youtube_play", "ניגון סרטון ביוטיוב", "Finds a video on YouTube and plays the first one", LocalizedText("מנגן.", "Playing."), query),
        recipe("spotify_search", "חיפוש בספוטיפיי", "Searches Spotify", LocalizedText("אלה התוצאות.", "Here are the results."), query),
        recipe("waze_navigate", "ניווט ב-Waze", "Navigates to a place with Waze", LocalizedText("Waze פתוח.", "Waze is open."), place),
        recipe("waze_home", "ניווט הביתה", "Navigates to the home that is saved in Waze", LocalizedText("הביתה, עם Waze.", "Home, with Waze.")),
        recipe("waze_work", "ניווט לעבודה", "Navigates to the work place that is saved in Waze", LocalizedText("לעבודה, עם Waze.", "To work, with Waze.")),
        recipe("maps_navigate", "ניווט ב-Google Maps", "Navigates to a place with Google Maps", LocalizedText("Google Maps פתוח.", "Google Maps is open."), place),
        recipe("maps_search", "חיפוש במפה", "Finds places on Google Maps, such as restaurants nearby", LocalizedText("אלה התוצאות.", "Here are the results."), place),
        recipe("instagram_reels", "Reels באינסטגרם", "Opens Reels on Instagram", LocalizedText("אלה הרילס.", "Here are the Reels.")),
        recipe("instagram_like", "לייק באינסטגרם", "Likes the post or video that is open on Instagram", LocalizedText("עשיתי לייק.", "Liked.")),
        recipe("instagram_messages", "הודעות באינסטגרם", "Opens the messages on Instagram", LocalizedText("אלה ההודעות.", "Here are the messages.")),
        recipe("instagram_profile", "פרופיל באינסטגרם", "Opens someone's profile on Instagram", LocalizedText("זה הפרופיל.", "Here is the profile."), text("name", "שם המשתמש", "The user name, without @")),
        recipe("whatsapp_search", "חיפוש בוואטסאפ", "Searches the chats of WhatsApp", LocalizedText("אלה התוצאות.", "Here are the results."), query),
    )
}
