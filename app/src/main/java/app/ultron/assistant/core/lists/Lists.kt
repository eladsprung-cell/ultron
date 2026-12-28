package app.ultron.assistant.core.lists

import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.PrimaryKey
import androidx.room3.Query
import app.ultron.assistant.core.names.NameMatcher
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

/** A list the user made. Tasks and shopping always exist and are not saved here. */
@Entity
data class UserList(@PrimaryKey val name: String)

@Entity(indices = [Index("list")])
data class ListItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** [Lists.TASKS], [Lists.SHOPPING], or the name of a [UserList]. */
    val list: String,
    val text: String,
    val done: Boolean = false,
)

@Dao
interface ListDao {
    @Query("SELECT * FROM UserList ORDER BY name") fun lists(): Flow<List<UserList>>
    @Query("SELECT * FROM UserList ORDER BY name") suspend fun listsNow(): List<UserList>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun add(list: UserList)
    @Query("DELETE FROM UserList WHERE name = :name") suspend fun deleteList(name: String)

    @Query("SELECT * FROM ListItem ORDER BY done, id") fun items(): Flow<List<ListItem>>
    @Query("SELECT * FROM ListItem WHERE list = :list ORDER BY done, id") suspend fun itemsNow(list: String): List<ListItem>
    @Insert suspend fun add(item: ListItem): Long
    @Query("UPDATE ListItem SET done = :done WHERE id = :id") suspend fun setDone(id: Long, done: Boolean)
    @Query("DELETE FROM ListItem WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM ListItem WHERE list = :list") suspend fun clear(list: String)
}

@Singleton
class Lists @Inject constructor(private val dao: ListDao) {
    val userLists: Flow<List<UserList>> = dao.lists()
    val items: Flow<List<ListItem>> = dao.items()

    suspend fun names() = dao.listsNow().map { it.name }
    suspend fun itemsOf(list: String) = dao.itemsNow(list)

    /** The list meant by [name], or null when there is none like it. */
    suspend fun find(name: String): String? =
        if (name == TASKS || name == SHOPPING) name else NameMatcher.find(name, names()) { listOf(it) }.firstOrNull()

    suspend fun create(name: String) = dao.add(UserList(name.trim()))

    suspend fun add(list: String, text: String): List<String> {
        val parts = if (list == TASKS) listOf(text.trim()) else splitItems(text)
        parts.forEach { dao.add(ListItem(list = list, text = it)) }
        return parts
    }

    suspend fun findItem(list: String, text: String): ListItem? = NameMatcher.find(text, dao.itemsNow(list)) { listOf(it.text) }.firstOrNull()
    suspend fun setDone(id: Long, done: Boolean) = dao.setDone(id, done)
    suspend fun delete(id: Long) = dao.delete(id)
    suspend fun move(item: ListItem, to: String) { dao.add(item.copy(id = 0, list = to)); dao.delete(item.id) }
    suspend fun rename(list: String, name: String) {
        // The same name again must not delete the list.
        if (name.isBlank() || name.trim() == list) return
        create(name)
        dao.itemsNow(list).forEach { move(it, name.trim()) }
        dao.deleteList(list)
    }
    suspend fun clear(list: String) = dao.clear(list)
    suspend fun deleteList(name: String) {
        dao.clear(name)
        dao.deleteList(name)
    }

    companion object {
        const val TASKS = "tasks"
        const val SHOPPING = "shopping"
    }
}

/** Words that begin with ו themselves, so the ו is not "and". */
private val STARTS_WITH_VAV = listOf("וניל", "ורד", "ופל", "וודקה", "ויסקי", "וויסקי", "ויטמ", "וזלין", "ווק")

/** "milk, eggs and bread" and "חלב, ביצים ולחם" are three items. */
internal fun splitItems(text: String): List<String> =
    text.split(Regex("""\s*,\s*(?:and\s+)?|\s+and\s+|\s+וגם\s+|\s+(?=ו[א-ת]{2})""", RegexOption.IGNORE_CASE))
        .map { part ->
            val word = part.trim()
            if (word.length > 2 && word[0] == 'ו' && STARTS_WITH_VAV.none(word::startsWith) && !text.trim().startsWith(word)) word.drop(1) else word
        }
        .filter { it.isNotBlank() }
        .let(Groceries::apart)
