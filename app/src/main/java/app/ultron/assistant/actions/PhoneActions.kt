package app.ultron.assistant.actions

import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.messages.chatLink
import app.ultron.assistant.core.messages.ChatApp
import app.ultron.assistant.core.calls.CallKind
import app.ultron.assistant.core.calls.CallHistory
import app.ultron.assistant.core.phone.findWhatsApp
import app.ultron.assistant.core.phone.AppCall
import android.provider.ContactsContract
import android.content.ContentUris
import app.ultron.assistant.core.action.OpenGate
import app.ultron.assistant.core.action.Gate
import android.accessibilityservice.AccessibilityService
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.provider.MediaStore
import android.provider.Settings
import android.telephony.TelephonyManager
import androidx.core.net.toUri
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
import app.ultron.assistant.core.action.flag
import app.ultron.assistant.core.action.rejected
import app.ultron.assistant.core.action.failed
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.names.Relation
import app.ultron.assistant.core.phone.AppEntry
import app.ultron.assistant.core.phone.AppFinder
import app.ultron.assistant.core.phone.Contacts
import app.ultron.assistant.core.phone.Edit
import app.ultron.assistant.core.phone.EditResult
import app.ultron.assistant.core.phone.ScreenControl
import app.ultron.assistant.core.phone.asPhoneNumber
import app.ultron.assistant.core.phone.find
import app.ultron.assistant.core.phone.launch
import app.ultron.assistant.core.schedule.RingService
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.delay

internal val NotOpened = failed("הטלפון לא נתן לפתוח את זה.", "The phone did not let me open that.")

/** Apps, settings pages and Ultron's own screens. */
class AppActions @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val apps: AppFinder,
    private val navigator: Navigator,
    private val gate: Gate = OpenGate,
) : ActionGroup {
    private val appName = text("app", "שם האפליקציה", "The app's name, as the user said it")

    /** Finds the app before anything happens. Asks when several fit. */
    private suspend fun choose(arguments: Arguments): Preparation {
        val wanted = arguments.text("app")
        val found = apps.find(wanted).filterNot { gate.blocksApp(it.packageName) }
        fun values(app: AppEntry) = mapOf("app" to app.name, "package" to app.packageName)
        return when (found.size) {
            0 -> Preparation.NotUnderstood(LocalizedText("לא מצאתי אפליקציה בשם $wanted.", "I could not find an app called $wanted."))
            1 -> Preparation.Ready(values(found[0]), LocalizedText("להסיר את ${found[0].name}?", "Uninstall ${found[0].name}?"))
            else -> Preparation.Choose(LocalizedText("איזו אפליקציה?", "Which app?"), found.take(6).map { Choice(it.name, values(it)) })
        }
    }

    private fun page(id: String, vararg values: Pair<String, String>): Boolean =
        context.launch(Intent(id).apply { values.forEach { (name, value) -> putExtra(name, value) } })

    override val actions: List<UltronAction> = listOf(
        action("open_app", "פתיחת אפליקציה", "Opens any installed app", appName, unlock = true, prepare = ::choose) { chosen ->
            val name = chosen.text("app")
            val app = apps.find(name).firstOrNull { it.packageName == chosen.text("package") }
            if (app != null && context.launch(app.intent)) done("פותח את $name.", "Opening $name.") else NotOpened
        },
        action("app_info", "פרטי אפליקציה", "Opens Android's info page of an app", appName, unlock = true, prepare = ::choose) { chosen ->
            val opened = context.launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${chosen.text("package")}".toUri()))
            if (opened) done("אלה הפרטים של ${chosen.text("app")}.", "Here is the info for ${chosen.text("app")}.") else NotOpened
        },
        action(
            "app_uninstall", "הסרת אפליקציה", "Opens Android's dialog that uninstalls an app", appName,
            unlock = true, confirm = true, prepare = ::choose,
        ) { chosen ->
            val opened = context.launch(Intent(Intent.ACTION_DELETE, "package:${chosen.text("package")}".toUri()))
            if (opened) done("עכשיו צריך לאשר גם בחלון של אנדרואיד.", "Now confirm in Android's own window.") else NotOpened
        },
        action(
            "open_camera", "פתיחת המצלמה", "Opens the camera. The user takes the picture",
            text("mode", "photo או video", "photo or video", required = false),
        ) { arguments ->
            val video = arguments.textOrNull("mode") == "video"
            val opened = context.launch(Intent(if (video) MediaStore.INTENT_ACTION_VIDEO_CAMERA else MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
            if (opened) done("המצלמה פתוחה.", "The camera is open.") else NotOpened
        },
        action(
            "open_settings", "פתיחת דף בהגדרות הטלפון", "Opens a page of the phone's settings",
            text("page", "שם הדף", "One of: ${SETTINGS_PAGES.keys.joinToString()}"), unlock = true,
        ) { arguments ->
            val page = SETTINGS_PAGES[arguments.text("page")] ?: Settings.ACTION_SETTINGS
            if (page(page)) done("ההגדרות פתוחות.", "Settings are open.") else NotOpened
        },
        action(
            "open_connection", "פתיחת לוח של Wi-Fi, נתונים, מצב טיסה, Bluetooth, נקודה חמה או NFC",
            "Opens the panel where the user switches a connection. Apps cannot switch these by themselves",
            text("kind", "סוג החיבור", "One of: wifi, mobile_data, airplane, bluetooth, hotspot, nfc"), unlock = true,
        ) { arguments ->
            val opened = when (arguments.text("kind")) {
                "wifi" -> page(Settings.Panel.ACTION_WIFI)
                "mobile_data" -> page(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
                "airplane" -> page(Settings.ACTION_AIRPLANE_MODE_SETTINGS)
                "bluetooth" -> page(Settings.ACTION_BLUETOOTH_SETTINGS)
                "nfc" -> page(Settings.Panel.ACTION_NFC) || page(Settings.ACTION_NFC_SETTINGS)
                "hotspot" -> page("android.settings.TETHER_SETTINGS") || page(Settings.ACTION_WIRELESS_SETTINGS)
                else -> page(Settings.ACTION_WIRELESS_SETTINGS)
            }
            if (opened) {
                done(
                    "אנדרואיד לא נותן לאפליקציות להחליף את זה לבד. פתחתי את המקום הנכון, נשאר רק לגעת במתג.",
                    "Android does not let apps switch this by themselves. I opened the right place, just tap the switch.",
                )
            } else NotOpened
        },
        action("open_dialer", "פתיחת החייגן", "Opens the phone's dialer", unlock = true) {
            if (context.launch(Intent(Intent.ACTION_DIAL))) done("החייגן פתוח.", "The dialer is open.") else NotOpened
        },
        action(
            "open_screen", "פתיחת מסך של אולטרון", "Opens one of Ultron's own screens",
            text("screen", "שם המסך", "One of: lists, ultron_settings, chat, history"), unlock = true,
        ) { arguments ->
            navigator.open(arguments.text("screen"))
            done("בבקשה.", "Here you go.")
        },
        action("capabilities", "מה אולטרון יודע לעשות", "Shows everything Ultron can do") {
            navigator.open("capabilities")
            done(
                "אני יודע לפתוח אפליקציות, להפעיל טיימרים, שעונים מעוררים ותזכורות, לנהל רשימות, להתקשר, " +
                    "לשלוט בפנס, בעוצמת הקול ובבהירות, לזכור דברים ולשוחח. הרשימה המלאה על המסך, ואפשר לחפש בה.",
                "I can open apps, run timers, alarms and reminders, keep lists, make calls, control the flashlight, volume and " +
                    "brightness, remember things and chat. The full list is on the screen, and you can search it.",
            )
        },
    )

    private companion object {
        val SETTINGS_PAGES = mapOf(
            "main" to Settings.ACTION_SETTINGS, "display" to Settings.ACTION_DISPLAY_SETTINGS,
            "sound" to Settings.ACTION_SOUND_SETTINGS, "battery" to Intent.ACTION_POWER_USAGE_SUMMARY,
            "storage" to Settings.ACTION_INTERNAL_STORAGE_SETTINGS, "apps" to Settings.ACTION_APPLICATION_SETTINGS,
            "notifications" to Settings.ACTION_ALL_APPS_NOTIFICATION_SETTINGS, "security" to Settings.ACTION_SECURITY_SETTINGS,
            "privacy" to Settings.ACTION_PRIVACY_SETTINGS, "location" to Settings.ACTION_LOCATION_SOURCE_SETTINGS,
            "accessibility" to Settings.ACTION_ACCESSIBILITY_SETTINGS, "language" to Settings.ACTION_LOCALE_SETTINGS,
            "date" to Settings.ACTION_DATE_SETTINGS, "accounts" to Settings.ACTION_SYNC_SETTINGS,
            "wallpaper" to Intent.ACTION_SET_WALLPAPER, "update" to "android.settings.SYSTEM_UPDATE_SETTINGS",
            "about" to Settings.ACTION_DEVICE_INFO_SETTINGS, "developer" to Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS,
            "default_apps" to Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS,
        )
    }
}

/** Buttons and movements that only the accessibility service can do. */
class ScreenActions @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val screen: ScreenControl,
) : ActionGroup {
    private val needed = setOf(AppPermission.ACCESSIBILITY)
    private val Refused = failed("הטלפון לא נתן לעשות את זה כאן.", "The phone did not allow that here.")

    private fun button(id: String, hebrew: String, english: String, code: Int, said: LocalizedText, unlock: Boolean = true) =
        action(id, hebrew, english, permissions = needed, unlock = unlock) { if (screen.global(code)) ActionResult.Done(said) else Refused }

    private fun edit(id: String, hebrew: String, english: String, edit: Edit, said: LocalizedText) =
        action(id, hebrew, english, permissions = needed, unlock = true) {
            when (screen.edit(edit)) {
                EditResult.DONE -> ActionResult.Done(said)
                EditResult.NO_FIELD -> failed("קודם צריך לגעת בשדה טקסט.", "Tap a text field first.")
                EditResult.PASSWORD -> failed("זה שדה סיסמה, ואני לא נוגע בסיסמאות.", "That is a password field, and I never touch passwords.")
                EditResult.REFUSED -> failed("האפליקציה הזו לא מאפשרת את זה, או שלא מסומן טקסט.", "This app does not allow that, or no text is selected.")
            }
        }

    override val actions = listOf(
        button("go_home", "מסך הבית", "Goes to the home screen", AccessibilityService.GLOBAL_ACTION_HOME, LocalizedText("מסך הבית.", "Home.")),
        button("go_back", "חזרה אחורה", "Presses back", AccessibilityService.GLOBAL_ACTION_BACK, LocalizedText("חזרתי אחורה.", "Went back.")),
        button("recent_apps", "אפליקציות אחרונות", "Shows the recent apps", AccessibilityService.GLOBAL_ACTION_RECENTS, LocalizedText("אלה האפליקציות האחרונות.", "Here are the recent apps.")),
        action("previous_app", "מעבר לאפליקציה הקודמת", "Switches to the app used before this one", permissions = needed, unlock = true) {
            // The same as tapping the recent apps button twice.
            val opened = screen.global(AccessibilityService.GLOBAL_ACTION_RECENTS)
            delay(500)
            if (opened && screen.global(AccessibilityService.GLOBAL_ACTION_RECENTS)) done("עברתי אפליקציה.", "Switched.") else Refused
        },
        button("open_notifications", "פתיחת ההתראות", "Opens the notification panel", AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS, LocalizedText("אלה ההתראות.", "Here are your notifications.")),
        button("open_quick_settings", "פתיחת ההגדרות המהירות", "Opens the quick settings panel", AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS, LocalizedText("הלוח המהיר פתוח.", "The quick panel is open."), unlock = false),
        button("close_shade", "סגירת חלונית ההתראות", "Closes the notification panel", AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE, LocalizedText("סגרתי.", "Closed."), unlock = false),
        button("lock_phone", "נעילת הטלפון", "Locks the phone and turns the screen off", AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN, LocalizedText("נועל.", "Locking."), unlock = false),
        action("take_screenshot", "צילום מסך", "Takes a screenshot", permissions = needed, unlock = true) {
            val view = app.ultron.assistant.core.control.AndroidScreen(context, screen).glance()
            val no = view?.let { app.ultron.assistant.core.control.Safety.screen(it, context.packageName) }
            if (no == app.ultron.assistant.core.control.Block.SECRET || no == app.ultron.assistant.core.control.Block.MONEY) failed("את המסך הזה אני לא מצלם: יש בו סיסמה, כניסה או תשלום.", "I do not take a picture of this screen: it has a password, a login or a payment.")
            else if (screen.global(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT)) done("צילמתי את המסך.", "Screenshot taken.") else Refused
        },
        button("power_menu", "תפריט הכיבוי", "Opens the menu with power off and restart. The user chooses there", AccessibilityService.GLOBAL_ACTION_POWER_DIALOG, LocalizedText("פתחתי את תפריט הכיבוי. אפליקציות לא יכולות לכבות לבד.", "I opened the power menu. Apps cannot switch the phone off by themselves."), unlock = false),
        button("split_screen", "מסך מפוצל", "Starts or ends split screen", AccessibilityService.GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN, LocalizedText("החלפתי את המסך המפוצל.", "Split screen switched.")),
        action(
            "scroll", "גלילה", "Scrolls the current screen",
            text("direction", "כיוון", "One of: down, up, left, right, top, bottom"), permissions = needed, unlock = true,
        ) { arguments ->
            if (screen.scroll(arguments.text("direction"))) done("גללתי.", "Scrolled.") else failed("אין כאן לאן לגלול.", "There is nowhere to scroll here.")
        },
        edit("clipboard_copy", "העתקה", "Copies the selected text", Edit.COPY, LocalizedText("העתקתי.", "Copied.")),
        edit("clipboard_cut", "גזירה", "Cuts the selected text", Edit.CUT, LocalizedText("גזרתי.", "Cut.")),
        edit("clipboard_paste", "הדבקה", "Pastes into the open text field", Edit.PASTE, LocalizedText("הדבקתי.", "Pasted.")),
        edit("select_all", "בחירת הכול", "Selects all the text in the open field", Edit.SELECT_ALL, LocalizedText("סימנתי הכול.", "Everything is selected.")),
        action("clipboard_read", "מה בלוח ההעתקה", "Reads the clipboard to the user. The content is shown only on the phone", unlock = true) { readClipboard() },
        action("clipboard_clear", "ניקוי לוח ההעתקה", "Empties the clipboard", unlock = true, confirm = true) {
            context.getSystemService(ClipboardManager::class.java).clearPrimaryClip()
            done("הלוח ריק.", "The clipboard is empty.")
        },
    )

    private fun readClipboard(): ActionResult {
        val clip = context.getSystemService(ClipboardManager::class.java).primaryClip
        val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
        val marked = clip?.description?.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE) == true
        return when {
            text.isNullOrEmpty() -> failed(
                "לוח ההעתקה ריק, או שאנדרואיד מסתיר אותו. אפשר לקרוא אותו רק כשאולטרון פתוח על המסך.",
                "The clipboard is empty, or Android is hiding it. It can only be read while Ultron is open on the screen.",
            )
            marked || Regex("""[\d\s-]{4,10}""").matches(text) || Regex("""\S*(?=\S*\d)(?=\S*[A-Za-z])(?=\S*[^A-Za-z0-9_\s])\S{8,}""").matches(text) && "://" !in text && '@' !in text -> failed(
                "נראה שיש שם סיסמה או קוד, ואת זה אני לא מקריא.",
                "It looks like a password or a code, and I do not read those aloud.",
            )
            else -> ActionResult.Done(LocalizedText("בלוח יש: $text", "The clipboard has: $text"), isPrivate = true)
        }
    }
}

class CallActions @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val contacts: Contacts,
    private val deviceState: app.ultron.assistant.core.action.DeviceState,
    private val history: CallHistory? = null,
    private val settings: SettingsStore? = null,
) : ActionGroup {
    private suspend fun lastCall(arguments: Arguments): Preparation {
        if (settings?.current()?.phoneHistory != true) return rejected("כדי לדעת מי התקשר צריך להפעיל את היסטוריית הטלפון: הגדרות > תוספות חכמות.", "To know who called, turn on phone history: Settings > Smart extras.")
        val out = arguments.textOrNull("direction") == "out"
        val call = history?.since(0)?.firstOrNull { (it.kind == CallKind.OUT) == out } ?: return rejected("לא מצאתי שיחה כזו ברשימת השיחות של הטלפון.", "I found no such call in the phone's list.")
        if (call.number.none(Char::isDigit)) return rejected("השיחה האחרונה הייתה ממספר חסוי, אז אי אפשר לחזור אליה.", "The last call came from a hidden number, so it cannot be called back.")
        val end = call.number.filter(Char::isDigit).takeLast(9)
        val name = call.name ?: (if (deviceState.isGranted(AppPermission.CONTACTS)) contacts.all().firstOrNull { it.number.filter(Char::isDigit).takeLast(9) == end }?.name else null) ?: call.number
        return Preparation.Ready(mapOf("contact" to name, "number" to call.number), LocalizedText("להתקשר אל $name?", "Call $name?"))
    }

    /** Android's own call service works behind the lock screen, so nothing is unlocked. On the loudspeaker, because the phone is not in the hand. */
    @android.annotation.SuppressLint("MissingPermission") // The registry checked it.
    private fun callWhileLocked(number: String): Boolean {
        val outputs = context.getSystemService(android.media.AudioManager::class.java).getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)
        val aloud = outputs.none { it.type in NEAR_THE_EAR }
        return runCatching {
            context.getSystemService(android.telecom.TelecomManager::class.java).placeCall(
                android.net.Uri.fromParts("tel", number, null),
                android.os.Bundle().apply { putBoolean(android.telecom.TelecomManager.EXTRA_START_CALL_WITH_SPEAKERPHONE, aloud) },
            )
        }.isSuccess
    }

    private suspend fun choose(arguments: Arguments): Preparation {
        val wanted = arguments.text("contact")
        val loud = arguments.values["speaker"] == true
        fun values(name: String, number: String): Map<String, Any> = mapOf<String, Any>("contact" to name, "number" to number) + if (loud) mapOf("speaker" to true) else emptyMap()
        fun question(name: String) = if (loud) LocalizedText("להתקשר אל $name ברמקול?", "Call $name on the loudspeaker?") else LocalizedText("להתקשר אל $name?", "Call $name?")
        // Someone else may hold a locked phone. They can reach the people that the user knows, and no paid numbers.
        val locked = deviceState.isLocked()
        asPhoneNumber(wanted)?.let {
            return if (locked) Preparation.Rejected(LocalizedText("כשהטלפון נעול אני מתקשר רק לאנשי קשר.", "While the phone is locked I only call your contacts."))
            else Preparation.Ready(values(it, it), question(it))
        }
        if (!deviceState.isGranted(AppPermission.CONTACTS)) {
            return Preparation.Rejected(
                LocalizedText(
                    "כדי למצוא את $wanted אני צריך הרשאה לאנשי הקשר: הגדרות > הרשאות.",
                    "To find $wanted I need the contacts permission: Settings > Permissions.",
                ),
            )
        }
        val found = contacts.find(wanted)
        return when (found.size) {
            0 -> Relation.unknown(wanted)?.let { Preparation.Rejected(it) } ?: Preparation.NotUnderstood(LocalizedText("לא מצאתי את $wanted באנשי הקשר.", "I could not find $wanted in your contacts."))
            1 -> found[0].let { Preparation.Ready(values(it.name, it.number), question(it.name)) }
            else -> Preparation.Choose(
                LocalizedText("למי להתקשר?", "Who should I call?"),
                found.take(6).map { Choice(if (locked) "${it.name} · ${it.type}" else "${it.name} · ${it.type} · ${it.number}", values(it.name, it.number)) },
            )
        }
    }

    private suspend fun chooseWhatsApp(arguments: Arguments): Preparation {
        val wanted = arguments.text("contact"); val video = arguments.values["video"] == true
        fun values(one: AppCall) = mapOf<String, Any>("contact" to one.name, "row" to one.row, "type" to one.type, "app" to one.app, "phone" to one.number)
        fun question(name: String) = if (video) LocalizedText("להתחיל שיחת וידאו עם $name בוואטסאפ?", "Video call $name on WhatsApp?") else LocalizedText("להתקשר אל $name בוואטסאפ?", "Call $name on WhatsApp?")
        val found = contacts.findWhatsApp(wanted, video)
        return when {
            found.size == 1 -> Preparation.Ready(values(found[0]), question(found[0].name))
            found.isNotEmpty() -> Preparation.Choose(LocalizedText("למי להתקשר בוואטסאפ?", "Who should I call on WhatsApp?"), found.take(6).map { Choice("${it.name} · ${it.number}", values(it)) })
            contacts.whatsApp(video).isEmpty() -> rejected("וואטסאפ לא שמר אנשים באנשי הקשר של הטלפון. צריך שהוא יהיה מותקן, עם הרשאה לאנשי הקשר.", "WhatsApp has not saved anyone in the phone's contacts. It must be installed, with permission for the contacts.")
            else -> Relation.unknown(wanted)?.let { Preparation.Rejected(it) }
                ?: rejected("לא מצאתי את $wanted בין אנשי הקשר שיש להם וואטסאפ. אפשר לומר \"תתקשר ל$wanted\" לשיחה רגילה.", "I could not find $wanted among your contacts with WhatsApp. You can say \"call $wanted\" for a normal call.")
        }
    }

    override val actions = listOf(
        action(
            "call_contact", "שיחת טלפון", "Calls a contact or a phone number", text("contact", "שם או מספר", "A contact's name, or a number"),
            flag("speaker", "ברמקול", "True to start the call on the loudspeaker", required = false),
            permissions = setOf(AppPermission.PHONE), unlock = true, confirm = true, prepare = ::choose,
        ) { chosen ->
            val number = chosen.text("number")
            if (!deviceState.isLocked()) return@action dial(context, chosen.text("contact"), number, chosen.values["speaker"] == true)
            val emergency = runCatching { context.getSystemService(TelephonyManager::class.java).isEmergencyNumber(number) }.getOrDefault(false)
            when {
                emergency -> failed("למספרי חירום לוחצים על \"חירום\" במסך הנעילה.", "For emergency numbers, press Emergency on the lock screen.")
                !callWhileLocked(number) -> NotOpened
                else -> done("מתקשר אל ${chosen.text("contact")}.", "Calling ${chosen.text("contact")}.")
            }
        },
        action(
            "call_whatsapp", "שיחת וואטסאפ", "Calls a contact through WhatsApp, with voice or video", text("contact", "שם", "A contact's name"),
            flag("video", "וידאו", "True for a video call", required = false),
            permissions = setOf(AppPermission.CONTACTS, AppPermission.PHONE), unlock = true, internet = true, confirm = true, prepare = ::chooseWhatsApp,
        ) { chosen ->
            val row = ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, (chosen.values.getValue("row") as Number).toLong())
            val started = context.launch(Intent(Intent.ACTION_VIEW).setDataAndType(row, chosen.text("type")).setPackage(chosen.text("app")))
            val name = chosen.text("contact")
            if (started) done("מתקשר אל $name בוואטסאפ.", "Calling $name on WhatsApp.")
            else failed("וואטסאפ לא קיבל את הבקשה, אז לא התקשרתי. אפשר לומר \"תתקשר ל$name\" לשיחה רגילה.", "WhatsApp did not accept this, so I did not call. You can say \"call $name\" for a normal call.")
        },
        action(
            "call_back", "חיוג לשיחה האחרונה", "Calls back the last person who called, or calls the last dialed number again",
            text("direction", "לאן", "in for the last person who called, out for the last number the user dialed", required = false),
            permissions = setOf(AppPermission.PHONE, AppPermission.CALL_LOG), unlock = true, confirm = true, prepare = ::lastCall,
        ) {
            // Who called is private, so the AI does not hear the name.
            dial(context, it.text("contact"), it.text("number")).let { done -> if (done is ActionResult.Done) done.copy(isPrivate = true) else done }
        },
        action(
            "whatsapp_chat", "פתיחת צ'אט בוואטסאפ", "Opens the WhatsApp chat with a contact. Sends nothing", text("contact", "שם", "A contact's name"),
            permissions = setOf(AppPermission.CONTACTS), unlock = true, prepare = { arguments ->
                when (val found = chooseWhatsApp(arguments)) { is Preparation.Choose -> found.copy(question = LocalizedText("איזה צ'אט לפתוח?", "Which chat should I open?")); else -> found }
            },
        ) {
            val name = it.text("contact")
            if (context.launch(chatLink(ChatApp.WHATSAPP, it.text("phone"), null).setPackage(it.text("app")))) done("זה הצ'אט עם $name.", "Here is the chat with $name.") else NotOpened
        },
        action("find_phone", "איפה הטלפון", "Rings loudly, vibrates and flashes until stopped, so the user can find the phone") {
            RingService.find(context)
            done("אני כאן! אומרים \"עצור\" או נוגעים בעצירה כדי להפסיק.", "I am here! Say \"stop\" or tap Stop to end this.")
        },
    )
}

/** Starts a call. Android gives emergency numbers only to the user's own finger. */
internal fun dial(context: Context, name: String, number: String, speaker: Boolean = false): ActionResult {
    val emergency = runCatching { context.getSystemService(TelephonyManager::class.java).isEmergencyNumber(number) }.getOrDefault(false)
    val intent = Intent(if (emergency) Intent.ACTION_DIAL else Intent.ACTION_CALL, android.net.Uri.fromParts("tel", number, null))
    if (speaker) intent.putExtra(android.telecom.TelecomManager.EXTRA_START_CALL_WITH_SPEAKERPHONE, true)
    return when {
        !context.launch(intent) -> NotOpened
        emergency -> done(
            "אנדרואיד לא נותן לאפליקציות לחייג למספרי חירום. המספר על המסך, צריך ללחוץ על כפתור החיוג.",
            "Android does not let apps call emergency numbers. The number is on the screen, press the call button.",
        )
        else -> done("מתקשר אל $name.", "Calling $name.")
    }
}

private val NEAR_THE_EAR = setOf(
    android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO, android.media.AudioDeviceInfo.TYPE_BLE_HEADSET,
    android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET, android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES, android.media.AudioDeviceInfo.TYPE_USB_HEADSET,
)
