package app.ultron.assistant.core.handy

import android.content.Context
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Counts for the user: push-ups, people at the door, glasses of water. Kept on the phone only, until it is reset. */
@Singleton
class Counters @Inject constructor(@ApplicationContext context: Context) {
    private val file by lazy { context.getSharedPreferences("counters", Context.MODE_PRIVATE) }

    /** The counter without a name is the empty name. */
    private fun key(name: String?) = name.orEmpty().trim().lowercase()

    fun read(name: String?): Long = file.getLong(key(name), 0)
    fun known(name: String?): Boolean = file.contains(key(name))
    fun set(name: String?, value: Long) = file.edit { putLong(key(name), value) }
    fun add(name: String?, by: Long): Long = (read(name) + by).coerceIn(-MOST, MOST).also { set(name, it) }
    fun forget(name: String?) = file.edit { remove(key(name)) }
    fun all(): Map<String, Long> = file.all.mapNotNull { (name, value) -> (value as? Long)?.let { name to it } }.sortedBy { it.first }.toMap()

    companion object { const val MOST = 1_000_000_000L; const val NAMES = 50 }
}
