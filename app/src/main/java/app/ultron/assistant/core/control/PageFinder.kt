package app.ultron.assistant.core.control

import android.content.Context
import android.graphics.Rect
import android.graphics.RectF
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import app.ultron.assistant.core.command.CommandEngine
import app.ultron.assistant.core.helper.OfferRules
import app.ultron.assistant.core.phone.ScreenControl
import app.ultron.assistant.core.settings.SettingsStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** The places of the word on the screen now. [at] is the one that is shown stronger. */
data class PageMarks(val word: String, val places: List<List<Rect>>, val at: Int)

/** Finds a word in the app in front and marks it. What it reads is only compared with the word, and is not kept or sent. */
@Singleton
class PageFinder @Inject constructor(@param:ApplicationContext private val context: Context, private val control: ScreenControl, private val settings: SettingsStore, private val commands: CommandEngine) {
    enum class Found { YES, NONE, PRIVATE, NO_SCREEN }
    private class Match(val node: AccessibilityNodeInfo, val places: List<Rect>)

    private val mutable = MutableStateFlow<PageMarks?>(null)
    val marks: StateFlow<PageMarks?> = mutable
    private var matches = emptyList<Match>()

    fun hide() { mutable.value = null; matches = emptyList(); commands.finding = false }

    private suspend fun check(): Found? {
        val view = AndroidScreen(context, control).glance() ?: return Found.NO_SCREEN
        return if (OfferRules.isPrivate(view, context.packageName, settings.current().helperSkipped)) Found.PRIVATE else null
    }

    /** Looks on this part of the page, and then further down. */
    suspend fun find(word: String): Found {
        hide()
        check()?.let { return it }
        val here = look(word)
        if (here.isNotEmpty()) { show(word, here, 0); return Found.YES }
        return further(word, null)
    }

    suspend fun next(): Found {
        val now = mutable.value ?: return Found.NO_SCREEN
        check()?.let { hide(); return it }
        if (now.at + 1 < matches.size) { show(now.word, matches, now.at + 1); return Found.YES }
        return further(now.word, matches.lastOrNull())
    }

    private suspend fun further(word: String, last: Match?): Found {
        // The marks would stand in the wrong place while the page moves.
        mutable.value = null
        repeat(MOST_PAGES) {
            if (!control.scroll("down")) { hide(); return Found.NONE }
            delay(650)
            check()?.let { hide(); return it }
            val all = look(word)
            // What was marked before may still be here, higher up.
            val old = last?.node?.takeIf { it.refresh() && it.isVisibleToUser }?.let { node -> Rect().also(node::getBoundsInScreen).top }
            val fresh = if (old == null) all else all.filter { it.node != last.node && it.places.first().top > old }
            if (fresh.isNotEmpty()) { show(word, all, all.indexOf(fresh.first())); return Found.YES }
        }
        hide()
        return Found.NONE
    }

    private fun show(word: String, all: List<Match>, at: Int) { matches = all; mutable.value = PageMarks(word, all.map { it.places }, at); commands.finding = true }

    private fun look(word: String): List<Match> {
        val found = mutableListOf<Match>()
        fun walk(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > 60 || found.size >= MOST || !node.isVisibleToUser || node.isPassword) return
            val before = found.size
            val text = node.text?.toString().orEmpty()
            var from = text.indexOf(word, ignoreCase = true)
            while (from >= 0 && found.size < MOST) { found += Match(node, letters(node, from, word.length)); from = text.indexOf(word, from + word.length, ignoreCase = true) }
            for (i in 0 until node.childCount) node.getChild(i)?.let { walk(it, depth + 1) }
            // A picture or a button may only have a description. A row that repeats its parts does not count again.
            if (found.size == before && node.contentDescription?.contains(word, ignoreCase = true) == true) found += Match(node, listOf(Rect().also(node::getBoundsInScreen)))
        }
        control.root?.let { walk(it, 0) }
        return found.filter { one -> one.places.any { !it.isEmpty } }.sortedWith(compareBy({ it.places.first().top / 24 }, { it.places.first().left }))
    }

    /** The exact place of the letters where the app tells it, else the whole text. */
    private fun letters(node: AccessibilityNodeInfo, from: Int, length: Int): List<Rect> {
        val whole = Rect().also(node::getBoundsInScreen)
        val key = AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY
        val works = runCatching { node.refreshWithExtraData(key, Bundle().apply { putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_START_INDEX, from); putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_LENGTH, length) }) }.getOrDefault(false)
        @Suppress("DEPRECATION") // The newer call has a bug with arrays before Android 14.
        val all = if (works) node.extras.getParcelableArray(key)?.mapNotNull { it as? RectF }.orEmpty() else emptyList()
        // A word that is broken over two lines gets two boxes.
        return all.groupBy { it.top.toInt() }.values.map { line -> Rect(line.minOf { it.left }.toInt(), line.minOf { it.top }.toInt(), line.maxOf { it.right }.toInt(), line.maxOf { it.bottom }.toInt()) }.filter { it.intersect(whole) }.ifEmpty { listOf(whole) }
    }

    private companion object { const val MOST = 80; const val MOST_PAGES = 12 }
}
