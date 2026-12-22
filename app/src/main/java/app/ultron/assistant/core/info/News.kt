package app.ultron.assistant.core.info

import android.util.Xml
import androidx.core.text.HtmlCompat
import app.ultron.assistant.core.settings.SettingsStore
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.xmlpull.v1.XmlPullParser

data class Feed(val id: String, val name: String, val address: String, val hebrew: Boolean)
data class Headline(val source: String, val title: String, val link: String, val time: Long?)

class News @Inject constructor(private val cache: InfoCache, private val settings: SettingsStore) {
    /** Each chosen feed with its newest headlines. A feed that did not answer is missing from the list. */
    suspend fun load(topic: String? = null): List<Fetched<List<Headline>>> = coroutineScope {
        val current = settings.current()
        (FEEDS.filter { it.id in current.newsFeeds } + current.ownFeeds.map { Feed(it, runCatching { java.net.URI(it).host.removePrefix("www.") }.getOrDefault(it), it, false) })
            .map { feed -> async { cache.load(feed.address, 10) { bytes -> readFeed(bytes, feed.name).also { check(it.isNotEmpty()) } } } }
            .awaitAll().filterNotNull()
            .map { found -> if (topic == null) found else found.copy(value = found.value.filter { it.title.contains(topic, ignoreCase = true) }) }
            .filter { it.value.isNotEmpty() }
    }

    /** Whether an address the user typed is really a feed. */
    suspend fun works(address: String) = address.startsWith("https://") && cache.load(address, 0) { bytes -> readFeed(bytes, "").also { check(it.isNotEmpty()) } }?.old == false

    companion object {
        val FEEDS = listOf(
            Feed("ynet", "ynet", "https://www.ynet.co.il/Integration/StoryRss2.xml", true),
            Feed("jpost", "The Jerusalem Post", "https://www.jpost.com/rss/rssfeedsfrontpage.aspx", false),
            Feed("bbc", "BBC News", "https://feeds.bbci.co.uk/news/world/rss.xml", false),
        )

        /** RSS 2.0 and Atom. Titles are plain text from a stranger: they are shown and read, never obeyed. */
        internal fun readFeed(bytes: ByteArray, source: String): List<Headline> {
            val parser = Xml.newPullParser().apply {
                setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                setInput(bytes.inputStream(), null)
            }
            val found = mutableListOf<Headline>()
            var inside = false
            var title = ""
            var link = ""
            var time: Long? = null
            while (parser.next() != XmlPullParser.END_DOCUMENT && found.size < 30) {
                when (parser.eventType) {
                    XmlPullParser.START_TAG -> when (parser.name) {
                        "item", "entry" -> { inside = true; title = ""; link = ""; time = null }
                        "title" -> if (inside) title = clean(parser.nextText())
                        "link" -> if (inside) link = parser.getAttributeValue(null, "href") ?: parser.nextText().trim()
                        "pubDate", "updated", "published" -> if (inside) time = time(parser.nextText())
                    }
                    XmlPullParser.END_TAG -> if (parser.name == "item" || parser.name == "entry") {
                        if (title.isNotBlank()) found += Headline(source, title, link.takeIf { it.startsWith("http") }.orEmpty(), time)
                        inside = false
                    }
                }
            }
            return found
        }

        private fun clean(text: String) = HtmlCompat.fromHtml(text, HtmlCompat.FROM_HTML_MODE_LEGACY).toString().replace(Regex("\\s+"), " ").trim()
        private val written = DateTimeFormatter.ofPattern("EEE, d MMM yyyy HH:mm[:ss] [zzz][Z]", Locale.US)
        private fun time(text: String): Long? = text.trim().let { said ->
            runCatching { OffsetDateTime.parse(said) }.recoverCatching { java.time.ZonedDateTime.parse(said, written).toOffsetDateTime() }.getOrNull()?.toInstant()?.toEpochMilli()
        }
    }
}
