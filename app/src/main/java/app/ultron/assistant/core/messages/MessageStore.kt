package app.ultron.assistant.core.messages

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Telephony
import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.PrimaryKey
import androidx.room3.Query
import app.ultron.assistant.core.names.NameMatcher
import app.ultron.assistant.core.phone.Contacts
import app.ultron.assistant.core.phone.find
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

enum class ChatApp(val packages: List<String>, val hebrew: String, val english: String) {
    WHATSAPP(listOf("com.whatsapp", "com.whatsapp.w4b"), "וואטסאפ", "WhatsApp"),
    SMS(emptyList(), "SMS", "SMS"),
    TELEGRAM(listOf("org.telegram.messenger", "org.telegram.messenger.web"), "טלגרם", "Telegram");

    companion object {
        fun of(packageName: String) = entries.find { packageName in it.packages }
        /** Understands how people and the AI write the names. */
        fun named(name: String): ChatApp? = when (name.lowercase().trim()) {
            "whatsapp", "וואטסאפ", "ווטסאפ", "ווצאפ", "וואצאפ", "ווטסאפ ביזנס", "wa" -> WHATSAPP
            "telegram", "טלגרם" -> TELEGRAM
            "sms", "text", "text message", "סמס", "אסאמאס", "הודעת טקסט", "מסרון" -> SMS
            else -> null
        }
    }
}

/** A message that arrived as a notification, or that was sent through Ultron. Codes and bank messages are never here. */
@Entity(indices = [Index("app", "person", "time", "text", unique = true)])
data class ChatMessage(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val app: ChatApp,
    /** The person or the group, as the chat app calls it. */
    val person: String,
    /** Who wrote it, in a group. */
    val sender: String,
    val text: String,
    val time: Long,
    val incoming: Boolean,
    val read: Boolean,
)

data class ChatSummary(val app: ChatApp, val person: String, val text: String, val time: Long, val unread: Int)

@Dao
interface ChatMessageDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun add(message: ChatMessage): Long
    @Query("SELECT * FROM ChatMessage WHERE app = :app AND person = :person ORDER BY time, id") fun chat(app: ChatApp, person: String): Flow<List<ChatMessage>>
    @Query(
        """SELECT app, person, text, time, (SELECT COUNT(*) FROM ChatMessage u WHERE u.app = m.app AND u.person = m.person AND u.incoming AND NOT u.read) AS unread
           FROM ChatMessage m WHERE id = (SELECT id FROM ChatMessage l WHERE l.app = m.app AND l.person = m.person ORDER BY time DESC, id DESC LIMIT 1) ORDER BY time DESC""",
    )
    fun chats(): Flow<List<ChatSummary>>
    @Query("SELECT * FROM ChatMessage WHERE incoming AND sender <> person AND sender <> '' AND time > :since ORDER BY time, id") suspend fun inGroups(since: Long): List<ChatMessage>
    @Query("UPDATE ChatMessage SET read = 1 WHERE app = :app AND person = :person") suspend fun markRead(app: ChatApp, person: String)
    @Query("DELETE FROM ChatMessage WHERE app = :app AND person = :person") suspend fun delete(app: ChatApp, person: String)
}

/** Keeps chat messages that arrive as notifications, so that the Messages tab can show them later. */
@Singleton
class IncomingMessages @Inject constructor(private val dao: ChatMessageDao) {
    suspend fun save(alerts: List<Alert>) = alerts.forEach { alert ->
        val app = ChatApp.of(alert.app) ?: return@forEach
        if (!alert.isMessage || alert.title.isBlank()) return@forEach
        // "Dani (3 messages)" and "Family: Dani" are ways in which apps write one and the same chat.
        val person = cleanTitle(alert.title)
        alert.lines.filterNot { MessageFilter.isPrivate(alert.app, it.sender, it.text) }.forEach { line ->
            dao.add(ChatMessage(app = app, person = person, sender = line.sender, text = line.text, time = line.time, incoming = true, read = false))
        }
    }

    companion object {
        fun cleanTitle(title: String) = title.replace(Regex("""\s*\((?:\d+[^)]*|[^)\d]*\d+)\)\s*$"""), "").substringBefore(": ").trim()
    }
}

/** The phone's own SMS messages. Read when needed, never copied. */
interface SmsBox {
    suspend fun chats(): List<ChatSummary>
    suspend fun chat(person: String): List<ChatMessage>
}

class AndroidSmsBox @Inject constructor(@param:ApplicationContext private val context: Context, private val contacts: Contacts) : SmsBox {
    private class Row(val address: String, val text: String, val time: Long, val incoming: Boolean, val read: Boolean)

    private fun allowed(permission: String) = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private suspend fun rows(where: String? = null, values: Array<String>? = null, limit: Int): List<Row> = withContext(Dispatchers.IO) {
        if (!allowed(Manifest.permission.READ_SMS)) return@withContext emptyList()
        val columns = arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.TYPE, Telephony.Sms.READ)
        buildList {
            context.contentResolver.query(Telephony.Sms.CONTENT_URI, columns, where, values, "${Telephony.Sms.DATE} DESC")?.use { rows ->
                while (size < limit && rows.moveToNext()) {
                    add(Row(rows.getString(0) ?: continue, rows.getString(1).orEmpty(), rows.getLong(2), rows.getInt(3) == Telephony.Sms.MESSAGE_TYPE_INBOX, rows.getInt(4) != 0))
                }
            }
        }
    }

    private fun end(number: String) = number.filter(Char::isDigit).takeLast(9).ifEmpty { number.lowercase() }
    private suspend fun names() = if (allowed(Manifest.permission.READ_CONTACTS)) contacts.all().associate { end(it.number) to it.name } else emptyMap()

    override suspend fun chats(): List<ChatSummary> {
        val names = names()
        return rows(limit = 2_000).groupBy { end(it.address) }.map { (end, all) ->
            ChatSummary(ChatApp.SMS, names[end] ?: all[0].address, all[0].text, all[0].time, all.count { it.incoming && !it.read })
        }
    }

    override suspend fun chat(person: String): List<ChatMessage> {
        val ends = (names().filterValues { it == person }.keys + end(person)).toSet()
        return rows(limit = 5_000).filter { end(it.address) in ends }.take(300).reversed().mapIndexed { i, row ->
            ChatMessage(i.toLong() + 1, ChatApp.SMS, person, if (row.incoming) person else "", row.text, row.time, row.incoming, true)
        }
    }
}

/** A person to write to, with a number when there is one. */
data class Recipient(val name: String, val number: String?)

/** Finds who the user means: a contact, or someone who wrote lately and is not in the contacts. */
suspend fun findRecipients(wanted: String, contacts: Contacts, mayRead: Boolean, alerts: List<Alert>): List<Recipient> {
    val known = if (mayRead) contacts.find(wanted).map { Recipient(it.name, it.number) } else emptyList()
    if (known.isNotEmpty()) return known
    val writers = alerts.filter { it.canReply }.map { IncomingMessages.cleanTitle(it.title) }.distinct()
    return NameMatcher.find(wanted, writers) { listOf(it) }.map { Recipient(it, null) }
}
