package app.ultron.assistant.core.data

import app.ultron.assistant.core.routine.RoutineRun
import app.ultron.assistant.core.routine.RoutineDao
import app.ultron.assistant.core.routine.Routine
import app.ultron.assistant.core.profile.OWNER
import app.ultron.assistant.core.saved.SavedDao
import app.ultron.assistant.core.saved.SavedItem
import androidx.room3.AutoMigration
import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.RoomDatabase
import app.ultron.assistant.core.lists.ListDao
import app.ultron.assistant.core.lists.ListItem
import app.ultron.assistant.core.lists.UserList
import app.ultron.assistant.core.messages.ChatMessage
import app.ultron.assistant.core.messages.ChatMessageDao
import kotlinx.coroutines.flow.Flow

@Entity
data class Conversation(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val updatedAt: Long,
    /** Whose chat it is. */
    @ColumnInfo(defaultValue = "1") val profile: Int = OWNER,
)

@Entity(
    foreignKeys = [
        ForeignKey(Conversation::class, ["id"], ["conversationId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("conversationId")],
)
data class Message(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val conversationId: Long,
    val fromUser: Boolean,
    val text: String,
    val createdAt: Long,
    /** Handled on the phone. Never included in what is sent to the cloud. */
    val localOnly: Boolean = false,
    /** Name of a BrainError. The text is looked up when shown, in the current language. */
    val error: String? = null,
    /** True when the small model on the phone wrote it, false for the cloud. Null for everything else. */
    val onPhone: Boolean? = null,
)

@Entity
data class Memory(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(collate = ColumnInfo.NOCASE) val text: String,
    val updatedAt: Long,
    @ColumnInfo(defaultValue = "1") val profile: Int = OWNER,
)

@Dao
interface ChatDao {
    @Insert suspend fun add(conversation: Conversation): Long
    @Insert suspend fun add(message: Message): Long

    @Query("UPDATE Conversation SET updatedAt = :now WHERE id = :id")
    suspend fun touch(id: Long, now: Long)

    @Query("SELECT * FROM Message WHERE conversationId = :id ORDER BY id")
    fun messages(id: Long): Flow<List<Message>>

    @Query("SELECT * FROM Message WHERE conversationId = :id ORDER BY id")
    suspend fun messagesNow(id: Long): List<Message>

    /** The last thing this person said or typed. */
    @Query("SELECT Message.text FROM Message JOIN Conversation ON Conversation.id = Message.conversationId WHERE Message.fromUser AND Conversation.profile = :profile ORDER BY Message.id DESC LIMIT 1")
    suspend fun lastSaid(profile: Int): String?

    @Query("UPDATE Message SET localOnly = 0 WHERE id = :id")
    suspend fun shareWithCloud(id: Long)

    @Query("DELETE FROM Message WHERE conversationId = :conversationId AND id > :afterId")
    suspend fun deleteAfter(conversationId: Long, afterId: Long)

    @Query("DELETE FROM Conversation WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM Conversation WHERE profile = :profile")
    suspend fun deleteProfile(profile: Int)

    /** [pattern] is a LIKE pattern with \ as its escape character. */
    @Query(
        """SELECT * FROM Conversation WHERE profile = :profile AND id IN
           (SELECT conversationId FROM Message WHERE text LIKE :pattern ESCAPE '\')
           ORDER BY updatedAt DESC""",
    )
    fun search(pattern: String, profile: Int): Flow<List<Conversation>>
}

@Dao
interface MemoryDao {
    @Insert suspend fun add(memory: Memory): Long

    @Query("SELECT * FROM Memory WHERE profile = :profile ORDER BY updatedAt DESC, id DESC")
    fun all(profile: Int): Flow<List<Memory>>

    @Query("SELECT * FROM Memory WHERE profile = :profile ORDER BY updatedAt DESC, id DESC")
    suspend fun allNow(profile: Int): List<Memory>

    @Query("SELECT * FROM Memory ORDER BY id")
    suspend fun everyone(): List<Memory>

    @Query("DELETE FROM Memory WHERE profile = :profile")
    suspend fun deleteProfile(profile: Int)

    @Query("UPDATE Memory SET text = :text, updatedAt = :now WHERE id = :id")
    suspend fun update(id: Long, text: String, now: Long)

    @Query("DELETE FROM Memory WHERE id = :id")
    suspend fun delete(id: Long): Int
}

@Database(
    entities = [app.ultron.assistant.core.notes.Note::class, Conversation::class, Message::class, Memory::class, UserList::class, ListItem::class, ChatMessage::class, Routine::class, RoutineRun::class, SavedItem::class, app.ultron.assistant.core.teach.TaughtTask::class, app.ultron.assistant.core.general.Ability::class, app.ultron.assistant.core.general.Unable::class, app.ultron.assistant.core.command.Shortcut::class, app.ultron.assistant.core.command.Missed::class, app.ultron.assistant.core.mind.Deed::class, app.ultron.assistant.core.mind.Habit::class, app.ultron.assistant.core.mind.Happening::class, app.ultron.assistant.core.mind.Trait::class, app.ultron.assistant.core.routine.IfThen::class, app.ultron.assistant.core.mind.StyleNote::class],
    version = 10,
    autoMigrations = [AutoMigration(1, 2), AutoMigration(2, 3), AutoMigration(3, 4), AutoMigration(4, 5), AutoMigration(5, 6), AutoMigration(6, 7), AutoMigration(7, 8), AutoMigration(8, 9), AutoMigration(9, 10)],
)
abstract class UltronDatabase : RoomDatabase() {
    abstract fun notes(): app.ultron.assistant.core.notes.NoteDao
    abstract fun chats(): ChatDao
    abstract fun memories(): MemoryDao
    abstract fun lists(): ListDao
    abstract fun chatMessages(): ChatMessageDao
    abstract fun routines(): RoutineDao
    abstract fun saved(): SavedDao
    abstract fun taught(): app.ultron.assistant.core.teach.TaughtDao
    abstract fun abilities(): app.ultron.assistant.core.general.AbilityDao
    abstract fun phrases(): app.ultron.assistant.core.command.PhraseDao
    abstract fun habits(): app.ultron.assistant.core.mind.HabitDao
    abstract fun happenings(): app.ultron.assistant.core.mind.HappeningDao
    abstract fun styles(): app.ultron.assistant.core.mind.StyleDao
    abstract fun ifThens(): app.ultron.assistant.core.routine.IfThenDao
    abstract fun traits(): app.ultron.assistant.core.mind.TraitDao
    abstract fun deeds(): app.ultron.assistant.core.mind.DeedDao
    abstract fun unable(): app.ultron.assistant.core.general.UnableDao
}
