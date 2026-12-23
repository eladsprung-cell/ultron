package app.ultron.assistant.core.control

import java.net.URLEncoder

/** Links that the apps themselves offer for a search. They only show results. */
object AppSearch {
    private val LINKS = mapOf(
        "com.waze" to "https://waze.com/ul?q=",
        "com.google.android.apps.maps" to "https://www.google.com/maps/search/?api=1&query=",
        "com.google.android.youtube" to "https://www.youtube.com/results?search_query=",
        "com.android.vending" to "https://play.google.com/store/search?q=",
        "com.spotify.music" to "https://open.spotify.com/search/",
    )
    /** Null when the app has no such link. */
    fun link(packageName: String, query: String): String? = LINKS[packageName]?.let { it + URLEncoder.encode(query, "UTF-8").replace("+", "%20") }
}
