package app.ultron.assistant.core.teach

import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Update
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.control.ScreenItem
import app.ultron.assistant.core.control.ScreenView
import app.ultron.assistant.core.messages.MessageFilter
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject

enum class StepKind { OPEN, TAP, TYPE, ENTER, SCROLL, BACK, WAIT }

/**
 * One thing the user did, saved by its meaning. [place] is which one it was among things with the same name.
 * [part] is the name of a part that changes each time, such as "contact".
 */
data class TaughtStep(
    val kind: StepKind, val app: String = "", val label: String = "", val id: String = "", val place: Int = 0,
    val text: String = "", val part: String = "", val seconds: Int = 0, val down: Boolean = true,
    /** The app that was in front afterwards. */
    val then: String = "",
) {
    val name get() = label.ifBlank { id.replace('_', ' ') }

    fun words(appName: (String) -> String): LocalizedText {
        val shown = if (part.isNotEmpty()) "{$part}" else if (kind == StepKind.TYPE) text else name
        return when (kind) {
            StepKind.OPEN -> LocalizedText("לפתוח את ${appName(app)}", "Open ${appName(app)}")
            StepKind.TAP -> LocalizedText("לגעת ב\"$shown\"", "Tap \"$shown\"")
            StepKind.TYPE -> LocalizedText("לכתוב \"$shown\"" + if (name.isEmpty()) "" else " בשדה \"$name\"", "Write \"$shown\"" + if (name.isEmpty()) "" else " in \"$name\"")
            StepKind.ENTER -> LocalizedText("ללחוץ על מקש החיפוש", "Press the search key")
            StepKind.SCROLL -> if (down) LocalizedText("לגלול למטה", "Scroll down") else LocalizedText("לגלול למעלה", "Scroll up")
            StepKind.BACK -> LocalizedText("לחזור אחורה", "Go back")
            StepKind.WAIT -> LocalizedText("לחכות $seconds שניות", "Wait $seconds seconds")
        }
    }

    fun json(): JSONObject = JSONObject().put("kind", kind.name).put("app", app).put("label", label).put("id", id).put("place", place)
        .put("text", text).put("part", part).put("seconds", seconds).put("down", down).put("then", then)

    companion object {
        /** Null for anything that is not a step, so a file from someone else cannot bring surprises. */
        fun from(json: JSONObject): TaughtStep? {
            val kind = StepKind.entries.find { it.name == json.optString("kind") } ?: return null
            fun short(name: String, most: Int = 200) = json.optString(name).filterNot(Char::isISOControl).take(most)
            return TaughtStep(
                kind, short("app"), short("label"), short("id"), json.optInt("place").coerceIn(0, 200), short("text", 1_000), short("part", 30),
                json.optInt("seconds").coerceIn(0, 30), json.optBoolean("down", true), short("then"),
            )
        }
    }
}

@Entity
data class TaughtTask(
    @PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val steps: String,
    /** False for a file from someone else, until the user has read every step and agreed. */
    val approved: Boolean = true, val runs: Int = 0, val worked: Int = 0,
) {
    val list: List<TaughtStep> get() = Taught.read(steps)
    val parts get() = list.map { it.part }.filter { it.isNotEmpty() }.distinct()
}

@Dao
interface TaughtDao {
    @Insert suspend fun add(task: TaughtTask): Long
    @Update suspend fun update(task: TaughtTask)
    @Query("SELECT * FROM TaughtTask ORDER BY id") fun all(): Flow<List<TaughtTask>>
    @Query("SELECT * FROM TaughtTask ORDER BY id") suspend fun allNow(): List<TaughtTask>
    @Query("SELECT * FROM TaughtTask WHERE id = :id") suspend fun find(id: Long): TaughtTask?
    @Query("DELETE FROM TaughtTask WHERE id = :id") suspend fun delete(id: Long)
}

/** What a saved step means on the screen of today. */
sealed interface Match {
    data class Sure(val item: ScreenItem) : Match
    /** Something similar. Ultron asks before he touches it. */
    data class Maybe(val item: ScreenItem) : Match
    data object None : Match
}

object Taught {
    const val MOST_STEPS = 40
    fun write(steps: List<TaughtStep>): String = JSONArray(steps.map { it.json() }).toString()
    fun read(text: String): List<TaughtStep> = runCatching { JSONArray(text) }.getOrNull()?.let { all -> (0 until minOf(all.length(), MOST_STEPS)).mapNotNull { all.optJSONObject(it)?.let(TaughtStep::from) } }.orEmpty()

    /** [wanted] is the text to look for, after the changing part was filled in. */
    fun match(view: ScreenView, step: TaughtStep, wanted: String = step.label): Match {
        val field = step.kind == StepKind.TYPE
        val items = view.items.filter { if (field) it.field else it.clickable }
        fun one(found: List<ScreenItem>): ScreenItem? = found.getOrNull(step.place) ?: found.singleOrNull()
        val sameId = items.filter { step.id.isNotEmpty() && it.id == step.id }
        // Rows of a list share one id, so there the text decides.
        val sameText = items.filter { wanted.isNotBlank() && it.label.equals(wanted, true) }
        one(sameId.filter { it in sameText })?.let { return Match.Sure(it) }
        one(sameText)?.let { return Match.Sure(it) }
        if (step.part.isNotEmpty() && !field) {
            val inside = items.filter { it.label.split(Regex("[^\\p{L}\\p{N}]+")).windowedText(wanted) }
            return inside.firstOrNull()?.let { if (inside.size == 1) Match.Sure(it) else Match.Maybe(it) } ?: Match.None
        }
        if (field) return (sameId.singleOrNull() ?: items.singleOrNull())?.let { Match.Sure(it) } ?: Match.None
        if (sameId.size == 1) return if (step.label.isBlank() || sameId[0].label.isBlank()) Match.Sure(sameId[0]) else Match.Maybe(sameId[0])
        val close = items.filter { it.label.isNotBlank() && step.label.isNotBlank() && similar(it.label, step.label) }
        return close.singleOrNull()?.let { Match.Maybe(it) } ?: Match.None
    }

    private fun List<String>.windowedText(wanted: String): Boolean {
        val words = wanted.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
        return words.isNotEmpty() && filter { it.isNotEmpty() }.windowed(words.size).any { part -> part.zip(words).all { (a, b) -> a.equals(b, true) } }
    }

    private fun similar(a: String, b: String): Boolean {
        val one = a.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length > 1 }.toSet()
        val two = b.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length > 1 }.toSet()
        return one.isNotEmpty() && two.isNotEmpty() && (one intersect two).size * 2 >= maxOf(one.size, two.size)
    }

    /**
     * For a friend: what was typed is replaced, and so is what stood on rows of lists, because those are names of people.
     * Buttons keep their text, because they are the same for everyone.
     */
    fun forSharing(steps: List<TaughtStep>): List<TaughtStep> {
        var count = 0
        fun part(step: TaughtStep) = step.part.ifEmpty { "part${++count}" }
        return steps.map { step ->
            when {
                step.kind == StepKind.TYPE -> step.copy(text = "", part = part(step))
                step.kind == StepKind.TAP && (step.part.isNotEmpty() || isPersonal(step)) -> step.copy(label = "", part = part(step))
                else -> step
            }
        }
    }

    private fun isPersonal(step: TaughtStep) = step.place > 0 || step.label.length > 24 || step.label.any(Char::isDigit) || step.id.isEmpty() && step.label.isNotEmpty() ||
        Regex("(?:^|_)(?:row|item|contact|conversation|chat|name|title|list|cell)(?:_|$)").containsMatchIn(step.id) || MessageFilter.hasCode(step.label)

    fun export(task: TaughtTask): String = JSONObject().put("ultron_task", 1).put("name", task.name).put("steps", JSONArray(forSharing(task.list).map { it.json() })).toString(2)

    /** Null when the file is not a task. It is never approved by itself. */
    fun import(text: String): TaughtTask? {
        val json = runCatching { JSONObject(text) }.getOrNull()?.takeIf { it.optInt("ultron_task") == 1 } ?: return null
        val steps = read(json.optJSONArray("steps")?.toString().orEmpty()).ifEmpty { return null }
        // Invisible letters could make a step look like another one.
        fun plain(text: String) = text.filterNot { it.isISOControl() || it.category == CharCategory.FORMAT }.trim().take(300)
        val clean = steps.take(MOST_STEPS).map { it.copy(label = plain(it.label), text = plain(it.text), id = plain(it.id), part = plain(it.part).take(40), seconds = it.seconds.coerceIn(0, 60)) }
        return TaughtTask(name = plain(json.optString("name")).take(40).ifEmpty { "Task" }, steps = write(clean), approved = false)
    }
}
