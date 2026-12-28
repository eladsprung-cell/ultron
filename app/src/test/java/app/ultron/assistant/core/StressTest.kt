package app.ultron.assistant.core

import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.brain.Secrets
import app.ultron.assistant.core.chat.FollowUps
import app.ultron.assistant.core.command.CommandEngine
import app.ultron.assistant.core.control.ScreenItem
import app.ultron.assistant.core.control.ScreenView
import app.ultron.assistant.core.helper.OfferRules
import app.ultron.assistant.core.look.Bill
import app.ultron.assistant.core.look.PictureTalk
import app.ultron.assistant.core.messages.MessageFilter
import app.ultron.assistant.core.saved.SavedSearch
import app.ultron.assistant.core.saved.ScreenReader
import java.time.LocalDateTime
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Test

/** Strange and very long texts may be misunderstood, but they must never close the app or keep it busy for long. */
class StressTest {
    private val now: LocalDateTime = LocalDateTime.of(2026, 12, 23, 9, 30)
    private val commands = CommandEngine()
    private val slow = mutableListOf<String>()

    private val broken = mutableSetOf<String>()

    /** A busy computer can stop for a second at any moment. A text that is slow by itself is slow twice. */
    private fun timed(what: String, text: String, limit: Long, block: () -> Unit) {
        val before = slow.size
        measure(what, text, limit, block)
        if (slow.size > before && what !in broken && " THROWS " !in slow.last()) { slow.removeAt(slow.lastIndex); measure(what, text, limit, block) }
    }

    private fun measure(what: String, text: String, limit: Long, block: () -> Unit) {
        if (what in broken) return
        var problem: Throwable? = null
        val start = System.nanoTime()
        val worker = Thread { try { block() } catch (e: Throwable) { problem = e } }.apply { isDaemon = true; start(); join(limit * 3) }
        val took = (System.nanoTime() - start) / 1_000_000
        fun Array<StackTraceElement>.ours() = filter { "app.ultron" in it.className }.take(3).joinToString(" < ") { "${it.fileName}:${it.lineNumber}" }
        problem?.let { slow += "$what THROWS ${it.javaClass.simpleName} ${it.message?.take(80)} at ${it.stackTrace.ours()}: ${text.take(90)}" }
        if (worker.isAlive) { slow += "$what HANGS at ${worker.stackTrace.ours()} (${text.length} letters): ${text.take(60)}"; broken += what }
        else if (took > limit) slow += "$what $took ms (${text.length} letters): ${text.take(60)}"
    }

    @Test fun `random sentences`() {
        val random = Random(7)
        val words = commands.phrases.flatMap { it.sentences }.flatMap { it.split(' ') }.filter { '{' !in it }.distinct() +
            listOf("0", "00:00", "99", "-1", "1e9", "25:61", "31/2", "999999999999999999999", "½", "٣", "%", "((", "[", "\\", "$1", "{x}", "🙂", "דני", "Dani's", "\u200f", "״", "שניה", "חמש", "אלף", "million", "2026-02-30", "29.2", "tomorrow", "מחר", "in", "ב", "ש", "ו", "-", ",", ".", "?")
        repeat(20_000) {
            val text = List(random.nextInt(1, 12)) { words.random(random) }.joinToString(if (random.nextInt(9) == 0) "" else " ")
            timed("command", text, 700) { commands.parse(text, now) }
            timed("follow", text, 300) { FollowUps.read(text, app.ultron.assistant.core.action.ActionCall("timer_start", mapOf("seconds" to 300)), now) }
            timed("people", text, 100) { PictureTalk.people(text); PictureTalk.isDangerous(text) }
            timed("saved", text, 100) { SavedSearch.read(text, now.toLocalDate()) }
        }
        assertEquals(slow.take(30).joinToString("\n"), 0, slow.size)
    }

    @Test fun `long hostile texts`() {
        val pieces = listOf("a", "1", " ", "א", "1 ", "a ", "1,", "1.", "-", "0-", "( ", "\"", "a.", "tel ", "at 5 ", "ב-5 ", "12:", "http://", "₪1 ", "קוד ", "code 1", "street 1 ", "רחוב ", "and ", "ו", "remind me ", "תזכיר לי ", "if ", "כש", "every day ", "split between ", "×", "5+", "2*(", "'", "a@", "a@a.", "+972 ")
        for (size in listOf(300, 1_490, 4_000)) for (piece in pieces) {
            val text = piece.repeat(size / piece.length) // A label on the screen is never longer than 4,000.
            for (long in listOf(text, "$text!", "x$text\n$text")) {
                val view = ScreenView("com.whatsapp", "WhatsApp", listOf(ScreenItem(1, long), ScreenItem(2, long)))
                timed("command", long, 1_500) { commands.parse(long, now) }
                timed("follow", long, 2_500) { FollowUps.read(long, null, now) }
                timed("secrets", long, 2_500) { Secrets.hide(long); MessageFilter.isPrivate("a", "b", long) }
                timed("offers", long, 2_500) { OfferRules.find(view, now, Language.ENGLISH); OfferRules.unsure(view, now); OfferRules.forCloud(long) }
                timed("reader", long, 2_500) { ScreenReader.read(view, "own", 0) }
                timed("bill", long, 2_500) { Bill.read(long); Bill.fromAnswer(long); PictureTalk.people(long); PictureTalk.isDangerous(long) }
                timed("saved", long, 2_500) { SavedSearch.read(long, now.toLocalDate()) }
            }
        }
        assertEquals(slow.take(60).joinToString("\n"), 0, slow.size)
    }
}
