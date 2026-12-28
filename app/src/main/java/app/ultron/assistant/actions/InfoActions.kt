package app.ultron.assistant.actions

import app.ultron.assistant.core.Navigator
import app.ultron.assistant.core.action.Arguments
import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.flag
import app.ultron.assistant.core.action.failed
import app.ultron.assistant.core.action.number
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.chat.SpokenTexts
import app.ultron.assistant.core.command.saidTime
import app.ultron.assistant.core.control.LinkOpener
import app.ultron.assistant.core.info.InfoTexts
import app.ultron.assistant.core.info.News
import app.ultron.assistant.core.info.Rates
import app.ultron.assistant.core.info.Weather
import app.ultron.assistant.core.schedule.Scheduler
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.translate.Translated
import app.ultron.assistant.core.translate.Translator
import java.time.DayOfWeek
import java.net.URLEncoder
import java.time.temporal.ChronoUnit
import javax.inject.Inject

/** What stands for the coming 7 days in "day". */
internal val WEEK = setOf("week", "this week", "שבוע", "השבוע")

/** Live information. Each answer names its source and its time, and nothing is made up when a source is silent. */
class InfoActions @Inject constructor(
    private val weather: Weather, private val news: News, private val rates: Rates, private val texts: InfoTexts, private val spoken: SpokenTexts,
    private val settings: SettingsStore, private val scheduler: Scheduler, private val links: LinkOpener, private val translator: Translator, private val navigator: Navigator,
) : ActionGroup {
    private val offline = failed("אין אינטרנט, ולא שמרתי תשובה קודמת.", "There is no internet, and I have no saved answer.")

    private fun link(address: String, vararg apps: String): Boolean = links.open(address, apps.toList())
    private fun encoded(text: String) = URLEncoder.encode(text, "UTF-8").replace("+", "%20")
    private fun search(query: String) = if (link("https://www.google.com/search?q=${encoded(query)}")) done("אלה התוצאות בגוגל.", "Here are the results on Google.") else failed("לא מצאתי דפדפן.", "I found no browser.")

    /** "חיפה מחר" is a city and a day. */
    private fun withDay(said: Arguments, now: java.time.LocalDateTime): Arguments {
        val city = said.textOrNull("city")?.trim()?.split(' ') ?: return said
        if (said.textOrNull("day") != null) return said
        val count = (minOf(3, city.size - 1) downTo 1).firstOrNull { saidTime(city.takeLast(it).joinToString(" "), now)?.onlyDay == true } ?: return said
        return Arguments(said.values + mapOf("city" to city.dropLast(count).joinToString(" "), "day" to city.takeLast(count).joinToString(" ")))
    }

    override val actions = listOf(
        action(
            "weather", "מזג האוויר", "Tells the weather now or on one of the next 6 days, from Open-Meteo. The answer is ready to be read as it is",
            text("city", "עיר", "The city. Leave it out for where the user is", required = false), text("day", "יום", "For example today, tomorrow, Friday, weekend, or week for the whole week", required = false),
            flag("wind", "רוח", "true when the question is about the wind", required = false),
        ) { said ->
            val arguments = withDay(said, scheduler.localNow())
            val language = spoken.screenLanguage
            val today = scheduler.localNow()
            val week = arguments.textOrNull("day")?.trim()?.lowercase() in WEEK
            val weekend = arguments.textOrNull("day") == "weekend"
            val day = if (weekend) (DayOfWeek.FRIDAY.value - today.dayOfWeek.value).let { left -> if (left == -1) 0 else (left + 7) % 7 } else arguments.textOrNull("day")?.takeIf { !week }?.let { saidTime(it, today)?.time ?: return@action failed("לא הבנתי את היום.", "I did not understand the day.") }
                ?.let { ChronoUnit.DAYS.between(today.toLocalDate(), it.toLocalDate()).toInt() } ?: 0
            if (day !in 0..6) return@action failed("יש לי תחזית לשבוע הקרוב בלבד.", "I only have the forecast for the coming week.")
            val city = arguments.textOrNull("city")
            val place = texts.place(city, language) ?: return@action if (city != null) failed("לא מצאתי את $city.", "I could not find $city.")
                else failed("באיזו עיר? אפשר לשמור עיר בהגדרות > מידע וחדשות, או לאשר מיקום.", "Which city? You can save one in Settings > Information and news, or allow the location.")
            val found = weather.forecast(place) ?: return@action offline
            // Friday and Saturday. On Saturday only what is left of it.
            val both = if (weekend) listOf(day, day + 1).filter { it <= 6 && (it == day || today.dayOfWeek != DayOfWeek.SATURDAY) }.mapNotNull { texts.weather(place, found, it) } else emptyList()
            if (both.isNotEmpty()) return@action ActionResult.Done(LocalizedText(both.joinToString(" ") { it.hebrew }, both.joinToString(" ") { it.english }))
            (if (week) texts.week(place, found) else texts.weather(place, found, day, wind = arguments.values["wind"] == true))?.let { ActionResult.Done(it) } ?: failed("התחזית ששמורה אצלי ישנה מדי, ואין חיבור.", "My saved forecast is too old, and the source does not answer.")
        },
        action(
            "air_quality", "איכות אוויר וקרינה", "Tells the air quality, dust or the UV index now, from Open-Meteo. The answer is ready to be read as it is",
            text("what", "מה", "air, or uv for the sun's radiation", required = false), text("city", "עיר", "The city. Leave it out for where the user is", required = false),
        ) { arguments ->
            val city = arguments.textOrNull("city")
            val place = texts.place(city, spoken.screenLanguage) ?: return@action if (city != null) failed("לא מצאתי את $city.", "I could not find $city.")
                else failed("באיזו עיר? אפשר לשמור עיר בהגדרות > מידע וחדשות, או לאשר מיקום.", "Which city? You can save one in Settings > Information and news, or allow the location.")
            val found = weather.air(place) ?: return@action offline
            texts.air(place, found, uv = arguments.textOrNull("what")?.lowercase() == "uv")?.let { ActionResult.Done(it) } ?: failed("אין נתונים כאלה למקום הזה.", "There is no such data for this place.")
        },
        action("news", "חדשות", "Reads the newest headlines from the news sites the user chose", text("topic", "נושא", "Only headlines with this word", required = false)) { arguments ->
            if (settings.current().run { newsFeeds.isEmpty() && ownFeeds.isEmpty() }) return@action failed("לא נבחרו אתרי חדשות. בוחרים בהגדרות > מידע וחדשות.", "No news sites are chosen. Choose them in Settings > Information and news.")
            val found = news.load(arguments.textOrNull("topic"))
            if (found.isEmpty()) return@action if (arguments.textOrNull("topic") != null) failed("אין כרגע כותרות כאלה.", "There are no such headlines now.") else offline
            val lines = texts.headlines(found, 6).joinToString("\n") { "• ${it.title} (${it.source})" }
            val note = texts.sourceNote(found.joinToString(", ") { it.value.first().source }, found.find { it.old } ?: found.minBy { it.time })
            ActionResult.Done(LocalizedText("$lines\n${note.hebrew}", "$lines\n${note.english}"))
        },
        action(
            "currency", "שערי מטבע והמרה", "Converts money with official daily rates. The answer is ready to be read as it is",
            text("from", "ממטבע", "Currency such as USD, EUR, ILS"), text("to", "למטבע", "Currency. ILS when left out", required = false), number("amount", "סכום", "How much. 1 when left out", required = false),
        ) { arguments ->
            val from = Rates.code(arguments.text("from"))
            val to = if (arguments.textOrNull("to") == null) (if (from == "ILS") "USD" else "ILS") else Rates.code(arguments.text("to"))
            if (from == null || to == null) return@action failed("אני לא מכיר את המטבע הזה.", "I do not know this currency.")
            val found = rates.load() ?: return@action offline
            val rate = found.value.rate(from, to) ?: return@action failed("אין לי שער למטבע הזה.", "I have no rate for this currency.")
            val amount = arguments.numberOrNull("amount") ?: 1.0
            val line = "${InfoTexts.number(amount)} $from = ${InfoTexts.number(amount * rate)} $to"
            val note = texts.sourceNote("${found.value.source}, ${found.value.published.dayOfMonth}.${found.value.published.monthValue}.${found.value.published.year}", found)
            ActionResult.Done(LocalizedText("$line\nזה שער יציג. בבנק ובכרטיס האשראי המחיר שונה.\n${note.hebrew}", "$line\nThis is a reference rate. Banks and cards charge a different one.\n${note.english}"))
        },
        action("sports", "תוצאות ספורט", "Opens a search for a score. Ultron has no reliable free source, so never state a score yourself", text("query", "קבוצה או משחק", "The team, league or match"), unlock = true) { arguments ->
            if (search("${arguments.text("query")} ${if (Language.dominant(arguments.text("query")) == Language.HEBREW) "תוצאה" else "score"}") is ActionResult.Done)
                done("אין מקור תוצאות חינמי ואמין, אז פתחתי חיפוש.", "There is no reliable free source of scores, so I opened a search.") else failed("לא מצאתי דפדפן.", "I found no browser.")
        },
        action("web_search", "חיפוש בגוגל", "Opens a Google search in the browser", text("query", "מה לחפש", "What to look for"), unlock = true) { search(it.text("query")) },
        action("navigate", "ניווט", "Navigates with Waze or Google Maps, as the user chose in Settings", text("place", "לאן", "The address or place"), unlock = true) { arguments ->
            val place = encoded(arguments.text("place"))
            val waze = settings.current().navigateWithWaze
            // Waze has its own link to the home that is saved in it.
            val home = arguments.text("place").trim().lowercase() in setOf("home", "my home", "הבית", "הביתה", "בית")
            val opened = if (waze) link(if (home) "https://waze.com/ul?favorite=home&navigate=yes" else "https://waze.com/ul?q=$place&navigate=yes", "com.waze") else link("google.navigation:q=$place", "com.google.android.apps.maps")
            if (opened) done("יוצאים לדרך.", "On our way.") else failed("אפליקציית הניווט לא מותקנת.", "The navigation app is not installed.")
        },
        action("travel_time", "זמן נסיעה", "Opens the route on Google Maps, which shows the travel time with live traffic. Never estimate the time yourself", text("place", "לאן", "The address or place"), unlock = true) { arguments ->
            if (link("https://www.google.com/maps/dir/?api=1&destination=${encoded(arguments.text("place"))}&travelmode=driving"))
                done("אין מקור חינמי לזמני נסיעה עם פקקים, אז פתחתי את המסלול במפות. הזמן מופיע שם.", "There is no free source for travel times with traffic, so I opened the route in Maps. The time is shown there.") else failed("לא מצאתי אפליקציית מפות.", "I found no maps app.")
        },
        action("briefing", "תקציר בוקר", "The morning briefing: weather, calendar, reminders and news in one minute") { ActionResult.Done(texts.briefing(spoken.screenLanguage), isPrivate = true) },
        action(
            "translate", "תרגום", "Translates between Hebrew and English on the phone",
            text("text", "מה לתרגם", "The words"), text("to", "לשפה", "Hebrew or English. The other language when left out", required = false),
        ) { arguments ->
            val words = arguments.text("text")
            val from = Language.dominant(words) ?: Language.ENGLISH
            val asked = arguments.textOrNull("to")?.lowercase()
            val to = when {
                asked == null -> if (from == Language.HEBREW) Language.ENGLISH else Language.HEBREW
                asked in setOf("hebrew", "he", "עברית", "לעברית") -> Language.HEBREW
                asked in setOf("english", "en", "אנגלית", "לאנגלית") -> Language.ENGLISH
                else -> return@action failed("אני מתרגם רק בין עברית לאנגלית.", "I translate only between Hebrew and English.")
            }
            when (val result = translator.translate(words, from, to)) {
                is Translated.Text -> ActionResult.Done(LocalizedText(result.text, result.text))
                Translated.NoModel -> failed("לתרגום צריך להוריד קבצי שפה פעם אחת, עם אינטרנט.", "Translation needs language files, downloaded once with internet.")
                Translated.Failed -> failed("התרגום לא הצליח.", "The translation did not work.")
            }
        },
        action("translate_conversation", "שיחה מתורגמת", "Opens the screen for a live conversation between a Hebrew speaker and an English speaker", unlock = true) {
            navigator.open("translate")
            done("אפשר להתחיל. לכל אחד יש כפתור.", "You can start. Each speaker has a button.")
        },
    )
}
