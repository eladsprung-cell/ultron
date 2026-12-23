package app.ultron.assistant.core.phone

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.RingtoneManager
import android.net.Uri
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import app.ultron.assistant.core.ErrorLog
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class ToneKind(val type: Int) { RINGTONE(RingtoneManager.TYPE_RINGTONE), NOTIFICATION(RingtoneManager.TYPE_NOTIFICATION), ALARM(RingtoneManager.TYPE_ALARM) }
data class Tone(val title: String, val artist: String, val uri: String)

/** The phone's own sounds, and songs that are files on the phone. Nothing is ever downloaded. */
interface Tones {
    suspend fun own(kind: ToneKind): List<Tone>
    suspend fun songs(): List<Tone>
    fun mayReadSongs(): Boolean
    fun mayWrite(): Boolean
    fun mayWriteContacts(): Boolean
    /** True only when the phone really uses the sound now. */
    suspend fun set(kind: ToneKind, uri: String): Boolean
    suspend fun setFor(contact: String, uri: String): Boolean
}

class AndroidTones @Inject constructor(@param:ApplicationContext private val context: Context) : Tones {
    private fun granted(name: String) = context.checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED
    override fun mayReadSongs() = granted(if (android.os.Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE)
    override fun mayWrite() = Settings.System.canWrite(context)
    override fun mayWriteContacts() = granted(Manifest.permission.WRITE_CONTACTS) && granted(Manifest.permission.READ_CONTACTS)

    override suspend fun own(kind: ToneKind): List<Tone> = withContext(Dispatchers.IO) {
        attempt(emptyList()) {
            val manager = RingtoneManager(context).apply { setType(kind.type) }
            manager.cursor.let { row -> buildList { while (row.moveToNext()) add(Tone(row.getString(RingtoneManager.TITLE_COLUMN_INDEX).orEmpty(), "", manager.getRingtoneUri(row.position).toString())) } }
        }
    }

    override suspend fun songs(): List<Tone> = withContext(Dispatchers.IO) {
        if (!mayReadSongs()) return@withContext emptyList()
        attempt(emptyList()) {
            val base = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            val columns = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.DISPLAY_NAME)
            context.contentResolver.query(base, columns, "${MediaStore.Audio.Media.IS_MUSIC} != 0", null, "${MediaStore.Audio.Media.DATE_ADDED} DESC")?.use { row ->
                buildList {
                    while (row.moveToNext() && size < MOST) add(Tone(row.getString(1) ?: row.getString(3).orEmpty().substringBeforeLast('.'), row.getString(2)?.takeIf { it != MediaStore.UNKNOWN_STRING }.orEmpty(), ContentUris.withAppendedId(base, row.getLong(0)).toString()))
                }
            }.orEmpty()
        }
    }

    override suspend fun set(kind: ToneKind, uri: String): Boolean = withContext(Dispatchers.IO) {
        attempt(false) {
            RingtoneManager.setActualDefaultRingtoneUri(context, kind.type, Uri.parse(uri))
            // Android refuses some files without a word, so it is looked up.
            RingtoneManager.getActualDefaultRingtoneUri(context, kind.type)?.let(::plain) == plain(Uri.parse(uri))
        }
    }

    override suspend fun setFor(contact: String, uri: String): Boolean = withContext(Dispatchers.IO) {
        attempt(false) {
            val table = ContactsContract.Contacts.CONTENT_URI
            val ids = context.contentResolver.query(table, arrayOf(ContactsContract.Contacts._ID), "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} = ?", arrayOf(contact), null)?.use { row -> buildList { while (row.moveToNext()) add(row.getLong(0)) } }.orEmpty()
            // Two people with one name: changing the wrong one is worse than changing none.
            val id = ids.singleOrNull() ?: return@attempt false
            context.contentResolver.update(ContentUris.withAppendedId(table, id), ContentValues().apply { put(ContactsContract.Contacts.CUSTOM_RINGTONE, uri) }, null, null) == 1
        }
    }

    /** Without the user number and the extra words that Android adds. */
    private fun plain(uri: Uri) = "${uri.authority?.substringAfter('@')}${uri.path}"
    private fun <T> attempt(otherwise: T, act: () -> T): T = try { act() } catch (problem: Exception) { ErrorLog.note("tones", problem); otherwise }
    private companion object { const val MOST = 5_000 }
}
