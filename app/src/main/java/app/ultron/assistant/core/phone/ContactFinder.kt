package app.ultron.assistant.core.phone

import android.content.Context
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.telephony.PhoneNumberUtils
import app.ultron.assistant.core.names.NameMatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ContactNumber(val name: String, val number: String, val type: String, val isDefault: Boolean)

/** Looks up phone numbers. Tests replace this with their own people. */
interface Contacts {
    suspend fun all(): List<ContactNumber>
    /** The contact that the user calls "my brother". */
    suspend fun known(said: String): String? = null
}

class AndroidContacts @Inject constructor(@param:ApplicationContext private val context: Context, private val relatives: app.ultron.assistant.core.names.Relatives) : Contacts {
    override suspend fun known(said: String) = relatives.name(said)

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
}

/** A spoken number such as "050 123 4567", or null when it is a name. */
fun asPhoneNumber(text: String): String? {
    val digits = text.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
    return digits.takeIf { it.length >= 3 && text.none(Char::isLetter) }
}

/** The numbers that fit [wanted]. One entry per number, and only the default one of a person who has a default. */
suspend fun Contacts.find(wanted: String): List<ContactNumber> {
    val people = all().groupBy { it.name }
    val known = known(wanted)
    // The exact contact that was chosen, also when others have a similar name.
    return (listOfNotNull(known?.takeIf(people::containsKey)).ifEmpty { NameMatcher.find(known ?: wanted, people.keys.toList()) { listOf(it) } }).flatMap { name ->
        val numbers = people.getValue(name).distinctBy { PhoneNumberUtils.stripSeparators(it.number).takeLast(9) }
        numbers.filter { it.isDefault }.take(1).ifEmpty { numbers }
    }
}
