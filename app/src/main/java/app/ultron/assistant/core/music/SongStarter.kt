package app.ultron.assistant.core.music

import app.ultron.assistant.BuildConfig
import app.ultron.assistant.core.control.Safety
import app.ultron.assistant.core.control.Screen
import app.ultron.assistant.core.control.ScreenItem
import app.ultron.assistant.core.control.ScreenView
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

sealed interface Started {
    data class Playing(val now: app.ultron.assistant.core.music.Playing) : Started
    /** Something plays, or may play, but Android does not tell Ultron what. */
    data object Unknown : Started
    /** The app shows the search and nothing plays. */
    data object OnlySearch : Started
    data object NoApp : Started
}

/**
 * Android can ask a music app to play a song, but some apps only show the search then. So Ultron looks whether something
 * really started, and otherwise presses the first fitting result: only in the app that was asked, right after the user's
 * own command, and never a button that buys, shares or changes something.
 */
class SongStarter @Inject constructor(private val players: Players, private val screen: Screen) {
    suspend fun play(query: String, app: String?): Started {
        val before = players.now(); val noisy = players.active()
        if (!players.search(query, app)) return Started.NoApp
        started(query, before, noisy)?.let { return it }
        if (before == null && noisy) return Started.Unknown
        if (!screen.ready) return Started.OnlySearch
        // First the result. When it was an artist or a playlist, then the big play button of its page.
        val result = find(app) { SongResults.choose(it, query) } ?: return Started.OnlySearch
        if (!screen.tap(result)) return Started.OnlySearch
        started(query, before, noisy)?.let { return it }
        val button = find(app, SongResults::playButton) ?: return Started.OnlySearch
        if (!screen.tap(button)) return Started.OnlySearch
        return started(query, before, noisy) ?: Started.OnlySearch
    }

    /** Null when nothing new started in time. The song from before may only have come back after Ultron listened. */
    private suspend fun started(query: String, before: Playing?, noisy: Boolean): Started? = withTimeoutOrNull(WAIT) {
        var found: Started? = null
        while (found == null) {
            delay(250)
            val now = players.now()
            if (now != null && now.playing && now.title.isNotBlank() && (now.title != before?.title || SongResults.fits(now.title + " " + now.artist, query))) found = Started.Playing(now)
            else if (now == null && !noisy && players.active()) found = Started.Unknown
        }
        found
    }

    private suspend fun find(app: String?, choose: (ScreenView) -> ScreenItem?): ScreenItem? = withTimeoutOrNull(WAIT) {
        var item: ScreenItem? = null
        while (item == null) {
            item = screen.read()?.takeIf { (if (app != null) it.app == app else it.app in APPS) && Safety.screen(it, BuildConfig.APPLICATION_ID) == null }?.let(choose)
            if (item == null) delay(250)
        }
        item
    }

    private companion object {
        const val WAIT = 3_000L
        val APPS = setOf("com.spotify.music", "com.google.android.apps.youtube.music")
    }
}

/** Which line of the results is what the user asked for. */
internal object SongResults {
    private val WORD = Regex("""[\p{L}\p{N}]+""")
    private val SONG = Regex("""(?:^|[•·,\n])\s*(?:song|שיר)\s*(?:$|[•·,\n])""", RegexOption.IGNORE_CASE)
    /** Small buttons beside a result have its name in them too. */
    private val BESIDE = Regex("""^\s*(?:more|options|share|add|remove|save|download|follow|unfollow|like|unlike|hide|block|report|clear|delete|close|preview|אפשרויות|עוד|שיתוף|שתף|הוספה|הוסף|הסרה|הסר|שמירה|הורדה|מעקב|עקוב|לייק|הסתרה|ניקוי|מחיקה|סגירה)(?![\p{L}\p{N}])[^•\n]*$""", RegexOption.IGNORE_CASE)
    private val PLAY = Regex("""^\s*(?:play|shuffle play|נגן|נגינה|ניגון|הפעלה|הפעל|השמעה)(?![\p{L}\p{N}]).{0,60}$""", RegexOption.IGNORE_CASE)

    private fun words(text: String) = WORD.findAll(text.lowercase()).map { it.value }.filter { it !in setOf("by", "the", "של", "את") }.toList()
    fun fits(label: String, query: String): Boolean {
        val wanted = words(query); val there = words(label).toSet()
        return wanted.isNotEmpty() && wanted.count { it in there } * 3 >= wanted.size * 2
    }

    fun choose(view: ScreenView, query: String): ScreenItem? {
        val rows = view.items.filter { it.clickable && !it.field && it.label.length in 2..200 && !Safety.isPurchase(it) && !PlayerButtons.COSTS.containsMatchIn(it.label) && !BESIDE.containsMatchIn(it.label) }.sortedBy { it.top }
        // A name in other letters ("עומר אדם", "Omer Adam") fits nothing, so then the first song is taken: the app puts the best one on top.
        return rows.firstOrNull { SONG.containsMatchIn(it.label) && fits(it.label, query) } ?: rows.firstOrNull { fits(it.label, query) && !PLAY.containsMatchIn(it.label) } ?: rows.firstOrNull { SONG.containsMatchIn(it.label) }
    }

    /** Not the small one at the bottom: that belongs to the song from before. */
    fun playButton(view: ScreenView): ScreenItem? {
        val end = view.items.maxOfOrNull { it.bottom } ?: return null
        return view.items.filter { it.clickable && !it.field && PLAY.containsMatchIn(it.name) && !PlayerButtons.COSTS.containsMatchIn(it.name) && it.bottom <= end * 3 / 4 }.minByOrNull { it.top }
    }
}
