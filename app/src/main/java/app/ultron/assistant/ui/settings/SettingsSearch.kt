package app.ultron.assistant.ui.settings

import android.content.Context
import android.content.res.Configuration
import androidx.annotation.StringRes
import java.util.Locale

/** One setting: the page it is on, the title of that page, its own name and what is written under it. */
internal class Setting(val route: String, @param:StringRes val page: Int, @param:StringRes val name: Int, @param:StringRes val note: Int? = null)

/** Finds settings by their words, in Hebrew and in English at once, whichever language the app is in. */
internal class SettingsSearch(context: Context, private val all: List<Setting> = SETTINGS_INDEX) {
    private class Words(val name: String, val note: String, val page: String)

    private val words: List<List<Words>> = listOf("iw", "en").map { language ->
        context.createConfigurationContext(Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) }).resources
    }.let { both -> all.map { one -> both.map { Words(plain(it.getString(one.name)), one.note?.let(it::getString)?.let(::plain).orEmpty(), plain(it.getString(one.page))) } } }

    fun find(asked: String): List<Setting> {
        val parts = plain(asked).split(' ').filter { it.isNotEmpty() }
        if (parts.isEmpty()) return emptyList()
        return all.indices.mapNotNull { i -> words[i].maxOf { score(it, parts) }.takeIf { it > 0 }?.let { i to it } }
            .sortedByDescending { it.second }.map { all[it.first] }.distinctBy { it.name to it.route }.take(40)
    }

    /** Every word has to be there. The name of the setting counts most, then its page, then the text under it. */
    private fun score(one: Words, parts: List<String>): Int {
        var sum = 0
        for (part in parts) sum += when {
            one.name.startsWith(part) -> 12
            " $part" in one.name -> 10
            part in one.name -> 7
            " $part" in " ${one.page}" -> 4
            " $part" in " ${one.note}" -> 3
            // "אזעקה" inside "האזעקה". Short pieces of a word fit everything.
            part.length > 2 && part in one.note -> 2
            else -> return 0
        }
        return sum * 10 / parts.size + if (one.name == parts.joinToString(" ")) 50 else 0
    }

    private fun plain(text: String) = text.lowercase().replace(Regex("[\\p{M}'’\"״׳“”]"), "").replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
}
