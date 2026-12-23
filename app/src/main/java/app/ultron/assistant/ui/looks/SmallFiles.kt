package app.ultron.assistant.ui.looks

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import app.ultron.assistant.core.ErrorLog
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Looks and personalities as small text files, to share and to open. */
object SmallFiles {
    /** At most [most] bytes. (readNBytes needs Android 13.) */
    internal fun java.io.InputStream.start(most: Int): String {
        val all = ByteArray(most); var size = 0
        while (size < most) { val more = read(all, size, most - size); if (more < 0) break; size += more }
        return String(all, 0, size)
    }

    /** Only the first letters, because a real one is small. Empty when it cannot be read. */
    suspend fun open(context: Context, from: Uri, most: Int): String = try {
        withContext(Dispatchers.IO) { (context.contentResolver.openInputStream(from) ?: throw IOException()).use { it.start(most * 2 + 1) } }
    } catch (e: IOException) { ErrorLog.note("file", e); "" } catch (e: SecurityException) { ErrorLog.note("file", e); "" }

    /** Null when the phone has no room for it. */
    suspend fun share(context: Context, name: String, ending: String, text: String): Intent? = try {
        val uri = withContext(Dispatchers.IO) {
            val file = File(File(context.cacheDir, "looks").apply { mkdirs() }, name.filter { it.isLetterOrDigit() || it == ' ' || it == '-' }.trim().ifEmpty { "ultron" } + "." + ending)
            file.writeText(text)
            FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        }
        Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/octet-stream").putExtra(Intent.EXTRA_STREAM, uri).apply { clipData = ClipData.newRawUri("", uri) }.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null)
    } catch (e: IOException) { ErrorLog.note("file", e); null } catch (e: IllegalArgumentException) { ErrorLog.note("file", e); null }
}
