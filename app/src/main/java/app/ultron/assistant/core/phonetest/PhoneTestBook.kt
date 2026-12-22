package app.ultron.assistant.core.phonetest

import android.content.Context
import android.speech.SpeechRecognizer
import androidx.core.content.edit
import app.ultron.assistant.BuildConfig
import app.ultron.assistant.core.ErrorLog
import app.ultron.assistant.core.action.ActionRegistry
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.backup.Diagnostics
import app.ultron.assistant.core.brain.Brain
import app.ultron.assistant.core.brain.BrainEvent
import app.ultron.assistant.core.brain.BrainException
import app.ultron.assistant.core.brain.BrainRequest
import app.ultron.assistant.core.brain.BrainTurn
import app.ultron.assistant.core.command.ActionPicker
import app.ultron.assistant.core.command.CommandEngine
import app.ultron.assistant.core.control.Screen
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.permission.PermissionManager
import app.ultron.assistant.core.security.ApiKeyStore
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.speech.Speaker
import app.ultron.assistant.core.speech.VoiceStatus
import app.ultron.assistant.core.update.UpdateRepository
import app.ultron.assistant.core.update.UpdateState
import app.ultron.assistant.core.wake.Wake
import app.ultron.assistant.core.wake.isDefaultAssistant
import app.ultron.assistant.ui.nav.SettingsRoute
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withTimeoutOrNull

/** Remembers the answers, so the test goes on from the same place on another day. They stay on the phone until copied. */
@Singleton
class PhoneTestBook @Inject constructor(@param:ApplicationContext context: Context) {
    private val file = context.getSharedPreferences("phone_test", Context.MODE_PRIVATE)
    val results = MutableStateFlow(read())

    private fun read(): Map<String, TestResult> = PHONE_TESTS.mapNotNull { test ->
        val answer = TestAnswer.entries.find { it.name == file.getString("answer.${test.id}", null) } ?: return@mapNotNull null
        test.id to TestResult(answer, file.getString("note.${test.id}", "").orEmpty(), file.getString("version.${test.id}", "").orEmpty())
    }.toMap()

    fun answer(id: String, answer: TestAnswer, note: String) {
        file.edit { putString("answer.$id", answer.name).putString("note.$id", note.trim()).putString("version.$id", BuildConfig.VERSION_NAME) }
        results.value = read()
    }

    fun startOver() {
        file.edit { clear() }
        results.value = emptyMap()
    }
}

/** What the app found by itself. [note] says what is wrong. [optional] is off by choice, and not a fault. */
data class SelfCheck(val id: String, val title: LocalizedText, val good: Boolean, val note: LocalizedText, val route: String? = null, val optional: Boolean = false)

/** Everything about this phone that does not need a person. */
class SelfChecks @Inject constructor(
    @param:ApplicationContext private val context: Context, private val permissions: PermissionManager, private val settings: SettingsStore, private val commands: CommandEngine,
    private val key: ApiKeyStore, private val brain: Brain, private val speaker: Speaker, private val updates: UpdateRepository, private val wake: Wake, private val screen: Screen, private val picker: ActionPicker,
    private val actions: ActionRegistry,
) {
    suspend fun run(): List<SelfCheck> = listOf(
        check("commands", "הפקודות נטענו", "Commands loaded") {
            val calls = commands.think { parse("set a timer for 5 minutes") + parse("שים טיימר ל-5 דקות") }
            if (calls.count { it.id == "timer_start" } == 2) null else say("פקודה פשוטה לא זוהתה.", "A simple command was not recognized.")
        },
        check("crashes", "אין קריסות בגרסה הזאת", "No crashes in this version") {
            val installed = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
            val since = java.time.Instant.ofEpochMilli(installed).atZone(java.time.ZoneId.systemDefault()).toLocalDateTime().toString()
            val crashes = ErrorLog.read().count { " crash:" in it && it.substringBefore(' ') >= since.take(19) }
            if (crashes == 0) null else say("נסגר $crashes פעמים. הפרטים יהיו בדוח.", "It closed $crashes times. The report has the details.")
        },
        check("storage", "שמירה בטלפון", "Saving on the phone") {
            val file = File(context.filesDir, "phone_test_check")
            file.writeText("ok")
            val read = file.readText()
            file.delete()
            if (read == "ok" && context.filesDir.usableSpace > 200_000_000) null else say("כמעט אין מקום פנוי.", "There is almost no free space.")
        },
        check("updates", "החיבור לדף העדכונים", "Connection to the updates page") {
            updates.check()
            when (val state = updates.state.value) {
                is UpdateState.Failed -> say("לא הצליח: ${state.error}", "Failed: ${state.error}")
                is UpdateState.Available -> say("יש גרסה חדשה: ${state.release.version}. כדאי להתקין לפני הבדיקה.", "There is a new version: ${state.release.version}. Install it before testing.")
                else -> null
            }
        }.copy(route = SettingsRoute.UPDATES),
        check("speech", "זיהוי דיבור", "Speech recognition") {
            if (SpeechRecognizer.isRecognitionAvailable(context)) null else say("אין בטלפון שירות דיבור.", "The phone has no speech service.")
        }.copy(route = SettingsRoute.VOICE),
        voice(Language.HEBREW, "קול בעברית", "Hebrew voice"),
        voice(Language.ENGLISH, "קול באנגלית", "English voice"),
        check("permissions", "ההרשאות החשובות", "The important permissions") {
            val off = NEEDED.filterNot(permissions::isGranted)
            if (off.isEmpty()) null else say("כבויות: ", "Off: ").let { text -> LocalizedText(text.hebrew + off.joinToString { title(it, Language.HEBREW) }, text.english + off.joinToString { title(it, Language.ENGLISH) }) }
        }.copy(route = SettingsRoute.PERMISSIONS),
        check("accessibility", "שליטה במסך מחוברת", "Screen control is connected") {
            when {
                screen.ready -> null
                permissions.isGranted(AppPermission.ACCESSIBILITY) -> say("ההרשאה פעילה, אבל אנדרואיד לא חיבר אותה. מכבים ומפעילים שוב.", "The permission is on, but Android did not connect it. Turn it off and on again.")
                else -> say("כבויה. בלעדיה אין שליטה באפליקציות והכתבה.", "Off. Without it there is no control of apps and no dictation.")
            }
        }.copy(route = SettingsRoute.PERMISSIONS),
        check("wake", "מילת ההפעלה מקשיבה", "The wake word is listening") {
            val status = wake.status.value
            when {
                !settings.current().wakeOn -> say("כבויה.", "Off.")
                !status.running -> say("אמורה לפעול, אבל נעצרה.", "It should be running, but it stopped.")
                status.paused != null && status.paused != app.ultron.assistant.core.wake.PauseReason.BUSY -> say("בהפסקה: ${status.paused}", "Paused: ${status.paused}")
                else -> null
            }
        }.copy(route = SettingsRoute.WAKE),
        check("assistant", "תמיד פעיל: אולטרון הוא העוזר", "Always on: Ultron is the assistant") {
            if (isDefaultAssistant(context)) null else say("עוד לא. בלי זה צריך לפעמים לגעת בהתראה.", "Not yet. Without it you sometimes have to tap a notification.")
        }.copy(route = SettingsRoute.WAKE, optional = true),
        check("gemini", "תשובה מ-Gemini", "An answer from Gemini") {
            if (actions.kids) return@check say("לא נבדק במצב ילדים.", "Not checked in Kids Mode.")
            if (!key.hasKey.value) return@check say("אין מפתח.", "There is no key.")
            try {
                if (brain.models().isEmpty()) return@check say("המפתח לא נותן אף מודל.", "The key gives no model.")
                // The list of models came even when every question failed, so this asks a real one, the way the chat does. Nothing it asks for is done.
                val question = "Why is the sky blue? Answer in five words."
                val request = BrainRequest("You are Ultron, a voice assistant.", listOf(BrainTurn(true, question)), commands.think { picker.pick(listOf(question)) }, needsCloud = true)
                val answered = withTimeoutOrNull(40_000) { brain.reply(request) { _, _ -> "" }.firstOrNull { it is BrainEvent.Text } }
                if (answered == null) say("לא הגיעה תשובה.", "No answer arrived.") else null
            } catch (e: BrainException) { say("לא עבד: ${e.error}", "Did not work: ${e.error}") }
        }.copy(route = SettingsRoute.BRAIN, optional = !key.hasKey.value),
    )

    private suspend fun voice(language: Language, hebrew: String, english: String) = check("voice_${language.tag}", hebrew, english) {
        when (val status = speaker.status(language)) {
            VoiceStatus.READY -> null
            else -> say("לא מוכן: $status", "Not ready: $status")
        }
    }.copy(route = SettingsRoute.VOICE)

    /** [find] gives what is wrong, or null when all is well. A check that breaks is a finding too. */
    private suspend fun check(id: String, hebrew: String, english: String, find: suspend () -> LocalizedText?): SelfCheck {
        val wrong = try { find() } catch (stopped: CancellationException) { throw stopped } catch (e: Exception) {
            ErrorLog.note("check $id", e)
            say("הבדיקה נכשלה: ${e.javaClass.simpleName}", "The check failed: ${e.javaClass.simpleName}")
        }
        return SelfCheck(id, LocalizedText(hebrew, english), wrong == null, wrong ?: say("תקין", "Fine"))
    }

    private fun say(hebrew: String, english: String) = LocalizedText(hebrew, english)

    private fun title(permission: AppPermission, language: Language): String {
        val configuration = android.content.res.Configuration(context.resources.configuration).apply { setLocale(java.util.Locale.forLanguageTag(language.tag)) }
        return context.createConfigurationContext(configuration).getString(permission.title)
    }

    private companion object {
        val NEEDED = listOf(AppPermission.MICROPHONE, AppPermission.NOTIFICATIONS, AppPermission.EXACT_ALARMS, AppPermission.BATTERY, AppPermission.OVERLAY, AppPermission.FULL_SCREEN, AppPermission.CONTACTS, AppPermission.PHONE, AppPermission.NOTIFICATION_ACCESS)
    }
}

/** The text to paste in Claude Code. Always in English, except for the notes, which the user wrote. */
class PhoneTestReport @Inject constructor(private val book: PhoneTestBook, private val diagnostics: Diagnostics) {
    suspend fun text(checks: List<SelfCheck>): String = buildString {
        val results = book.results.value
        appendLine("ULTRON PHONE TEST")
        fun count(answer: TestAnswer) = results.values.count { it.answer == answer }
        appendLine("Works ${count(TestAnswer.WORKS)}, doesn't work ${count(TestAnswer.BROKEN)}, skipped ${count(TestAnswer.SKIPPED)}, not tested ${PHONE_TESTS.size - results.size}")
        listOf(TestAnswer.BROKEN to "DOESN'T WORK", TestAnswer.WORKS to "WORKS", TestAnswer.SKIPPED to "SKIPPED").forEach { (answer, title) ->
            val these = PHONE_TESTS.filter { results[it.id]?.answer == answer }
            if (these.isEmpty()) return@forEach
            appendLine().appendLine(title)
            these.forEach { test ->
                val result = results.getValue(test.id)
                val old = if (result.version == BuildConfig.VERSION_NAME) "" else " [in ${result.version}]"
                appendLine("- ${test.id}: ${test.title.english}$old${result.note.takeIf { it.isNotEmpty() }?.let { ". Note: ${it.replace('\n', ' ')}" }.orEmpty()}")
            }
        }
        appendLine().appendLine("CHECKED BY THE APP")
        checks.forEach { appendLine("- ${it.id}: ${if (it.good) "fine" else it.note.english}") }
        appendLine().appendLine("THE PHONE")
        append(diagnostics.text())
    }
}
