package app.ultron.assistant.core.command

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Update
import app.ultron.assistant.core.brain.Secrets
import app.ultron.assistant.core.memory.MemoryRepository
import app.ultron.assistant.core.profile.CurrentProfile
import app.ultron.assistant.core.profile.OWNER
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.di.MainScope
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch

/** The user's own words for a command that Ultron already understands. It only replaces words. */
@Entity
data class Shortcut(@PrimaryKey(autoGenerate = true) val id: Long = 0, val said: String, val means: String, @ColumnInfo(defaultValue = "1") val profile: Int = OWNER)

/** Something Ultron did not understand, or did wrong. On the phone only. */
@Entity
data class Missed(@PrimaryKey(autoGenerate = true) val id: Long = 0, val at: Long, val text: String, @ColumnInfo(defaultValue = "1") val profile: Int = OWNER)

@Dao
interface PhraseDao {
    @Insert suspend fun add(shortcut: Shortcut): Long
    @Update suspend fun update(shortcut: Shortcut)
    @Query("SELECT * FROM Shortcut WHERE profile = :profile ORDER BY id") fun shortcuts(profile: Int): Flow<List<Shortcut>>
    @Query("SELECT * FROM Shortcut WHERE profile = :profile") suspend fun shortcutsNow(profile: Int): List<Shortcut>
    @Query("SELECT * FROM Shortcut ORDER BY id") suspend fun everyone(): List<Shortcut>
    @Query("DELETE FROM Shortcut WHERE id = :id") suspend fun deleteShortcut(id: Long)
    @Query("DELETE FROM Shortcut WHERE profile = :profile") suspend fun deleteShortcuts(profile: Int)
    @Insert suspend fun add(missed: Missed): Long
    @Query("SELECT * FROM Missed WHERE profile = :profile ORDER BY id DESC") fun missed(profile: Int): Flow<List<Missed>>
    @Query("DELETE FROM Missed WHERE profile = :profile AND id NOT IN (SELECT id FROM Missed WHERE profile = :profile ORDER BY id DESC LIMIT 30)") suspend fun tidy(profile: Int)
    @Query("DELETE FROM Missed WHERE profile = :profile AND text = :text") suspend fun same(profile: Int, text: String)
    @Query("DELETE FROM Missed WHERE id = :id") suspend fun deleteMissed(id: Long)
    @Query("DELETE FROM Missed WHERE profile = :profile") suspend fun deleteAllMissed(profile: Int)
}

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class Phrases @Inject constructor(private val dao: PhraseDao, private val profile: CurrentProfile, private val settings: SettingsStore, private val commands: CommandEngine, @param:MainScope private val scope: CoroutineScope) {
    val shortcuts: Flow<List<Shortcut>> = profile.id.flatMapLatest(dao::shortcuts)
    val missed: Flow<List<Missed>> = profile.id.flatMapLatest(dao::missed)
    /** The user's last request, for "that's not what I meant". Only in memory. */
    @Volatile var last: String? = null
    private var started = false

    @Synchronized fun begin() {
        if (started) return
        started = true
        scope.launch { combine(shortcuts, settings.settings) { all, now -> if (now.phrases) all else emptyList() }.collect(::use) }
    }

    private fun use(all: List<Shortcut>) {
        val known = all.associate { plain(it.said) to it.means }
        commands.shortcuts = { text -> known[plain(text)] }
    }

    suspend fun save(said: String, means: String, id: Long = 0) {
        val all = dao.shortcutsNow(profile.id.value)
        val old = all.find { it.id == id } ?: all.find { plain(it.said) == plain(said) }
        val new = Shortcut(old?.id ?: 0, said.trim(), means.trim(), profile.id.value)
        if (old == null) dao.add(new) else dao.update(new)
        dao.same(profile.id.value, said.trim())
        use(dao.shortcutsNow(profile.id.value))
    }

    suspend fun delete(id: Long) { dao.deleteShortcut(id); use(dao.shortcutsNow(profile.id.value)) }

    suspend fun miss(text: String) {
        if (!settings.current().phrases || text.isBlank() || text.length > MOST || MemoryRepository.looksSecret(text)) return
        val kept = Secrets.hide(text.trim())
        dao.same(profile.id.value, kept)
        dao.add(Missed(at = System.currentTimeMillis(), text = kept, profile = profile.id.value))
        dao.tidy(profile.id.value)
    }

    suspend fun forget(id: Long) = dao.deleteMissed(id)
    suspend fun forgetAll() = dao.deleteAllMissed(profile.id.value)

    companion object {
        const val MOST = 200
        fun plain(text: String) = words(text).joinToString(" ")
    }
}
