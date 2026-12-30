package app.ultron.assistant.core.phone

import android.content.Context
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.Data
import android.telephony.PhoneNumberUtils
import app.ultron.assistant.core.messages.ChatApp
import app.ultron.assistant.core.names.NameMatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ContactNumber(val name: String, val number: String, val type: String, val isDefault: Boolean)

/** A person's row in the phone's contacts that starts a call in another app. The app wrote it there itself. */
data class AppCall(val name: String, val number: String, val row: Long, val type: String, val app: String)

/** Looks up phone numbers. Tests replace this with their own people. */
interface Contacts {
    suspend fun all(): List<ContactNumber>
    /** The contact that the user calls "my brother". */
    suspend fun known(said: String): String? = null
    /** Of several people with one name, the one who is certainly the usual one. All of them when that is not certain. */
    suspend fun usual(names: List<String>): List<String> = names
    /** Who a name that fits nobody probably was. Empty until the user let Ultron learn the contacts. */
    suspend fun guess(said: String, names: List<String>): List<String> = emptyList()
    /** Who can be called with WhatsApp, as WhatsApp itself wrote it in the contacts. */
    suspend fun whatsApp(video: Boolean): List<AppCall> = emptyList()
    /** Names and their email addresses. */
    suspend fun emails(): List<Pair<String, String>> = emptyList()
}

class AndroidContacts @Inject constructor(@param:ApplicationContext private val context: Context, private val relatives: app.ultron.assistant.core.names.Relatives, private val learned: app.ultron.assistant.core.names.KnownPeople) : Contacts {
    override suspend fun known(said: String) = relatives.name(said)
    override suspend fun usual(names: List<String>) = learned.usual(names)
    override suspend fun guess(said: String, names: List<String>) = learned.guess(said, names)

    override suspend fun all(): List<ContactNumber> = withContext(Dispatchers.IO) {
        val columns = arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER, Phone.TYPE, Phone.LABEL, Phone.IS_SUPER_PRIMARY)
        val found = mutableListOf<ContactNumber>()
        context.contentResolver.query(Phone.CONTENT_URI, columns, null, null, null)?.use { rows ->
            while (rows.moveToNext()) {
                val name = rows.getString(0) ?: continue
                val number = rows.getString(1) ?: continue
                val type = Phone.getTypeLabel(context.resources, rows.getInt(2), rows.getString(3)).toString()
                found += ContactNumber(name, number, type, rows.getInt(4) != 0)
            }
        }
        found
    }

    override suspend fun emails(): List<Pair<String, String>> = withContext(Dispatchers.IO) {
        val found = mutableListOf<Pair<String, String>>()
        context.contentResolver.query(Email.CONTENT_URI, arrayOf(Email.DISPLAY_NAME_PRIMARY, Email.ADDRESS), null, null, null)?.use { rows ->
            while (rows.moveToNext()) found += (rows.getString(0) ?: continue) to (rows.getString(1)?.trim()?.takeIf { '@' in it } ?: continue)
        }
        found.distinct()
    }

    override suspend fun whatsApp(video: Boolean) = withContext(Dispatchers.IO) { context.whatsAppRows(video) }
}

/** What WhatsApp wrote in the contacts so that they can start a call. */
internal fun Context.whatsAppRows(video: Boolean): List<AppCall> {
    val kind = if (video) "video.call" else "voip.call"
    val types = ChatApp.WHATSAPP.packages.associateBy { "vnd.android.cursor.item/vnd.$it.$kind" }
    val found = mutableListOf<AppCall>()
    contentResolver.query(
        Data.CONTENT_URI, arrayOf(Data._ID, Data.DISPLAY_NAME, Data.MIMETYPE, Data.DATA1), "${Data.MIMETYPE} IN (${types.keys.joinToString { "?" }})", types.keys.toTypedArray(), null,
    )?.use { rows ->
        while (rows.moveToNext()) {
            val type = rows.getString(2) ?: continue
            // "972501234567@s.whatsapp.net"
            found += AppCall(rows.getString(1) ?: continue, rows.getString(3).orEmpty().substringBefore('@').filter(Char::isDigit), rows.getLong(0), type, types[type] ?: continue)
        }
    }
    // With both WhatsApp and WhatsApp Business, the normal one is used.
    return found.sortedBy { ChatApp.WHATSAPP.packages.indexOf(it.app) }.distinctBy { it.name to it.number }
}

/** A spoken number such as "050 123 4567", or null when it is a name. */
fun asPhoneNumber(text: String): String? {
    val digits = text.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
    return digits.takeIf { it.length >= 3 && text.none(Char::isLetter) }
}

/** The names that fit. What was learned about the contacts settles which Dani is meant, and what a misheard name was. Every call and message still asks with the real name. */
private suspend fun Contacts.fitting(wanted: String, names: List<String>): List<String> {
    val found = NameMatcher.find(wanted, names) { listOf(it) }
    return if (found.isEmpty()) guess(wanted, names) else if (found.size > 1) usual(found) else found
}

/** The addresses of the people that fit [wanted]. */
suspend fun Contacts.findEmails(wanted: String): List<Pair<String, String>> {
    val people = emails().groupBy { it.first }
    val known = known(wanted)
    return (listOfNotNull(known?.takeIf(people::containsKey)).ifEmpty { fitting(known ?: wanted, people.keys.toList()) }).flatMap(people::getValue)
}

/** The people that WhatsApp can call and that fit [wanted]. */
suspend fun Contacts.findWhatsApp(wanted: String, video: Boolean): List<AppCall> {
    val people = whatsApp(video).groupBy { it.name }
    val known = known(wanted)
    return (listOfNotNull(known?.takeIf(people::containsKey)).ifEmpty { fitting(known ?: wanted, people.keys.toList()) }).flatMap(people::getValue)
}

/** The numbers that fit [wanted]. One entry per number, and only the default one of a person who has a default. */
suspend fun Contacts.find(wanted: String): List<ContactNumber> {
    val people = all().groupBy { it.name }
    val known = known(wanted)
    // The exact contact that was chosen, also when others have a similar name.
    return (listOfNotNull(known?.takeIf(people::containsKey)).ifEmpty { fitting(known ?: wanted, people.keys.toList()) }).flatMap { name ->
        val numbers = people.getValue(name).distinctBy { PhoneNumberUtils.stripSeparators(it.number).takeLast(9) }
        numbers.filter { it.isDefault }.take(1).ifEmpty { numbers }
    }
}
