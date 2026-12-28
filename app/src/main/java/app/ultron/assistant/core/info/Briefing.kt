package app.ultron.assistant.core.info

import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.calendar.CalendarBox
import app.ultron.assistant.core.calendar.CalendarEvent
import app.ultron.assistant.core.calendar.wholeDay
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.schedule.Kind
import app.ultron.assistant.core.schedule.Now
import app.ultron.assistant.core.schedule.Scheduler
import app.ultron.assistant.core.schedule.nextTime
import app.ultron.assistant.core.settings.BriefingPart
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.speech.Say
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import javax.inject.Inject

/** Turns what was downloaded into sentences. The numbers always come from the source, never from the AI. */
class InfoTexts @Inject constructor(
    private val weather: Weather, private val news: News, private val places: PlaceFinder, private val calendar: CalendarBox,
    private val scheduler: Scheduler, private val settings: SettingsStore, private val device: DeviceState, private val now: Now,
) {
    /** The city that was named, else where the phone is, else the city from Settings. */
    suspend fun place(city: String?, language: Language): Place? = when {
        city != null -> weather.find(city, language)
        else -> (if (device.isGranted(AppPermission.LOCATION)) places.here() else null)
            ?: settings.current().city?.let { weather.find(it, language) }
    }

    fun sourceNote(source: String, found: Fetched<*>): LocalizedText {
        val time = LocalDateTime.ofInstant(Instant.ofEpochMilli(found.time), ZoneId.systemDefault())
        val said = Say.moment(time, scheduler.localNow().toLocalDate())
        return if (found.old) LocalizedText("אין חיבור למקור, אז זה מה ששמרתי ${said.hebrew}. מקור: $source.", "The source did not answer, so this is what I saved ${said.english}. Source: $source.")
        else LocalizedText("מקור: $source, עודכן ${said.hebrew}.", "Source: $source, updated ${said.english}.")
    }

    /** One short line for each of the coming days. */
    fun week(place: Place, found: Fetched<Forecast>): LocalizedText? {
        val today = scheduler.localNow().toLocalDate()
        val days = found.value.days.filter { it.date >= today }.ifEmpty { return null }
        fun line(day: DayWeather, name: LocalizedText): LocalizedText {
            val sky = Weather.describe(day.code)
            val rain = day.rain?.takeIf { it >= 20 }
            return LocalizedText(
                "${name.hebrew}: ${sky.hebrew}, ${day.low} עד ${day.high} מעלות" + (rain?.let { ", סיכוי לגשם $it אחוז" }.orEmpty()) + ".",
                "${name.english}: ${sky.english}, ${day.low} to ${day.high} degrees" + (rain?.let { ", $it percent chance of rain" }.orEmpty()) + ".",
            )
        }
        val lines = days.map { line(it, when (it.date) { today -> LocalizedText("היום", "Today"); today.plusDays(1) -> LocalizedText("מחר", "Tomorrow"); else -> Say.day(it.date.dayOfWeek) }) }
        val note = sourceNote(Weather.SOURCE, found)
        val title = place.name.takeIf { it.isNotEmpty() }
        return LocalizedText(
            (title?.let { "$it:\n" }.orEmpty()) + lines.joinToString("\n") { it.hebrew } + "\n" + note.hebrew,
            (title?.let { "$it:\n" }.orEmpty()) + lines.joinToString("\n") { it.english } + "\n" + note.english,
        )
    }

    fun weather(place: Place, found: Fetched<Forecast>, day: Int, short: Boolean = false, wind: Boolean = false): LocalizedText? {
        val today = scheduler.localNow().toLocalDate()
        // A saved forecast still knows the coming days, but its "now" is over.
        val wanted = found.value.days.find { it.date == today.plusDays(day.toLong()) } ?: return null
        val sky = Weather.describe(wanted.code)
        val rainHe = wanted.rain?.takeIf { it >= 20 }?.let { ", סיכוי לגשם $it אחוז" }.orEmpty()
        val rainEn = wanted.rain?.takeIf { it >= 20 }?.let { ", $it percent chance of rain" }.orEmpty()
        val inHe = place.name.takeIf { it.isNotEmpty() }?.let { " ב$it" }.orEmpty()
        val inEn = place.name.takeIf { it.isNotEmpty() }?.let { " in $it" }.orEmpty()
        val whole = LocalizedText("${sky.hebrew}, בין ${wanted.low} ל-${wanted.high} מעלות$rainHe.", "${sky.english}, ${wanted.low} to ${wanted.high} degrees$rainEn.")
        val blows = if (wind && day == 0 && !found.old) Weather.wind(found.value.wind) else null
        val text = if (day == 0 && !found.old) LocalizedText(
            "עכשיו$inHe ${found.value.degrees} מעלות, מרגיש כמו ${found.value.feels}. היום ${whole.hebrew}", "It is ${found.value.degrees} degrees$inEn now and feels like ${found.value.feels}. Today: ${whole.english}",
        ) else {
            val name = if (day == 0) LocalizedText("היום", "Today") else if (day == 1) LocalizedText("מחר", "Tomorrow") else Say.day(wanted.date.dayOfWeek)
            LocalizedText("${name.hebrew}$inHe: ${whole.hebrew}", "${name.english}$inEn: ${whole.english}")
        }.let { all -> if (blows == null) all else LocalizedText("${blows.hebrew} ${all.hebrew}", "${blows.english} ${all.english}") }
        val note = sourceNote(Weather.SOURCE, found)
        return if (short && !found.old) text else LocalizedText("${text.hebrew}\n${note.hebrew}", "${text.english}\n${note.english}")
    }

    /** The air or the sun's radiation now. Null when the place has no such number. */
    fun air(place: Place, found: Fetched<Air>, uv: Boolean): LocalizedText? {
        val inHe = place.name.takeIf { it.isNotEmpty() }?.let { " ב$it" }.orEmpty()
        val inEn = place.name.takeIf { it.isNotEmpty() }?.let { " in $it" }.orEmpty()
        val air = found.value
        val text = if (uv) {
            val index = air.uv?.let { Math.round(it).toInt() } ?: return null
            val level = Weather.uvLevel(index)
            LocalizedText("הקרינה$inHe ${level.hebrew} עכשיו: מדד $index.", "The UV index$inEn is $index now, which is ${level.english}.")
        } else {
            val level = Weather.airLevel(air.index)
            val parts = listOf(Triple(air.fine, "חלקיקים עדינים", "fine particles"), Triple(air.coarse, "חלקיקים גסים", "coarse particles"), Triple(air.dust, "אבק מדברי", "desert dust")).mapNotNull { (value, he, en) -> value?.let { Triple(Math.round(it), he, en) } }
            LocalizedText(
                "איכות האוויר$inHe ${level.hebrew} עכשיו: מדד ${air.index}." + if (parts.isEmpty()) "" else " במיקרוגרם למטר מעוקב: ${parts.joinToString(", ") { "${it.second} ${it.first}" }}.",
                "The air quality$inEn is ${level.english} now: index ${air.index}." + if (parts.isEmpty()) "" else " In micrograms per cubic meter: ${parts.joinToString(", ") { "${it.third} ${it.first}" }}.",
            )
        }
        val note = sourceNote(Weather.AIR_SOURCE, found)
        return LocalizedText("${text.hebrew}\n${note.hebrew}", "${text.english}\n${note.english}")
    }

    fun event(event: CalendarEvent): LocalizedText {
        val title = event.title.ifBlank { null }
        val at = Say.time(event.start)
        return LocalizedText(
            if (event.allDay) "${title ?: "אירוע בלי שם"} (כל היום)" else "$at ${title ?: "אירוע בלי שם"}",
            if (event.allDay) "${title ?: "Untitled event"} (all day)" else "$at ${title ?: "Untitled event"}",
        )
    }

    fun headlines(found: List<Fetched<List<Headline>>>, most: Int): List<Headline> {
        // One from each source in turn, so that one busy site does not fill everything.
        val rows = found.map { it.value.take(most) }
        return (0 until most).flatMap { i -> rows.mapNotNull { it.getOrNull(i) } }.distinctBy { it.title }.take(most)
    }

    /** About a minute of speech: at most 5 events, 5 reminders and 4 headlines. */
    suspend fun briefing(language: Language): LocalizedText {
        val time = scheduler.localNow()
        val today = time.toLocalDate()
        val parts = mutableListOf(LocalizedText("${if (time.hour < 12) "בוקר טוב." else "שלום."} היום ${Say.day(today.dayOfWeek).hebrew}, ${Say.date(today).hebrew}.", "${if (time.hour < 12) "Good morning." else "Hello."} Today is ${Say.day(today.dayOfWeek).english}, ${Say.date(today).english}."))
        val sources = mutableSetOf<String>()
        // Anyone can ask a locked phone. Meetings and reminders are not for everyone.
        val locked = device.isLocked()
        val wanted = settings.current().briefing.map(BriefingPart::valueOf)
        if (locked && wanted.any { it.private }) parts += LocalizedText("היומן והתזכורות מוסתרים כשהטלפון נעול.", "The calendar and the reminders are hidden while the phone is locked.")
        wanted.filterNot { locked && it.private }.forEach { part ->
            parts += when (part) {
                BriefingPart.WEATHER -> {
                    val place = place(null, language)
                    val found = place?.let { weather.forecast(it) }
                    val text = found?.let { weather(place, it, 0, short = true) }
                    when {
                        place == null -> LocalizedText("למזג אוויר צריך לבחור עיר בהגדרות או לאשר מיקום.", "For the weather, choose a city in Settings or allow the location.")
                        text == null -> LocalizedText("לא הצלחתי לקבל את מזג האוויר.", "I could not get the weather.")
                        else -> text.also { sources += Weather.SOURCE }
                    }
                }
                BriefingPart.CALENDAR -> if (!device.isGranted(AppPermission.CALENDAR)) LocalizedText("אין לי הרשאה ליומן.", "I have no permission for the calendar.") else {
                    val events = calendar.between(time, today.wholeDay().second)
                    if (events.isEmpty()) LocalizedText("אין עוד אירועים היום.", "There are no more events today.") else more(LocalizedText("ביומן:", "In the calendar:"), events.map(::event), 5)
                }
                BriefingPart.REMINDERS -> {
                    val due = scheduler.allNow().filter { it.kind == Kind.REMINDER && it.enabled }.mapNotNull { item -> nextTime(item.time, item.repeatDays, time)?.takeIf { it.toLocalDate() == today }?.let { it to item.label } }.sortedBy { it.first }
                    if (due.isEmpty()) LocalizedText("אין תזכורות להיום.", "There are no reminders for today.") else more(LocalizedText("תזכורות:", "Reminders:"), due.map { (at, label) -> "${Say.time(at)} $label".let { LocalizedText(it, it) } }, 5)
                }
                BriefingPart.NEWS -> {
                    val found = news.load()
                    sources += found.map { it.value.first().source }
                    if (found.isEmpty()) LocalizedText("לא הצלחתי לקבל חדשות.", "I could not get the news.")
                    else more(if (found.any { it.old }) LocalizedText("חדשות ששמרתי קודם:", "News I saved earlier:") else LocalizedText("בחדשות:", "In the news:"), headlines(found, 4).map { LocalizedText("${it.title} (${it.source})", "${it.title} (${it.source})") }, 4)
                }
            }
        }
        if (sources.isNotEmpty()) parts += sources.joinToString(", ").let { LocalizedText("מקורות: $it.", "Sources: $it.") }
        return LocalizedText(parts.joinToString("\n") { it.hebrew }, parts.joinToString("\n") { it.english })
    }

    private fun more(title: LocalizedText, all: List<LocalizedText>, most: Int): LocalizedText {
        val shown = all.take(most)
        val rest = all.size - shown.size
        fun build(head: String, lines: List<String>, tail: String) = "$head ${lines.joinToString(". ") { it.trimEnd('.') }}." + if (rest > 0) " $tail" else ""
        return LocalizedText(build(title.hebrew, shown.map { it.hebrew }, "ועוד $rest."), build(title.english, shown.map { it.english }, "And $rest more."))
    }

    companion object { fun number(value: Double): String = String.format(Locale.US, if (value >= 100) "%,.2f" else "%.4f", value).trimEnd('0').trimEnd('.') }
}
