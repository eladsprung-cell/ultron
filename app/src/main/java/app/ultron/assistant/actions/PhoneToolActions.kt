package app.ultron.assistant.actions

import app.ultron.assistant.core.phone.findEmails
import app.ultron.assistant.core.chat.SpokenTexts
import app.ultron.assistant.core.translate.Translated
import app.ultron.assistant.core.translate.Translator
import app.ultron.assistant.core.action.DeviceState
import android.accessibilityservice.AccessibilityService
import android.app.ActivityManager
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.Geocoder
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Uri
import android.os.BatteryManager
import android.os.SystemClock
import android.provider.ContactsContract
import android.provider.Settings
import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.Choice
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.Preparation
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.failed
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.control.LinkOpener
import app.ultron.assistant.core.control.Safety
import app.ultron.assistant.core.control.Screen
import app.ultron.assistant.core.info.Place
import app.ultron.assistant.core.info.PlaceFinder
import app.ultron.assistant.core.messages.MessageFilter
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.phone.Contacts
import app.ultron.assistant.core.phone.ScreenControl
import app.ultron.assistant.core.phone.find
import app.ultron.assistant.core.phone.launch
import app.ultron.assistant.core.routine.PlaceBook
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.speech.Say
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.Inet4Address
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** People, places, sharing and facts about the phone. Whatever is sent, the user sends it in the other app. */
class PhoneToolActions @Inject constructor(
    @param:ApplicationContext private val context: Context, private val contacts: Contacts, private val finder: PlaceFinder, private val places: PlaceBook, private val links: LinkOpener,
    private val screen: Screen, private val control: ScreenControl, private val phone: app.ultron.assistant.core.calls.CallPhone,
    private val device: DeviceState, private val translator: Translator? = null, private val spoken: SpokenTexts? = null,
) : ActionGroup {
    private val noApp = failed("אין בטלפון אפליקציה שיכולה לעשות את זה.", "There is no app on the phone that can do this.")
    private val noPlace = failed("לא הצלחתי למצוא את המיקום. כדאי לבדוק שהמיקום דלוק.", "I could not find the location. Check that location is on.")
    private val here = setOf(AppPermission.LOCATION)
    private val query = text("query", "מה לחפש", "What to look for")
    private fun opened(worked: Boolean, hebrew: String, english: String) = if (worked) done(hebrew, english) else noApp
    private fun link(address: String, hebrew: String, english: String) = opened(links.open(address, emptyList()), hebrew, english)
    private fun share(text: String) = context.launch(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
    private fun map(place: Place) = "https://www.google.com/maps/search/?api=1&query=${place.latitude},${place.longitude}"
    private fun battery() = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    private fun callMode() = context.getSystemService(AudioManager::class.java).mode

    override val actions: List<UltronAction> = listOf(
        action("contact_number", "מספר של איש קשר", "Tells someone's phone number. Shown only on the phone", text("contact", "שם", "The person's name"), permissions = setOf(AppPermission.CONTACTS), unlock = true) {
            // "What's Dani's number" arrives as "danis".
            val wanted = it.text("contact"); val found = contacts.find(wanted).ifEmpty { if (wanted.endsWith("s", true)) contacts.find(wanted.dropLast(1).trimEnd('\'', '’')) else emptyList() }.take(6)
            if (found.isEmpty()) return@action ActionResult.NotUnderstood(LocalizedText("לא מצאתי את ${it.text("contact")} באנשי הקשר.", "I could not find ${it.text("contact")} in your contacts."))
            val lines = found.joinToString("\n") { one -> "${one.name}: ${one.number}" }
            ActionResult.Done(LocalizedText(lines, lines), isPrivate = true)
        },
        action("contact_add", "איש קשר חדש", "Opens the phone's form for a new contact, already filled in. The user saves it", text("name", "שם", "Name", required = false), text("number", "מספר", "Phone number", required = false), unlock = true) {
            val form = Intent(ContactsContract.Intents.Insert.ACTION).setType(ContactsContract.RawContacts.CONTENT_TYPE)
            it.textOrNull("name")?.let { name -> form.putExtra(ContactsContract.Intents.Insert.NAME, name) }
            it.textOrNull("number")?.let { number -> form.putExtra(ContactsContract.Intents.Insert.PHONE, number) }
            opened(context.launch(form), "הטופס מוכן. נשאר לשמור.", "The form is ready. Save it there.")
        },
        action(
            "email_write", "כתיבת מייל", "Opens a new email, already written, to a contact if one was named. The user sends it", text("text", "תוכן", "What to write", required = false), text("subject", "נושא", "Subject", required = false),
            text("contact", "למי", "The name of a contact, or an email address", required = false), unlock = true,
            prepare = prepare@{ arguments ->
                val wanted = arguments.textOrNull("contact")?.trim() ?: return@prepare Preparation.Ready(arguments.values)
                fun to(name: String, address: String) = arguments.values + mapOf("contact" to name, "address" to address)
                if (ADDRESS.matches(wanted)) return@prepare Preparation.Ready(to(wanted, wanted))
                if (!device.isGranted(AppPermission.CONTACTS)) return@prepare Preparation.Ready(arguments.values)
                val found = contacts.findEmails(wanted)
                when (found.size) {
                    0 -> Preparation.Ready(arguments.values)
                    1 -> Preparation.Ready(to(found[0].first, found[0].second))
                    else -> Preparation.Choose(LocalizedText("לאיזו כתובת?", "Which address?"), found.take(6).map { (name, address) -> Choice("$name · $address", to(name, address)) })
                }
            },
        ) {
            val address = it.textOrNull("address"); val name = it.textOrNull("contact")
            val link = "mailto:${address?.let { one -> Uri.encode(one, "@") }.orEmpty()}?subject=${Uri.encode(it.textOrNull("subject").orEmpty())}&body=${Uri.encode(it.textOrNull("text").orEmpty())}"
            val open = context.launch(Intent(Intent.ACTION_SENDTO, Uri.parse(link)))
            when {
                address != null -> opened(open, "המייל אל $name מוכן. נשאר לבדוק וללחוץ על שליחה.", "The email to $name is ready. Check it and press send.")
                name != null -> opened(open, "המייל מוכן, אבל לא מצאתי כתובת של $name באנשי הקשר. צריך להוסיף אותה ולשלוח.", "The email is ready, but I found no address for $name in the contacts. Add it and send.")
                else -> opened(open, "המייל מוכן. נשאר לבחור למי ולשלוח.", "The email is ready. Choose who gets it and send.")
            }
        },
        action("share_text", "שיתוף טקסט", "Opens Android's share window with the user's text. The user chooses where", text("text", "מה לשתף", "The text"), unlock = true) { opened(share(it.text("text")), "לאן לשתף?", "Where to share it?") },
        action("where_am_i", "איפה אני", "Tells the address where the phone is now", permissions = here, internet = true, unlock = true) {
            val place = finder.precise() ?: return@action noPlace
            suspend fun address(language: Language) = withContext(Dispatchers.IO) {
                @Suppress("DEPRECATION") runCatching { Geocoder(context, language.locale).getFromLocation(place.latitude, place.longitude, 1)?.firstOrNull()?.getAddressLine(0) }.getOrNull()
            }
            val hebrew = address(Language.HEBREW) ?: return@action failed("מצאתי את המיקום, אבל לא את הכתובת. אפשר לבקש ממני לפתוח מפה.", "I found the location but not the address. You can ask me to open a map.")
            ActionResult.Done(LocalizedText("בערך כאן: $hebrew", "About here: ${address(Language.ENGLISH) ?: hebrew}"), isPrivate = true)
        },
        action("share_location", "שיתוף המיקום שלי", "Opens Android's share window with a map link to where the phone is now. The user chooses who gets it", permissions = here, unlock = true) {
            opened(share(map(finder.precise() ?: return@action noPlace)), "הקישור למיקום מוכן. למי לשלוח?", "The link to your location is ready. Who gets it?")
        },
        action("directions_mode", "דרך ברגל, באופניים או בתחבורה ציבורית", "Shows the way on foot, by bicycle or by public transport", text("place", "לאן", "Where to"), text("mode", "איך", "walking, bicycling or transit"), unlock = true) {
            val mode = it.text("mode").takeIf { mode -> mode in setOf("walking", "bicycling", "transit") } ?: return@action failed("ברגל, באופניים או בתחבורה ציבורית?", "On foot, by bicycle or by public transport?")
            link("https://www.google.com/maps/dir/?api=1&destination=${Uri.encode(it.text("place"))}&travelmode=$mode", "זאת הדרך.", "Here is the way.")
        },
        action("parking_save", "שמירת מקום החניה", "Remembers where the car is parked", permissions = here) {
            val place = finder.precise() ?: return@action noPlace
            places.save(place.copy(name = PARKING)); places.parked(null); done("שמרתי איפה הרכב חונה. אפשר לומר גם: תזכיר לי בעוד שעה לעצור את תשלום החניה.", "I saved where the car is. You can also say: remind me in an hour to stop the parking payment.")
        },
        action("parking_note", "איפה חניתי, במילים", "Remembers where the car is in the user's words, such as floor 3, row B", text("note", "איפה", "For example floor 3")) {
            val note = it.text("note").trim()
            // The place on the map belongs to this parking only when it is new. There is often no location under the ground.
            val fresh = System.currentTimeMillis() - places.parkedAt < 3_600_000
            val allowed = context.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!fresh) (if (allowed) finder.precise() else null)?.let { here -> places.save(here.copy(name = PARKING)) } ?: places.delete(PARKING)
            places.parked(note)
            done("רשמתי שהרכב חונה: $note.", "Noted. The car is parked: $note.")
        },
        action("parking_find", "איפה הרכב", "Shows the way on foot to the parked car, and what the user said about the place", unlock = true) {
            val note = places.parkingNote
            val place = places.places.value.find { one -> one.name == PARKING }
            if (note != null) {
                if (place != null) links.open("https://www.google.com/maps/dir/?api=1&destination=${place.latitude},${place.longitude}&travelmode=walking", emptyList())
                return@action ActionResult.Done(LocalizedText("אמרת שהרכב חונה: $note.", "You said the car is parked: $note."), isPrivate = true)
            }
            if (place == null) return@action failed("לא שמרתי מקום חניה. כשחונים אומרים: \"תזכור איפה חניתי\".", "I have no parking place saved. When you park, say: \"Save my parking spot\".")
            link("https://www.google.com/maps/dir/?api=1&destination=${place.latitude},${place.longitude}&travelmode=walking", "זאת הדרך לרכב.", "Here is the way to the car.")
        },
        action("open_website", "פתיחת אתר", "Opens a website by its address", text("site", "כתובת", "The address, such as ynet.co.il"), internet = true, unlock = true) {
            val site = (SITES[it.text("site").trim().lowercase()] ?: it.text("site")).trim().lowercase().removePrefix("https://").removePrefix("http://").replace(" dot ", ".").replace(" נקודה ", ".").replace(" ", "")
            if (!SITE.matches(site)) return@action ActionResult.NotUnderstood(LocalizedText("זאת לא נראית כתובת של אתר.", "That does not look like the address of a website."))
            link("https://$site", "פותח את $site.", "Opening $site.")
        },
        action("wikipedia_search", "חיפוש בוויקיפדיה", "Opens Wikipedia on a subject", query, internet = true, unlock = true) {
            val language = if (Language.dominant(it.text("query")) == Language.HEBREW) "he" else "en"
            link("https://$language.wikipedia.org/w/index.php?search=${Uri.encode(it.text("query"))}", "זה מה שיש בוויקיפדיה.", "Here is what Wikipedia has.")
        },
        action("images_search", "חיפוש תמונות", "Searches Google for pictures", query, internet = true, unlock = true) { link("https://www.google.com/search?tbm=isch&q=${Uri.encode(it.text("query"))}", "אלה התמונות.", "Here are the pictures.") },
        action("store_search", "חיפוש אפליקציה בחנות", "Searches Google Play for an app. The user installs it", query, internet = true, unlock = true) { link("market://search?c=apps&q=${Uri.encode(it.text("query"))}", "אלה התוצאות בחנות.", "Here are the results in the store.") },
        action("emergency_dial", "חיוג למוקד חירום בישראל", "Puts the Israeli emergency number of the police, ambulance or fire service on the dialer. The user presses call", text("service", "מוקד", "police, ambulance or fire"), unlock = true) {
            val number = mapOf("police" to "100", "ambulance" to "101", "fire" to "102")[it.text("service")] ?: "112"
            opened(context.launch(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number"))), "המספר $number על המסך. ללחוץ עכשיו על כפתור החיוג.", "$number is on the screen. Press the call button now.")
        },
        action("volume_panel", "לוח עוצמות הקול", "Opens the panel with all the volumes", unlock = true) { opened(context.launch(Intent(Settings.Panel.ACTION_VOLUME)), "אלה כל העוצמות.", "Here are all the volumes.") },
        action("battery_charge_time", "מתי הטלפון ייטען", "How long until the battery is full") {
            val left = context.getSystemService(BatteryManager::class.java).computeChargeTimeRemaining()
            when {
                (battery()?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) == 0 -> done("הטלפון לא בטעינה.", "The phone is not charging.")
                left == 0L -> done("הסוללה מלאה.", "The battery is full.")
                left < 0 -> done("הטלפון עוד לא יודע. כדאי לשאול שוב בעוד כמה דקות.", "The phone does not know yet. Ask again in a few minutes.")
                else -> Say.duration(left / 60_000 * 60).let { said -> done("הסוללה תהיה מלאה בעוד ${said.hebrew} בערך.", "The battery will be full in about ${said.english}.") }
            }
        },
        action("battery_health", "בריאות הסוללה", "The battery's temperature and its state as the phone reports it") {
            val now = battery() ?: return@action failed("הטלפון לא מוסר את זה.", "The phone does not tell this.")
            val heat = now.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10
            val state = when (now.getIntExtra(BatteryManager.EXTRA_HEALTH, 0)) {
                BatteryManager.BATTERY_HEALTH_GOOD -> LocalizedText("תקין", "good"); BatteryManager.BATTERY_HEALTH_OVERHEAT -> LocalizedText("חם מדי", "too hot")
                BatteryManager.BATTERY_HEALTH_DEAD -> LocalizedText("הסוללה גמורה", "worn out"); BatteryManager.BATTERY_HEALTH_COLD -> LocalizedText("קר מדי", "too cold"); else -> LocalizedText("לא ידוע", "unknown")
            }
            done("הסוללה ב-$heat מעלות. המצב לפי הטלפון: ${state.hebrew}.", "The battery is at $heat degrees. State, as the phone reports it: ${state.english}.")
        },
        action("memory_status", "זיכרון RAM פנוי", "How much working memory (RAM) is free") {
            val info = ActivityManager.MemoryInfo().also(context.getSystemService(ActivityManager::class.java)::getMemoryInfo)
            fun gb(bytes: Long) = String.format(java.util.Locale.US, "%.1f", bytes / 1e9)
            done("פנויים ${gb(info.availMem)} מתוך ${gb(info.totalMem)} גיגה של זיכרון עבודה.", "${gb(info.availMem)} of ${gb(info.totalMem)} GB of working memory is free.")
        },
        action("uptime", "כמה זמן הטלפון דלוק", "How long since the phone was restarted") {
            val hours = SystemClock.elapsedRealtime() / 3_600_000
            if (hours < 48) Say.duration(SystemClock.elapsedRealtime() / 60_000 * 60).let { said -> done("הטלפון דלוק ${said.hebrew}.", "The phone has been on for ${said.english}.") }
            else done("הטלפון דלוק ${hours / 24} ימים.", "The phone has been on for ${hours / 24} days.")
        },
        action("ip_address", "כתובת ה-IP", "The phone's address in the local network", unlock = true) {
            val network = context.getSystemService(ConnectivityManager::class.java)
            val address = network.getLinkProperties(network.activeNetwork)?.linkAddresses?.map { one -> one.address }?.firstOrNull { one -> one is Inet4Address }?.hostAddress
            if (address == null) failed("הטלפון לא מחובר לרשת.", "The phone is not connected to a network.") else ActionResult.Done(LocalizedText(address, address), isPrivate = true)
        },
        action("next_alarm", "מתי השעון המעורר הבא", "When the next alarm on the phone rings, in any clock app") {
            val next = context.getSystemService(AlarmManager::class.java).nextAlarmClock ?: return@action done("אין שעון מעורר פעיל בטלפון.", "No alarm is set on the phone.")
            Say.moment(LocalDateTime.ofInstant(Instant.ofEpochMilli(next.triggerTime), ZoneId.systemDefault()), LocalDate.now()).let { said -> done("הבא מצלצל ${said.hebrew}.", "The next one rings ${said.english}.") }
        },
        // The accessibility button that works like the button of a headset. It answers and ends calls.
        action("call_answer", "מענה לשיחה", "Answers the call that is ringing now", permissions = setOf(AppPermission.ACCESSIBILITY), confirm = true, prepare = { Preparation.Ready(emptyMap(), clear = true) }) {
            if (!phone.ringing()) return@action failed("אין שיחה נכנסת.", "No call is coming in.")
            if (phone.answer()) done("עניתי.", "Answered.") else failed("הטלפון לא נתן לענות.", "The phone did not let me answer.")
        },
        action("call_end", "ניתוק שיחה", "Hangs up the phone call that is going on now", permissions = setOf(AppPermission.ACCESSIBILITY), confirm = true, prepare = { Preparation.Ready(emptyMap(), clear = true) }) {
            if (callMode() != AudioManager.MODE_IN_CALL) return@action failed("אין עכשיו שיחת טלפון.", "There is no phone call now.")
            if (control.global(AccessibilityService.GLOBAL_ACTION_KEYCODE_HEADSETHOOK)) done("ניתקתי.", "Hung up.") else failed("הטלפון לא נתן לנתק.", "The phone did not let me hang up.")
        },
        action("all_apps", "כל האפליקציות", "Opens the drawer with all the apps", permissions = setOf(AppPermission.ACCESSIBILITY), unlock = true) {
            if (control.global(AccessibilityService.GLOBAL_ACTION_ACCESSIBILITY_ALL_APPS)) done("אלה כל האפליקציות.", "Here are all the apps.") else failed("הטלפון לא נתן לעשות את זה כאן.", "The phone did not allow that here.")
        },
        action("screen_read", "הקראת המסך", "Reads the text on the screen aloud, on the phone only. Codes are left out", permissions = setOf(AppPermission.ACCESSIBILITY), unlock = true) {
            val view = screen.whole() ?: return@action failed("אני לא רואה את המסך הזה.", "I cannot see this screen.")
            Safety.screen(view, context.packageName)?.let { block -> return@action failed(block.hebrew, block.english) }
            val text = view.items.map { item -> item.label.trim() }.filter { label -> label.length > 1 && !MessageFilter.hasCode(label) }.distinct().joinToString("\n").take(3_000)
            if (text.isEmpty()) failed("אין על המסך הזה טקסט.", "There is no text on this screen.") else ActionResult.Done(LocalizedText(text, text), isPrivate = true)
        },
        action(
            "screen_translate", "תרגום המסך", "Translates the text on the screen, on the phone only. Codes are left out", text("to", "לשפה", "hebrew or english. When left out, the user's language, or the other one if the text is already in it", required = false),
            permissions = setOf(AppPermission.ACCESSIBILITY), unlock = true,
        ) { asked ->
            val engine = translator ?: return@action failed("זה לא זמין.", "This is not available.")
            val view = screen.whole() ?: return@action failed("אני לא רואה את המסך הזה.", "I cannot see this screen.")
            Safety.screen(view, context.packageName)?.let { block -> return@action failed(block.hebrew, block.english) }
            val lines = view.items.map { item -> item.label.trim() }.filter { label -> label.length > 1 && label.any(Char::isLetter) && !MessageFilter.hasCode(label) }.distinct()
                .let { all -> var room = MOST_TRANSLATED; all.takeWhile { line -> (room > 0).also { room -= line.length } } }
            if (lines.isEmpty()) return@action failed("אין על המסך הזה טקסט.", "There is no text on this screen.")
            val whole = lines.joinToString("\n")
            val from = engine.language(whole) ?: Language.dominant(whole)?.let { one -> if (one == Language.HEBREW) "he" else "en" } ?: return@action failed("לא זיהיתי את השפה.", "I could not tell which language this is.")
            val mine = when (from.substringBefore('-')) { "he", "iw" -> Language.HEBREW; "en" -> Language.ENGLISH; else -> null }
            val said = asked.textOrNull("to")?.lowercase()
            val to = when {
                said == null -> (spoken?.screenLanguage ?: Language.ENGLISH).let { one -> if (one == mine) Language.entries.first { other -> other != one } else one }
                said in setOf("hebrew", "עברית") -> Language.HEBREW
                said in setOf("english", "אנגלית") -> Language.ENGLISH
                else -> return@action failed("אני מתרגם רק לעברית או לאנגלית.", "I translate only to Hebrew or to English.")
            }
            if (to == mine) return@action failed("המסך כבר בשפה הזו.", "The screen is already in that language.")
            val done = mutableListOf<String>()
            for (line in lines) {
                // A line that is already in the wanted language stays as it is.
                if (Language.dominant(line) == to && mine != null) { done += line; continue }
                when (val result = if (mine != null) engine.translate(line, mine, to) else engine.translateFrom(line, from, to, wifiOnly = false)) {
                    is Translated.Text -> done += result.text
                    Translated.NoModel -> return@action failed("לתרגום צריך להוריד קבצי שפה פעם אחת, עם אינטרנט.", "Translation needs language files, downloaded once with internet.")
                    Translated.Failed -> return@action failed("התרגום לא הצליח.", "The translation did not work.")
                }
            }
            done.joinToString("\n").let { text -> ActionResult.Done(LocalizedText(text, text), isPrivate = true) }
        },
    )

    companion object {
        private const val MOST_TRANSLATED = 3_000
        private val ADDRESS = Regex("""[^\s@]+@[^\s@]+\.[^\s@]+""")
        const val PARKING = "חניה · Parking"
        private val SITES = mapOf(
            "ויינט" to "ynet.co.il", "ynet" to "ynet.co.il", "וואלה" to "walla.co.il", "מאקו" to "mako.co.il", "הארץ" to "haaretz.co.il", "כאן" to "kan.org.il", "גלובס" to "globes.co.il", "דה מרקר" to "themarker.com",
            "ויקיפדיה" to "he.wikipedia.org", "wikipedia" to "wikipedia.org", "גוגל" to "google.com", "יוטיוב" to "youtube.com", "youtube" to "youtube.com", "google" to "google.com", "bbc" to "bbc.com", "cnn" to "cnn.com",
        )
        private val SITE = Regex("""[\p{L}\d-]+(?:\.[\p{L}\d-]+)+(?:/[^\s]*)?""")
    }
}
