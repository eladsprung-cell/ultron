package app.ultron.assistant.core.notes

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import app.ultron.assistant.core.control.Screen
import app.ultron.assistant.core.control.ScreenItem
import app.ultron.assistant.core.control.ScreenView
import app.ultron.assistant.core.dictation.FieldResult
import app.ultron.assistant.core.dictation.TextFields
import app.ultron.assistant.core.phone.ScreenControl
import app.ultron.assistant.core.phone.launch
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

enum class NoteApp(val pack: String, val hebrew: String, val english: String) {
    KEEP("com.google.android.keep", "Google Keep", "Google Keep"), SAMSUNG("com.samsung.android.app.notes", "Samsung Notes", "Samsung Notes");
    companion object { fun named(name: String?) = name?.lowercase()?.let { said -> entries.find { it.name.lowercase() == said || "keep" in said && it == KEEP || "קיפ" in said && it == KEEP || ("samsung" in said || "סמסונג" in said) && it == SAMSUNG } } }
}

/**
 * The user's own notes app. A new note goes in with Android's official "share", and the app shows it before it is kept.
 * There is no official way to add to a note that exists, so there Ultron opens it like a finger would. Nothing is ever deleted or replaced.
 */
@Singleton
class OutsideNotes @Inject constructor(@param:ApplicationContext private val context: Context, private val screen: Screen, private val control: ScreenControl, private val fields: TextFields) {
    enum class Result { SAVED, OPEN, NOT_FOUND, SEVERAL, REFUSED }

    fun installed() = NoteApp.entries.filter { context.packageManager.getLaunchIntentForPackage(it.pack) != null }

    suspend fun create(app: NoteApp, title: String?, text: String): Result {
        val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text).setPackage(app.pack).apply { title?.let { putExtra(Intent.EXTRA_SUBJECT, it); putExtra(Intent.EXTRA_TITLE, it) } }
        val create = Intent("com.google.android.gms.actions.CREATE_NOTE").setType("text/plain").putExtra("com.google.android.gms.actions.extra.TEXT", text).putExtra("com.google.android.gms.actions.extra.NAME", title).setPackage(app.pack)
        if (!context.launch(share) && !context.launch(create)) return Result.REFUSED
        if (!screen.ready) return Result.OPEN
        // The app asks before it keeps the note. The user already said yes to these words.
        val save = wait(app) { view -> view.items.filter { it.clickable && SAVE.matches(it.name.trim()) }.singleOrNull() } ?: return Result.OPEN
        if (!screen.tap(save)) return Result.OPEN
        return if (withTimeoutOrNull(4_000) { while (screen.read()?.let { view -> view.app == app.pack && view.items.any { it.clickable && SAVE.matches(it.name.trim()) } } != false) delay(200); true } == true) Result.SAVED else Result.OPEN
    }

    /** Writes below what is already there. */
    suspend fun append(app: NoteApp, title: String, text: String): Result {
        open(app, title).let { if (it != Result.OPEN) return it }
        // Reading the note is not writing yet: a touch on its text opens it for writing.
        if (fields.read() !is FieldResult.Open) body()?.let { control.press(it) || it.performAction(AccessibilityNodeInfo.ACTION_FOCUS) }
        val state = withTimeoutOrNull(3_000) { var now = fields.read(); while (now !is FieldResult.Open || now.state.app != app.pack) { delay(200); now = fields.read() }; now.state } ?: return Result.REFUSED
        val node = body() ?: return Result.REFUSED
        val end = node.text?.length ?: 0
        if (!node.isFocused) node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, Bundle().apply { putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, end); putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, end) })
        delay(150)
        // Anything after the cursor means that the end was not reached. Then nothing is written.
        val now = (fields.read() as? FieldResult.Open)?.state ?: return Result.REFUSED
        if (now.app != state.app || now.after.isNotEmpty()) return Result.REFUSED
        return if (fields.change(0, (if (now.before.isEmpty() || now.before.endsWith("\n")) "" else "\n") + text)) Result.SAVED else Result.REFUSED
    }

    /** The visible text of one note that the user asked for. */
    suspend fun read(app: NoteApp, title: String): Pair<Result, String> {
        open(app, title).let { if (it != Result.OPEN) return it to "" }
        delay(400)
        val view = screen.whole()?.takeIf { it.app == app.pack } ?: return Result.REFUSED to ""
        return Result.OPEN to view.items.filter { it.field || !it.clickable && it.label.length > 2 }.map { it.label.trim() }.filter(String::isNotEmpty).distinct().joinToString("\n").take(2_000)
    }

    private suspend fun open(app: NoteApp, title: String): Result {
        if (!screen.ready) return Result.REFUSED
        val start = context.packageManager.getLaunchIntentForPackage(app.pack)?.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK) ?: return Result.REFUSED
        if (!context.launch(start)) return Result.REFUSED
        wait(app) { it.items.firstOrNull() } ?: return Result.REFUSED
        delay(500)
        var found = these(title)
        if (found.isEmpty()) {
            val search = screen.read()?.items?.firstOrNull { SEARCH.containsMatchIn(it.name) } ?: return Result.NOT_FOUND
            if (!screen.tap(search)) return Result.NOT_FOUND
            val field = wait(app) { view -> view.items.firstOrNull { it.field } } ?: return Result.NOT_FOUND
            if (!screen.type(field, title)) return Result.NOT_FOUND
            screen.enter(field); delay(1_200)
            found = these(title)
        }
        if (found.isEmpty()) return Result.NOT_FOUND
        // Two notes with one name: the user has to choose, so nothing is opened by guess.
        if (found.size > 1) return Result.SEVERAL
        return if (screen.tap(found[0])) Result.OPEN else Result.REFUSED
    }

    private fun these(title: String) = screen.read()?.items.orEmpty().filter { it.clickable && !it.field && isNote(it.label, title) }

    /** The text of the note, which is the biggest place for writing on the screen. */
    private fun body(): AccessibilityNodeInfo? {
        val all = mutableListOf<AccessibilityNodeInfo>()
        fun walk(node: AccessibilityNodeInfo) { if (node.isEditable && !node.isPassword) all += node; for (i in 0 until node.childCount) node.getChild(i)?.let(::walk) }
        control.root?.let(::walk)
        return all.maxByOrNull { val box = android.graphics.Rect(); it.getBoundsInScreen(box); box.top.toLong() + box.height() }
    }

    private suspend fun wait(app: NoteApp, find: (ScreenView) -> ScreenItem?): ScreenItem? = withTimeoutOrNull(6_000) {
        var item: ScreenItem? = null
        while (item == null) { item = screen.read()?.takeIf { it.app == app.pack && !it.hasSecret }?.let(find); if (item == null) delay(250) }
        item
    }

    companion object {
        private val SAVE = Regex("save|done|שמירה|שמור|שמור/י|סיום", RegexOption.IGNORE_CASE)
        private val SEARCH = Regex("""\bsearch\b|חיפוש|חפש""", RegexOption.IGNORE_CASE)
        /** A card says its title first and then its text. */
        internal fun isNote(label: String, title: String): Boolean {
            fun plain(text: String) = text.lowercase().replace(Regex("""[^\p{L}\p{N}\n]+"""), " ").trim()
            val first = plain(label); val wanted = plain(title)
            return wanted.isNotEmpty() && (first == wanted || first.startsWith("$wanted ") || first.startsWith("$wanted\n"))
        }
    }
}
