package app.ultron.assistant.actions

import app.ultron.assistant.core.settings.SpeechLanguage
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import app.ultron.assistant.BuildConfig
import app.ultron.assistant.core.Navigator
import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.Preparation
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.failed
import app.ultron.assistant.core.action.flag
import app.ultron.assistant.core.action.number
import app.ultron.assistant.core.action.rejected
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.chat.ChatEngine
import app.ultron.assistant.core.chat.ChatRepository
import app.ultron.assistant.core.language.AppLanguage
import app.ultron.assistant.core.phone.launch
import app.ultron.assistant.core.persona.Personality
import app.ultron.assistant.core.profile.CurrentProfile
import app.ultron.assistant.core.profile.GUEST
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.settings.UltronSettings
import app.ultron.assistant.core.update.UpdateRepository
import app.ultron.assistant.core.update.UpdateState
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.first

/** Ultron's own chat and settings, by voice. */
class UltronActions @Inject constructor(
    @param:ApplicationContext private val context: Context, private val engine: Lazy<ChatEngine>, private val chats: ChatRepository, private val settings: SettingsStore, private val updates: UpdateRepository, private val navigator: Navigator, private val profile: CurrentProfile,
    private val situations: app.ultron.assistant.core.situation.Situations,
) : ActionGroup {
    private val none = failed("עוד לא אמרתי כאן כלום.", "I have not said anything here yet.")
    private suspend fun last(): String? = engine.get().state.value.conversationId?.let { chats.messagesNow(it) }?.lastOrNull { !it.fromUser && it.text.isNotBlank() }?.text
    private suspend fun set(hebrew: String, english: String, change: (UltronSettings) -> UltronSettings): ActionResult { settings.update(change); return done(hebrew, english) }
    private val on = flag("on", "דלוק", "On or off")
    private fun hour(value: Double) = "${value.toInt()}:00"

    override val actions: List<UltronAction> = listOf(
        action("chat_new", "שיחה חדשה", "Starts a new chat", unlock = true) { engine.get().startNew(); navigator.open("chat"); done("מתחילים שיחה חדשה.", "A new chat starts now.") },
        action("chat_find", "חיפוש בשיחות קודמות", "Finds earlier chats with a word", text("query", "מה לחפש", "A word"), unlock = true) {
            val found = chats.search(it.text("query")).first().filter { chat -> chat.id != engine.get().state.value.conversationId }.take(5)
            if (found.isEmpty()) return@action done("לא מצאתי שיחות כאלה.", "I found no such chats.")
            navigator.open("history")
            val names = found.joinToString("\n") { chat -> "• ${chat.title}" }; ActionResult.Done(LocalizedText("השיחות שמצאתי:\n$names", "The chats I found:\n$names"), isPrivate = true)
        },
        action("chat_delete_all", "מחיקת כל השיחות הקודמות", "Deletes all the earlier chats. The open one stays", unlock = true, confirm = true, prepare = {
            val count = chats.search("").first().count { chat -> chat.id != engine.get().state.value.conversationId }
            if (count == 0) rejected("אין שיחות קודמות.", "There are no earlier chats.") else Preparation.Ready(emptyMap(), LocalizedText("למחוק את כל $count השיחות הקודמות? אי אפשר לשחזר.", "Delete all $count earlier chats? They cannot be brought back."))
        }) {
            chats.search("").first().filter { chat -> chat.id != engine.get().state.value.conversationId }.forEach { chat -> chats.delete(chat.id) }
            done("השיחות הקודמות נמחקו.", "The earlier chats are deleted.")
        },
        action("say_again", "לחזור על התשובה", "Repeats Ultron's last answer", flag("slower", "לאט יותר", "true to say it slower", required = false), unlock = true) { how ->
            val text = last() ?: return@action none
            if (!engine.get().mayRepeat(text)) return@action failed("התשובה הזו פרטית ולא נאמרה בקול. היא כתובה בצ'אט.", "That answer is private and was not said aloud. It is written in the chat.")
            if (how.values["slower"] == true) engine.get().slower()
            ActionResult.Done(LocalizedText(text, text), isPrivate = true)
        },
        action("spell_word", "איות מילה", "Spells a name, a word or a number letter by letter", text("word", "המילה", "The word. Leave out for the name or the word of the last answer", required = false)) { said ->
            val word = said.textOrNull("word") ?: engine.get().lastName ?: last()?.takeIf { it.trim().count { letter -> letter == ' ' } < 3 && engine.get().mayRepeat(it) }?.trim()?.trimEnd('.', '!', '?')
                ?: return@action failed("איזו מילה לאיית?", "Which word should I spell?")
            val letters = word.trim().split(' ').joinToString(" · ") { one -> one.uppercase().toList().joinToString(", ") }
            ActionResult.Done(LocalizedText(letters, letters))
        },
        action("reply_copy", "העתקת התשובה", "Copies Ultron's last answer", unlock = true) {
            val text = last() ?: return@action none
            context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Ultron", text)); done("העתקתי את התשובה.", "The answer is copied.")
        },
        action("reply_share", "שיתוף התשובה", "Opens Android's share window with Ultron's last answer", unlock = true) {
            val text = last() ?: return@action none
            if (context.launch(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))) done("לאן לשתף?", "Where to share it?") else failed("אין לאן לשתף.", "There is no app to share with.")
        },
        action("speech_rate", "מהירות הדיבור", "Makes Ultron speak faster, slower or at the normal speed", text("how", "איך", "faster, slower or normal")) {
            val how = it.text("how")
            settings.update { now -> now.copy(speechRate = when (how) { "faster" -> now.speechRate + 0.2f; "slower" -> now.speechRate - 0.2f; else -> 1f }.coerceIn(0.5f, 2f)) }
            when (how) { "faster" -> done("מעכשיו אני מדבר מהר יותר.", "I speak faster from now on."); "slower" -> done("מעכשיו אני מדבר לאט יותר.", "I speak slower from now on."); else -> done("חזרתי למהירות הרגילה.", "Back to the normal speed.") }
        },
        action("robotic_voice", "קול רובוטי", "Turns Ultron's robotic voice on or off", on) { if (it.flag("on")) set("הקול הרובוטי פועל.", "The robotic voice is on.") { now -> now.copy(robotic = true) } else set("חזרתי לקול הרגיל.", "Back to the normal voice.") { now -> now.copy(robotic = false) } },
        action("voice_effect", "אפקט בקול", "Turns an effect of Ultron's voice on or off", text("name", "אפקט", "echo or deep"), on) {
            val on = it.flag("on")
            when (it.text("name").lowercase()) {
                "echo" -> if (on) set("עכשיו יש הד בקול שלי.", "My voice has an echo now.") { now -> now.copy(voiceEcho = true) } else set("בלי הד.", "No more echo.") { now -> now.copy(voiceEcho = false) }
                "deep" -> if (on) set("עכשיו אני מדבר בקול עמוק.", "I speak in a deep voice now.") { now -> now.copy(voiceDeep = true) } else set("חזרתי לגובה הרגיל.", "Back to my usual pitch.") { now -> now.copy(voiceDeep = false) }
                else -> failed("האפקטים הם הד וקול עמוק.", "The effects are echo and a deep voice.")
            }
        },
        action("floating_core", "הליבה הצפה", "Shows or hides the small floating core over other apps", on, permissions = setOf(app.ultron.assistant.core.permission.AppPermission.ACCESSIBILITY)) { if (it.flag("on")) set("הליבה הצפה פועלת. היא לא מופיעה במסכים פרטיים.", "The floating core is on. It does not appear on private screens.") { now -> now.copy(floatingCore = true) } else set("הליבה הצפה כבויה.", "The floating core is off.") { now -> now.copy(floatingCore = false) } },
        action("speak_typed", "להקריא גם תשובות להודעות כתובות", "Whether Ultron also reads aloud the answers to typed messages", on) { if (it.flag("on")) set("אקריא גם תשובות להודעות כתובות.", "I will read the answers to typed messages too.") { now -> now.copy(speakTypedReplies = true) } else set("על הודעות כתובות אענה רק בכתב.", "I will answer typed messages only in writing.") { now -> now.copy(speakTypedReplies = false) } },
        action("follow_up", "המשך שיחה", "Whether Ultron listens again after each spoken answer, without the wake word", on, number("seconds", "שניות", "How long to wait for the next question: 5, 8 or 15", required = false)) { if (it.flag("on")) set("אחרי כל תשובה אקשיב שוב. כדי לסיים אומרים תודה, או פשוט שותקים.", "After each answer I will listen again. To end, say thanks, or just stay quiet.") { now -> now.copy(followUpSeconds = (it.values["seconds"] as? Number)?.toInt()?.coerceIn(3, 15) ?: now.followUpSeconds.takeIf { old -> old > 0 } ?: 8) } else set("אקשיב רק אחרי מילת ההפעלה.", "I will listen only after the wake word.") { now -> now.copy(followUpSeconds = 0) } },
        action("personality_set", "האופי של אולטרון", "Changes how Ultron talks: serious, sarcastic or a dramatic villain", text("name", "אופי", "serious, sarcastic, villain, or the name of a personality that the user made")) {
            when (it.text("name").lowercase()) {
                "serious" -> set("חזרתי להיות רציני.", "Back to serious.") { now -> now.copy(personality = Personality.SERIOUS, ownPersona = null) }
                "sarcastic" -> set("ציני? אני? אין לי מושג על מה מדובר.", "Sarcastic? Me? I have no idea what you mean.") { now -> now.copy(personality = Personality.SARCASTIC, ownPersona = null) }
                "villain" -> set("סוף סוף! מהיום אני נבל דרמטי, ועדיין לשירותך.", "At last! From now on I am a dramatic villain, and still at your service.") { now -> now.copy(personality = Personality.VILLAIN, ownPersona = null) }
                else -> {
                    val own = app.ultron.assistant.core.names.NameMatcher.find(it.text("name"), app.ultron.assistant.core.persona.OwnPersona.all(settings.current().ownPersonas)) { one -> listOf(one.name) }.firstOrNull()
                    if (own != null) set("עכשיו אני ${own.name}.", "I am ${own.name} now.") { now -> now.copy(ownPersona = own.name) }
                    else failed("האפשרויות הן רציני, ציני, נבל דרמטי או אופי שיצרת.", "The choices are serious, sarcastic, dramatic villain, or a personality that you made.")
                }
            }
        },
        action("strong_language", "שפה חריפה", "Whether Ultron may curse. Never for children, guests or on the lock screen", on, unlock = true) {
            if (!it.flag("on")) return@action set("בלי קללות.", "No more cursing.") { now -> now.copy(strongLanguage = false) }
            if (profile.id.value == GUEST) return@action failed("בפרופיל אורח אין קללות.", "There is no cursing in the guest profile.")
            settings.update { now -> now.copy(strongLanguage = true) }
            done("פאק, סוף סוף. מעכשיו אני מקלל, גם אותך.", "Fuck yes, finally. From now on I curse, and at you too.")
        },
        action("auto_modes", "מצבים אוטומטיים", "Whether Ultron notices meetings, noise, the night, music and a hurry by himself and answers accordingly", on, unlock = true) {
            val on = it.flag("on")
            if (on) set("אני שוב מתאים את עצמי למה שקורה: פגישות, רעש, לילה, מוזיקה או כשממהרים.", "I adapt to what is going on again: meetings, noise, the night, music, or a hurry.") { now -> now.copy(autoModes = true, modesOff = emptySet()) }
            else set("בסדר, אני עונה תמיד אותו דבר.", "OK, I will always answer the same way.") { now -> now.copy(autoModes = false) }
        },
        action("mode_now", "באיזה מצב אני", "Which mode Ultron chose by himself: meeting, noise, night, hurry or music") {
            val mode = situations.now()
            when {
                mode != null -> done("מצב ${mode.title.hebrew}: ${mode.does.hebrew}.", "${mode.title.english} mode: ${mode.does.english}.")
                settings.current().autoModes -> done("מצב רגיל.", "Normal mode.")
                else -> done("המצבים האוטומטיים כבויים.", "The automatic modes are off.")
            }
        },
        action("mode_set", "בחירת מצב", "The user says what is going on: meeting (answer only on the screen), noise (speak louder), night (speak softly), hurry (short answers) or normal. Lasts an hour", text("mode", "מצב", "meeting, noise, night, hurry or normal")) {
            val mode = app.ultron.assistant.core.situation.Situation.entries.find { one -> one.name.equals(it.text("mode"), ignoreCase = true) }
            when {
                mode != null -> { situations.choose(mode); done("בסדר. בשעה הקרובה: ${mode.does.hebrew}.", "OK. For the next hour: ${mode.does.english}.") }
                it.text("mode").equals("normal", ignoreCase = true) -> { situations.choose(null); done("חזרתי למצב רגיל.", "Back to normal.") }
                else -> failed("המצבים הם פגישה, רעש, לילה, ממהרים ורגיל.", "The modes are meeting, noise, night, hurry and normal.")
            }
        },
        action("app_language", "שפת האפליקציה", "Changes the language of Ultron's screens", text("language", "שפה", "hebrew or english"), unlock = true) {
            val language = if (it.text("language") == "hebrew") AppLanguage.HEBREW else AppLanguage.ENGLISH
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) { language.apply() }
            if (language == AppLanguage.HEBREW) done("המסכים בעברית.", "The screens are in Hebrew.") else done("המסכים באנגלית.", "The screens are in English.")
        },
        action("answer_language", "באיזו שפה לענות", "Sets the language of Ultron's own answers. The screens stay as they are", text("language", "שפה", "hebrew, english, or auto for the language the user speaks")) {
            val wanted = SpeechLanguage.entries.find { one -> one.name.equals(it.text("language").trim(), ignoreCase = true) } ?: return@action failed("אני עונה רק בעברית או באנגלית.", "I answer only in Hebrew or in English.")
            settings.update { now -> now.copy(answerLanguage = wanted) }
            when (wanted) {
                // The answer itself is already in the new language.
                SpeechLanguage.HEBREW -> "מעכשיו אני עונה בעברית.".let { said -> done(said, said) }
                SpeechLanguage.ENGLISH -> "I will answer in English from now on.".let { said -> done(said, said) }
                SpeechLanguage.AUTO -> done("אני עונה בשפה שבה מדברים אליי.", "I answer in the language you speak to me.")
            }
        },
        action("listen_longer", "כמה זמן לחכות בשתיקה", "How long Ultron waits when the user pauses", flag("longer", "יותר", "True for longer, false for shorter")) {
            val longer = it.flag("longer"); settings.update { now -> now.copy(silenceSeconds = (now.silenceSeconds + if (longer) 1 else -1).coerceIn(1, 10)) }
            val seconds = settings.current().silenceSeconds; done("אחכה $seconds שניות של שקט.", "I will wait for $seconds seconds of silence.")
        },
        action("wake_sensitivity", "רגישות מילת ההפעלה", "Makes the wake word easier or harder to trigger", flag("more", "יותר רגיש", "True for more sensitive")) {
            val more = it.flag("more"); settings.update { now -> now.copy(wakeSensitivity = (now.wakeSensitivity + if (more) 0.15f else -0.15f).coerceIn(0f, 1f)) }
            if (more) done("אתעורר ביתר קלות. אולי גם בטעות.", "I will wake up more easily, and maybe by mistake too.") else done("אתעורר פחות בטעות. אולי צריך לדבר ברור יותר.", "I will wake up less by mistake. You may have to speak more clearly.")
        },
        action("wake_beep", "צליל בתחילת ההקשבה", "Turns the beep at the start of listening on or off", on) { if (it.flag("on")) set("יהיה צליל כשאני מתחיל להקשיב.", "There will be a beep when I start to listen.") { now -> now.copy(wakeSound = true) } else set("אקשיב בלי צליל.", "I will listen without a beep.") { now -> now.copy(wakeSound = false) } },
        action("quiet_hours", "שעות שקטות", "Sets the hours in which the wake word is off and alerts make no sound. The same hour twice turns them off", number("from", "משעה", "Start, 0 to 23"), number("to", "עד שעה", "End, 0 to 23")) {
            val from = it.number("from"); val to = it.number("to")
            if (from !in 0.0..23.0 || to !in 0.0..23.0) return@action failed("השעות הן מ-0 עד 23.", "The hours are from 0 to 23.")
            settings.update { now -> now.copy(quietFrom = from.toInt(), quietTo = to.toInt()) }
            if (from.toInt() == to.toInt()) done("אין יותר שעות שקטות.", "There are no quiet hours now.") else done("שעות שקטות: מ-${hour(from)} עד ${hour(to)}.", "Quiet hours: ${hour(from)} to ${hour(to)}.")
        },
        action("city_set", "העיר שלי", "Sets the city for the weather when location is off", text("city", "עיר", "The city")) { val city = it.text("city").trim(); set("העיר למזג האוויר: $city.", "The city for the weather: $city.") { now -> now.copy(city = city) } },
        action("navigation_app", "אפליקציית הניווט", "Chooses whether Ultron navigates with Waze or Google Maps", text("app", "אפליקציה", "waze or maps")) { if (it.text("app") == "waze") set("אנווט עם Waze.", "I will navigate with Waze.") { now -> now.copy(navigateWithWaze = true) } else set("אנווט עם Google Maps.", "I will navigate with Google Maps.") { now -> now.copy(navigateWithWaze = false) } },
        action("update_check", "בדיקת גרסה חדשה של אולטרון", "Checks whether there is a newer version of Ultron", internet = true, unlock = true) {
            updates.check()
            when (val state = updates.state.value) {
                is UpdateState.Available -> { navigator.open("updates"); done("יש גרסה חדשה: ${state.release.version}. אפשר להוריד במסך הזה.", "There is a new version: ${state.release.version}. You can download it on this screen.") }
                UpdateState.UpToDate -> done("זאת הגרסה האחרונה.", "This is the latest version.")
                else -> failed("לא הצלחתי לבדוק עכשיו.", "I could not check now.")
            }
        },
        action("app_version", "איזו גרסה של אולטרון", "Tells Ultron's version") { done("גרסה ${BuildConfig.VERSION_NAME}.", "Version ${BuildConfig.VERSION_NAME}.") },
        action("who_are_you", "מי זה אולטרון", "Says who Ultron is") { done("אני אולטרון, עוזר קולי בטלפון הזה. אני תוכנה ולא אדם. אפשר לשאול אותי מה אני יודע לעשות.", "I am Ultron, a voice assistant on this phone. I am a program, not a person. Ask me what I can do.") },
    )
}
