package app.ultron.assistant.core.general

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Update
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.brain.Secrets
import app.ultron.assistant.core.action.ActionCall
import app.ultron.assistant.core.command.CommandEngine
import app.ultron.assistant.core.memory.MemoryRepository
import app.ultron.assistant.core.profile.CurrentProfile
import app.ultron.assistant.core.profile.OWNER
import app.ultron.assistant.core.teach.TaughtTasks
import app.ultron.assistant.di.MainScope
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch

/** A name for several actions. It holds only what the registry can already do, and every run passes all its questions. */
@Entity
data class Ability(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val steps: String, @ColumnInfo(defaultValue = "1") val profile: Int = OWNER) {
    val list get() = PlannedSteps.read(steps)
}

@Dao
interface AbilityDao {
    @Insert suspend fun add(ability: Ability): Long
    @Update suspend fun update(ability: Ability)
    @Query("SELECT * FROM Ability WHERE profile = :profile ORDER BY id") fun all(profile: Int): Flow<List<Ability>>
    @Query("SELECT * FROM Ability WHERE profile = :profile ORDER BY id") suspend fun allNow(profile: Int): List<Ability>
    @Query("SELECT * FROM Ability ORDER BY id") suspend fun everyone(): List<Ability>
    @Query("DELETE FROM Ability WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM Ability WHERE profile = :profile") suspend fun deleteProfile(profile: Int)
}

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class Abilities @Inject constructor(private val dao: AbilityDao, private val profile: CurrentProfile, private val commands: CommandEngine, @param:MainScope private val scope: CoroutineScope) {
    val all = MutableStateFlow<List<Ability>>(emptyList())
    private var started = false
    /** Tasks that were offered since the app started. One offer is enough. */
    private val offered = mutableSetOf<String>()

    /** Lets a sentence reach an ability by its name. */
    @Synchronized fun begin() {
        if (started) return
        started = true
        commands.abilities = { text -> TaughtTasks.named(text, all.value.map { it.name })?.let { ActionCall("ability_run", mapOf("name" to it)) } }
        scope.launch { profile.id.flatMapLatest(dao::all).collect { all.value = it } }
    }

    suspend fun now() = dao.allNow(profile.id.value)
    suspend fun find(name: String): Ability? = now().let { all -> TaughtTasks.named(name, all.map { it.name })?.let { found -> all.find { it.name == found } } }

    /** The same name again replaces the old one. */
    suspend fun save(name: String, steps: List<PlannedStep>, id: Long = 0) {
        val old = if (id != 0L) now().find { it.id == id } else find(name)
        val ability = Ability(old?.id ?: 0, name.trim().take(MOST_NAME), PlannedSteps.write(steps), profile.id.value)
        if (old == null) dao.add(ability) else dao.update(ability)
        all.value = now()
    }

    suspend fun delete(id: Long) { dao.delete(id); all.value = now() }

    /** After a task worked: true once for each task that is not saved yet. */
    fun mayOffer(goal: String): Boolean = all.value.none { ability -> ability.list.any { it.arguments["task"] == goal } } && offered.add(goal)

    companion object { const val MOST_NAME = 40 }
}

/** Something the user asked for that Ultron could not do. It never leaves the phone. */
@Entity
data class Unable(@PrimaryKey(autoGenerate = true) val id: Long = 0, val at: Long, val text: String, val hebrew: String, val english: String, @ColumnInfo(defaultValue = "1") val profile: Int = OWNER)

@Dao
interface UnableDao {
    @Insert suspend fun add(unable: Unable): Long
    @Query("SELECT * FROM Unable WHERE profile = :profile ORDER BY id DESC") fun all(profile: Int): Flow<List<Unable>>
    @Query("DELETE FROM Unable WHERE profile = :profile AND text = :text") suspend fun same(profile: Int, text: String)
    @Query("DELETE FROM Unable WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM Unable WHERE profile = :profile") suspend fun deleteProfile(profile: Int)
    @Query("DELETE FROM Unable WHERE id NOT IN (SELECT id FROM Unable ORDER BY id DESC LIMIT 200)") suspend fun tidy()
}

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class UnableList @Inject constructor(private val dao: UnableDao, private val profile: CurrentProfile) {
    val all: Flow<List<Unable>> = profile.id.flatMapLatest(dao::all)

    suspend fun note(text: String, why: LocalizedText) {
        if (text.isBlank() || MemoryRepository.looksSecret(text)) return
        val kept = Secrets.hide(text.trim()).take(300)
        // Asked again, it moves to the top.
        dao.same(profile.id.value, kept)
        dao.add(Unable(at = System.currentTimeMillis(), text = kept, hebrew = Secrets.hide(why.hebrew).take(300), english = Secrets.hide(why.english).take(300), profile = profile.id.value))
        dao.tidy()
    }

    suspend fun delete(id: Long) = dao.delete(id)
    suspend fun deleteAll() = dao.deleteProfile(profile.id.value)
}
