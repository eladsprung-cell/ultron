package app.ultron.assistant.actions

import android.content.Context
import app.ultron.assistant.core.Navigator
import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.Gate
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.Preparation
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.number
import app.ultron.assistant.core.action.rejected
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.chat.SpokenTexts
import app.ultron.assistant.core.game.AiTrivia
import app.ultron.assistant.core.game.GameHost
import app.ultron.assistant.core.game.GameKind
import app.ultron.assistant.core.game.Level
import app.ultron.assistant.core.settings.SettingsStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

class GameActions @Inject constructor(
    @param:ApplicationContext private val context: Context, private val host: GameHost, private val ai: AiTrivia, private val settings: SettingsStore,
    private val gate: Gate, private val navigator: Navigator, private val texts: SpokenTexts,
) : ActionGroup {
    override val actions: List<UltronAction> = listOf(
        action(
            "game_start", "התחלת משחק", "Starts a game that Ultron hosts: trivia, a math quiz, a capitals quiz, an English words quiz, an opposites quiz, a continents quiz, what comes next (number series), guess the number, the hidden word, truth or dare, tic-tac-toe, or 20 questions",
            text("game", "משחק: trivia, math, capitals, english, opposites, continents, series, number, word, truth_or_dare, tic_tac_toe, i_think, you_think", "One of: trivia, math, capitals, english, opposites, continents, my_number, code, people, series, number (guess a number), word (guess a hidden word by letters, like hangman), truth_or_dare, tic_tac_toe, i_think (Ultron thinks of something), you_think (Ultron guesses)"),
            text("players", "שמות השחקנים", "Names of the players, with commas", required = false),
            text("level", "רמה: family, friends, spicy", "Only for truth or dare: family, friends or spicy", required = false),
            number("questions", "כמה שאלות לכל שחקן", "Trivia questions for each player, 1 to 20", required = false),
            prepare = prepare@{ arguments ->
                if (!settings.current().games) return@prepare rejected("המשחקים כבויים: הגדרות > תוספות חכמות.", "Games are off: Settings > Smart extras.")
                if (kind(arguments.text("game")) == null) return@prepare Preparation.NotUnderstood(LocalizedText("אני מנחה טריוויה, חידון חשבון, חידון ערי בירה, חידון אנגלית, חידון הפכים, חידון יבשות, מה המספר הבא, ניחוש מספר, המילה הנסתרת, אמת או חובה ו-20 שאלות.", "I host trivia, a math quiz, a capitals quiz, an English words quiz, an opposites quiz, a continents quiz, what comes next (number series), guess the number, the hidden word, truth or dare, and 20 questions."))
                val level = arguments.textOrNull("level")
                if (level != null && level(level) == null) return@prepare Preparation.NotUnderstood(LocalizedText("הרמות הן משפחה, חברים ונועז.", "The levels are family, friends and spicy."))
                if (gate.kids && level != null && level(level) != Level.FAMILY) rejected("במצב ילדים יש רק רמת משפחה.", "In Kids Mode there is only the Family level.") else Preparation.Ready(arguments.values)
            },
        ) {
            val kind = kind(it.text("game"))!!
            val names = names(it.textOrNull("players").orEmpty())
            val each = it.numberOrNull("questions")?.toInt()?.coerceIn(1, 20) ?: 5
            val total = each * names.size.coerceIn(1, GameHost.MOST_PLAYERS)
            val extra = if (kind == GameKind.TRIVIA && settings.current().gameAi && !gate.kids) ai.make((total / 2).coerceIn(1, 5), texts.screenLanguage) else emptyList()
            ActionResult.Done(host.start(kind, it.textOrNull("level")?.let(::level) ?: Level.FAMILY, names, each, extra))
        },
        action("game_stop", "סיום המשחק", "Ends the game that Ultron hosts") { ActionResult.Done(host.stop()) },
        action("games_open", "מסך המשחקים", "Opens the games screen", unlock = true) {
            navigator.open("games"); context.openUltron(); done("אלה המשחקים.", "Here are the games.")
        },
    )

    internal companion object {
        fun kind(said: String) = when (said.lowercase().trim().replace(' ', '_')) {
            "trivia", "טריוויה" -> GameKind.TRIVIA
            "math", "חשבון" -> GameKind.MATH
            "capitals", "בירות", "ערי בירה" -> GameKind.CAPITALS
            "english", "אנגלית" -> GameKind.ENGLISH
            "opposites", "הפכים" -> GameKind.OPPOSITES
            "series", "סדרות" -> GameKind.SERIES
            "continents", "יבשות" -> GameKind.CONTINENTS
            "number", "מספר" -> GameKind.NUMBER
            "my_number" -> GameKind.MY_NUMBER
            "code", "bulls_and_cows", "בול_פגיעה" -> GameKind.CODE
            "tic", "tic_tac_toe", "noughts_and_crosses", "איקס_עיגול" -> GameKind.TIC
            "people", "more_people" -> GameKind.PEOPLE
            "truth_or_dare", "אמת_או_חובה" -> GameKind.TRUTH_OR_DARE
            "i_think", "20_questions", "twenty_questions", "20_שאלות" -> GameKind.I_THINK
            "word", "hangman", "hidden_word", "איש_תלוי", "מילה" -> GameKind.WORD
            "you_think" -> GameKind.YOU_THINK
            else -> null
        }
        fun level(said: String) = when (said.lowercase().trim()) {
            "family", "easy", "kids", "משפחה", "משפחתי", "משפחתית", "ילדים" -> Level.FAMILY
            "friends", "friend", "חברים" -> Level.FRIENDS
            "spicy", "hot", "נועז", "נועזת", "חריף" -> Level.SPICY
            else -> null
        }
        /** "Dani, Noa and Yossi", "דני, נועה ויוסי". */
        fun names(said: String): List<String> = said.split(Regex("""\s*[,;]\s*(?:and\s+)?|\s+and\s+|\s+ו-?(?=[א-ת]{2})""", RegexOption.IGNORE_CASE)).map { it.trim().take(20) }.filter { it.isNotEmpty() }.distinct().take(GameHost.MOST_PLAYERS)
    }
}
