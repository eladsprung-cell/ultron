package app.ultron.assistant.core.files

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.Telephony
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.command.words
import app.ultron.assistant.core.messages.AndroidMessageSender
import app.ultron.assistant.core.messages.ChatApp
import app.ultron.assistant.core.messages.MessageFilter
import app.ultron.assistant.core.messages.Recipient
import app.ultron.assistant.core.messages.RecorderButtons
import app.ultron.assistant.core.messages.RecorderScreen
import app.ultron.assistant.core.phone.launch
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

enum class FileKind(val hebrew: String, val english: String) { PHOTO("תמונה", "photo"), VIDEO("סרטון", "video"), SCREENSHOT("צילום מסך", "screenshot"), PDF("PDF", "PDF"), FILE("קובץ", "file") }

data class FoundFile(val uri: String, val name: String, val type: String, /** Milliseconds. */ val time: Long)

/** What the user asked for: "the PDF from yesterday". The words that are no time are part of the name. */
data class FileWish(val kind: FileKind, val from: LocalDateTime? = null, val to: LocalDateTime? = null, val name: String = "") {
    companion object {
        private val TIMES: List<Pair<Regex, (LocalDateTime) -> Pair<LocalDateTime, LocalDateTime>>> = listOf(
            r("""this morning|ה?בוקר(?! של)|מהבוקר""") to { it.toLocalDate().let { day -> day.atTime(4, 0) to day.atTime(12, 0) } },
            r("""last night|אתמול בלילה|אמש|מאמש""") to { it.toLocalDate().let { day -> day.minusDays(1).atTime(18, 0) to day.atTime(4, 0) } },
            r("""the day before yesterday|מ?שלשום""") to { it.toLocalDate().minusDays(2).let { day -> day.atStartOfDay() to day.plusDays(1).atStartOfDay() } },
            r("""yesterday|מ?אתמול""") to { it.toLocalDate().minusDays(1).let { day -> day.atStartOfDay() to day.plusDays(1).atStartOfDay() } },
            r("""today|מ?היום""") to { it.toLocalDate().atStartOfDay() to it.plusMinutes(1) },
            r("""(?:this|the last|last|past) week|מ?השבוע(?: האחרון)?""") to { it.minusDays(7) to it.plusMinutes(1) },
            r("""(?:this|the last|last|past) month|מ?החודש(?: האחרון)?""") to { it.minusDays(31) to it.plusMinutes(1) },
        )
        private fun r(pattern: String) = Regex("""(?<![\p{L}\p{N}])(?:$pattern)(?![\p{L}\p{N}])""", RegexOption.IGNORE_CASE)
        private val SMALL = setOf("the", "from", "of", "my", "a", "an", "called", "named", "about", "that", "i", "took", "last", "latest", "newest", "file", "document", "pdf", "with", "name", "של", "מ", "עם", "בשם", "השם", "על", "האחרון", "האחרונה", "שלי", "את", "קובץ", "הקובץ", "המסמך", "מסמך", "שצילמתי")

        fun read(kind: FileKind, text: String, now: LocalDateTime): FileWish {
            val found = TIMES.firstNotNullOfOrNull { (pattern, range) -> pattern.find(text)?.let { it to range(now) } }
            val rest = if (found == null) text else text.removeRange(found.first.range)
            return FileWish(kind, found?.second?.first, found?.second?.second, words(rest).filter { it !in SMALL }.joinToString(" "))
        }
    }
}

/** Looks for files that the user may want. Behind an interface, because tests have no gallery. */
interface FileFinder {
    /** The newest first. Never something from a hidden or secure folder, or from a bank or payment app. */
    suspend fun find(wish: FileWish, most: Int = 60): List<FoundFile>
    /** Folders the user picked for documents, by their names. */
    fun folders(): List<Pair<String, String>>
    fun addFolder(uri: Uri)
    fun removeFolder(uri: String)
}

internal object FileRules {
    private val HIDDEN = Regex("""(?:^|/)\.|secure ?folder|private|hidden|vault|locked|פרטי|מוסתר|כספת""", RegexOption.IGNORE_CASE)
    private val OTHERS = Regex("""bank|payment|wallet|paybox|\bbit\b|password|authenticator""", RegexOption.IGNORE_CASE)
    fun allowed(path: String, name: String, owner: String?) = !HIDDEN.containsMatchIn(path) && !name.startsWith(".") && !OTHERS.containsMatchIn(path) && (owner == null || !OTHERS.containsMatchIn(owner) && !MessageFilter.isBank(owner, "", ""))
}

class AndroidFileFinder @Inject constructor(@param:ApplicationContext private val context: Context) : FileFinder {
    override suspend fun find(wish: FileWish, most: Int) = withContext(Dispatchers.IO) { if (wish.kind == FileKind.PDF || wish.kind == FileKind.FILE) documents(wish, most) else media(wish, most) }

    private fun LocalDateTime.millis() = atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun media(wish: FileWish, most: Int): List<FoundFile> {
        val table = if (wish.kind == FileKind.VIDEO) MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL) else MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        // The day a picture was taken, or the day it arrived when it does not say.
        val time = "COALESCE(${MediaStore.MediaColumns.DATE_TAKEN}, ${MediaStore.MediaColumns.DATE_ADDED} * 1000)"
        val columns = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.MIME_TYPE, MediaStore.MediaColumns.DATE_TAKEN, MediaStore.MediaColumns.DATE_ADDED, MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.OWNER_PACKAGE_NAME)
        val where = mutableListOf("${MediaStore.MediaColumns.IS_PENDING} = 0"); val values = mutableListOf<String>()
        if (wish.from != null && wish.to != null) { where += "$time >= ? AND $time < ?"; values += wish.from.millis().toString(); values += wish.to.millis().toString() }
        if (wish.kind == FileKind.SCREENSHOT) where += "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE '%Screenshots%'"
        val found = mutableListOf<FoundFile>()
        context.contentResolver.query(table, columns, where.joinToString(" AND "), values.toTypedArray(), "$time DESC")?.use { row ->
            while (row.moveToNext() && found.size < most) {
                val name = row.getString(1).orEmpty(); val path = row.getString(5).orEmpty()
                if (!FileRules.allowed(path, name, row.getString(6)) || wish.name.isNotEmpty() && words(wish.name).none { it in name.lowercase() || it in path.lowercase() }) continue
                // "The last photo" is one the user took, not a picture of the screen.
                if (wish.kind == FileKind.PHOTO && path.contains("Screenshots", true)) continue
                found += FoundFile(ContentUris.withAppendedId(table, row.getLong(0)).toString(), name, row.getString(2) ?: "image/*", row.getLong(3).takeIf { it > 0 } ?: (row.getLong(4) * 1000))
            }
        }
        return found
    }

    private fun trees() = context.contentResolver.persistedUriPermissions.filter { it.isReadPermission && DocumentsContract.isTreeUri(it.uri) }.map { it.uri }

    private fun documents(wish: FileWish, most: Int): List<FoundFile> {
        val found = mutableListOf<FoundFile>()
        var seen = 0
        val asked = words(wish.name)
        val from = wish.from?.millis() ?: 0; val to = wish.to?.millis() ?: Long.MAX_VALUE
        for (tree in trees()) {
            val open = ArrayDeque(listOf(DocumentsContract.getTreeDocumentId(tree) to 0))
            while (open.isNotEmpty() && seen < MOST_FILES) {
                val (folder, depth) = open.removeFirst()
                val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                runCatching { context.contentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, folder), columns, null, null, null) }.getOrNull()?.use { row ->
                    while (row.moveToNext()) {
                        seen++
                        val id = row.getString(0); val name = row.getString(1).orEmpty(); val type = row.getString(2).orEmpty(); val time = row.getLong(3)
                        if (!FileRules.allowed(name, name, null)) continue
                        if (type == DocumentsContract.Document.MIME_TYPE_DIR) { if (depth < 5) open += id to depth + 1; continue }
                        if (wish.kind == FileKind.PDF && type != "application/pdf" && !name.endsWith(".pdf", true)) continue
                        if (time !in from until to || !asked.all { it in name.lowercase() }) continue
                        found += FoundFile(DocumentsContract.buildDocumentUriUsingTree(tree, id).toString(), name, type.ifEmpty { "*/*" }, time)
                    }
                }
            }
        }
        return found.sortedByDescending { it.time }.take(most)
    }

    override fun folders() = trees().map { it.toString() to (DocumentsContract.getTreeDocumentId(it).substringAfterLast(':').ifEmpty { "/" }) }
    override fun addFolder(uri: Uri) { runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
    override fun removeFolder(uri: String) { runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION) } }

    private companion object { const val MOST_FILES = 5_000 }
}

enum class FileSent { SENT, WAITING, NOT_POSSIBLE }

/** Hands one file to a chat app, after the user said yes to exactly this file and this person. */
interface FileSender { suspend fun send(file: FoundFile, app: ChatApp?, to: Recipient?): FileSent }

class AndroidFileSender @Inject constructor(@param:ApplicationContext private val context: Context, private val screen: RecorderScreen, private val sender: AndroidMessageSender) : FileSender {
    override suspend fun send(file: FoundFile, app: ChatApp?, to: Recipient?): FileSent {
        val uri = Uri.parse(file.uri)
        val share = Intent(Intent.ACTION_SEND).setType(file.type).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = android.content.ClipData.newRawUri("", uri) }
        val number = to?.number?.let(sender::international)
        when (app) {
            // The user chooses the person in Android's own share window.
            null -> return if (context.launch(Intent.createChooser(share, null).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))) FileSent.WAITING else FileSent.NOT_POSSIBLE
            ChatApp.SMS -> share.setPackage(Telephony.Sms.getDefaultSmsPackage(context)).putExtra("address", to?.number)
            else -> {
                share.setPackage(app.packages.firstOrNull { context.packageManager.getLaunchIntentForPackage(it) != null } ?: return FileSent.NOT_POSSIBLE)
                // Not an official part of WhatsApp. When it ignores this, it shows its own list of chats and nothing is pressed.
                if (app == ChatApp.WHATSAPP && number != null) share.putExtra("jid", "$number@s.whatsapp.net")
            }
        }
        if (!context.launch(share)) return FileSent.NOT_POSSIBLE
        if (app != ChatApp.WHATSAPP || number == null || to.name.isBlank()) return FileSent.WAITING
        // Pressed only when the page with the file shows the right person beside one clear send button.
        repeat(40) {
            delay(300)
            if (screen.app() != share.`package`) return@repeat
            val button = ready(screen.spots(), to.name) ?: return@repeat
            if (!screen.press(button)) return FileSent.WAITING
            repeat(15) { delay(200); if (ready(screen.spots(), to.name) == null) return FileSent.SENT }
            return FileSent.WAITING
        }
        return FileSent.WAITING
    }

    companion object {
        internal fun ready(spots: List<app.ultron.assistant.core.dictation.Spot>, name: String) = RecorderButtons.send(spots)?.takeIf { spots.any { spot -> spot.label.trim().equals(name.trim(), true) } && spots.any { CAPTION.containsMatchIn(it.label) || "caption" in it.id } }
        private val CAPTION = Regex("""caption|כיתוב""", RegexOption.IGNORE_CASE)
    }
}

/** For the question before sending: "photo IMG_1.jpg from today at 17:20". */
internal fun FoundFile.about(kind: FileKind): LocalizedText {
    val at = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(time), ZoneId.systemDefault())
    val day = at.toLocalDate(); val today = java.time.LocalDate.now(); val hour = app.ultron.assistant.core.speech.Say.time(at)
    val date = "${day.dayOfMonth}.${day.monthValue}.${day.year}"
    val hebrew = when (day) { today -> "היום"; today.minusDays(1) -> "מאתמול"; else -> "מ-$date" }
    val english = when (day) { today -> "today"; today.minusDays(1) -> "yesterday"; else -> date }
    return LocalizedText("${kind.hebrew} $hebrew ב-$hour ($name)", "${kind.english} from $english at $hour ($name)")
}
