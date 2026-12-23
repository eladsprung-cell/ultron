package app.ultron.assistant.core.phone

import android.Manifest
import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.RawContacts
import app.ultron.assistant.core.ErrorLog
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class Written { SAVED, /** The phone's own form is open, and the user saves there. */ FORM, NO }

/** Only adds. It never changes, merges or deletes what is there. */
class ContactWriter @Inject constructor(@param:ApplicationContext private val context: Context) {
    private fun allowed() = context.checkSelfPermission(Manifest.permission.WRITE_CONTACTS) == PackageManager.PERMISSION_GRANTED && context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    suspend fun create(name: String, number: String?, email: String?): Written = withContext(Dispatchers.IO) {
        if (allowed() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA && insert(name, number, email)) Written.SAVED
        else form(Intent(Intent.ACTION_INSERT).setType(ContactsContract.Contacts.CONTENT_TYPE).putExtra(ContactsContract.Intents.Insert.NAME, name), number, email)
    }

    suspend fun addTo(name: String, number: String?, email: String?): Written = withContext(Dispatchers.IO) {
        val found = if (allowed()) contact(name) else null
        if (found != null) {
            val rows = listOfNotNull(number?.let { row(Phone.CONTENT_ITEM_TYPE, Phone.NUMBER, it) }, email?.let { row(Email.CONTENT_ITEM_TYPE, Email.ADDRESS, it) })
            if (attempt { rows.all { row -> context.contentResolver.insert(Data.CONTENT_URI, row.apply { put(Data.RAW_CONTACT_ID, found.second) }) != null } }) return@withContext Written.SAVED
        }
        val id = found?.first
        // Without the permission the phone's own list lets the user pick the contact.
        form(if (id == null) Intent(Intent.ACTION_INSERT_OR_EDIT).setType(ContactsContract.Contacts.CONTENT_ITEM_TYPE) else Intent(Intent.ACTION_EDIT).setDataAndType(ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, id), ContactsContract.Contacts.CONTENT_ITEM_TYPE), number, email)
    }

    private fun row(type: String, column: String, value: String) = ContentValues().apply { put(Data.MIMETYPE, type); put(column, value) }

    private fun form(intent: Intent, number: String?, email: String?): Written {
        number?.let { intent.putExtra(ContactsContract.Intents.Insert.PHONE, it) }
        email?.let { intent.putExtra(ContactsContract.Intents.Insert.EMAIL, it) }
        return if (context.launch(intent.putExtra("finishActivityOnSaveCompleted", true))) Written.FORM else Written.NO
    }

    /** The contact and its part that may be changed. The parts of chat apps are read only. */
    private fun contact(name: String): Pair<Long, Long>? = runCatching {
        val where = "${RawContacts.DISPLAY_NAME_PRIMARY} = ? AND ${RawContacts.DELETED} = 0"
        context.contentResolver.query(RawContacts.CONTENT_URI, arrayOf(RawContacts.CONTACT_ID, RawContacts._ID, RawContacts.ACCOUNT_TYPE), where, arrayOf(name), null)?.use { row ->
            generateSequence { if (row.moveToNext()) Triple(row.getLong(0), row.getLong(1), row.getString(2).orEmpty()) else null }.toList()
                .firstOrNull { one -> CHATS.none { it in one.third } }?.let { it.first to it.second }
        }
    }.getOrNull()

    /** Into the account the user chose for new contacts, so that it is also saved where the others are. */
    private fun insert(name: String, number: String?, email: String?): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA && attempt {
        val chosen = RawContacts.DefaultAccount.getDefaultAccountForNewContacts(context.contentResolver)
        if (chosen.state == RawContacts.DefaultAccount.DefaultAccountAndState.DEFAULT_ACCOUNT_STATE_NOT_SET) return@attempt false
        fun data(type: String, column: String, value: String) = ContentProviderOperation.newInsert(Data.CONTENT_URI).withValueBackReference(Data.RAW_CONTACT_ID, 0).withValue(Data.MIMETYPE, type).withValue(column, value).build()
        val steps = arrayListOf(ContentProviderOperation.newInsert(RawContacts.CONTENT_URI).withValue(RawContacts.ACCOUNT_TYPE, chosen.account?.type).withValue(RawContacts.ACCOUNT_NAME, chosen.account?.name).build(), data(StructuredName.CONTENT_ITEM_TYPE, StructuredName.DISPLAY_NAME, name))
        number?.let { steps += data(Phone.CONTENT_ITEM_TYPE, Phone.NUMBER, it) }
        email?.let { steps += data(Email.CONTENT_ITEM_TYPE, Email.ADDRESS, it) }
        context.contentResolver.applyBatch(ContactsContract.AUTHORITY, steps).firstOrNull()?.uri != null
    }

    private fun attempt(act: () -> Boolean) = try { act() } catch (problem: Exception) { ErrorLog.note("contact", problem); false }
    private companion object { val CHATS = listOf("whatsapp", "telegram", "signal", "viber", "facebook") }
}

/** "dani at gmail dot com", as it is said, becomes an address. Null when it is none. */
fun saidEmail(said: String): String? = said.lowercase().replace(Regex("""\s+(?:at|שטרודל|כרוכית|את)\s+|\s*@\s*"""), "@").replace(Regex("""\s+(?:dot|נקודה)\s+|\s*\.\s*"""), ".").replace(Regex("\\s+"), "")
    .takeIf { Regex("""[a-z0-9._%+-]+@[a-z0-9-]+(?:\.[a-z0-9-]+)+""").matches(it) }
