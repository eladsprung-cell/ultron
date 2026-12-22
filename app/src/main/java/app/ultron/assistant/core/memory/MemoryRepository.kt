package app.ultron.assistant.core.memory

import kotlinx.coroutines.flow.flatMapLatest
import app.ultron.assistant.core.profile.CurrentProfile
import app.ultron.assistant.core.data.Memory
import app.ultron.assistant.core.data.MemoryDao
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@Singleton
class MemoryRepository @Inject constructor(private val dao: MemoryDao, private val profile: CurrentProfile = CurrentProfile()) {
    val all: Flow<List<Memory>> = profile.id.flatMapLatest(dao::all)

    suspend fun allNow() = dao.allNow(profile.id.value)

    /** Returns false, and saves nothing, for passwords and codes (rule 6). */
    suspend fun remember(text: String): Boolean {
        if (looksSecret(text)) return false
        dao.add(Memory(text = text.trim(), updatedAt = System.currentTimeMillis(), profile = profile.id.value))
        return true
    }

    suspend fun edit(id: Long, text: String): Boolean {
        if (looksSecret(text)) return false
        dao.update(id, text.trim(), System.currentTimeMillis())
        return true
    }

    suspend fun forget(id: Long): Boolean = dao.delete(id) > 0

    /** Best matches first. An empty query returns everything, newest first. */
    suspend fun find(query: String?): List<Memory> {
        val wanted = words(query.orEmpty())
        val all = allNow()
        if (wanted.isEmpty()) return all
        return all.map { memory -> memory to words(memory.text).let { have -> wanted.count { w -> have.any { same(w, it) } } } }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .map { it.first }
    }

    companion object {
        private val SECRET = Regex(
            """\b(password|passcode|pass code|pin|pin code|otp|one[- ]time code|verification code|cvv)\b""" +
                """|סיסמ[אהת]|קוד סודי|קוד חד[- ]פעמי|קוד אימות|קוד הכניסה לבנק|(?<![א-ת])ה?פין(?![א-ת])""",
            RegexOption.IGNORE_CASE,
        )

        fun looksSecret(text: String) = SECRET.containsMatchIn(text)

        private val COMMON = setOf("the", "my", "is", "are", "a", "an", "that", "של", "שלי", "את", "זה", "הוא", "היא")

        private fun words(text: String) = text.lowercase().split(Regex("""[^\p{L}\p{N}]+"""))
            .filter { it.length > 1 && it !in COMMON }.toSet()

        /** "מפתח", "המפתח" and "שהמפתח" are the same word. */
        private fun same(a: String, b: String): Boolean {
            if (a == b) return true
            val (short, long) = if (a.length < b.length) a to b else b to a
            val extra = long.length - short.length
            return short.length >= 3 && (
                extra <= 2 && long.endsWith(short) && long.take(extra).all { it in "והבלמשכ" } ||
                    long == short + "s" || long == short + "ות" || long == short + "ים"
                )
        }
    }
}
