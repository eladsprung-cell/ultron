package app.ultron.assistant.core.saved

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Update
import app.ultron.assistant.core.profile.OWNER
import kotlinx.coroutines.flow.Flow

/** Something the user saw on the screen and asked to keep. */
@Entity
data class SavedItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    /** The rest of the text that stood on the screen. */
    val text: String = "",
    val link: String? = null,
    val address: String? = null,
    val phone: String? = null,
    val date: String? = null,
    val price: String? = null,
    val app: String = "",
    val appName: String = "",
    val savedAt: Long,
    @ColumnInfo(defaultValue = "1") val profile: Int = OWNER,
    /** The title and the start of the text in the other language, so that a search without internet finds both. */
    val translated: String? = null,
    /** Name of the picture file. Only when the user asked for a picture. */
    val picture: String? = null,
)

@Dao
interface SavedDao {
    @Insert suspend fun add(item: SavedItem): Long
    @Update suspend fun update(item: SavedItem)
    @Query("SELECT * FROM SavedItem WHERE profile = :profile ORDER BY savedAt DESC, id DESC") fun all(profile: Int): Flow<List<SavedItem>>
    @Query("SELECT * FROM SavedItem WHERE profile = :profile ORDER BY savedAt DESC, id DESC") suspend fun allNow(profile: Int): List<SavedItem>
    @Query("SELECT * FROM SavedItem ORDER BY id") suspend fun everyone(): List<SavedItem>
    @Query("SELECT * FROM SavedItem WHERE id = :id") suspend fun find(id: Long): SavedItem?
    @Query("DELETE FROM SavedItem WHERE id = :id") suspend fun delete(id: Long)
}
