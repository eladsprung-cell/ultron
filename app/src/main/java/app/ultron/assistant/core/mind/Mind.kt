package app.ultron.assistant.core.mind

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.ActionCall
import app.ultron.assistant.core.action.ActionDefinition
import app.ultron.assistant.core.action.ActionRegistry
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.Diary
import app.ultron.assistant.core.brain.Secrets
import app.ultron.assistant.core.memory.MemoryRepository
import app.ultron.assistant.core.profile.CurrentProfile
import app.ultron.assistant.core.profile.OWNER
import app.ultron.assistant.core.speech.Language
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update

/** Something Ultron did, or could not do. On the phone only, for 30 days. */
@Entity(indices = [Index("profile", "at")])
data class Deed(
    @PrimaryKey(autoGenerate = true) val id: Long = 0, val at: Long, @ColumnInfo(defaultValue = "1") val profile: Int = OWNER, val action: String,
    val hebrew: String, val english: String,
    /** Names, times and texts of the command, without secrets. */
    val details: String,
    val ok: Boolean, val resultHebrew: String, val resultEnglish: String,
    /** The user said yes to a question before it. */
    val asked: Boolean,
    /** A routine did it. */
    val byItself: Boolean,
    /** Who or what it was about, such as "contact=Dana". For the map. */
    @ColumnInfo(defaultValue = "") val about: String = "",
    /** Which rule or routine did it. */
    @ColumnInfo(defaultValue = "") val whyHebrew: String = "", @ColumnInfo(defaultValue = "") val whyEnglish: String = "",
) {
    val why get() = if (whyEnglish.isEmpty()) null else LocalizedText(whyHebrew, whyEnglish)
    val what get() = LocalizedText(hebrew, english)
    val result get() = LocalizedText(resultHebrew, resultEnglish)
}

@Dao
interface DeedDao {
    @Insert suspend fun add(deed: Deed): Long
    @Query("SELECT * FROM Deed WHERE profile = :profile ORDER BY id DESC") fun all(profile: Int): Flow<List<Deed>>
    @Query("SELECT * FROM Deed WHERE profile = :profile ORDER BY id DESC") suspend fun allNow(profile: Int): List<Deed>
    @Query("SELECT * FROM Deed WHERE profile = :profile AND action NOT LIKE 'answer%' ORDER BY id DESC LIMIT 1") suspend fun last(profile: Int): Deed?
    @Query("SELECT * FROM Deed WHERE profile = :profile AND ok = 1 AND byItself = 0 AND action NOT LIKE 'source%' ORDER BY id DESC LIMIT 1") suspend fun lastAnswer(profile: Int): Deed?
    @Query("DELETE FROM Deed WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM Deed WHERE profile = :profile") suspend fun deleteProfile(profile: Int)
    @Query("DELETE FROM Deed WHERE at < :before") suspend fun forgetBefore(before: Long)
}

enum class ThoughtKind { HEARD, UNDERSTOOD, WHERE, QUESTION, ANSWER, RESULT, PROBLEM }
data class Thought(val kind: ThoughtKind, val text: LocalizedText, val at: Long = System.currentTimeMillis())
/** The last command, step by step. In memory only. */
/** What started an action that nobody asked for just now. Travels with the coroutine, so two at once cannot mix. */
class Because(val text: LocalizedText, /** It belongs to the person who has the phone now, unlike a routine. */ val personal: Boolean = false) : kotlin.coroutines.AbstractCoroutineContextElement(Because) { companion object Key : kotlin.coroutines.CoroutineContext.Key<Because> }

data class Thinking(val profile: Int, val steps: List<Thought> = emptyList())

/** What the brain tab shows: the live view of the last command, and the history. It only watches. */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class Mind @Inject constructor(private val dao: DeedDao, private val profile: CurrentProfile, private val levels: app.ultron.assistant.core.handy.Levels? = null) : Diary {
    private val mutable = MutableStateFlow(Thinking(OWNER))
    val now: StateFlow<Thinking> = mutable
    /** The command before the current one, for "why did you do that?". */
    var before = Thinking(OWNER); private set
        get() = field.takeIf { it.profile == profile.id.value } ?: Thinking(profile.id.value)
    var saidBefore = ""; private set
    private var said = ""
    suspend fun lastDeed() = dao.last(profile.id.value)
    val deeds: Flow<List<Deed>> = profile.id.flatMapLatest(dao::all)

    private fun add(kind: ThoughtKind, hebrew: String, english: String) {
        val step = Thought(kind, LocalizedText(hebrew, english))
        // Someone else speaks now: their view starts empty.
        mutable.update { if (it.profile == profile.id.value) it.copy(steps = (it.steps + step).takeLast(MOST)) else Thinking(profile.id.value, listOf(step)) }
    }

    fun heard(text: String, spoken: Boolean, language: Language) {
        if (mutable.value.steps.any { it.kind == ThoughtKind.RESULT || it.kind == ThoughtKind.PROBLEM }) { before = mutable.value; saidBefore = said }
        said = safe(text)
        mutable.value = Thinking(profile.id.value)
        val safe = safe(text)
        val hebrew = if (language == Language.HEBREW) "עברית" else "אנגלית"
        val english = if (language == Language.HEBREW) "Hebrew" else "English"
        if (spoken) add(ThoughtKind.HEARD, "שמעתי ($hebrew): $safe", "I heard ($english): $safe") else add(ThoughtKind.HEARD, "כתבת ($hebrew): $safe", "You wrote ($english): $safe")
    }

    fun understood(calls: List<ActionCall>, registry: ActionRegistry, guess: Boolean) = calls.forEach { call ->
        val about = registry.find(call.id) ?: return@forEach
        val values = values(about, call.arguments)
        add(
            ThoughtKind.UNDERSTOOD,
            (if (guess) "ניחוש של הטלפון: " else "הבנתי: ") + about.description.hebrew + values.joinToString("") { "\n· ${it.first.hebrew}: ${it.second.hebrew}" },
            (if (guess) "The phone's guess: " else "I understood: ") + about.description.english + values.joinToString("") { "\n· ${it.first.english}: ${it.second.english}" },
        )
        if (!about.needsInternet && call.id !in CLOUD) add(ThoughtKind.WHERE, "נשאר בטלפון.", "This stayed on the phone.")
    }

    fun answering(onPhone: Boolean) = if (onPhone) add(ThoughtKind.WHERE, "עונה המודל שבטלפון, בלי אינטרנט.", "The model on the phone answers, without internet.") else add(ThoughtKind.WHERE, "נשלח ל-Gemini.", "This went to Gemini.")
    fun planning() = add(ThoughtKind.WHERE, "נשלח ל-Gemini כדי לחלק את הבקשה לצעדים.", "This went to Gemini, to split the request into steps.")
    fun asks(question: LocalizedText) = add(ThoughtKind.QUESTION, "שאלתי: ${safe(question.hebrew)}", "I asked: ${safe(question.english)}")
    fun answered(yes: Boolean, choice: LocalizedText? = null) = when {
        !yes -> add(ThoughtKind.ANSWER, "ענית: לא. לא עשיתי כלום.", "You said no. I did nothing.")
        choice != null -> add(ThoughtKind.ANSWER, "בחרת: ${safe(choice.hebrew)}", "You chose: ${safe(choice.english)}")
        else -> add(ThoughtKind.ANSWER, "ענית: כן.", "You said yes.")
    }
    /** Only that there was an answer and who gave it, never the answer itself. */
    suspend fun source(onPhone: Boolean) {
        val action = if (onPhone) Sources.ANSWER_PHONE else Sources.ANSWER
        val from = Sources.of(action).name
        dao.add(Deed(at = System.currentTimeMillis(), profile = profile.id.value, action = action, hebrew = "תשובה בצ'אט", english = "An answer in the chat", details = "", ok = true, resultHebrew = from.hebrew, resultEnglish = from.english, asked = false, byItself = false))
    }
    /** What answered last, without the questions about the answers themselves. */
    suspend fun lastAnswer() = dao.lastAnswer(profile.id.value)
    fun replied() = add(ThoughtKind.RESULT, "עניתי בצ'אט.", "I answered in the chat.")
    fun failed(why: LocalizedText) = add(ThoughtKind.PROBLEM, why.hebrew, why.english)
    fun lost() = add(ThoughtKind.PROBLEM, "זה לא התאים. מנסה להבין אחרת.", "That did not fit. Trying another meaning.")

    override suspend fun wrote(definition: ActionDefinition, arguments: Map<String, Any>, result: ActionResult, asked: Boolean, unattended: Boolean) {
        if (NOISE.containsMatchIn(definition.id)) return
        val told = told(result)
        val done = result is ActionResult.Done
        if (done) levels?.did(definition, unattended)
        if (!unattended) add(if (done) ThoughtKind.RESULT else ThoughtKind.PROBLEM, told.hebrew, told.english)
        val time = System.currentTimeMillis()
        val cause = kotlin.coroutines.coroutineContext[Because]
        val because = cause?.text?.let { LocalizedText(safe(it.hebrew), safe(it.english)) }
        dao.forgetBefore(time - KEPT_MILLIS)
        dao.add(Deed(
            at = time, profile = if (unattended && cause?.personal != true) OWNER else profile.id.value, action = definition.id, hebrew = definition.description.hebrew, english = definition.description.english,
            whyHebrew = because?.hebrew.orEmpty(), whyEnglish = because?.english.orEmpty(),
            details = values(definition, arguments).filter { arguments[it.third] !is Boolean }.joinToString(", ") { it.second.english }, ok = done, resultHebrew = told.hebrew, resultEnglish = told.english, asked = asked, byItself = unattended,
            about = ABOUT.firstNotNullOfOrNull { name -> (arguments[name] as? String)?.takeIf { it.isNotBlank() && it.length < 40 }?.let { "$name=${safe(it)}" } }.orEmpty(),
        ))
    }

    suspend fun delete(id: Long) = dao.delete(id)
    suspend fun deleteAll() = dao.deleteProfile(profile.id.value)
    fun forgetNow() { before = Thinking(profile.id.value); said = ""; saidBefore = ""; mutable.value = Thinking(profile.id.value) }

    companion object {
        const val KEPT_MILLIS = 30 * 24 * 60 * 60_000L
        private const val MOST = 40
        private const val LETTERS = 200
        /** Every single tap of a task, and what only opens a page about this very history. */
        private val NOISE = Regex("^(screen_tap|screen_type|numbers_|ring_stop$|mind_)")
        private val ABOUT = listOf("contact", "friend", "app", "list")
        private val CLOUD = setOf("app_task")

        /** Never a password, a code or a card number, also not on the phone's own screen. */
        fun safe(text: String): String = if (MemoryRepository.looksSecret(text)) Secrets.HIDDEN else Secrets.hide(text).trim().let { if (it.length > LETTERS) it.take(LETTERS) + "…" else it }

        private fun values(about: ActionDefinition, arguments: Map<String, Any>) = about.parameters.mapNotNull { parameter ->
            val value = arguments[parameter.name] ?: return@mapNotNull null
            val said = when (value) {
                true -> LocalizedText("כן", "yes")
                false -> LocalizedText("לא", "no")
                is Double -> (if (value % 1 == 0.0) value.toLong().toString() else value.toString()).let { LocalizedText(it, it) }
                else -> safe(value.toString()).let { LocalizedText(it, it) }
            }
            if (said.english.isEmpty()) null else Triple(parameter.description, said, parameter.name)
        }

        private fun told(result: ActionResult): LocalizedText = when (result) {
            // "Your balance is…" is shown once in the chat and is not kept a second time.
            is ActionResult.Done -> if (result.isPrivate) LocalizedText("בוצע. התשובה פרטית ולא נשמרה כאן.", "Done. The answer is private and is not kept here.") else result.message?.let { LocalizedText(safe(it.hebrew), safe(it.english)) } ?: LocalizedText("בוצע.", "Done.")
            is ActionResult.Failed -> LocalizedText(safe(result.reason.hebrew), safe(result.reason.english))
            is ActionResult.PermissionsMissing -> LocalizedText("חסרה הרשאה.", "A permission is missing.")
            ActionResult.NoInternet -> LocalizedText("אין אינטרנט.", "There is no internet.")
            ActionResult.UnlockRequired -> LocalizedText("הטלפון היה נעול.", "The phone was locked.")
            else -> LocalizedText("זה לא הצליח.", "It did not work.")
        }
    }
}
