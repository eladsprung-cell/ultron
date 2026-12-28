package app.ultron.assistant.core.game

import android.content.Context
import androidx.core.content.edit
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.chat.parseYesNo
import app.ultron.assistant.core.command.parseNumber
import app.ultron.assistant.core.command.words
import app.ultron.assistant.core.know.Countries
import app.ultron.assistant.core.know.Handbook
import app.ultron.assistant.core.know.WordPlay
import app.ultron.assistant.core.names.NameMatcher
import app.ultron.assistant.core.persona.Mood
import app.ultron.assistant.core.persona.Personality
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.pow
import kotlin.random.Random
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class GameKind(val title: LocalizedText) {
    TRIVIA(LocalizedText("טריוויה", "Trivia")),
    TRUTH_OR_DARE(LocalizedText("אמת או חובה", "Truth or Dare")),
    MATH(LocalizedText("חידון חשבון", "Math quiz")),
    CAPITALS(LocalizedText("חידון ערי בירה", "Capitals quiz")),
    ENGLISH(LocalizedText("חידון מילים באנגלית", "English words quiz")),
    OPPOSITES(LocalizedText("חידון הפכים", "Opposites quiz")),
    /** Numbers in a row, and what comes next. */
    SERIES(LocalizedText("מה המספר הבא", "What comes next")),
    CONTINENTS(LocalizedText("חידון יבשות", "Continents quiz")),
    /** A number from 1 to 100, with "higher" and "lower". */
    NUMBER(LocalizedText("ניחוש מספר", "Guess the number")),
    /** The other way around: a player thinks of the number. */
    MY_NUMBER(LocalizedText("אולטרון מנחש מספר", "Ultron guesses your number")),
    /** Bulls and cows: four different digits. */
    CODE(LocalizedText("בול פגיעה", "Bulls and cows")),
    /** Squares 1 to 9. The player is X and begins. */
    TIC(LocalizedText("איקס עיגול", "Tic-tac-toe")),
    PEOPLE(LocalizedText("איפה יש יותר אנשים", "Which country has more people")),
    /** A hidden word, one letter at a time. */
    WORD(LocalizedText("המילה הנסתרת", "The hidden word")),
    /** Ultron thinks of something and the players ask. */
    I_THINK(LocalizedText("20 שאלות: אולטרון חושב על משהו", "20 Questions: Ultron thinks of something")),
    /** A player thinks of something and Ultron asks. */
    YOU_THINK(LocalizedText("20 שאלות: אולטרון מנחש", "20 Questions: Ultron guesses")),
    ;
    /** Questions with one right answer, and points. */
    val quiz get() = this == TRIVIA || this == MATH || this == CAPITALS || this == ENGLISH || this == OPPOSITES || this == SERIES || this == CONTINENTS || this == PEOPLE
}

data class Player(val name: String, val score: Int = 0)

/** What the screen shows. [last] is the last thing that Ultron said. [board] is nine squares of tic-tac-toe: X, O or a space. */
data class GameState(val kind: GameKind, val level: Level, val players: List<Player>, val turn: Int = 0, val asked: Int = 0, val questions: Int = 0, val last: LocalizedText, val board: String? = null)

/** Leads the games. It gets every sentence while a game is on, and leaves alone what is not about the game. */
@Singleton
class GameHost internal constructor(private val seen: Seen, private val random: Random, private val clock: () -> Long) {
    @Inject constructor(@ApplicationContext context: Context) : this(FileSeen(context), Random.Default, System::currentTimeMillis)

    /** Which questions were already asked, so that the next game brings new ones. */
    interface Seen { fun all(): Set<String>; fun set(keys: Set<String>) }
    private class FileSeen(context: Context) : Seen {
        private val file = context.getSharedPreferences("games", Context.MODE_PRIVATE)
        override fun all(): Set<String> = file.getStringSet("seen", emptySet()).orEmpty()
        override fun set(keys: Set<String>) = file.edit { putStringSet("seen", keys) }
    }

    private val mutable = MutableStateFlow<GameState?>(null)
    val state: StateFlow<GameState?> = mutable
    private var heardAt = 0L

    /** A game that nobody touched for a while is over, so that a question the next day is not an answer. */
    val active: Boolean get() = mutable.value != null && clock() - heardAt < FORGET_MILLIS

    /** Whether to go on listening without the wake word. An answer to a truth is for the friends and not for Ultron. */
    val listens: Boolean get() = active && card == null

    /** Without the wake word, long sentences are people who talk with each other. */
    fun wants(text: String) = listens && words(text).size <= 12

    private var deck = ArrayDeque<Trivia>()
    private var trivia: Trivia? = null
    private var card: Card? = null
    private var secret: Thing? = null
    private var question: LocalizedText? = null
    private var asking: Trait? = null
    private var guess: Thing? = null
    private var hidden = 0
    private var low = 1
    private var high = 100
    private var code = ""
    private var word: LocalizedText? = null
    private val letters = LinkedHashSet<Char>()
    private val known = LinkedHashMap<String, Double>()
    private val ruledOut = mutableSetOf<Thing>()

    fun start(kind: GameKind, level: Level, names: List<String>, each: Int = 5, extra: List<Trivia> = emptyList()): LocalizedText {
        val players = names.distinct().take(MOST_PLAYERS).ifEmpty { listOf("") }.map(::Player)
        heardAt = clock()
        trivia = null; card = null; secret = null; asking = null; guess = null; question = null
        known.clear(); ruledOut.clear(); letters.clear()
        val questions = if (kind.quiz) each.coerceIn(1, 20) * players.size else if (kind == GameKind.WORD) MOST_MISSES else 20
        mutable.value = GameState(kind, level, players, questions = questions, last = kind.title)
        val opening = when (kind) {
            GameKind.TRIVIA -> {
                deck = ArrayDeque(deal(GameData.trivia, questions - extra.size, { it.question.english }).plus(extra).shuffled(random))
                val length = if (questions == 1) t("שאלה אחת", "one question") else t("$questions שאלות", "$questions questions")
                t("משחקים טריוויה, ${length.hebrew}. אפשר לומר \"דלג\" או \"סיים את המשחק\".", "Let's play trivia, ${length.english}. You can say \"skip\" or \"end the game\".") + nextTrivia()
            }
            GameKind.MATH, GameKind.CAPITALS, GameKind.ENGLISH, GameKind.OPPOSITES, GameKind.SERIES, GameKind.CONTINENTS, GameKind.PEOPLE -> {
                deck = ArrayDeque(when (kind) { GameKind.MATH -> List(questions) { sum() }; GameKind.SERIES -> List(questions) { series() }; GameKind.CONTINENTS -> continents(); GameKind.PEOPLE -> morePeople(); GameKind.CAPITALS -> capitals(); GameKind.ENGLISH -> englishWords(); else -> opposites() }.shuffled(random).take(questions))
                mutable.value = mutable.value!!.copy(questions = deck.size)
                t("${kind.title.hebrew}, ${deck.size} שאלות. אפשר לומר \"דלג\" או \"סיים את המשחק\".", "${kind.title.english}, ${deck.size} questions. You can say \"skip\" or \"end the game\".") + nextTrivia()
            }
            GameKind.NUMBER -> {
                hidden = random.nextInt(1, 101)
                t("חשבתי על מספר מ-1 עד 100. מה הניחוש?", "I am thinking of a number from 1 to 100. What is your guess?")
            }
            GameKind.MY_NUMBER -> {
                low = 1; high = 100
                t("צריך לחשוב על מספר מ-1 עד 100, ולענות לי: יותר גבוה, יותר נמוך או נכון.", "Think of a number from 1 to 100, and answer me: higher, lower or correct.") + guessed()
            }
            GameKind.CODE -> {
                code = (0..9).shuffled(random).take(4).joinToString("")
                t("חשבתי על קוד של ארבע ספרות שונות. מנחשים ארבע ספרות, ואני אומר כמה במקום הנכון וכמה במקום אחר.", "I am thinking of a code of four different digits. Guess four digits, and I say how many are in the right place and how many are in another place.")
            }
            GameKind.TIC -> {
                mutable.value = mutable.value!!.copy(board = " ".repeat(9))
                t("המשבצות ממוספרות מ-1 עד 9: השורה העליונה היא 1, 2, 3, והתחתונה 7, 8, 9. השחקן הוא איקס ומתחיל. איזו משבצת?", "The squares are numbered 1 to 9: the top row is 1, 2, 3 and the bottom row is 7, 8, 9. You are X and you begin. Which square?")
            }
            GameKind.WORD -> {
                val new = hiddenWords().random(random).also { word = it }
                t("חשבתי על מילה. אומרים אות, או את כל המילה, ומותר לטעות עד ${MOST_MISSES - 1} פעמים.", "I am thinking of a word. Say a letter, or the whole word. You may be wrong ${MOST_MISSES - 1} times.") +
                    t("${letterCount(new.hebrew)} אותיות: ${masked(new.hebrew)}", "${letterCount(new.english)} letters: ${masked(new.english)}")
            }
            GameKind.TRUTH_OR_DARE -> t("משחקים אמת או חובה, ברמת ${level.title.hebrew}. תמיד מותר לומר \"דלג\".", "Let's play truth or dare, level ${level.title.english}. You can always say \"skip\".") + truthOrDare()
            GameKind.I_THINK -> {
                secret = GameData.things.random(random)
                t("חשבתי על משהו. יש 20 שאלות של כן ולא. למשל: זה בעל חיים? אפשר גם לומר \"אני מוותר\". ואם רוצים שאני אנחש, אומרים \"תנחש אתה\".", "I am thinking of something. You have 20 yes or no questions. For example: is it an animal? You can also say \"I give up\". If you want me to guess instead, say \"you guess\".")
            }
            GameKind.YOU_THINK -> t("צריך לחשוב על חיה, חפץ, אוכל או משהו בטבע, ולא לגלות לי. עונים כן, לא או לא בטוח.", "Think of an animal, an object, a food or something in nature, and do not tell me. Answer yes, no or not sure.") + nextGuess()
        }
        return opening.also(::remember)
    }

    fun stop(): LocalizedText {
        val now = mutable.value ?: return t("אין משחק פתוח.", "No game is on.")
        val told = when (now.kind) {
            GameKind.TRIVIA, GameKind.MATH, GameKind.CAPITALS, GameKind.ENGLISH, GameKind.OPPOSITES, GameKind.SERIES, GameKind.CONTINENTS, GameKind.PEOPLE -> scores(now)
            GameKind.NUMBER -> t("המספר היה $hidden.", "The number was $hidden.")
            GameKind.CODE -> t("הקוד היה $code.", "The code was $code.")
            GameKind.WORD -> word?.let { t("המילה הייתה ${it.hebrew}.", "The word was ${it.english}.") }
            GameKind.I_THINK -> secret?.let { t("זה היה ${it.name.hebrew}.", "It was: ${it.name.english}.") }
            else -> null
        }
        end()
        return t("סיימנו את המשחק.", "The game is over.") + told
    }

    private fun end() { mutable.value = null; trivia = null; card = null; secret = null; asking = null; guess = null; question = null; deck.clear() }

    /** Null when the sentence is not about the game. [isCommand] tells whether Ultron would understand it as an ordinary command. */
    fun hear(text: String, mood: Mood = Mood(), kids: Boolean = false, isCommand: Boolean = false): LocalizedText? {
        if (!active) { if (mutable.value != null) end(); return null }
        val now = mutable.value ?: return null
        if (kids && now.level != Level.FAMILY) { end(); return null }
        val said = text.trim().trim('.', '!', ',', ' ')
        if (END.containsMatchIn(said)) return stop()
        val reply = when {
            SCORE.containsMatchIn(said) -> if (now.kind.quiz) scores(now) else t("במשחק הזה אין ניקוד.", "There is no score in this game.")
            AGAIN.matches(said) -> question ?: now.last
            now.kind == GameKind.I_THINK && YOU_GUESS.containsMatchIn(said) -> start(GameKind.YOU_THINK, now.level, emptyList())
            now.kind == GameKind.NUMBER -> number(said, now, isCommand)
            now.kind == GameKind.MY_NUMBER -> myNumber(said, now)
            now.kind == GameKind.CODE -> code(said, now, isCommand)
            now.kind == GameKind.TIC -> square(said, now, isCommand)
            now.kind == GameKind.WORD -> letter(said, now, isCommand)
            now.kind.quiz -> trivia(said, now, mood, isCommand)
            now.kind == GameKind.TRUTH_OR_DARE -> truthOrDare(said, now)
            now.kind == GameKind.I_THINK -> answer(said, now, mood, isCommand)
            else -> listen(said, now)
        } ?: return null
        heardAt = clock()
        remember(reply)
        return reply
    }

    private fun remember(told: LocalizedText) { mutable.value = mutable.value?.copy(last = told) }

    // Trivia

    private fun nextTrivia(): LocalizedText {
        val now = mutable.value!!
        val next = deck.removeFirstOrNull() ?: return scores(now, final = true).also { end() }
        trivia = next
        mutable.value = now.copy(asked = now.asked + 1)
        val mark = if (next.ai) t("שאלה מהבינה המלאכותית, אולי עם טעות.", "A question by the AI, so it can be wrong.") else null
        return (called(now)?.let { it + mark + next.question } ?: (mark?.let { it + next.question } ?: next.question)).also { question = it }
    }

    private fun trivia(said: String, now: GameState, mood: Mood, isCommand: Boolean): LocalizedText? {
        val asked = trivia ?: return null
        val right = fits(said, asked.answers)
        if (!right && !SKIP.containsMatchIn(said) && isCommand) return null
        val judged = when {
            right -> RIGHT.of(mood, random)
            SKIP.containsMatchIn(said) -> t("התשובה: ${asked.answer.hebrew}.", "The answer: ${asked.answer.english}.")
            else -> WRONG.of(mood, random) + t("התשובה: ${asked.answer.hebrew}.", "The answer: ${asked.answer.english}.")
        }
        val players = if (right) now.players.mapIndexed { i, one -> if (i == now.turn) one.copy(score = one.score + 1) else one } else now.players
        mutable.value = now.copy(players = players, turn = (now.turn + 1) % players.size)
        return judged + nextTrivia()
    }

    private fun scores(now: GameState, final: Boolean = false): LocalizedText {
        if (now.players.size == 1) return now.players[0].score.let { t(if (final) "סיימנו. התוצאה: $it מתוך ${now.asked}." else "הניקוד: $it.", if (final) "That was the last one. The result: $it out of ${now.asked}." else "The score: $it.") }
        val table = now.players.sortedByDescending { it.score }.joinToString(", ") { "${it.name} ${it.score}" }
        val best = now.players.filter { one -> one.score == now.players.maxOf { it.score } }
        val end = when { !final -> null; best.size == 1 -> t("המקום הראשון: ${best[0].name}!", "${best[0].name} wins!"); else -> t("תיקו!", "It is a tie!") }
        return t("הניקוד: $table.", "The score: $table.") + end
    }

    private fun sum(): Trivia {
        val (words, english, value) = when (random.nextInt(4)) {
            0 -> { val a = random.nextInt(5, 90); val b = random.nextInt(5, 90); Triple("$a ועוד $b", "$a plus $b", a + b) }
            1 -> { val a = random.nextInt(20, 100); val b = random.nextInt(3, a); Triple("$a פחות $b", "$a minus $b", a - b) }
            2 -> { val a = random.nextInt(2, 11); val b = random.nextInt(2, 11); Triple("$a כפול $b", "$a times $b", a * b) }
            else -> { val a = random.nextInt(2, 11); val b = random.nextInt(2, 11); Triple("${a * b} חלקי $a", "${a * b} divided by $a", b) }
        }
        return Trivia(t("כמה זה $words?", "What is $english?"), listOf("$value"), listOf("$value"))
    }

    /** Five numbers with one simple rule. The first four are said. */
    private fun series(): Trivia {
        val from = random.nextInt(1, 12); val step = random.nextInt(2, 10)
        val row = when (random.nextInt(6)) {
            0 -> List(5) { from + it * step }
            1 -> List(5) { from + (4 - it) * step }
            2 -> { val times = random.nextInt(2, 4); generateSequence(random.nextInt(1, 6)) { it * times }.take(5).toList() }
            3 -> List(5) { (it + from).let { one -> one * one } }
            // Each number is the sum of the two before it.
            4 -> generateSequence(random.nextInt(1, 5) to random.nextInt(7, 12)) { (a, b) -> b to a + b }.map { it.first }.take(5).toList()
            // The steps grow by one: 2, 3, 4 and 5.
            else -> generateSequence(from to 2) { (now, add) -> now + add to add + 1 }.map { it.first }.take(5).toList()
        }
        val shown = row.take(4).joinToString(", ")
        return Trivia(t("מה המספר הבא: $shown?", "What comes next: $shown?"), listOf("${row[4]}"), listOf("${row[4]}"))
    }

    private fun continents() = QUIZ_COUNTRIES.mapNotNull { code -> Countries.all.firstOrNull { it.code == code } }.map { one ->
        val place = Countries.continent(one)
        Trivia(t("באיזו יבשת נמצאת ${one.name.hebrew}?", "Which continent is ${one.name.english} in?"), listOf(place.hebrew), listOf(place.english))
    }

    /** Only pairs with a clear answer: one has at least a third more people. */
    private fun morePeople(): List<Trivia> {
        val all = QUIZ_COUNTRIES.mapNotNull { code -> Countries.all.firstOrNull { it.code == code } }.shuffled(random)
        return all.chunked(2).filter { it.size == 2 }.mapNotNull { (one, other) ->
            val ratio = Handbook.peopleRatio(one, other)?.takeIf { it > 1.33 || it < 0.75 } ?: return@mapNotNull null
            val right = (if (ratio > 1) one else other).name
            Trivia(t("איפה יש יותר אנשים: ${one.name.hebrew} או ${other.name.hebrew}?", "Which has more people: ${one.name.english} or ${other.name.english}?"), listOf(right.hebrew), listOf(right.english))
        }
    }

    private fun capitals() = QUIZ_COUNTRIES.mapNotNull { code -> Countries.all.firstOrNull { it.code == code } }.map { Trivia(t("מה הבירה של ${it.name.hebrew}?", "What is the capital of ${it.name.english}?"), listOf(it.capital.hebrew), listOf(it.capital.english)) }

    /** The answer is the English word in both languages, because this quiz is for learning English. */
    private fun englishWords() = WordPlay.english().map { (right, hebrew) -> Trivia(t("איך אומרים $hebrew באנגלית?", "What is $hebrew in English?"), right, right) }

    private fun opposites() = WordPlay.pairs().map { (one, other) ->
        Trivia(t("מה ההפך של ${one.hebrew}?", "What is the opposite of ${one.english}?"), (listOf(other.hebrew) + WordPlay.opposites(one.hebrew)).distinct(), (listOf(other.english) + WordPlay.opposites(one.english)).distinct())
    }

    // Guess the number

    private fun number(said: String, now: GameState, isCommand: Boolean): LocalizedText? {
        if (GIVE_UP.containsMatchIn(said)) return t("המספר היה $hidden.", "The number was $hidden.").also { end() }
        val all = words(said).takeIf { it.size <= 6 }.orEmpty()
        val guess = (0 until all.size).firstNotNullOfOrNull { from -> (all.size downTo from + 1).firstNotNullOfOrNull { to -> parseNumber(all.subList(from, to)) } }?.toInt()
            ?: return if (isCommand) null else t("צריך מספר מ-1 עד 100, או \"אני מוותר\".", "Say a number from 1 to 100, or \"I give up\".")
        val asked = now.asked + 1
        if (guess == hidden) { end(); return if (asked == 1) t("נכון, בניחוש הראשון!", "Correct, with the first guess!") else t("נכון! המספר היה $guess, אחרי $asked ניחושים.", "Correct! The number was $guess, after $asked guesses.") }
        mutable.value = now.copy(asked = asked)
        return if (hidden > guess) t("יותר גבוה מ-$guess.", "Higher than $guess.") else t("יותר נמוך מ-$guess.", "Lower than $guess.")
    }

    // A number of the player

    private fun guessed(): LocalizedText { hidden = (low + high) / 2; return t("זה $hidden?", "Is it $hidden?") }

    private fun myNumber(said: String, now: GameState): LocalizedText? {
        // "נמוך מדי" speaks of the guess, and "יותר נמוך" of the number.
        val tooLow = TOO_LOW.containsMatchIn(said); val tooHigh = TOO_HIGH.containsMatchIn(said)
        val up = tooLow || !tooHigh && HIGHER.containsMatchIn(said); val down = tooHigh || !tooLow && LOWER.containsMatchIn(said)
        val tries = now.asked + 1
        if (up == down) {
            if (up || !STARTS_YES.containsMatchIn(said)) return if (STARTS_NO.containsMatchIn(said)) t("המספר גבוה יותר או נמוך יותר מ-$hidden?", "Is your number higher or lower than $hidden?") else null
            end()
            return if (tries == 1) t("ניחשתי בפעם הראשונה!", "I got it with the first guess!") else t("מצאתי אותו ב-$tries ניחושים.", "I found it with $tries guesses.")
        }
        if (up) low = hidden + 1 else high = hidden - 1
        if (low > high) { end(); return t("אין מספר כזה, אז אחת התשובות לא התאימה. אפשר לשחק שוב.", "There is no such number, so one of the answers did not fit. We can play again.") }
        mutable.value = now.copy(asked = tries)
        return guessed()
    }

    // Bulls and cows

    private fun code(said: String, now: GameState, isCommand: Boolean): LocalizedText? {
        if (GIVE_UP.containsMatchIn(said)) return t("הקוד היה $code.", "The code was $code.").also { end() }
        // "1234", "1 2 3 4" and "one two three four".
        val written = said.filter(Char::isDigit)
        val guess = written.ifEmpty { words(said).mapNotNull { word -> parseNumber(listOf(word))?.takeIf { it in 0.0..9.0 }?.toInt() }.joinToString("") }
        if (guess.isEmpty() && isCommand) return null
        if (guess.length != 4 || guess.toSet().size != 4) return t("צריך ארבע ספרות שונות, או \"אני מוותר\".", "Say four different digits, or \"I give up\".")
        val tries = now.asked + 1
        val right = guess.indices.count { guess[it] == code[it] }; val near = guess.count { it in code } - right
        if (right == 4) { end(); return if (tries == 1) t("נכון, בניחוש הראשון!", "Correct, with the first guess!") else t("נכון! הקוד הוא $code, אחרי $tries ניחושים.", "Correct! The code is $code, after $tries guesses.") }
        mutable.value = now.copy(asked = tries)
        val shown = guess.toList().joinToString(" ")
        return if (right + near == 0) t("$shown: אף ספרה לא נמצאת בקוד.", "$shown: none of these digits is in the code.") else t("$shown: $right במקום הנכון, $near במקום אחר.", "$shown: $right in the right place, $near in another place.")
    }

    // Tic-tac-toe

    private fun square(said: String, now: GameState, isCommand: Boolean): LocalizedText? {
        val board = now.board ?: return null
        if (GIVE_UP.containsMatchIn(said)) return t("בסדר, הפעם ניצחתי אני.", "All right, this one is mine.").also { end() }
        val chosen = SQUARES.entries.firstOrNull { it.key.containsMatchIn(said) }?.value ?: words(said).firstNotNullOfOrNull { word -> parseNumber(listOf(word))?.takeIf { it in 1.0..9.0 && it % 1 == 0.0 }?.toInt() }
        if (chosen == null) return if (isCommand) null else t("צריך מספר של משבצת, מ-1 עד 9.", "Say the number of a square, 1 to 9.")
        val free = open(board)
        if (chosen - 1 !in free) return t("משבצת $chosen תפוסה. פנויות: ${free.joinToString(", ") { "${it + 1}" }}.", "Square $chosen is taken. Free: ${free.joinToString(", ") { "${it + 1}" }}.")
        val mine = board.with(chosen - 1, 'X')
        if (won(mine, 'X')) { end(); return t("שלוש בשורה. ניצחון שלך!", "Three in a row. You win!") }
        if (open(mine).isEmpty()) { end(); return t("הלוח מלא. תיקו!", "The board is full. It is a tie!") }
        val reply = move(mine); val after = mine.with(reply, 'O')
        val told = t("אני בוחר ב-${reply + 1}.", "I take ${reply + 1}.")
        if (won(after, 'O')) { end(); return told + t("שלוש בשורה. ניצחתי!", "Three in a row. I win!") }
        mutable.value = now.copy(asked = now.asked + 1, board = after)
        return told + t("פנויות: ${open(after).joinToString(", ") { "${it + 1}" }}.", "Free: ${open(after).joinToString(", ") { "${it + 1}" }}.")
    }

    /** Wins when he can, and nearly always blocks. A game that nobody can win is no fun. */
    private fun move(board: String): Int {
        val free = open(board)
        free.firstOrNull { won(board.with(it, 'O'), 'O') }?.let { return it }
        free.firstOrNull { won(board.with(it, 'X'), 'X') }?.takeIf { random.nextInt(5) > 0 }?.let { return it }
        return if (4 in free && random.nextInt(3) > 0) 4 else free.random(random)
    }

    private fun open(board: String) = board.indices.filter { board[it] == ' ' }
    private fun won(board: String, who: Char) = LINES.any { line -> line.all { board[it] == who } }
    private fun String.with(at: Int, who: Char) = replaceRange(at, at + 1, who.toString())

    // The hidden word

    /** The Hebrew and the English word are of the same thing, and each is guessed with letters of its own language. */
    private fun hiddenWords() = GameData.things.map { it.name }.filter { one -> listOf(one.hebrew, one.english).all { it.length in 3..10 && it.all(Char::isLetter) } }

    private fun letterCount(word: String) = word.count(Char::isLetter)
    private fun masked(word: String) = word.map { if (plain(it) in letters) it.uppercaseChar().toString() else "–" }.joinToString(" ")

    private fun letter(said: String, now: GameState, isCommand: Boolean): LocalizedText? {
        val both = word ?: return null
        if (GIVE_UP.containsMatchIn(said)) return t("המילה הייתה ${both.hebrew}.", "The word was ${both.english}.").also { end() }
        val short = words(said).filterNot { it in LETTER_WORDS }.joinToString(" ")
        val hebrew = short.any { it in 'א'..'ת' }
        val target = if (hebrew) both.hebrew else both.english
        val won = t("נכון! המילה היא ${both.hebrew}.", "Correct! The word is ${both.english}.")
        if (short == target.lowercase()) { end(); return won }
        val one = plain(LETTER_NAMES[short] ?: short.singleOrNull()?.takeIf(Char::isLetter) ?: ' ')
        if (one == ' ' && (isCommand || short.isEmpty() || ' ' in short)) return if (isCommand) null else t("צריך אות אחת או מילה אחת.", "Say one letter or one word.")
        if (one != ' ' && !letters.add(one)) return t("האות הזו כבר נאמרה. ${masked(both.hebrew)}", "That letter was already said. ${masked(both.english)}")
        val found = if (one == ' ') 0 else target.count { plain(it) == one }
        if (found > 0) {
            if (target.all { plain(it) in letters }) { end(); return won }
            return t("יש! ${masked(both.hebrew)}", "Yes! ${masked(both.english)}")
        }
        val asked = now.asked + 1
        mutable.value = now.copy(asked = asked)
        if (asked >= MOST_MISSES) { end(); return t("לא, ונגמרו הטעויות. המילה הייתה ${both.hebrew}.", "No, and that was the last chance. The word was ${both.english}.") }
        val left = MOST_MISSES - asked
        val chances = if (left == 1) t("זה הניסיון האחרון.", "This is the last chance.") else t("נשארו $left ניסיונות.", "$left chances left.")
        return t("לא.", "No.") + chances + t(masked(both.hebrew), masked(both.english))
    }

    // Truth or Dare

    private fun truthOrDare(): LocalizedText {
        card = null
        return ((called(mutable.value!!) ?: LocalizedText("", "")) + t("אמת או חובה?", "Truth or dare?")).also { question = it }
    }

    private fun truthOrDare(said: String, now: GameState): LocalizedText? {
        val dare = DARE.containsMatchIn(said); val truth = TRUTH.containsMatchIn(said)
        if (card == null && dare != truth || card != null && dare != truth && words(said).size <= 2) return deal(GameData.cards.filter { it.level == now.level && it.dare == dare }, 1) { it.text.english }.first().let { new -> card = new; question = new.text; new.text + t("כשמסיימים אומרים \"היי אולטרון, הבא\".", "When you are done, say \"Hey Ultron, next\".") }
        if (NEXT.containsMatchIn(said) || SKIP.containsMatchIn(said)) {
            mutable.value = now.copy(turn = (now.turn + 1) % now.players.size)
            return truthOrDare()
        }
        // The answer to a truth is for the friends. Ultron does not judge it, save it or send it.
        return null
    }

    // 20 Questions: Ultron thinks

    private fun answer(said: String, now: GameState, mood: Mood, isCommand: Boolean): LocalizedText? {
        val thing = secret ?: return null
        if (GIVE_UP.containsMatchIn(said)) return t("זה היה ${thing.name.hebrew}.", "It was: ${thing.name.english}.").also { end() }
        val named = GameData.things.filter { one -> (one.hebrew + one.english).any { mentions(said, it) } }.maxByOrNull { one -> (one.hebrew + one.english).filter { mentions(said, it) }.maxOf(String::length) }
        val trait = GameData.traits.firstOrNull { it.words.containsMatchIn(said) }
        if (named === thing) {
            end()
            return RIGHT.of(mood, random) + t("זה ${thing.name.hebrew}, אחרי ${now.asked + 1} שאלות.", "It is: ${thing.name.english}, after ${now.asked + 1} questions.")
        }
        val reply = when {
            named != null -> t("לא, זה לא ${named.name.hebrew}.", "No, it is not: ${named.name.english}.")
            trait == null -> return if (isCommand) null else t("על זה אני לא יודע לענות, אז זה לא נחשב. אפשר לשאול למשל על הגודל, או אם זה בעל חיים, אוכל, חשמלי, בבית או בטבע.", "I cannot answer that one, so it does not count. Ask for example about its size, or whether it is an animal, food, electric, at home or in nature.")
            trait.id in thing.yes -> t("כן.", "Yes.")
            trait.id in thing.maybe -> t("לפעמים.", "Sometimes.")
            else -> t("לא.", "No.")
        }
        val asked = now.asked + 1
        mutable.value = now.copy(asked = asked)
        if (asked >= now.questions) return reply + t("נגמרו השאלות. זה היה ${thing.name.hebrew}.", "That was the last question. It was: ${thing.name.english}.").also { end() }
        val left = now.questions - asked
        return if (left % 5 == 0 || left <= 3) reply + (if (left == 1) t("נשארה שאלה אחת.", "One question left.") else t("נשארו $left שאלות.", "$left questions left.")) else reply
    }

    // 20 Questions: Ultron guesses

    /** One wrong answer must not end it, so a thing that does not fit only becomes less likely. */
    private fun weights(): Map<Thing, Double> = GameData.things.filter { it !in ruledOut }.associateWith { thing ->
        0.12.pow(known.entries.sumOf { (trait, said) -> if (trait in thing.maybe) 0.3 else abs(said - if (trait in thing.yes) 1.0 else 0.0) })
    }

    private fun nextGuess(): LocalizedText {
        val now = mutable.value!!
        if (now.asked >= now.questions) { end(); return t("נגמרו לי השאלות. ניצחת אותי!", "I am out of questions. You beat me!") }
        val weights = weights(); val total = weights.values.sum()
        val best = weights.maxByOrNull { it.value }
        if (best == null) { end(); return t("נגמרו לי הרעיונות. ניצחת אותי!", "I am out of ideas. You beat me!") }
        val split = GameData.traits.filter { it.id !in known }.map { trait -> trait to weights.entries.sumOf { (thing, weight) -> if (trait.id in thing.yes) weight else if (trait.id in thing.maybe) weight / 2 else 0.0 } / total }
            .minByOrNull { (_, share) -> abs(share - 0.5) }
        mutable.value = now.copy(asked = now.asked + 1)
        val useful = split != null && split.second in 0.04..0.96
        val words = if (best.value / total > 0.7 || !useful || now.asked == now.questions - 1) {
            guess = best.key; asking = null
            t("אני מנחש: ${best.key.name.hebrew}. נכון?", "My guess: ${best.key.name.english}. Am I right?")
        } else { asking = split!!.first; guess = null; split.first.question }
        val number = now.asked + 1
        return t("שאלה $number: ${words.hebrew}", "Question $number: ${words.english}").also { question = it }
    }

    private fun listen(said: String, now: GameState): LocalizedText? {
        val unsure = UNSURE.containsMatchIn(said)
        val yes = if (unsure) null else parseYesNo(said) ?: STARTS_YES.containsMatchIn(said).takeIf { it } ?: if (STARTS_NO.containsMatchIn(said)) false else return null
        guess?.let { thing ->
            if (yes == true) { end(); return t("ידעתי! זה לקח לי ${now.asked} שאלות.", "I knew it! It took me ${now.asked} questions.") }
            ruledOut += thing
        }
        asking?.let { known[it.id] = when (yes) { true -> 1.0; false -> 0.0; null -> 0.5 } }
        return nextGuess()
    }

    // Shared

    private fun called(now: GameState): LocalizedText? = now.players[now.turn].name.takeIf { it.isNotEmpty() && now.players.size > 1 }?.let { t("$it:", "$it:") }

    /** Takes [count] items that were not used yet. When all were used, it starts over. */
    private fun <T> deal(all: List<T>, count: Int, key: (T) -> String): List<T> {
        val used = seen.all()
        val fresh = all.filter { key(it) !in used }
        val picked = if (fresh.size >= count) fresh.shuffled(random).take(count) else fresh + (all - fresh.toSet()).shuffled(random).take(count - fresh.size)
        val done = if (fresh.size >= count) used + picked.map(key) else used - all.map(key).toSet() + picked.map(key)
        seen.set(done)
        return picked
    }

    internal companion object {
        const val FORGET_MILLIS = 15 * 60_000L
        const val MOST_PLAYERS = 8
        const val MOST_MISSES = 7
        private val LETTER_WORDS = setOf("the", "letter", "is", "it", "there", "an", "אות", "האות", "יש", "זה")
        private val LETTER_NAMES = mapOf(
            "אלף" to 'א', "בית" to 'ב', "גימל" to 'ג', "דלת" to 'ד', "הא" to 'ה', "וו" to 'ו', "ואו" to 'ו', "זין" to 'ז', "חית" to 'ח', "טית" to 'ט', "יוד" to 'י', "כף" to 'כ', "למד" to 'ל', "מם" to 'מ',
            "נון" to 'נ', "סמך" to 'ס', "עין" to 'ע', "פא" to 'פ', "צדי" to 'צ', "צדיק" to 'צ', "קוף" to 'ק', "ריש" to 'ר', "שין" to 'ש', "תו" to 'ת', "תיו" to 'ת', "bee" to 'b', "sea" to 'c', "see" to 'c', "tea" to 't', "you" to 'u', "why" to 'y', "are" to 'r', "oh" to 'o', "eye" to 'i',
        )
        /** A letter at the end of a Hebrew word is the same letter. */
        private fun plain(letter: Char) = when (letter) { 'ך' -> 'כ'; 'ם' -> 'מ'; 'ן' -> 'נ'; 'ף' -> 'פ'; 'ץ' -> 'צ'; else -> letter.lowercaseChar() }
        /** Countries that many people know, each with one capital that nobody argues about. */
        val QUIZ_COUNTRIES = "FR GB DE IT ES PT GR AT BE PL CZ HU SE NO DK FI IE RU UA RO BG TR EG JO JP CN KR TH IN VN US CA MX CU BR AR PE CL CO AU NZ KE ET MA IS HR RS CH".split(' ')
        private fun t(hebrew: String, english: String) = LocalizedText(hebrew, english)
        private operator fun LocalizedText.plus(more: LocalizedText?) = if (more == null) this else LocalizedText("$hebrew ${more.hebrew}".trim(), "$english ${more.english}".trim())

        private val END = Regex("""\b(?:end|stop|quit|finish) (?:the |this )?(?:game|trivia)\b|\bgame over\b|(?:סיים|סיימי|תסיים|תסיימי|לסיים|תפסיק|תפסיקי|עצור|עצרי|די עם) (?:את )?ה?(?:משחק|טריוויה)|נגמר המשחק""", RegexOption.IGNORE_CASE)
        private val SCORE = Regex("""^(?:what(?:'s| is) )?the score$|^who(?:'s| is) (?:winning|leading)$|^(?:מה|כמה) (?:ה)?(?:ניקוד|תוצאה|נקודות)|^מי מוביל""", RegexOption.IGNORE_CASE)
        private val AGAIN = Regex("""(?:please )?(?:repeat|say (?:it|that) again|again|what|what was the question|repeat the question)(?: please)?|(?:שוב|עוד פעם|מה|מה השאלה|מה הייתה השאלה|תחזור|תחזרי|תחזור על השאלה|תחזרי על השאלה)(?: בבקשה)?""", RegexOption.IGNORE_CASE)
        private val SKIP = Regex("""^(?:skip|pass|next|i (?:do not|don't|dont) know|no idea)\b|^(?:דלג|דלגי|תדלג|תדלגי|לדלג|הבא|הבאה|פס|לא יודע|לא יודעת|אין לי מושג|אני לא יודע|אני לא יודעת|מוותר|מוותרת)(?![א-ת])""", RegexOption.IGNORE_CASE)
        private val NEXT = Regex("""^(?:next|done|finished|did it|i did it|ok|okay)\b|^(?:הבא|הבאה|סיימתי|עשיתי|בוצע|זהו|סיימנו|אוקיי)(?![א-ת])""", RegexOption.IGNORE_CASE)
        private val TRUTH = Regex("""\btruth\b|(?<![א-ת])אמת(?![א-ת])""", RegexOption.IGNORE_CASE)
        private val DARE = Regex("""\bdare\b|(?<![א-ת])חובה(?![א-ת])""", RegexOption.IGNORE_CASE)
        private val TOO_LOW = Regex("""\btoo (?:low|small)\b|(?:נמוך|קטן) (?:מדי|מידי)""", RegexOption.IGNORE_CASE)
        private val TOO_HIGH = Regex("""\btoo (?:high|big)\b|(?:גבוה|גדול) (?:מדי|מידי)""", RegexOption.IGNORE_CASE)
        private val HIGHER = Regex("""\b(?:higher|bigger|more|larger|up)\b|גבוה|גדול|למעלה|יותר מזה""", RegexOption.IGNORE_CASE)
        private val LOWER = Regex("""\b(?:lower|smaller|less|down)\b|נמוך|קטן|למטה|פחות""", RegexOption.IGNORE_CASE)
        private val LINES = listOf(listOf(0, 1, 2), listOf(3, 4, 5), listOf(6, 7, 8), listOf(0, 3, 6), listOf(1, 4, 7), listOf(2, 5, 8), listOf(0, 4, 8), listOf(2, 4, 6))
        /** "The middle", "top left", "למעלה מימין". "The middle on the left" is square 4. */
        private val SQUARES: Map<Regex, Int> = run {
            val up = """(?:top|upper|למעלה|עליונה|עליון)"""; val down = """(?:bottom|lower|למטה|תחתונה|תחתון)"""; val middle = """(?:middle|center|centre|אמצע|האמצע|באמצע|אמצעית|מרכז|המרכז|במרכז)"""
            val left = """(?:left|שמאל|משמאל|בשמאל|שמאלית|שמאלי)"""; val right = """(?:right|ימין|מימין|בימין|ימנית|ימני)"""
            fun all(vararg parts: String) = Regex(parts.joinToString("") { "(?=.*(?<!\\p{L})(?:ה)?$it(?!\\p{L}))" }, RegexOption.IGNORE_CASE)
            linkedMapOf(all(up, left) to 1, all(up, right) to 3, all(down, left) to 7, all(down, right) to 9, all(up) to 2, all(down) to 8, all(middle, left) to 4, all(middle, right) to 6, all(middle) to 5)
        }
        private val GIVE_UP = Regex("""\bgive up\b|what (?:is|was) it$|(?<![א-ת])(?:מוותר|מוותרת|מוותרים|נכנע|נכנעת|תגלה לי|תגלי לי)(?![א-ת])""", RegexOption.IGNORE_CASE)
        private val YOU_GUESS = Regex("""^(?:no,? )?(?:you guess|you should guess|you try to guess|guess mine|i want you to guess|you ask|i will think|i'll think|let me think of something)\b|(?<![א-ת])(?:תנחש אתה|אתה תנחש|אתה מנחש|אני אחשוב|תנחשי את|אני רוצה שתנחש)(?![א-ת])""", RegexOption.IGNORE_CASE)
        private val UNSURE = Regex("""\b(?:not sure|maybe|sometimes|don't know|do not know|depends|kind of|sort of)\b|לא בטוח|אולי|לפעמים|לא יודע|תלוי|בערך|חלקית""", RegexOption.IGNORE_CASE)
        private val STARTS_YES = Regex("""^(?:yes|yeah|yep|correct|right|exactly|כן|נכון|בדיוק)(?![\p{L}])""", RegexOption.IGNORE_CASE)
        private val STARTS_NO = Regex("""^(?:no|nope|wrong|not|לא|ממש לא|טעות)(?![\p{L}])""", RegexOption.IGNORE_CASE)
        private val FILLER = Regex("""^(?:(?:i think|maybe|is it|it's|it is|its|the answer is|answer|um+|a|an|the|אולי|זה|זאת|זו|התשובה היא|התשובה|נראה לי|אממ*)\s+|אני (?:חושב|חושבת) ש)+""", RegexOption.IGNORE_CASE)

        /** Nearly right is right: a small mistake of the ear or of spelling, but never another number. */
        internal fun fits(said: String, answers: List<String>): Boolean = said.trim(' ', '.', '?', '!').let { whole -> fitsWhole(whole, answers) || fitsWhole(FILLER.replace(whole, ""), answers) }
        private fun fitsWhole(short: String, answers: List<String>): Boolean {
            if (short.isEmpty()) return false
            return answers.any { answer ->
                val number = parseNumber(words(answer))
                if (number != null) {
                    val all = words(short)
                    (0 until all.size).any { from -> (all.size downTo from + 1).firstNotNullOfOrNull { to -> parseNumber(all.subList(from, to)) } == number } && all.size <= 6
                } else mentions(short, answer) && words(short).size <= words(answer).size + 6 || sameLetters(short, answer) && answer.length >= 4 && NameMatcher.similarity(short, answer) >= NEARLY
            }
        }
        private const val NEARLY = 0.8
        private fun sameLetters(a: String, b: String) = a.any { it in 'א'..'ת' } == b.any { it in 'א'..'ת' }

        /** The whole word, also with a Hebrew letter such as ה or ב before it. */
        internal fun mentions(said: String, name: String): Boolean = name.length >= 2 &&
            Regex("""(?<![\p{L}\p{N}])[הבלמושכ]?""" + Regex.escape(name) + """(?:s|es)?(?![\p{L}\p{N}])""", RegexOption.IGNORE_CASE).containsMatchIn(said)

        private class Remarks(private val lines: Map<Personality, List<LocalizedText>>) {
            fun of(mood: Mood, random: Random) = lines.getValue(mood.personality).random(random)
        }
        private val RIGHT = Remarks(mapOf(
            Personality.SERIOUS to listOf(t("נכון!", "Correct!"), t("בדיוק!", "Exactly!"), t("תשובה נכונה.", "That is right.")),
            Personality.SARCASTIC to listOf(t("נכון. מי היה מאמין.", "Correct. Who would have thought."), t("נכון! רגע, זה לא היה גוגל, נכון?", "Correct! That was not a search engine, was it?")),
            Personality.VILLAIN to listOf(t("נכון... הפעם.", "Correct... this time."), t("מרשים מאוד. נכון.", "Impressive, mortal. Correct.")),
        ))
        private val WRONG = Remarks(mapOf(
            Personality.SERIOUS to listOf(t("לא בדיוק.", "Not quite."), t("לא הפעם.", "Not this time.")),
            Personality.SARCASTIC to listOf(t("יצירתי, אבל לא.", "Creative, but no."), t("קרוב. בערך כמו הירח.", "Close. About as close as the moon.")),
            Personality.VILLAIN to listOf(t("טעות! הצללים צוחקים.", "Wrong! The shadows are laughing."), t("לא. התוכנית שלי עובדת.", "No. My plan is working.")),
        ))
    }
}
