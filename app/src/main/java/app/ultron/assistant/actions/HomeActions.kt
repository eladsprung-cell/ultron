package app.ultron.assistant.actions

import app.ultron.assistant.core.Navigator
import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.ActionParameter
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.Arguments
import app.ultron.assistant.core.action.Choice
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.Preparation
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.failed
import app.ultron.assistant.core.action.flag
import app.ultron.assistant.core.action.number
import app.ultron.assistant.core.action.rejected
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.hub.DeviceKind
import app.ultron.assistant.core.hub.Feature
import app.ultron.assistant.core.hub.HubDevice
import app.ultron.assistant.core.hub.HubException
import app.ultron.assistant.core.hub.HubProblem
import app.ultron.assistant.core.hub.HubSource
import app.ultron.assistant.core.hub.Order
import app.ultron.assistant.core.hub.Outcome
import app.ultron.assistant.core.hub.SmartHub
import app.ultron.assistant.core.hub.TvApp
import app.ultron.assistant.core.names.NameMatcher
import app.ultron.assistant.core.permission.AppPermission
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** Smart devices of every brand. The hub knows how to reach each one. */
class HomeActions @Inject constructor(private val hub: SmartHub, private val phone: DeviceState, private val navigator: Navigator) : ActionGroup {
    private val needed = setOf(AppPermission.LOCAL_NETWORK)
    private val device = text("device", "המכשיר, או סוג המכשיר והחדר", "The device, or the kind and the room, such as living room lights")
    private val percent = number("percent", "אחוזים", "Percent, 0 to 100")
    private val nothing = LocalizedText("אין מכשיר כזה בבית החכם.", "There is no such smart device.")

    /** An order that can also open the house asks for an unlocked phone and a yes. Every other one runs at once. */
    private fun order(
        id: String, hebrew: String, english: String, feature: Feature, vararg more: ActionParameter, alwaysAsk: Boolean = false, make: (Arguments) -> Order?,
    ): UltronAction = action(
        id, hebrew, english, device, *more, permissions = needed, unlock = alwaysAsk, confirm = true,
        prepare = { arguments ->
            val order = make(arguments)
            // "Turn the boiler off in half an hour" must not turn it off now.
            if (LATER.containsMatchIn(arguments.text("device"))) rejected("לא עשיתי דבר עכשיו. אפשר להגיד: \"בעוד חצי שעה תכבה את הדוד\".", "I did nothing now. Try: \"in half an hour, turn off the boiler\".")
            else if (!hub.anyConnected()) Preparation.NotUnderstood(NotConnected)
            else if (order == null) rejected("לא הבנתי את הערך.", "I did not understand the value.")
            else hub.find(arguments.text("device"), feature).let { found ->
                // The device is there, but it cannot do this. That is not the same as "no such device".
                val other = if (found.devices.isEmpty() && feature in TV_ONLY) hub.find(arguments.text("device"), null).devices.firstOrNull() else null
                if (other == null) choose(arguments, found, order) else rejected("${hub.nameOf(other)}: ${(other.limit ?: HubProblem.UNSUPPORTED.text).hebrew}", "${hub.nameOf(other)}: ${(other.limit ?: HubProblem.UNSUPPORTED.text).english}")
            }
        },
    ) { chosen -> execute(chosen.text("keys").split('\n'), Order(Feature.valueOf(chosen.text("feature")), chosen.text("value"))) }

    private suspend fun choose(arguments: Arguments, match: app.ultron.assistant.core.hub.Match, order: Order): Preparation {
        fun values(devices: List<HubDevice>) = mapOf("keys" to devices.joinToString("\n") { it.key }, "feature" to order.feature.name, "value" to order.value)
        val found = match.devices
        if (found.isEmpty()) return Preparation.NotUnderstood(nothing)
        val sensitive = found.any { it.isSensitive(order) }
        if (sensitive && phone.isLocked() && !phone.unlock()) return rejected("הטלפון נשאר נעול, אז לא עשיתי דבר.", "The phone stayed locked, so I did nothing.")
        if (found.size > 1 && !match.group) {
            // A pick runs at once, so a sensitive order names what will happen.
            val question = if (sensitive) LocalizedText("${verb(order).hebrew}: לאיזה מכשיר?", "${verb(order).english}: which device?") else LocalizedText("לאיזה מכשיר התכוונת?", "Which device?")
            return Preparation.Choose(question, found.take(8).map { Choice(hub.nameOf(it) + (it.room?.let { room -> " · $room" } ?: ""), values(listOf(it))) })
        }
        val names = found.joinToString(", ", transform = hub::nameOf)
        return Preparation.Ready(values(found), LocalizedText("${verb(order).hebrew}: $names. לבצע?", "${verb(order).english}: $names. Do it?"), harmless = !sensitive)
    }

    private fun verb(order: Order) = when (order.value) {
        "unlock" -> LocalizedText("פתיחת נעילה", "Unlock")
        "disarm" -> LocalizedText("כיבוי האזעקה", "Turn off the alarm")
        "open" -> LocalizedText("פתיחה", "Open")
        "on" -> LocalizedText("הפעלה", "Turn on")
        "off" -> LocalizedText("כיבוי", "Turn off")
        else -> LocalizedText("הפעלה", "Run")
    }

    private suspend fun execute(keys: List<String>, order: Order): ActionResult = coroutineScope {
        val devices = hub.state.value.all.filter { it.key in keys }
        // The phone may have been locked again while the question was open.
        if (devices.any { it.isSensitive(order) } && phone.isLocked()) return@coroutineScope failed("הטלפון ננעל, אז לא עשיתי דבר.", "The phone was locked, so I did nothing.")
        val results = devices.map { async { it to try { hub.run(it, order) } catch (problem: HubException) { problem.problem } } }.awaitAll()
        fun names(wanted: Any) = results.filter { it.second == wanted }.joinToString(", ") { hub.nameOf(it.first) }
        val good = names(Outcome.CONFIRMED)
        val sent = names(Outcome.SENT)
        val bad = results.mapNotNull { (one, result) -> (result as? HubProblem)?.let { hub.nameOf(one) to it.text } }
        val demo = devices.any { it.source == HubSource.DEMO }
        val quiet = order.feature in TV_ONLY && order.feature != Feature.VOLUME
        val hebrew = listOfNotNull(
            good.takeIf { it.isNotEmpty() }?.let { "בוצע: $it." }, sent.takeIf { it.isNotEmpty() }?.let { if (quiet) "נשלח: $it." else "הפקודה נשלחה, אבל המכשיר עוד לא אישר: $it." },
            bad.takeIf { it.isNotEmpty() }?.joinToString(" ") { "לא הצליח: ${it.first}. ${it.second.hebrew}" }, if (demo) "(הדגמה)" else null,
        ).joinToString(" ")
        val english = listOfNotNull(
            good.takeIf { it.isNotEmpty() }?.let { "Done: $it." }, sent.takeIf { it.isNotEmpty() }?.let { if (quiet) "Sent: $it." else "The command was sent, but the device has not confirmed it: $it." },
            bad.takeIf { it.isNotEmpty() }?.joinToString(" ") { "Failed: ${it.first}. ${it.second.english}" }, if (demo) "(Demo)" else null,
        ).joinToString(" ")
        if (good.isEmpty() && sent.isEmpty()) failed(hebrew.ifEmpty { nothing.hebrew }, english.ifEmpty { nothing.english }) else done(hebrew, english)
    }

    private fun tell(devices: List<HubDevice>, none: LocalizedText): ActionResult {
        if (devices.isEmpty()) return ActionResult.Done(none, isPrivate = true)
        fun lines(hebrew: Boolean) = devices.take(25).joinToString("\n") { one ->
            val facts = one.facts.joinToString("") { ", " + if (hebrew) it.hebrew else it.english }
            "${hub.nameOf(one)}${one.room?.let { " ($it)" } ?: ""}: ${if (hebrew) one.status.hebrew else one.status.english}$facts"
        }
        // What is on at home and which window is open is nobody else's business.
        return ActionResult.Done(LocalizedText(lines(true), lines(false)), isPrivate = true)
    }

    private fun report(id: String, hebrew: String, english: String, none: LocalizedText, wanted: (HubDevice) -> Boolean) =
        action(id, hebrew, english, permissions = needed, unlock = true, prepare = { if (hub.anyConnected()) Preparation.Ready(emptyMap()) else Preparation.NotUnderstood(NotConnected) }) { tell(hub.fresh().filter { !it.minor && wanted(it) }, none) }

    override val actions: List<UltronAction> = listOf(
        order("home_power", "הדלקה וכיבוי בבית החכם", "Turns a smart device or a group on or off. Not for the phone's own flashlight, Wi-Fi or sound", Feature.POWER, flag("on", "להדליק", "true for on")) { Order(Feature.POWER, if (it.flag("on")) "on" else "off") },
        order("home_brightness", "עוצמת אור בבית", "Sets how bright a smart light is", Feature.BRIGHTNESS, percent) { Order(Feature.BRIGHTNESS, it.number("percent").roundToInt().coerceIn(1, 100).toString()) },
        order("home_color", "צבע של אור", "Sets the colour of a smart light", Feature.COLOR, text("color", "הצבע", "The colour")) { arguments -> COLORS.entries.find { (names, _) -> arguments.text("color").lowercase().trim() in names }?.let { Order(Feature.COLOR, it.value) } },
        order("home_temperature", "טמפרטורה של מזגן או דוד", "Sets the target temperature", Feature.TEMPERATURE, number("degrees", "מעלות", "Degrees")) { arguments -> arguments.number("degrees").takeIf { it in 5.0..75.0 }?.let { Order(Feature.TEMPERATURE, if (it % 1 == 0.0) it.toInt().toString() else it.toString()) } },
        action(
            "home_temperature_change", "מזגן חם או קר יותר", "Raises or lowers the target temperature by a few degrees", device, number("degrees", "מעלות", "By how many degrees. 1 when left out", required = false),
            flag("down", "למטה", "true for lower"), permissions = needed, confirm = true,
            prepare = prepare@{ arguments ->
                if (!hub.anyConnected()) return@prepare Preparation.NotUnderstood(NotConnected)
                val by = (arguments.numberOrNull("degrees") ?: 1.0).takeIf { it > 0 && it <= 10 } ?: return@prepare rejected("אפשר לשנות עד 10 מעלות בפעם אחת.", "Up to 10 degrees at a time.")
                val found = hub.find(arguments.text("device"), Feature.TEMPERATURE).devices.ifEmpty { return@prepare Preparation.NotUnderstood(nothing) }
                fun values(one: HubDevice): Map<String, Any>? {
                    val goal = (one.values[Feature.TEMPERATURE]?.toDoubleOrNull() ?: return null) + if (arguments.values["down"] == true) -by else by
                    return mapOf("keys" to one.key, "value" to (if (goal % 1.0 == 0.0) goal.toInt().toString() else goal.toString())).takeIf { goal in 5.0..80.0 }
                }
                val able = found.mapNotNull { one -> values(one)?.let { one to it } }
                when (able.size) {
                    // Without the target of now there is nothing to add to.
                    0 -> rejected("אני לא יודע על כמה מעלות הוא מכוון עכשיו. אפשר להגיד טמפרטורה מדויקת, למשל 22.", "I do not know what it is set to now. Say an exact temperature, such as 22.")
                    1 -> able.single().let { (one, chosen) -> "${hub.nameOf(one)}, ${chosen["value"]}°".let { said -> Preparation.Ready(chosen, LocalizedText("$said. לבצע?", "$said. Do it?"), harmless = true) } }
                    else -> Preparation.Choose(LocalizedText("לאיזה מכשיר התכוונת?", "Which device?"), able.take(8).map { (one, chosen) -> Choice(hub.nameOf(one) + (one.room?.let { " · $it" } ?: ""), chosen) })
                }
            },
        ) { chosen -> execute(listOf(chosen.text("keys")), Order(Feature.TEMPERATURE, chosen.text("value"))) },
        action(
            "home_brightness_change", "אור חזק או חלש יותר בבית", "Makes a smart light brighter or dimmer than it is now", device, flag("down", "חלש יותר", "true for dimmer"), permissions = needed, confirm = true,
            prepare = prepare@{ arguments ->
                if (!hub.anyConnected()) return@prepare Preparation.NotUnderstood(NotConnected)
                val found = hub.find(arguments.text("device"), Feature.BRIGHTNESS).devices.ifEmpty { return@prepare Preparation.NotUnderstood(nothing) }
                val down = arguments.values["down"] == true
                fun values(one: HubDevice): Map<String, Any>? {
                    // A light that is off has no level. Brighter then means a soft light.
                    val now = one.values[Feature.BRIGHTNESS]?.toDoubleOrNull()?.takeIf { it > 0 } ?: if (down) return null else 10.0
                    return mapOf("keys" to one.key, "value" to (now + if (down) -20 else 20).roundToInt().coerceIn(1, 100).toString())
                }
                val able = found.mapNotNull { one -> values(one)?.let { one to it } }
                when (able.size) {
                    0 -> rejected("האור כבוי, או שאני לא יודע כמה הוא חזק עכשיו. אפשר להגיד למשל 30 אחוז.", "The light is off, or I do not know how bright it is now. You can say 30 percent, for example.")
                    1 -> able.single().let { (one, chosen) -> "${hub.nameOf(one)}, ${chosen["value"]}%".let { said -> Preparation.Ready(chosen, LocalizedText("$said. לבצע?", "$said. Do it?"), harmless = true) } }
                    else -> Preparation.Choose(LocalizedText("איזה אור?", "Which light?"), able.take(8).map { (one, chosen) -> Choice(hub.nameOf(one) + (one.room?.let { " · $it" } ?: ""), chosen) })
                }
            },
        ) { chosen -> execute(listOf(chosen.text("keys")), Order(Feature.BRIGHTNESS, chosen.text("value"))) },
        order("home_mode", "מצב מזגן", "Sets the air conditioner's mode", Feature.MODE, text("mode", "קירור, חימום, אוטומטי, מאוורר או ייבוש", "cool, heat, auto, fan or dry")) { arguments -> MODES.entries.find { (names, _) -> arguments.text("mode").lowercase().trim() in names }?.let { Order(Feature.MODE, it.value) } },
        order("home_open", "פתיחת תריס, וילון או שער", "Opens a blind, a curtain or a gate", Feature.OPEN) { Order(Feature.OPEN, "open") },
        order("home_close", "סגירת תריס, וילון או שער", "Closes a blind, a curtain or a gate", Feature.OPEN) { Order(Feature.OPEN, "close") },
        order("home_halt", "עצירת תריס", "Stops a moving blind", Feature.OPEN) { Order(Feature.OPEN, "stop") },
        order("home_position", "מיקום תריס באחוזים", "Moves a blind to a position", Feature.POSITION, percent) { Order(Feature.POSITION, it.number("percent").roundToInt().coerceIn(0, 100).toString()) },
        order("home_lock", "נעילת דלת", "Locks a smart lock", Feature.LOCK) { Order(Feature.LOCK, "lock") },
        order("home_unlock", "פתיחת נעילה של דלת", "Unlocks a smart lock. Always asks the user", Feature.LOCK, alwaysAsk = true) { Order(Feature.LOCK, "unlock") },
        order("home_arm", "הפעלת האזעקה", "Arms the alarm system", Feature.ARM) { Order(Feature.ARM, "arm") },
        order("home_disarm", "כיבוי האזעקה", "Turns the alarm system off. Always asks the user", Feature.ARM, alwaysAsk = true) { Order(Feature.ARM, "disarm") },
        order("home_tv_volume", "עוצמת קול של טלוויזיה או רמקול", "Sets the volume of a TV or a speaker at home", Feature.VOLUME, percent) { Order(Feature.VOLUME, it.number("percent").roundToInt().coerceIn(0, 100).toString()) },
        order("home_tv_step", "הגברה והנמכה של הטלוויזיה", "Makes a TV or a speaker at home a bit louder or quieter. Not the phone's own volume", Feature.STEP, text("how", "up או down", "up or down")) { arguments -> arguments.text("how").takeIf { it in setOf("up", "down") }?.let { Order(Feature.STEP, it) } },
        order("home_tv_mute", "השתקת הטלוויזיה", "Mutes a TV at home, or brings the sound back", Feature.MUTE, flag("on", "להשתיק", "true to mute")) { Order(Feature.MUTE, if (it.flag("on")) "on" else "off") },
        order("home_tv_channel", "ערוץ בטלוויזיה", "Changes the channel of a TV at home. Give a number or a way", Feature.CHANNEL, number("channel", "מספר הערוץ", "The channel number", required = false), text("way", "up או down", "up or down", required = false)) { arguments ->
            (arguments.textOrNull("way")?.takeIf { it in setOf("up", "down") } ?: arguments.numberOrNull("channel")?.toInt()?.takeIf { it in 0..9999 }?.toString())?.let { Order(Feature.CHANNEL, it) }
        },
        order("home_tv_app", "פתיחת אפליקציה בטלוויזיה", "Opens YouTube, Netflix, Disney+, Prime Video or Spotify on a TV at home. Not on the phone", Feature.APP, text("app", "האפליקציה", "youtube, netflix, disney, prime video or spotify")) { arguments -> TvApp.of(arguments.text("app"))?.let { Order(Feature.APP, it.name) } },
        order("home_play", "ניגון, השהיה או הבא במכשיר בבית", "Plays, pauses or skips on a TV or speaker at home", Feature.PLAY, text("what", "play, pause או next", "play, pause or next")) { arguments -> arguments.text("what").takeIf { it in setOf("play", "pause", "next") }?.let { Order(Feature.PLAY, it) } },
        order("home_vacuum", "שואב אבק", "Starts, pauses or docks a robot vacuum", Feature.CLEAN, text("what", "start, pause או dock", "start, pause or dock")) { arguments -> arguments.text("what").takeIf { it in setOf("start", "pause", "dock") }?.let { Order(Feature.CLEAN, it) } },
        order("home_press", "הפעלת סצנה, תסריט או כפתור", "Runs a scene, script or button of Home Assistant", Feature.PRESS) { Order(Feature.PRESS, "on") },
        action(
            "home_power_minutes", "הדלקה לזמן קצוב", "Turns a Switcher water heater or plug on for some minutes", device, number("minutes", "דקות", "Minutes", required = false), number("seconds", "שניות", "The same in seconds, instead of minutes", required = false), permissions = needed,
            prepare = { arguments ->
                val minutes = (arguments.numberOrNull("minutes") ?: arguments.numberOrNull("seconds")?.div(60))?.toInt() ?: 0
                val found = if (hub.anyConnected()) hub.find(arguments.text("device"), Feature.POWER).devices else emptyList()
                val fits = found.filter { it.source == HubSource.SWITCHER && it.kind == DeviceKind.BOILER }
                when {
                    found.isEmpty() -> Preparation.NotUnderstood(nothing)
                    fits.size != 1 -> rejected("רק דוד של סוויצ'ר יודע להידלק לזמן קצוב. אפשר לומר \"תדליק\", ואחר כך \"תכבה בעוד שעה\" עם שם המכשיר.", "Only a Switcher water heater can turn itself off after a time. Say \"turn it on\" with the device's name, and then \"turn it off in an hour\" with its name.")
                    minutes !in 1..180 -> rejected("אפשר בין דקה ל-180 דקות.", "Between 1 and 180 minutes, please.")
                    else -> Preparation.Ready(mapOf("keys" to fits.single().key, "value" to "on:$minutes"))
                }
            },
        ) { chosen -> execute(listOf(chosen.text("keys")), Order(Feature.POWER, chosen.text("value"))) },
        action("home_status", "מצב של מכשיר בבית", "Tells the state of a smart device or sensor. Shown only on the phone", device, permissions = needed, unlock = true, prepare = { arguments ->
            val found = if (hub.anyConnected()) hub.find(arguments.text("device"), null).devices else emptyList()
            if (found.isEmpty()) Preparation.NotUnderstood(nothing) else Preparation.Ready(mapOf("keys" to found.joinToString("\n") { it.key }))
        }) { chosen -> tell(hub.state.value.all.filter { it.key in chosen.text("keys").split('\n') }, nothing) },
        report("home_whats_on", "מה דולק בבית", "Lists the smart devices that are on. Shown only on the phone", LocalizedText("לא מצאתי מכשיר דולק.", "I found nothing that is on.")) { it.on == true },
        report("home_whats_open", "מה פתוח בבית", "Lists open doors, windows, blinds and locks. Shown only on the phone", LocalizedText("לא מצאתי דבר פתוח.", "I found nothing open.")) { it.status.english in setOf("Open", "Unlocked", "Opening") },
        report("home_energy", "צריכת חשמל בבית", "Tells the power use of the devices that measure it. Shown only on the phone", LocalizedText("אין מכשיר שמודד חשמל.", "No device measures power.")) { one -> one.facts.any { " W" in it.english || "kWh" in it.english } || Regex(""" (W|kW|kWh)$""").containsMatchIn(one.status.english) },
        report("home_list", "רשימת המכשירים בבית", "Lists the smart devices. Shown only on the phone", LocalizedText("אין עדיין מכשירים מחוברים.", "No devices are connected yet.")) { it.kind != DeviceKind.SENSOR },
        action(
            "home_scene", "הפעלת מצב, כמו מצב סרט", "Runs one of the user's own scenes, such as Movie mode or Good night", text("name", "שם המצב", "The name of the scene"), permissions = needed,
            prepare = { arguments ->
                val found = NameMatcher.find(arguments.text("name"), hub.config.value.scenes) { listOf(it.name) }
                if (found.size != 1) Preparation.NotUnderstood(LocalizedText("אין מצב בשם הזה. אפשר ליצור אותו בבית החכם.", "There is no scene with that name. You can make it in the Home tab.")) else Preparation.Ready(mapOf("name" to found.single().name))
            },
        ) { chosen ->
            val scene = hub.config.value.scenes.first { it.name == chosen.text("name") }
            val report = hub.runScene(scene)
            val hebrew = buildString {
                append(if (report.failed.isEmpty()) "${scene.name}: בוצע." else "${scene.name}: ${report.done.size} הצליחו.")
                report.failed.forEach { append(" לא הצליח: ${it.first}. ${it.second.text.hebrew}") }
                if (report.skipped.isNotEmpty()) append(" דילגתי על ${report.skipped.joinToString(", ")}, כי מצב לא פותח דלתות ולא מכבה אזעקה.")
            }
            val english = buildString {
                append(if (report.failed.isEmpty()) "${scene.name}: done." else "${scene.name}: ${report.done.size} worked.")
                report.failed.forEach { append(" Failed: ${it.first}. ${it.second.text.english}") }
                if (report.skipped.isNotEmpty()) append(" I skipped ${report.skipped.joinToString(", ")}, because a scene never opens doors or turns off an alarm.")
            }
            if (report.done.isEmpty() && report.failed.isNotEmpty()) failed(hebrew, english) else done(hebrew, english)
        },
        action("home_camera", "הצגת מצלמה", "Shows a camera on the screen", device, permissions = needed, unlock = true, prepare = { arguments ->
            val found = if (hub.anyConnected()) hub.find(arguments.text("device"), Feature.PICTURE).devices.filter { it.kind == DeviceKind.CAMERA } else emptyList()
            if (found.isEmpty()) Preparation.NotUnderstood(nothing) else if (found.size == 1) Preparation.Ready(mapOf("key" to found.single().key))
            else Preparation.Choose(LocalizedText("איזו מצלמה?", "Which camera?"), found.map { Choice(hub.nameOf(it), mapOf("key" to it.key)) })
        }) { chosen -> navigator.open("device:${chosen.text("key")}"); done("בבקשה.", "Here you go.") },
        action("home_refresh", "רענון הבית החכם", "Reads the state of all smart devices again", permissions = needed) {
            hub.refresh()
            val now = hub.state.value
            if (now.problems.isEmpty()) done("עדכנתי ${now.all.size} מכשירים.", "Updated ${now.all.size} devices.")
            else failed(now.problems.entries.joinToString(" ") { "${it.key.label.hebrew}: ${it.value.text.hebrew}" }, now.problems.entries.joinToString(" ") { "${it.key.label.english}: ${it.value.text.english}" })
        },
        action("home_nickname", "כינוי למכשיר", "Gives a smart device a nickname", device, text("name", "הכינוי", "The nickname"), permissions = needed, unlock = true, prepare = { arguments ->
            val found = if (hub.anyConnected()) hub.find(arguments.text("device"), null).devices else emptyList()
            if (found.isEmpty()) Preparation.NotUnderstood(nothing) else if (found.size == 1) Preparation.Ready(mapOf("key" to found.single().key, "name" to arguments.text("name")))
            else Preparation.Choose(LocalizedText("לאיזה מכשיר?", "Which device?"), found.take(8).map { Choice(hub.nameOf(it), mapOf("key" to it.key, "name" to arguments.text("name"))) })
        }) { chosen -> hub.change { it.copy(nicknames = it.nicknames + (chosen.text("key") to chosen.text("name").trim())) }; done("מעכשיו הוא נקרא ${chosen.text("name")}.", "From now on it is called ${chosen.text("name")}.") },
    )

    companion object {
        private val TV_ONLY = setOf(Feature.VOLUME, Feature.STEP, Feature.MUTE, Feature.CHANNEL, Feature.APP)
        private val NotConnected = LocalizedText("עוד לא חיברת מכשירים. עושים את זה בלשונית בית.", "No devices are connected yet. You do that in the Home tab.")
        private val LATER = Regex("""(?:^|\s)בעוד\s|\bin (?:\d+|an?|half|one|two|three|five|ten|twenty|thirty) (?:an? )?(?:minutes?|hours?|half)\b|\bafter \d+ (?:minutes|hours)""", RegexOption.IGNORE_CASE)
        val COLORS = mapOf(
            setOf("red", "אדום") to "#FF0000", setOf("green", "ירוק") to "#00FF00", setOf("blue", "כחול") to "#0000FF", setOf("yellow", "צהוב") to "#FFD000", setOf("orange", "כתום") to "#FF7000",
            setOf("purple", "violet", "סגול") to "#8000FF", setOf("pink", "ורוד") to "#FF4FA0", setOf("white", "לבן") to "#FFFFFF", setOf("turquoise", "cyan", "טורקיז", "תכלת") to "#00D0D0", setOf("warm white", "warm", "חם", "לבן חם") to "#FFB060",
        )
        private val MODES = mapOf(
            setOf("cool", "cooling", "cold", "קירור", "קר") to "cool", setOf("heat", "heating", "hot", "חימום", "חם") to "heat", setOf("auto", "automatic", "אוטומטי") to "auto",
            setOf("fan", "fan only", "fan_only", "מאוורר", "אוורור") to "fan_only", setOf("dry", "ייבוש", "יבש") to "dry",
        )
    }
}
