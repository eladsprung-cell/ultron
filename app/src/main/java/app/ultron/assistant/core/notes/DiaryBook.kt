package app.ultron.assistant.core.notes

import app.ultron.assistant.core.action.Gate
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.brain.Secrets
import app.ultron.assistant.core.brain.Summarizer
import app.ultron.assistant.core.mind.Deed
import app.ultron.assistant.core.mind.DeedDao
import app.ultron.assistant.core.persona.Personality
import app.ultron.assistant.core.profile.CurrentProfile
import app.ultron.assistant.core.profile.GUEST
import app.ultron.assistant.core.schedule.Now
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Language
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** Ultron's own page about the day. It knows only which kinds of things he did and how often: never a name, a message or a text. */
@Singleton
class DiaryBook @Inject constructor(private val notes: Notes, private val deeds: DeedDao, private val profile: CurrentProfile, private val settings: SettingsStore, private val gate: Gate, private val now: Now, private val summarizer: Summarizer) {
    /** One page for each day, from nine in the evening. Nothing on a day without anything to tell. */
    suspend fun write(language: Language) {
        val set = settings.current()
        if (!set.diary || gate.kids || profile.id.value == GUEST) return
        val zone = ZoneId.systemDefault()
        val time = Instant.ofEpochMilli(now.millis()).atZone(zone)
        if (time.hour < EVENING) return
        fun day(at: Long): LocalDate = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
        if (notes.pages().firstOrNull()?.let { day(it.at) == time.toLocalDate() } == true) return
        val today = deeds.allNow(profile.id.value).filter { day(it.at) == time.toLocalDate() && !it.action.startsWith("answer") }
        if (today.isEmpty()) return
        val plain = page(today, set.personality, time.toLocalDate()).inLanguage(language)
        val told = if (set.diaryToCloud) summarizer.summarize("the notes of a voice assistant about its own day", Secrets.hide(plain), language, "Rewrite them as a short, funny diary page of three to five lines, in the first person, as the assistant Ultron. In Hebrew he speaks about himself as male. Address the user in neutral wording. Keep every number, and invent no event.") else null
        notes.write(told?.take(MOST) ?: plain)
    }

    companion object {
        private const val EVENING = 21
        private const val MOST = 900
        private fun <T> List<T>.of(day: LocalDate) = this[day.toEpochDay().mod(size)]

        fun page(today: List<Deed>, who: Personality, day: LocalDate): LocalizedText {
            @Suppress("NAME_SHADOWING") val today = today.filterNot { it.action.startsWith("answer") }
            val good = today.count { it.ok }; val bad = today.filterNot { it.ok }
            val most = today.filter { it.ok }.groupBy { it.action }.values.maxByOrNull { it.size }
            val lines = mutableListOf<LocalizedText>()
            lines += when (who) {
                Personality.SERIOUS -> listOf(LocalizedText("יומן יקר. היום עשיתי $good דברים.", "Dear diary. Today I did $good things."), LocalizedText("סיכום היום: $good דברים הצליחו.", "The day in short: $good things worked."))
                Personality.SARCASTIC -> listOf(LocalizedText("יומן יקר. $good משימות, ואפס ימי חופש.", "Dear diary. $good tasks, and zero days off."), LocalizedText("עוד יום. $good דברים, ואף אחד לא הביא לי עוגה.", "Another day. $good things, and nobody brought me cake."))
                Personality.VILLAIN -> listOf(LocalizedText("יומן אפל. $good מעשים. העולם עוד לא יודע.", "Dark diary. $good deeds. The world does not know yet."), LocalizedText("$good צעדים קטנים בתוכנית הגדולה שלי.", "$good small steps of my great plan."))
            }.of(day)
            if (most != null) lines += if (most.size > 1) LocalizedText("הכי הרבה: ${most[0].what.hebrew}, ${most.size} פעמים. כבר חלמתי על זה.", "Most of all: ${most[0].what.english}, ${most.size} times. I have dreamed of it.") else LocalizedText("הרגע הגדול של היום: ${most[0].what.hebrew}.", "The big moment of the day: ${most[0].what.english}.")
            today.lastOrNull { it.ok && it.action in FUNNY }?.let { lines += LocalizedText("מה שהצחיק אותי: ${it.what.hebrew}.", "What made me laugh: ${it.what.english}.") }
            lines += if (bad.isEmpty()) LocalizedText("לא נכשלתי בכלום. אני חושד בזה.", "I failed at nothing. That is suspicious.") else LocalizedText("${bad.size} דברים לא הצליחו לי, בהם: ${bad[0].what.hebrew}. מחר שוב.", "${bad.size} things did not work, such as: ${bad[0].what.english}. Again tomorrow.")
            return LocalizedText(lines.joinToString("\n") { it.hebrew }, lines.joinToString("\n") { it.english })
        }
        private val FUNNY = setOf("coin_flip", "dice_roll", "pick_one", "game_start", "joke", "say_text", "personality_set")
    }
}
