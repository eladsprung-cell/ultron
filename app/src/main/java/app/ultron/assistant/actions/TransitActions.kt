package app.ultron.assistant.actions

import android.content.Context
import android.net.Uri
import app.ultron.assistant.core.Navigator
import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.Arguments
import app.ultron.assistant.core.action.Choice
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.Preparation
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.failed
import app.ultron.assistant.core.action.rejected
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.control.LinkOpener
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.phone.AppFinder
import app.ultron.assistant.core.phone.launch
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Say
import app.ultron.assistant.core.transit.Coming
import app.ultron.assistant.core.transit.ISRAEL
import app.ultron.assistant.core.transit.LeaveAlerts
import app.ultron.assistant.core.transit.Leg
import app.ultron.assistant.core.transit.MyBus
import app.ultron.assistant.core.transit.RideAlarm
import app.ultron.assistant.core.transit.RideState
import app.ultron.assistant.core.transit.Stop
import app.ultron.assistant.core.transit.TransitDesk
import app.ultron.assistant.core.transit.TransitHardware
import app.ultron.assistant.core.transit.TransitProblem
import app.ultron.assistant.core.transit.Trip
import app.ultron.assistant.core.transit.both
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDateTime
import java.time.format.DateTimeParseException
import javax.inject.Inject

/** Buses, trains, trips and the apps of taxis, scooters and parking. Nothing here orders or pays. */
class TransitActions @Inject constructor(
    @param:ApplicationContext private val context: Context, private val desk: TransitDesk, private val alerts: LeaveAlerts, private val ride: RideAlarm, private val hardware: TransitHardware,
    private val settings: SettingsStore, private val navigator: Navigator, private val apps: AppFinder, private val links: LinkOpener,
) : ActionGroup {
    private val line = text("line", "קו", "The number of the line, such as 5 or 480", required = false)
    private val stop = text("stop", "תחנה", "The name or number of the stop", required = false)
    private val to = text("to", "לאן", "Where to", required = false)
    private val off = rejected("התחבורה הציבורית כבויה: הגדרות > תוספות חכמות.", "Public transport is off: Settings > Smart extras.")

    /** Where the user does not come from the phone's own words: the place, so nothing here goes to the cloud AI. */
    private fun answer(text: LocalizedText) = ActionResult.Done(text, isPrivate = true)

    private suspend fun trying(block: suspend () -> ActionResult): ActionResult = try { block() } catch (problem: TransitProblem) {
        if (problem.needsPlace) ActionResult.PermissionsMissing(setOf(AppPermission.LOCATION)) else ActionResult.Failed(problem.text)
    }

    /** When several stops have this name, the user picks one. Both sides of one road are not a question: the answer says the direction. */
    private suspend fun withStop(arguments: Arguments, name: String = "stop"): Preparation {
        if (!settings.current().transit) return off
        val said = arguments.textOrNull(name) ?: return Preparation.Ready(arguments.values)
        if ("codes" in arguments.values) return Preparation.Ready(arguments.values)
        return try {
            val found = desk.stops(desk.table(), said)
            fun with(group: List<Stop>) = arguments.values + ("codes" to group.joinToString(",") { "${it.code}" })
            when {
                found.isEmpty() -> Preparation.NotUnderstood(LocalizedText("לא מצאתי תחנה בשם \"$said\".", "I found no stop called \"$said\"."))
                found.size == 1 -> Preparation.Ready(with(found.single()))
                else -> Preparation.Choose(LocalizedText("איזו תחנה?", "Which stop?"), found.take(6).map { group -> Choice(group[0].let { LocalizedText("${it.name}, ${it.city}", "${it.both().english}, ${it.city}") }, with(group)) })
            }
        } catch (problem: TransitProblem) { Preparation.Rejected(problem.text) }
    }
    private suspend fun ready(arguments: Arguments): Preparation = if (settings.current().transit) Preparation.Ready(arguments.values) else off
    private fun minutes(count: Int) = if (count == 0) LocalizedText("0 דקות", "0 minutes") else Say.duration(count * 60L)
    private suspend fun Arguments.stops(): List<Stop> = (values["codes"] as? String)?.let { codes -> desk.stopsByCode(desk.table(), codes.split(',').map(String::toInt).toSet()) }.orEmpty()
    private fun Arguments.by(): LocalDateTime? = textOrNull("time")?.let { try { LocalDateTime.parse(it) } catch (_: DateTimeParseException) { throw TransitProblem(LocalizedText("לא הבנתי את השעה.", "I did not understand the time.")) } }
    private suspend fun mine() = MyBus.of(settings.current().myBus) ?: throw TransitProblem(LocalizedText("עוד לא שמרת את האוטובוס שלך. ליד התחנה אומרים למשל: תשמור את קו 5 בתור האוטובוס שלי.", "Your bus is not saved yet. Near the stop, say for example: save line 5 as my bus."))
    private suspend fun comingMine(spare: Int = 0, walking: Boolean = false): List<Coming> = mine().let { bus ->
        desk.coming(desk.stopsByCode(desk.table(), setOf(bus.stop)), bus.line, bus.towards, from = if (walking) desk.here() else null, spare = spare, most = 1)
    }
    private suspend fun told(coming: List<Coming>, line: String?): ActionResult =
        if (coming.isEmpty()) failed(if (line == null) "לא מצאתי נסיעות בימים הקרובים." else "לא מצאתי את קו $line כאן בימים הקרובים.", if (line == null) "I found no rides in the next days." else "I found no line $line here in the next days.") else answer(desk.words(desk.table(), coming))

    private suspend fun plan(place: String, by: LocalDateTime?): Pair<String, List<Trip>> {
        val goal = desk.place(place)
        val here = desk.here()
        val trips = desk.trips(here.latitude to here.longitude, goal, by)
        if (trips.isEmpty()) throw TransitProblem(LocalizedText("לא מצאתי דרך אל ${goal.name} בשעות האלה. אפשר לומר: איך מגיעים ל$place בתחבורה ציבורית, ואני אפתח את מפות Google.", "I found no way to ${goal.name} at these hours. You can say: how do I get to $place by public transport, and I will open Google Maps."))
        return goal.name to trips
    }

    private suspend fun openOne(names: List<String>, link: ((String) -> String)? = null): String? {
        for (name in names) {
            val app = apps.find(name).firstOrNull { app -> app.packageName.isNotEmpty() && app.names.any { it.contains(name, ignoreCase = true) } } ?: continue
            if (link != null && links.open(link(name), listOf(app.packageName)) || context.launch(app.intent)) return name
        }
        return null
    }

    override val actions: List<UltronAction> = listOf(
        action("bus_next", "האוטובוס הבא", "Tells when the next buses come: near the user, for one line, or at one stop. Says if a time is live or from the timetable", line, stop, prepare = { withStop(it) }) {
            trying {
                val wanted = it.textOrNull("line")?.let(desk::lineOf)
                told(desk.coming(it.stops(), wanted), wanted)
            }
        },
        action("bus_to", "אוטובוס למקום", "Tells the next bus or train to a place", text("to", "לאן", "Where to"), unlock = true, prepare = ::ready) {
            trying { plan(it.text("to"), null).let { (name, trips) -> answer(desk.words(desk.table(), trips.take(1), name)) } }
        },
        action("train_next", "הרכבת הבאה", "Tells the next trains between two stations", text("from", "מאיפה", "The station to leave from. Leave out for the nearest one", required = false), text("to", "לאן", "The station to go to"), prepare = ::ready) {
            trying {
                val table = desk.table()
                val goal = desk.stations(table, it.text("to")).ifEmpty { return@trying ActionResult.NotUnderstood(LocalizedText("אין תחנת רכבת בשם \"${it.text("to")}\".", "There is no train station called \"${it.text("to")}\".")) }
                val start = it.textOrNull("from")?.let { from -> desk.stations(table, from).ifEmpty { return@trying ActionResult.NotUnderstood(LocalizedText("אין תחנת רכבת בשם \"$from\".", "There is no train station called \"$from\".")) } }
                    ?: desk.here().let { here -> table.near(here.latitude, here.longitude, 25_000.0).map { near -> near.first }.firstOrNull { near -> near in table.stations }?.let(::listOf) ?: return@trying failed("לא מצאתי תחנת רכבת קרובה.", "I found no train station nearby.") }
                val trains = desk.trains(start, goal)
                if (trains.isEmpty()) {
                    val from = start.first(); val end = goal.first()
                    val trips = desk.trips(from.lat to from.lon, app.ultron.assistant.core.info.Place(end.name, end.lat, end.lon), null, onlyTrains = true)
                    return@trying if (trips.isEmpty()) failed("לא מצאתי רכבת כזאת בימים הקרובים.", "I found no such train in the next days.") else answer(desk.words(table, trips, end.name))
                }
                val late = desk.late(trains[0].first.departure.time)
                fun hour(time: LocalDateTime) = "%02d:%02d".format(java.util.Locale.ROOT, time.hour, time.minute)
                answer(LocalizedText(
                    late.hebrew + trains.joinToString("\n") { (train, off) -> "מ${train.departure.stop.both().hebrew} ל${off.first.both().hebrew}: ${desk.moment(train.time, train.live).hebrew}. הגעה מתוכננת ב-${hour(off.second)}." },
                    late.english + trains.joinToString("\n") { (train, off) -> "From ${train.departure.stop.both().english} to ${off.first.both().english}: ${desk.moment(train.time, train.live).english}. Planned arrival at ${hour(off.second)}." },
                ))
            }
        },
        action("my_bus", "האוטובוס שלי", "Tells when the user's own bus comes", prepare = ::ready) { trying { told(comingMine(), mine().line) } },
        action("my_bus_save", "שמירת האוטובוס שלי", "Saves a line at the nearest stop as the user's own bus", text("line", "קו", "The number of the line"), stop,
            prepare = prepare@{ arguments ->
                val ready = withStop(arguments)
                if (ready !is Preparation.Ready || "towards" in arguments.values) return@prepare ready
                try {
                    val wanted = desk.lineOf(arguments.text("line"))
                    val table = desk.table()
                    val found = desk.coming(Arguments(ready.arguments).stops(), wanted)
                    val options = found.map { one -> one to (ready.arguments + mapOf("line" to wanted, "code" to one.departure.stop.code, "towards" to one.departure.pattern.towards(table))) }
                    when (options.size) {
                        0 -> rejected("לא מצאתי את קו $wanted ליד התחנה.", "I found no line $wanted near the stop.")
                        1 -> Preparation.Ready(options[0].second)
                        else -> Preparation.Choose(LocalizedText("לאיזה כיוון?", "In which direction?"), options.map { (one, values) -> Choice(desk.direction(table, one.departure.pattern).let { d -> one.departure.stop.both().let { s -> LocalizedText("לכיוון ${d.hebrew}, מ${s.hebrew}", "Towards ${d.english}, from ${s.english}") } }, values) })
                    }
                } catch (problem: TransitProblem) { Preparation.Rejected(problem.text) }
            },
        ) { chosen ->
            val bus = MyBus(chosen.text("line"), chosen.number("code").toInt(), chosen.text("towards"))
            settings.update { it.copy(myBus = "$bus") }
            done("שמרתי. מעכשיו אפשר לשאול: מתי האוטובוס שלי?", "Saved. From now on you can ask: when is my bus?")
        },
        action("trip_plan", "תכנון נסיעה", "Plans a trip by bus and train from where the user is, with two or three options. From the timetable, not live", text("to", "לאן", "Where to"), text("time", "עד מתי", "Arrive by this local date and time, such as 2026-12-31T09:00", required = false), unlock = true, prepare = ::ready) {
            trying { plan(it.text("to"), it.by()).let { (name, trips) -> answer(desk.words(desk.table(), trips, name)) } }
        },
        action("leave_alert", "התראה מתי לצאת", "Alerts the user when to leave for a bus, for the user's own bus (line = my) or for a trip to a place", line, to, text("time", "עד מתי", "For a trip: arrive by this local date and time", required = false), unlock = true, prepare = ::ready) {
            trying {
                val spare = settings.current().transitSpare
                val start = desk.time()
                val place = it.textOrNull("to")
                val wanted = it.textOrNull("line")
                val planned = if (place != null || wanted == null) (if (place != null) plan(place, it.by()).second else listOfNotNull(desk.lastTrip)).firstOrNull { trip -> trip.leave.minusMinutes(spare.toLong()) > start } else null
                val (departure, walk) = when {
                    planned != null -> planned.rides.first().from to ((planned.legs.first() as? Leg.Walk)?.minutes ?: 0)
                    place != null -> return@trying failed("כדי להגיע בזמן צריך לצאת כבר עכשיו.", "To arrive on time you have to leave now.")
                    else -> (if (wanted == null || wanted == "my") comingMine(spare, walking = true) else desk.coming(line = desk.lineOf(wanted), spare = spare)).firstOrNull()?.let { one -> one.departure to one.walk } ?: return@trying told(emptyList(), wanted)
                }
                val alert = alerts.set(departure, walk)
                val leave = Say.moment(alert.leave, start.toLocalDate()); val rides = desk.moment(departure.time, null)
                answer(LocalizedText(
                    "אודיע לצאת ${leave.hebrew}: ${alert.title.hebrew}, ${rides.hebrew}. הליכה: ${minutes(walk).hebrew}, ועוד ${minutes(spare).hebrew} ליתר ביטחון. אם יהיה זמן חי, אעדכן.",
                    "I will tell you to leave ${leave.english}: ${alert.title.english}, ${rides.english}. Walking: ${minutes(walk).english}, and ${minutes(spare).english} to spare. If there is a live time, I will update it.",
                ))
            }
        },
        action("leave_alert_cancel", "ביטול ההתראה לצאת", "Cancels the alert that says when to leave") {
            if (alerts.cancel()) done("ביטלתי. לא אודיע מתי לצאת.", "Cancelled. I will not tell you when to leave.") else failed("אין התראה כזאת.", "There is no such alert.")
        },
        action("ride_alarm", "להעיר בתחנה", "During a ride, follows the location and warns before the stop where the user gets off", stop, line, unlock = true,
            prepare = prepare@{ arguments ->
                if (!settings.current().transit) return@prepare off
                val said = arguments.textOrNull("stop") ?: return@prepare if (desk.lastTrip != null) Preparation.Ready(arguments.values) else rejected("באיזו תחנה? אומרים למשל: תעיר אותי בתחנה השלום.", "At which stop? Say for example: wake me at the stop Hashalom.")
                // A station first: "Haifa Center" is also the name of many bus stops.
                val stations = try { desk.stations(desk.table(), said) } catch (problem: TransitProblem) { return@prepare Preparation.Rejected(problem.text) }
                if ("codes" !in arguments.values && stations.size == 1 && arguments.textOrNull("line") == null) Preparation.Ready(arguments.values + ("codes" to "${stations[0].code}")) else withStop(arguments)
            },
        ) { chosen ->
            trying {
                if (!hardware.locationOn()) return@trying failed("המיקום בטלפון כבוי. מדליקים אותו ומבקשים שוב.", "Location is off on this phone. Turn it on and ask again.")
                val here = desk.here()
                val trip = desk.lastTrip?.rides?.lastOrNull()
                val target = chosen.stops().ifEmpty { listOfNotNull(trip?.stop) }
                val table = desk.table()
                val wanted = chosen.textOrNull("line")?.let(desk::lineOf)
                val rides = target.mapNotNull { one -> desk.rideNow(here, one, wanted)?.let { one to it } }.minByOrNull { it.second.time }
                val end = rides?.first ?: target.first()
                val planned = rides?.second?.let { now -> now.timeAt((now.at + 1..now.pattern.stops.lastIndex).first { now.pattern.stops[it] == end.index }) }
                navigator.open("transit")
                context.openUltron()
                ride.start(RideState(end.both(), end.lat, end.lon, end in table.stations, planned?.atZone(ISRAEL)?.toInstant()?.toEpochMilli()))
                val backup = planned?.let { Say.moment(it, desk.time().toLocalDate()) }
                answer(LocalizedText(
                    "אעיר אותך לפני ${end.name} ושוב בתחנה. אני עוקב אחרי המיקום עד אז. " + (backup?.let { "אם ה-GPS ייחלש, אשתמש בלוח הזמנים: ${it.hebrew}. " } ?: "אין לי לוח זמנים לנסיעה הזאת, אז במנהרה אוכל רק להזהיר שה-GPS חלש. ") + "אני עלול לפספס, אז לא כדאי לסמוך רק עליי.",
                    "I will wake you before ${end.both().english} and again at the stop. I follow the location until then. " + (backup?.let { "If GPS gets weak, I will use the timetable: ${it.english}. " } ?: "I have no timetable for this ride, so in a tunnel I can only warn that GPS is weak. ") + "I can miss it, so do not rely only on me.",
                ))
            }
        },
        action("ride_alarm_cancel", "ביטול ההשכמה בתחנה", "Stops following the location of the ride") {
            if (ride.stop()) done("ביטלתי. אני כבר לא עוקב אחרי המיקום.", "Cancelled. I no longer follow the location.") else failed("אני לא עוקב אחרי שום נסיעה.", "I am not following any ride.")
        },
        action("transit_open", "מסך התחבורה הציבורית", "Opens the public transport screen", unlock = true) {
            navigator.open("transit"); context.openUltron(); done("זאת התחבורה הציבורית.", "Here is public transport.")
        },
        action("taxi_open", "פתיחת אפליקציית מוניות", "Opens Gett or Yango. The user orders there", to, unlock = true) {
            trying {
                val goal = it.textOrNull("to")?.let { place -> desk.place(place) }
                // Only Gett has an official link with a destination. It opens the order, and does not send it.
                val app = openOne(listOf("Gett", "Yango")) { name -> if (name == "Gett" && goal != null) "gett://order?pickup=my_location&dropoff_latitude=${goal.latitude}&dropoff_longitude=${goal.longitude}" else "" }
                    ?: return@trying failed("לא מצאתי בטלפון את Gett או Yango.", "I did not find Gett or Yango on this phone.")
                val unsure = if (goal == null) LocalizedText("", "") else LocalizedText(" היעד: ${goal.name}. כדאי לבדוק שהוא נכון.", " The destination: ${goal.name}. Check that it is right.")
                answer(LocalizedText("$app נפתח. את ההזמנה עושים שם.${unsure.hebrew}", "$app is open. Order there yourself.${unsure.english}"))
            }
        },
        action("scooter_open", "פתיחת אפליקציית קורקינטים", "Opens Lime or Bird. The user unlocks the scooter there", unlock = true) {
            openOne(listOf("Lime", "Bird"))?.let { app -> done("$app נפתח. את הקורקינט משחררים שם.", "$app is open. Unlock the scooter there yourself.") } ?: failed("לא מצאתי בטלפון את Lime או Bird.", "I did not find Lime or Bird on this phone.")
        },
        action("parking_pay_open", "פתיחת אפליקציית תשלום חניה", "Opens Pango or Cello. The user starts and stops the payment there", unlock = true) {
            openOne(listOf("Pango", "פנגו", "Cello", "סלו"))?.let { app -> done("$app נפתח. את התשלום מפעילים שם. אפשר לומר: תזכיר לי בעוד שעה לעצור את תשלום החניה.", "$app is open. Start the payment there. You can say: remind me in an hour to stop the parking payment.") }
                ?: failed("לא מצאתי בטלפון את Pango או Cello.", "I did not find Pango or Cello on this phone.")
        },
    )
}
