package app.ultron.assistant.actions

import app.ultron.assistant.core.action.*
import app.ultron.assistant.core.brain.Summarizer
import app.ultron.assistant.core.calls.CallHistory
import app.ultron.assistant.core.chat.SpokenTexts
import app.ultron.assistant.core.handy.KeptDates
import app.ultron.assistant.core.memory.MemoryRepository
import app.ultron.assistant.core.mind.Gifts
import app.ultron.assistant.core.mind.Habits
import app.ultron.assistant.core.mind.Likes
import app.ultron.assistant.core.names.Relation
import app.ultron.assistant.core.names.Relatives
import app.ultron.assistant.core.notes.Notes
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.schedule.Now
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Language
import dagger.Lazy
import javax.inject.Inject
import kotlinx.coroutines.flow.first

/** "I'm bored", and ideas for a gift. */
class LeisureActions @Inject constructor(
    private val settings: SettingsStore, private val memories: MemoryRepository, private val habits: Habits, private val notes: Notes, private val calls: CallHistory, private val relatives: Relatives, private val dates: KeptDates,
    private val device: DeviceState, private val gate: Gate, private val now: Now, private val texts: SpokenTexts, private val summarizer: Lazy<Summarizer>, private val registry: Lazy<ActionRegistry>,
) : ActionGroup {
    private class Idea(val hebrew: String, val english: String, val id: String, val arguments: Map<String, Any>)
    /** What was offered last time comes last. */
    private var before = setOf<String>()

    override val actions: List<UltronAction> = listOf(
        action("bored", "משעמם לי", "Suggests three things to do, from what the user likes", text("go", "הבחירה", "Leave out", required = false), unlock = true, prepare = ::suggest) { chosen ->
            // The chosen one is a command like any other, so a call still asks first.
            registry.get().run(chosen.text("go"), chosen.values.filterKeys { it.startsWith(OF) }.mapKeys { it.key.removePrefix(OF) })
        },
        action(
            "gift_ideas", "רעיונות למתנה", "Suggests gifts for a person from what the user told about them. It only suggests, and never buys",
            text("person", "למי", "The person"), number("budget", "תקציב בשקלים", "The most to spend, in shekels", required = false), unlock = true, prepare = ::gifts,
        ) { chosen -> registry.get().run("web_search", mapOf("query" to chosen.text("query"))) },
    )

    private suspend fun suggest(arguments: Arguments): Preparation {
        if (!settings.current().boredOn) return rejected("הצעות לזמן פנוי כבויות. מפעילים אותן בהגדרות > תוספות חכמות.", "Ideas for free time are off. Turn them on in Settings > Smart extras.")
        val all = (listOfNotNull(like(), friend(), idea(), habit()).shuffled() + games().shuffled()).filter { registry.get().preview(it.id, it.arguments) !is Preview.Not }
        // At most two games, unless nothing else is known.
        val found = all.sortedBy { it.english in before }.let { sorted -> sorted.filter { it.id != "game_start" }.take(2).let { some -> some + sorted.filter { it.id == "game_start" } } }.take(3)
        if (found.isEmpty()) return rejected("אין לי רעיון כרגע.", "I have no idea right now.")
        before = found.map { it.english }.toSet()
        return Preparation.Choose(
            LocalizedText("הנה כמה רעיונות. מה מתאים?", "Here are some ideas. Which one?"),
            found.map { one -> Choice(LocalizedText(one.hebrew, one.english), mapOf("go" to one.id) + one.arguments.mapKeys { OF + it.key }) },
        )
    }

    private fun games() = listOf(
        Idea("טריוויה איתי", "Trivia with me", "game_start", mapOf("game" to "trivia")),
        Idea("אני חושב על משהו, ואפשר לנחש ב-20 שאלות", "I think of something, and you guess with 20 questions", "game_start", mapOf("game" to "i_think")),
        Idea("לחשוב על משהו, ואני אנחש", "You think of something, and I guess", "game_start", mapOf("game" to "you_think")),
    )

    private suspend fun like(): Idea? {
        if (gate.kids) return null
        // "Dani loves chess" is about Dani. Only sentences about the user count.
        val mine = memories.allNow().map { it.text }.filter { ME.containsMatchIn(it) }
        val memory = mine.filter { Likes.of(it) != null }.randomOrNull() ?: return null
        val what = Likes.of(memory)!!
        return if (Likes.isMusic(memory)) Idea("מוזיקה: $what", "Music: $what", "music_search", mapOf("query" to what)) else Idea("סרטונים על $what", "Videos about $what", "youtube_search", mapOf("query" to what))
    }

    /** Someone the user used to talk to, and not in the last two weeks. The list stays on the phone. */
    private suspend fun friend(): Idea? {
        if (gate.kids || !device.isGranted(AppPermission.CALL_LOG)) return null
        val day = 24 * 3_600_000L
        val all = calls.since(now.millis() - 365 * day).filter { it.name != null && it.seconds > 30 }.groupBy { it.name!! }
        val name = all.filter { (_, list) -> list.size >= 4 && list.maxOf { it.at } < now.millis() - 14 * day }.keys.randomOrNull() ?: return null
        val days = (now.millis() - all.getValue(name).maxOf { it.at }) / day
        return Idea("להתקשר ל$name. עברו $days ימים", "Call $name. It has been $days days", "call_contact", mapOf("contact" to name))
    }

    private suspend fun idea(): Idea? {
        if (gate.kids) return null
        val note = notes.allNow().filter { it.topic.isNotEmpty() }.randomOrNull() ?: return null
        return Idea("להמשיך עם הרעיון: ${note.text.take(50)}", "Go on with your idea: ${note.text.take(50)}", "note_read", mapOf("topic" to note.topic))
    }

    private suspend fun habit(): Idea? {
        if (gate.kids) return null
        val app = habits.noticed.first().map { it.first.command }.firstNotNullOfOrNull { said -> APP.find(said)?.groupValues?.get(1) } ?: return null
        return Idea("לפתוח את $app", "Open $app", "open_app", mapOf("app" to app))
    }

    private suspend fun gifts(arguments: Arguments): Preparation {
        val set = settings.current()
        if (!set.giftsOn) return rejected("רעיונות למתנה כבויים. מפעילים אותם בהגדרות > תוספות חכמות.", "Gift ideas are off. Turn them on in Settings > Smart extras.")
        val said = arguments.text("person").trim().replace(Regex("""(?:'s|’s)(?: birthday)?$| birthday$|^יום ההולדת של """), "")
        val name = relatives.name(said) ?: said
        val budget = arguments.numberOrNull("budget")?.toInt()?.takeIf { it > 0 }
        val names = listOfNotNull(name, said.removePrefix("my "), Relation.of(said)?.hebrew, Relation.of(said)?.english).distinct()
        val known = memories.allNow().map { it.text }
        val facts = names.flatMap { Likes.about(it, known) }.distinct().filterNot(MemoryRepository::looksSecret).take(MOST_FACTS)
        if (facts.isEmpty()) return rejected("אני עוד לא יודע שום דבר על $name. אפשר להגיד למשל: תזכור ש$name אוהב קפה.", "I know nothing about $name yet. You can say, for example: remember that $name loves coffee.")
        val language = Language.dominant(said) ?: texts.screenLanguage
        val cloud = set.giftsToCloud && !gate.kids && device.isOnline()
        val asked = if (cloud) summarizer.get().gifts(facts, budget, language) else emptyList()
        val ideas = asked.ifEmpty { Gifts.ideas(facts.mapNotNull { Likes.of(it) ?: it }).map { it.inLanguage(language) } }
        if (ideas.isEmpty()) return rejected(
            "אני יודע על $name: ${facts.joinToString("; ")}. לא מצאתי לזה רעיון בעצמי. בהגדרות > פרטיות אפשר להרשות לי לשאול את Gemini.",
            "I know about $name: ${facts.joinToString("; ")}. I found no idea for that by myself. In Settings > Privacy you can let me ask Gemini.",
        )
        val limit = budget?.let { LocalizedText(" עד $it ₪", " up to ₪$it") } ?: LocalizedText("", "")
        // Only an estimate, and nobody looked in a shop.
        val note = if (asked.isEmpty() || budget == null) LocalizedText("", "") else LocalizedText(" המחירים הם הערכה.", " The prices are an estimate.")
        return Preparation.Choose(
            LocalizedText("רעיונות ל$name${limit.hebrew}.${note.hebrew} בחירה פותחת חיפוש, ואני לא קונה.", "Ideas for $name${limit.english}.${note.english} Choosing one opens a search. I do not buy."),
            ideas.take(5).map { one -> Choice(one, mapOf("query" to one.substringBefore(" (").trim() + (budget?.let { if (language == Language.HEBREW) " מתנה עד $it שקל" else " gift under $it shekels" } ?: if (language == Language.HEBREW) " מתנה" else " gift"))) },
        )
    }

    private companion object {
        const val OF = "of_"
        const val MOST_FACTS = 8
        val ME = Regex("""\b(?:i|i'm|my)\b|(?<!\p{L})(?:אני|עליי|עלי|שלי)(?!\p{L})""", RegexOption.IGNORE_CASE)
        val APP = Regex("^(?:open|תפתח את) (.+)$", RegexOption.IGNORE_CASE)
    }
}
