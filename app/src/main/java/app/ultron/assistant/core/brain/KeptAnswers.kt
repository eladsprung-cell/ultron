package app.ultron.assistant.core.brain

import android.content.Context
import app.ultron.assistant.core.action.Gate
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.memory.MemoryRepository
import app.ultron.assistant.core.profile.CurrentProfile
import app.ultron.assistant.core.schedule.Now
import app.ultron.assistant.core.settings.SettingsStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class KeptAnswer(val question: String, val text: String, val at: Long) {
    fun age(now: Long): LocalizedText = when (val days = (now - at) / 86_400_000) {
        0L -> LocalizedText("תשובה שמורה מהיממה האחרונה", "Saved answer from the last day")
        1L -> LocalizedText("תשובה שמורה מלפני יום", "Saved answer from a day ago")
        else -> LocalizedText("תשובה שמורה מלפני $days ימים", "Saved answer from $days days ago")
    }
}

/** Answers of the cloud AI to questions whose answer stays the same. On the phone only, for each person apart, and never in the backup. */
@Singleton
class KeptAnswers @Inject constructor(@param:ApplicationContext private val context: Context, private val settings: SettingsStore, private val profile: CurrentProfile, private val gate: Gate, private val now: Now) {
    private suspend fun on() = settings.current().keepAnswers && !gate.kids
    private fun load() = runCatching { JSONArray(file(context, profile.id.value).readText()).let { all -> List(all.length()) { all.getJSONObject(it).run { KeptAnswer(getString("q"), getString("a"), getLong("t")) } } } }.getOrDefault(emptyList())

    suspend fun find(question: String): KeptAnswer? {
        if (!on() || !lasts(question)) return null
        return withContext(Dispatchers.IO) { load().find { it.question == key(question) && now.millis() - it.at in 0..OLDEST } }
    }

    suspend fun keep(question: String, answer: String) {
        if (!on() || !lasts(question) || answer.length !in 2..3_000 || MemoryRepository.looksSecret(question) || MemoryRepository.looksSecret(answer)) return
        withContext(Dispatchers.IO) {
            val all = (load().filterNot { it.question == key(question) } + KeptAnswer(key(question), answer, now.millis())).takeLast(MOST)
            runCatching { file(context, profile.id.value).writeText(JSONArray(all.map { JSONObject().put("q", it.question).put("a", it.text).put("t", it.at) }).toString()) }
        }
    }

    suspend fun questions() = withContext(Dispatchers.IO) { load().map { it.question }.reversed() }
    suspend fun clear() = withContext(Dispatchers.IO) { forget(context, profile.id.value) }

    companion object {
        private const val MOST = 200
        /** Even what stays the same is asked again after a while. */
        private const val OLDEST = 90L * 86_400_000
        private fun r(text: String) = Regex(text, RegexOption.IGNORE_CASE)
        private fun file(context: Context, profile: Int) = File(context.noBackupFilesDir, "answers-$profile.json")
        fun forget(context: Context, profile: Int) { file(context, profile).delete() }

        private val ASKS = r(
            """^(?:what (?:is|are|does|do|was|were) |what's |whats |how (?:many|much) .+ (?:in|is|are) |how (?:does|do) .+ work|how do (?:you|i) (?:say|spell) |define |explain |who (?:was|wrote|invented|painted|composed|discovered) |why (?:is|are|do|does) |when (?:was|were|did) |where is )|""" +
                """^(?:מה זה |מה זאת |מהו |מהי |מהם |מהן |מה (?:הפירוש|המשמעות|ההגדרה|ההבדל|פירוש) |מה בירת |איך אומרים |איך כותבים |איך (?:עובד|עובדת|פועל|פועלת) |כמה .+ (?:יש )?ב|מי (?:היה|הייתה|כתב|כתבה|המציא|המציאה|צייר|ציירה|גילה|גילתה) |למה |מתי (?:היה|הייתה|נולד|נולדה|הומצא|הומצאה) |איפה נמצא|תסביר |תסבירי )""",
        )
        /** Anything that may be different next week. */
        private val CHANGES = r(
            """\b(?:now|today|best|top|popular|famous|tonight|tomorrow|yesterday|week|month|year|current|currently|latest|newest|recent|recently|still|yet|next|last|news|weather|temperature|forecast|rain|price|prices|cost|costs|worth|rate|rates|dollars?|euros?|shekels?|stocks?|shares?|bitcoin|crypto|score|scores|game|match|league|playing|open|opens|closed|closes|hours|traffic|flight|train|bus|president|minister|mayor|king|queen|ceo|boss|champions?|records?|richest|version|update|age|old|population|time|date|elections?|war|law|tax|holiday|shabbat)\b|""" +
                """עכשיו|היום|הכי |הטוב|הפופולר|המפורסם|הלילה|מחר|אתמול|השבוע|החודש|השנה|כרגע|נוכחי|אחרון|אחרונה|האחרונ|החדש|לאחרונה|עדיין|הבא|חדשות|מזג|טמפרטורה|תחזית|גשם|מחיר|עולה|עלות|שווה|שער|דולר|יורו|שקל|מניה|מניות|ביטקוין|תוצאה|משחק|ליגה|פתוח|סגור|שעות|פקקים|טיסה|רכבת|אוטובוס|נשיא|שר |שרת|ראש ה|מלך|מלכת|מנכ|אלוף|אלופת|שיא|העשיר|גרסה|עדכון|גיל|בן כמה|בת כמה|אוכלוסי|תושבים|השעה|תאריך|בחירות|מלחמה|חוק|מס |שבת|חג""",
        )
        /** About the user, or about something that was said before. */
        private val MINE = r(
            """\b(?:my|me|mine|i|i'm|we|our|us|you|your|yours|ultron|he|she|him|her|his|they|them|their|it|its|this|that|these|those|here|there|again|more|else|same)\b|""" +
                """(?<!\p{L})(?:שלי|שלנו|שלך|אני|אנחנו|לי|לנו|אותי|אתה|(?<!(?:כתב|כתבה|המציא|המציאה|צייר|ציירה|גילה|גילתה) )את|אולטרון|הוא|היא|הם|הן|אותו|אותה|אותם|שלו|שלה|שלהם|זה|הזה|הזאת|הזו|האלה|זאת|זו|אלה|אלו|כאן|פה|שם|שוב|עוד)(?!\p{L})""",
        )

        /** Only a question that is complete by itself and whose answer stays the same. When in doubt, no. */
        fun lasts(question: String): Boolean {
            val text = question.trim()
            if (text.length !in 6..160 || '\n' in text) return false
            val ask = ASKS.find(text) ?: return false
            // "How do you say" has a "you" that means nobody.
            val rest = text.substring(ask.range.last + 1)
            return rest.isNotBlank() && !CHANGES.containsMatchIn(text) && !MINE.containsMatchIn(if (ask.value.trim().count { it == ' ' } > 2) ask.value.substringAfter(' ').replace(r("^(?:do|does) (?:you|i)"), "") + rest else if (ask.value.startsWith("מי ")) rest.removePrefix("את ") else rest) && !YEAR.containsMatchIn(text)
        }
        private val YEAR = r("""\b20[2-9]\d\b""")

        fun key(question: String) = question.lowercase().replace(Regex("""[^\p{L}\p{N}%+*/.-]+"""), " ").trim().trimEnd('.')
    }
}
