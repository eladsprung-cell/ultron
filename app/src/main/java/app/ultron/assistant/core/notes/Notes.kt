package app.ultron.assistant.core.notes

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Update
import app.ultron.assistant.core.brain.Secrets
import app.ultron.assistant.core.brain.Summarizer
import app.ultron.assistant.core.names.NameMatcher
import app.ultron.assistant.core.profile.CurrentProfile
import app.ultron.assistant.core.profile.OWNER
import app.ultron.assistant.core.schedule.Now
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Language
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest

/** An idea of the user, or one page of Ultron's [diary]. */
@Entity
data class Note(
    @PrimaryKey(autoGenerate = true) val id: Long = 0, @ColumnInfo(defaultValue = "1") val profile: Int = OWNER,
    /** Empty while it was not sorted. */
    val topic: String = "", val text: String, val at: Long, @ColumnInfo(defaultValue = "0") val diary: Boolean = false,
)

@Dao
interface NoteDao {
    @Insert suspend fun add(note: Note): Long
    @Update suspend fun update(note: Note)
    @Query("SELECT * FROM Note WHERE profile = :profile AND diary = :diary ORDER BY at DESC, id DESC") fun all(profile: Int, diary: Boolean): Flow<List<Note>>
    @Query("SELECT * FROM Note WHERE profile = :profile AND diary = :diary ORDER BY at DESC, id DESC") suspend fun allNow(profile: Int, diary: Boolean): List<Note>
    @Query("SELECT * FROM Note ORDER BY id") suspend fun everyone(): List<Note>
    @Query("UPDATE Note SET topic = :to WHERE profile = :profile AND topic = :from AND diary = 0") suspend fun rename(profile: Int, from: String, to: String)
    @Query("DELETE FROM Note WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM Note WHERE profile = :profile") suspend fun deleteProfile(profile: Int)
}

/** The voice notebook. Everything stays on the phone, unless the user lets Gemini choose the topics. */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class Notes @Inject constructor(private val dao: NoteDao, private val profile: CurrentProfile, private val settings: SettingsStore, private val now: Now, private val summarizer: Summarizer) {
    val notes: Flow<List<Note>> = profile.id.flatMapLatest { dao.all(it, false) }
    val diary: Flow<List<Note>> = profile.id.flatMapLatest { dao.all(it, true) }
    suspend fun allNow() = dao.allNow(profile.id.value, false)
    suspend fun pages() = dao.allNow(profile.id.value, true)
    suspend fun topics(): List<String> = allNow().map { it.topic }.filter(String::isNotEmpty).distinct()

    /** The saved note, with the topic that it got. */
    suspend fun add(text: String, topic: String?): Note {
        val all = allNow()
        val topics = all.map { it.topic }.filter(String::isNotEmpty).distinct()
        val chosen = topic?.trim()?.take(LONGEST_TOPIC)?.takeIf(String::isNotEmpty)?.let { said -> find(said, topics) ?: said } ?: sort(text, all) ?: think(text, topics) ?: ""
        val note = Note(profile = profile.id.value, topic = chosen, text = text.trim().take(LONGEST), at = now.millis())
        return note.copy(id = dao.add(note))
    }
    suspend fun write(page: String) { dao.add(Note(profile = profile.id.value, text = page, at = now.millis(), diary = true)) }

    suspend fun find(topic: String): String? = find(topic, topics())
    private fun find(topic: String, all: List<String>) = all.find { it.equals(topic, true) } ?: NameMatcher.find(topic, all) { listOf(it, it.removePrefix("the ")) }.firstOrNull()

    /** The same name as another topic makes them one. */
    suspend fun rename(from: String, to: String) = dao.rename(profile.id.value, from, to.trim().take(LONGEST_TOPIC))
    suspend fun move(note: Note, topic: String) = dao.update(note.copy(topic = topic.trim().take(LONGEST_TOPIC)))
    suspend fun delete(note: Note) = dao.delete(note.id)

    /** Gemini gets this one note and the names of the topics, and may only choose. Off until the user turns it on. */
    private suspend fun think(text: String, topics: List<String>): String? {
        if (!settings.current().notesToCloud || topics.isEmpty()) return null
        val said = summarizer.summarize("a note", Secrets.hide(text), Language.dominant(text) ?: Language.ENGLISH, "Do not summarize. Answer only with the one topic that fits the note best, copied exactly from this list, or with the word NONE: ${topics.joinToString("; ") { it.replace(';', ' ') }}.") ?: return null
        return topics.find { it.equals(said.trim().trimEnd('.'), true) }
    }

    companion object {
        const val LONGEST = 2_000
        const val LONGEST_TOPIC = 40
        private val COMMON = "about with that this from have will would could should make like want need maybe idea ideas note של את עם על זה זאת אני הוא היא יש לי לו שלי כמו צריך צריכה אפשר לעשות רעיון גם או אם כי".split(' ').toSet()
        internal fun words(text: String) = text.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length > 2 && it !in COMMON }.flatMap { if (it.length > 3 && it[0] in "הבלמשו") listOf(it, it.drop(1)) else listOf(it) }.toSet()

        /** By rules: the topic is named in the note, or its other notes talk about the same things. */
        fun sort(text: String, all: List<Note>): String? {
            val here = words(text)
            val topics = all.filter { it.topic.isNotEmpty() }.groupBy { it.topic }
            topics.keys.filter { name -> words(name).let { it.isNotEmpty() && it.any(here::contains) } }.maxByOrNull { name -> words(name).count(here::contains) }?.let { return it }
            return topics.mapValues { (_, notes) -> notes.maxOf { note -> words(note.text).count(here::contains) } }.filterValues { it >= 2 }.maxByOrNull { it.value }?.key
        }
    }
}
