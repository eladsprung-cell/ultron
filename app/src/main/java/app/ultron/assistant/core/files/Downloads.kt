package app.ultron.assistant.core.files

import android.app.DownloadManager
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import app.ultron.assistant.core.messages.Alerts
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** [alert] is the browser's own "download finished" notification, which opens the file. */
data class Download(val name: String, val time: Long, val file: FoundFile? = null, val alert: String? = null) {
    val installs get() = file?.type == "application/vnd.android.package-archive" || INSTALLS.containsMatchIn(name)
    private companion object { val INSTALLS = Regex("""\.(?:apk|apks|xapk|apkm)\b""", RegexOption.IGNORE_CASE) }
}

/**
 * What Android shows of the downloads: pictures, videos and sound in the Download folder, documents in folders the user picked, and finished downloads that still have a notification.
 * Other documents of other apps are hidden from every ordinary app, so the phone's own downloads page is the way to those.
 */
class Downloads @Inject constructor(@param:ApplicationContext private val context: Context, private val finder: FileFinder, private val alerts: Alerts) {
    suspend fun last(): Download? {
        val told = alerts.now.value.filter { LOADERS.containsMatchIn(it.app) && DONE.containsMatchIn(words(it)) }.maxByOrNull { it.time }?.let { one ->
            Download((listOf(one.title) + one.lines.map { it.text }).firstOrNull { FILE.containsMatchIn(it) }?.let { FILE.find(it)!!.value.trim() } ?: one.title, one.time, alert = one.key)
        }
        val seen = media()
        val picked = finder.find(FileWish(FileKind.FILE), 1).firstOrNull()?.let { Download(it.name, it.time, it) }
        return listOfNotNull(told, seen, picked).maxByOrNull { it.time }
    }

    private fun words(one: app.ultron.assistant.core.messages.Alert) = one.title + " " + one.lines.joinToString(" ") { it.text }

    private suspend fun media(): Download? = withContext(Dispatchers.IO) {
        val table = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val columns = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.MIME_TYPE, MediaStore.MediaColumns.DATE_ADDED, MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.OWNER_PACKAGE_NAME)
        runCatching {
            context.contentResolver.query(table, columns, "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE 'Download/%' AND ${MediaStore.MediaColumns.IS_PENDING} = 0 AND ${MediaStore.MediaColumns.MIME_TYPE} IS NOT NULL", null, "${MediaStore.MediaColumns.DATE_ADDED} DESC")?.use { row ->
                while (row.moveToNext()) {
                    val name = row.getString(1).orEmpty()
                    if (!FileRules.allowed(row.getString(4).orEmpty(), name, row.getString(5))) continue
                    val time = row.getLong(3) * 1_000
                    return@use Download(name, time, FoundFile(ContentUris.withAppendedId(table, row.getLong(0)).toString(), name, row.getString(2) ?: "*/*", time))
                }
                null
            }
        }.getOrNull()
    }

    /** Opens it with the app that fits. An app file is never opened here. */
    fun open(one: Download): Boolean {
        if (one.installs) return false
        one.alert?.let { return alerts.open(it) }
        val file = one.file ?: return false
        return start(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(file.uri), file.type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }

    /** The phone's own page. */
    fun page() = start(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))
    private fun start(intent: Intent) = runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess

    private companion object {
        val LOADERS = Regex("""^(?:com\.android\.providers\.downloads|com\.android\.chrome|com\.chrome\.|com\.sec\.android\.app\.sbrowser|org\.mozilla\.|com\.microsoft\.emmx|com\.opera\.|com\.brave\.|com\.duckduckgo\.)""")
        val DONE = Regex("""download(?:ed)? (?:complete|finished|successful)|file downloaded|downloaded|ההורדה (?:הושלמה|הסתיימה)|הורד|הקובץ ירד""", RegexOption.IGNORE_CASE)
        val FILE = Regex("""[^/\\:*?"<>|\n]+\.[A-Za-z0-9]{2,5}\b""")
    }
}
