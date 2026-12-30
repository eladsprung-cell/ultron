package app.ultron.assistant.core.music

import app.ultron.assistant.core.control.Screen
import app.ultron.assistant.core.control.ScreenItem
import app.ultron.assistant.core.settings.SettingsStore
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** For players that do not let Android change the speed or the episode: their own buttons, pressed only when the name of the button is certain. */
class PlayerButtons @Inject constructor(private val players: Players, private val screen: Screen, private val settings: SettingsStore) {
    suspend fun allowed() = settings.current().podcastsOn && screen.ready

    suspend fun speed(times: Double): Boolean {
        if (!allowed() || !players.show()) return false
        val opens = wait { SPEED.containsMatchIn(it) || NUMBER.matches(it) } ?: return false
        if (!screen.tap(opens)) return false
        delay(400)
        val wanted = if (times % 1.0 == 0.0) listOf("${times.toInt()}", "${times.toInt()}.0") else listOf("$times", "${times}0")
        val choice = wait { name -> NUMBER.matches(name) && name.filter { it.isDigit() || it == '.' || it == ',' }.replace(',', '.') in wanted } ?: return false
        return screen.tap(choice)
    }

    suspend fun episode(next: Boolean): Boolean {
        if (players.episode(next)) return true
        if (!allowed() || !players.show()) return false
        return wait { (if (next) NEXT else PREVIOUS).matches(it) }?.let(screen::tap) == true
    }

    private suspend fun wait(fits: (String) -> Boolean): ScreenItem? = withTimeoutOrNull(4_000) {
        var item: ScreenItem? = null
        while (item == null) {
            item = screen.read()?.takeIf { !it.hasSecret && it.app != app.ultron.assistant.BuildConfig.APPLICATION_ID }?.items?.firstOrNull { it.clickable && !it.field && it.name.length < 40 && !COSTS.containsMatchIn(it.name) && fits(it.name.trim()) }
            if (item == null) delay(250)
        }
        item
    }

    internal companion object {
        val SPEED = Regex("""\b(?:playback )?speed\b|מהירות""", RegexOption.IGNORE_CASE)
        /** "1.5x", "x1.5", "1.5×". */
        val NUMBER = Regex("""(?:[x×]\s?\d(?:[.,]\d{1,2})?|\d(?:[.,]\d{1,2})?\s?[x×]|\d[.,]\d{1,2})""", RegexOption.IGNORE_CASE)
        val NEXT = Regex("""(?:play |skip to )?next(?: episode)?|(?:ל)?פרק הבא|הפרק הבא|הבא""", RegexOption.IGNORE_CASE)
        val PREVIOUS = Regex("""(?:play |skip to )?previous(?: episode)?|(?:ל)?פרק הקודם|הפרק הקודם|הקודם""", RegexOption.IGNORE_CASE)
        val COSTS = Regex("""\b(?:buy|subscribe|trial|premium|upgrade)\b|קנ|מנוי|ניסיון|פרימיום""", RegexOption.IGNORE_CASE)
    }
}
