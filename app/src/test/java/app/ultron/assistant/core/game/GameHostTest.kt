package app.ultron.assistant.core.game

import app.ultron.assistant.actions.GameActions
import app.ultron.assistant.core.persona.Curses
import app.ultron.assistant.core.persona.Mood
import app.ultron.assistant.core.persona.Personality
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameHostTest {
    private class Memory : GameHost.Seen { var keys = emptySet<String>(); override fun all() = keys; override fun set(keys: Set<String>) { this.keys = keys } }
    private val seen = Memory()
    private var time = 0L
    private fun host(seed: Int = 1) = GameHost(seen, Random(seed)) { time }
    private fun asked(host: GameHost) = host.state.value!!.last.english.let { said -> GameData.trivia.single { said.endsWith(it.question.english) } }

    @Test fun `the files are complete, and every answer is accepted as an answer`() {
        assertTrue(GameData.trivia.size >= 75)
        assertEquals(GameData.trivia.size, GameData.trivia.map { it.question.english }.toSet().size)
        GameData.trivia.forEach { one -> one.answers.forEach { assertTrue("${one.question.english}: $it", GameHost.fits(it, one.answers)) } }
        for (level in Level.entries) for (dare in listOf(true, false)) assertEquals(10, GameData.cards.count { it.level == level && it.dare == dare })
        val traits = GameData.traits.map { it.id }.toSet()
        GameData.things.forEach { assertTrue("${it.name}", (it.yes + it.maybe).all(traits::contains) && it.yes.isNotEmpty()) }
        (GameData.cards.map { it.text } + GameData.trivia.map { it.question }).forEach { assertFalse(it.english, Curses.has(it.english) || Curses.has(it.hebrew)) }
    }

    @Test fun `an answer of one question is not taken for another`() {
        val wrong = GameData.trivia.flatMap { one -> GameData.trivia.filter { it !== one }.flatMap { other -> other.answers.filter { GameHost.fits(it, one.answers) }.map { Triple(one.question.english, one.answer.english, it) } } }
            // The same word can be right for two questions.
            .filter { (question, _, said) -> GameData.trivia.first { it.question.english == question }.answers.none { it.equals(said, ignoreCase = true) } }
        assertTrue(wrong.joinToString("\n"), wrong.size <= 6)
    }

    @Test fun `nearly right is right, another number is not`() {
        assertTrue(GameHost.fits("I think it's Shakespear", listOf("Shakespeare")))
        assertTrue(GameHost.fits("זה איינשטין", listOf("איינשטיין")))
        assertTrue(GameHost.fits("eight", listOf("8")))
        assertTrue(GameHost.fits("שמונה", listOf("8")))
        assertTrue(GameHost.fits("in 1969", listOf("1969")))
        assertFalse(GameHost.fits("1968", listOf("1969")))
        assertFalse(GameHost.fits("18", listOf("8")))
        assertFalse(GameHost.fits("London", listOf("Paris")))
    }

    @Test fun `trivia with two players counts, says the answer and ends`() {
        val host = host()
        host.start(GameKind.TRIVIA, Level.FAMILY, listOf("Dani", "Noa"), each = 2)
        assertTrue(host.state.value!!.last.english.contains("Dani:"))
        host.hear(asked(host).answer.english)
        assertEquals(listOf(1, 0), host.state.value!!.players.map { it.score })
        assertTrue(host.state.value!!.last.english.contains("Noa:"))
        val second = asked(host)
        assertTrue(host.hear("bananas and more bananas")!!.english.contains(second.answer.english))
        assertTrue(host.hear("skip")!!.english.contains("The answer"))
        val end = host.hear("no idea")!!.english
        assertTrue(end, end.contains("Dani 1") && end.contains("Dani wins"))
        assertFalse(host.active)
        assertNull(host.hear("Paris"))
    }

    @Test fun `questions do not come again until all were asked`() {
        val host = host()
        val all = mutableListOf<String>()
        repeat(GameData.trivia.size / 5) { host.start(GameKind.TRIVIA, Level.FAMILY, emptyList(), 5); while (host.active) { all += asked(host).question.english; host.hear("skip") } }
        assertEquals(all.size, all.toSet().size)
        host.start(GameKind.TRIVIA, Level.FAMILY, emptyList(), 20)
        assertTrue(host.active)
    }

    @Test fun `an ordinary command in the middle of a game is left alone`() {
        val host = host()
        host.start(GameKind.TRIVIA, Level.FAMILY, emptyList())
        val before = host.state.value
        assertNull(host.hear("set a timer for 5 minutes", isCommand = true))
        assertEquals(before, host.state.value)
        assertNotNull(host.hear("skip", isCommand = true))
    }

    @Test fun `truth or dare keeps the level, never listens to the truth, and anyone can skip`() {
        val host = host()
        for (level in Level.entries) {
            host.start(GameKind.TRUTH_OR_DARE, level, listOf("דני", "נועה"))
            repeat(12) { round ->
                val text = host.hear(if (round % 2 == 0) "אמת" else "חובה")!!.english
                assertTrue(text, GameData.cards.single { text.startsWith(it.text.english) }.let { it.level == level && it.dare == (round % 2 == 1) })
                assertFalse(host.listens)
                assertNull(host.hear("it was when I told my boss that"))
                assertNotNull(host.hear(if (round % 3 == 0) "דלג" else "הבא"))
                assertTrue(host.listens)
            }
        }
    }

    @Test fun `Kids Mode ends a game that is not for the family`() {
        val host = host()
        host.start(GameKind.TRUTH_OR_DARE, Level.SPICY, emptyList())
        assertNull(host.hear("dare", kids = true))
        assertFalse(host.active)
        host.start(GameKind.TRUTH_OR_DARE, Level.FAMILY, emptyList())
        assertNotNull(host.hear("dare", kids = true))
    }

    @Test fun `twenty questions, the player asks`() {
        var seed = 0
        val dog = generateSequence { host(seed++) }.first { it.start(GameKind.I_THINK, Level.FAMILY, emptyList()); GameHost(Memory(), Random(seed - 1)) { 0 }.let { twin -> twin.start(GameKind.I_THINK, Level.FAMILY, emptyList()); twin.hear("I give up")!!.english.contains(" dog") } }
        assertEquals("Yes.", dog.hear("is it an animal")!!.english)
        assertEquals("לא.", dog.hear("זה עובד על חשמל?")!!.hebrew)
        assertEquals("כן.", dog.hear("יש לו פרווה?")!!.hebrew)
        assertTrue(dog.hear("is it a cat")!!.english.startsWith("No, it is not"))
        assertEquals(4, dog.state.value!!.asked)
        assertTrue(dog.hear("does it like jazz")!!.english.contains("does not count"))
        assertEquals(4, dog.state.value!!.asked)
        assertTrue(dog.hear("זה כלב?")!!.hebrew.contains("אחרי 5"))
        assertFalse(dog.active)
    }

    @Test fun `twenty questions knows daily things, and can change sides`() {
        val host = host()
        host.start(GameKind.I_THINK, Level.FAMILY, emptyList())
        for (question in listOf("is it something I use on a daily basis", "do you use it every day?", "is it expensive", "is it in the kitchen", "זה משהו שמשתמשים בו ביומיום?", "זה יקר?")) assertFalse(question, host.hear(question)!!.english.contains("cannot answer"))
        assertTrue(host.hear("no, you guess")!!.english.contains("Question 1"))
        assertEquals(GameKind.YOU_THINK, host.state.value!!.kind)
        host.start(GameKind.I_THINK, Level.FAMILY, emptyList())
        assertTrue(host.hear("תנחש אתה")!!.hebrew.contains("שאלה 1"))
    }

    @Test fun `twenty questions ends after twenty`() {
        val host = host()
        host.start(GameKind.I_THINK, Level.FAMILY, emptyList())
        repeat(19) { assertNotNull(host.hear("is it sweet")) ; assertTrue(host.active) }
        assertTrue(host.hear("is it sweet")!!.english.contains("last question"))
        assertFalse(host.active)
    }

    @Test fun `Ultron finds most things within twenty questions, also after one wrong answer`() {
        fun play(thing: Thing, mistakeAt: Int?): Boolean {
            val host = GameHost(Memory(), Random(3)) { 0 }
            host.start(GameKind.YOU_THINK, Level.FAMILY, emptyList())
            var turn = 0
            while (host.active) {
                val said = host.state.value!!.last.english.substringAfter(": ")
                val trait = GameData.traits.find { it.question.english == said.substringAfter(": ").trim() || said.endsWith(it.question.english) }
                val answer = if (trait == null) if (said.contains("guess: ${thing.name.english}.")) return true else "no" else if (trait.id in thing.maybe) "not sure" else if ((trait.id in thing.yes) != (turn == mistakeAt)) "yes" else "no"
                turn++
                host.hear(answer)
            }
            return false
        }
        val plain = GameData.things.count { play(it, null) }
        val mistaken = GameData.things.count { play(it, 2) }
        println("20 questions: found $plain of ${GameData.things.size}, with one wrong answer $mistaken")
        assertTrue("$plain", plain >= GameData.things.size * 95 / 100)
        assertTrue("$mistaken", mistaken >= GameData.things.size / 2)
    }

    @Test fun `a forgotten game is over, and the personality hosts`() {
        val host = host()
        host.start(GameKind.TRIVIA, Level.FAMILY, emptyList())
        assertTrue(host.hear(asked(host).answer.hebrew, Mood(Personality.VILLAIN))!!.english.contains(Regex("mortal|this time|Impressive")))
        time += GameHost.FORGET_MILLIS
        assertFalse(host.active)
        assertNull(host.hear("Paris"))
        assertNull(host.state.value)
    }

    @Test fun `names and AI questions are read carefully`() {
        assertEquals(listOf("Dani", "Noa", "Yossi"), GameActions.names("Dani, Noa and Yossi"))
        assertEquals(listOf("דני", "נועה", "יוסי"), GameActions.names("דני, נועה ויוסי"))
        val read = AiTrivia.read("Here are questions:\n1. Who wrote Moby Dick? | Shakespeare | William Shakespeare\nbad line\nx | y")
        assertEquals(1, read.size)
        assertTrue(read[0].ai)
        assertTrue(GameHost.fits("shakespeare", read[0].answers))
    }

    @Test fun `the quizzes count points and the number game says higher and lower`() {
        val host = host()
        host.start(GameKind.MATH, Level.FAMILY, emptyList(), each = 3)
        repeat(3) {
            val (a, sign, b) = Regex("""What is (\d+) (plus|minus|times|divided by) (\d+)\?""").find(host.state.value!!.last.english)!!.destructured
            val value = when (sign) { "plus" -> a.toInt() + b.toInt(); "minus" -> a.toInt() - b.toInt(); "times" -> a.toInt() * b.toInt(); else -> a.toInt() / b.toInt() }
            assertTrue(host.hear("$value")!!.english.let { said -> it == 2 && "3 out of 3" in said || it < 2 })
        }
        assertFalse(host.active)
        for (code in GameHost.QUIZ_COUNTRIES) assertTrue(code, app.ultron.assistant.core.know.Countries.all.any { it.code == code })
        host.start(GameKind.CAPITALS, Level.FAMILY, emptyList(), each = 1)
        val country = Regex("""capital of (.+?)\?""").find(host.state.value!!.last.english)!!.groupValues[1]
        assertTrue("1 out of 1" in host.hear(app.ultron.assistant.core.know.Countries.find(country)!!.capital.english)!!.english)
        host.start(GameKind.ENGLISH, Level.FAMILY, emptyList(), each = 1)
        val hebrew = Regex("""איך אומרים (.+?) באנגלית""").find(host.state.value!!.last.hebrew)!!.groupValues[1]
        val words = app.ultron.assistant.core.know.WordPlay.english(); assertEquals(words.size, words.map { it.second }.toSet().size)
        assertTrue("1 מתוך 1" in host.hear("it is " + words.first { it.second == hebrew }.first.last())!!.hebrew)
        host.start(GameKind.OPPOSITES, Level.FAMILY, emptyList(), each = 1)
        val word = Regex("""opposite of (.+?)\?""").find(host.state.value!!.last.english)!!.groupValues[1]
        assertTrue("1 out of 1" in host.hear(app.ultron.assistant.core.know.WordPlay.opposites(word).last())!!.english)
        host.start(GameKind.NUMBER, Level.FAMILY, emptyList())
        var low = 1; var high = 100
        while (host.active) {
            val guess = (low + high) / 2; val said = host.hear("I think $guess")!!.english
            if (said.startsWith("Higher")) low = guess + 1 else if (said.startsWith("Lower")) high = guess - 1 else assertTrue(said, said.startsWith("Correct"))
        }
    }

    @Test fun `Ultron finds every number of a player in seven guesses`() {
        val host = host()
        for (mine in 1..100) {
            var said = host.start(GameKind.MY_NUMBER, Level.FAMILY, emptyList()).english; var tries = 0
            while (host.active) {
                val guess = said.substringAfterLast("Is it ").substringBefore('?').toInt(); tries++
                said = host.hear(if (guess < mine) (if (mine % 2 == 0) "higher" else "נמוך מדי") else if (guess > mine) (if (mine % 2 == 0) "יותר נמוך" else "too high") else "כן")!!.english
            }
            assertTrue("$mine: $said", tries <= 7 && ("found it" in said || "first guess" in said))
        }
        host.start(GameKind.MY_NUMBER, Level.FAMILY, emptyList())
        assertTrue("higher or lower" in host.hear("no")!!.english); assertNull(host.hear("what time is it", isCommand = true))
        repeat(9) { if (host.active) host.hear("higher") }
        assertFalse(host.active)
    }

    @Test fun `the secret code is counted right`() {
        val host = host()
        host.start(GameKind.CODE, Level.FAMILY, emptyList())
        assertTrue("four different" in host.hear("1123")!!.english); assertNull(host.hear("open the camera", isCommand = true))
        // Every code that fits all the answers so far, until one is left.
        var left = (0..9999).map { "%04d".format(it) }.filter { it.toSet().size == 4 }
        while (host.active) {
            val guess = left.first(); val said = host.hear(if (left.size % 2 == 0) guess else guess.toList().joinToString(" "))!!.english
            if (said.startsWith("Correct")) break
            val (right, near) = if ("none" in said) 0 to 0 else Regex("""(\d) in the right place, (\d)""").find(said)!!.destructured.let { (a, b) -> a.toInt() to b.toInt() }
            left = left.filter { one -> val same = one.indices.count { one[it] == guess[it] }; same == right && one.count { it in guess } - same == near }
            assertTrue(said, left.isNotEmpty())
        }
        assertFalse(host.active)
        host.start(GameKind.PEOPLE, Level.FAMILY, emptyList())
        assertTrue(host.state.value!!.last.english.contains("Which has more people"))
    }

    @Test fun `the hidden word, letter by letter`() {
        val host = host()
        host.start(GameKind.WORD, Level.FAMILY, emptyList())
        assertNull(host.hear("what time is it", isCommand = true))
        var said = ""
        for (letter in 'a'..'z') if (host.active) said = host.hear("letter $letter")!!.english
        assertFalse(host.active); assertTrue(said, "The word" in said)
        // In Hebrew, with the names of the letters, and a letter that ends a word.
        repeat(30) {
            val opening = host.start(GameKind.WORD, Level.FAMILY, emptyList()); assertTrue(opening.hebrew, "– –" in opening.hebrew)
            val word = host.stop().hebrew.substringAfter("הייתה ").trimEnd('.')
            assertTrue(word, word.length in 3..10 && word.all { it in 'א'..'ת' })
        }
        host.start(GameKind.WORD, Level.FAMILY, emptyList()); assertTrue(host.hear("אלף")!!.hebrew.let { "יש!" in it || "לא." in it })
        assertTrue("כבר" in host.hear("אות א")!!.hebrew)
        assertTrue("The word was" in host.hear("I give up")!!.english); assertFalse(host.active)
    }

    @Test fun `series and continents`() {
        val host = host()
        repeat(60) {
            host.start(GameKind.SERIES, Level.FAMILY, emptyList(), each = 1)
            val row = Regex("""\d+""").findAll(host.state.value!!.last.english.substringAfterLast("comes next:")).map { it.value.toInt() }.toList()
            assertEquals(4, row.size)
            val (a, b, c, d) = row
            val right = listOfNotNull((d + (d - c)).takeIf { b - a == c - b && c - b == d - c }, (d * (b / a)).takeIf { a != b && b % a == 0 && a * (b / a) == b && b * (b / a) == c && c * (b / a) == d },
                (c + d).takeIf { a + b == c && b + c == d }, (d + 2 * (d - c) - (c - b)).takeIf { (d - c) - (c - b) == (c - b) - (b - a) })
            assertTrue("$row", right.isNotEmpty())
            assertTrue("$row $right", "1 out of 1" in host.hear("${right.first()}")!!.english)
        }
        host.start(GameKind.CONTINENTS, Level.FAMILY, emptyList(), each = 1)
        val name = Regex("""continent is (.+?) in""").find(host.state.value!!.last.english)!!.groupValues[1]
        val place = app.ultron.assistant.core.know.Countries.all.first { it.name.english == name }.let(app.ultron.assistant.core.know.Countries::continent)
        assertTrue("1 מתוך 1" in host.hear(place.hebrew)!!.hebrew)
    }

    @Test fun `tic-tac-toe is fair, and every square can be said`() {
        val ends = mutableMapOf<String, Int>()
        repeat(300) { seed ->
            val host = host(seed); val dice = Random(seed + 1000)
            host.start(GameKind.TIC, Level.FAMILY, emptyList())
            var said = ""
            while (host.active) {
                val before = host.state.value!!.board!!
                val free = before.indices.filter { before[it] == ' ' }
                said = host.hear("${free.random(dice) + 1}")!!.english
                host.state.value?.board?.let { board -> assertEquals(board.count { it == 'X' }, board.count { it == 'O' }) }
            }
            ends.merge(listOf("You win", "I win", "a tie").single { it in said }, 1, Int::plus)
        }
        assertEquals("$ends", 3, ends.size)
        for ((said, square) in mapOf("the middle" to 5, "top left" to 1, "bottom right please" to 9, "למעלה מימין" to 3, "באמצע" to 5, "אמצע שמאל" to 4, "למטה" to 8, "seven" to 7, "שתיים" to 2)) {
            val host = host(); host.start(GameKind.TIC, Level.FAMILY, emptyList()); host.hear(said)
            assertEquals(said, square - 1, host.state.value!!.board!!.indexOf('X'))
        }
        val host = host(); host.start(GameKind.TIC, Level.FAMILY, emptyList())
        host.hear("5"); val board = host.state.value!!.board
        assertTrue("taken" in host.hear("5")!!.english); assertEquals(board, host.state.value!!.board)
        assertNull(host.hear("turn on the flashlight", isCommand = true)); assertTrue("1 to 9" in host.hear("banana")!!.english)
        host.hear("I give up"); assertFalse(host.active)
    }
}
