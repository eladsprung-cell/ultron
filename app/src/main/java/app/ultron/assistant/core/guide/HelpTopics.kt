package app.ultron.assistant.core.guide

import android.content.Context
import android.content.res.Configuration
import app.ultron.assistant.R
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.settings.UltronSettings
import app.ultron.assistant.ui.nav.SettingsRoute
import java.util.Locale

/** One thing people ask about. [texts] are the app's own help texts, so the answer is always about this version. */
internal class HelpTopic(val words: String, val texts: List<Int>, val route: String, val needs: AppPermission? = null, val extra: LocalizedText? = null, val on: ((UltronSettings) -> Boolean)? = null)

internal object HelpTopics {
    private fun t(hebrew: String, english: String) = LocalizedText(hebrew, english)
    private const val EXTRAS = SettingsRoute.EXTRAS

    val ALL = listOf(
        HelpTopic("tv|television|טלוויזיה|טלוויזיות|טלויזיה", emptyList(), "smart_hub/connect", AppPermission.LOCAL_NETWORK, t("טלוויזיות של סמסונג, LG ו-Google TV מתחברות מהבית: הטלפון והטלוויזיה באותה רשת Wi-Fi, הטלוויזיה דולקת, ובעמוד החיבור בוחרים אותה ומאשרים על המסך שלה. מוגבל: טלוויזיות אחרות דרך Home Assistant בלבד.", "Samsung, LG and Google TV sets connect at home: the phone and the TV are on the same Wi-Fi, the TV is on, and on the connect page you choose it and accept on its screen. Limited: other TVs only through Home Assistant.")),
        HelpTopic("light|lights|lamp|smart|device|devices|switcher|shelly|assistant|אור|אורות|מנורה|מכשיר|מכשירים|דוד|תריס|חכם", emptyList(), "smart_hub/connect", AppPermission.LOCAL_NETWORK, t("בעמוד החיבור בוחרים את סוג המכשיר. Home Assistant, Switcher, Shelly ו-WLED מובנים. מוגבל: כל מותג אחר דרך Home Assistant או האפליקציה שלו.", "On the connect page, choose the kind of device. Home Assistant, Switcher, Shelly and WLED are built in. Limited: any other brand goes through Home Assistant or its own app.")),
        HelpTopic("photo|photos|picture|pictures|image|images|תמונה|תמונות|צילום", listOf(R.string.extras_look_note, R.string.events_note), EXTRAS, on = { it.askPictures }),
        HelpTopic("notification|notifications|alert|alerts|התראה|התראות", listOf(R.string.settings_alerts_hint, R.string.quiet_note), SettingsRoute.ALERTS, AppPermission.NOTIFICATION_ACCESS),
        HelpTopic("message|messages|whatsapp|telegram|הודעה|הודעות|וואטסאפ|ווצאפ|טלגרם", listOf(R.string.settings_alerts_hint, R.string.replies_note), SettingsRoute.ALERTS, AppPermission.NOTIFICATION_ACCESS),
        HelpTopic("group|groups|קבוצה|קבוצות", listOf(R.string.extras_groups_note), EXTRAS, AppPermission.NOTIFICATION_ACCESS, on = { it.groupCatchUp }),
        HelpTopic("wake|hey|word|מילת|ההפעלה|היי", listOf(R.string.settings_wake_hint), SettingsRoute.WAKE, AppPermission.MICROPHONE),
        HelpTopic("voice|voices|speed|קול|קולות|מהירות", listOf(R.string.settings_voice_hint), SettingsRoute.VOICE),
        HelpTopic("personality|character|אישיות|אופי", listOf(R.string.personality_note), SettingsRoute.PERSONALITY),
        HelpTopic("dictation|dictate|write|הכתבה|להכתיב|לכתוב", listOf(R.string.settings_dictation_hint, R.string.fix_note), SettingsRoute.DICTATION, AppPermission.ACCESSIBILITY),
        HelpTopic("lock|locked|widget|widgets|נעילה|נעול|וידגט|וידגטים|ווידג'ט", listOf(R.string.settings_lock_hint), SettingsRoute.LOCK),
        HelpTopic("offline|internet|אינטרנט|אופליין", listOf(R.string.settings_offline_hint), SettingsRoute.OFFLINE),
        HelpTopic("gemini|key|brain|מפתח|מוח", listOf(R.string.settings_brain_off), SettingsRoute.BRAIN),
        HelpTopic("memory|memories|remember|זיכרון|זכרונות|לזכור", listOf(R.string.settings_memory_hint), SettingsRoute.MEMORY),
        HelpTopic("privacy|private|data|פרטיות|פרטי|מידע", listOf(R.string.settings_privacy_hint), SettingsRoute.PRIVACY),
        HelpTopic("permission|permissions|הרשאה|הרשאות", listOf(R.string.settings_permissions_hint), SettingsRoute.PERMISSIONS),
        HelpTopic("update|updates|version|עדכון|עדכונים|גרסה|לעדכן", listOf(R.string.settings_guide_hint), SettingsRoute.UPDATES),
        HelpTopic("app|apps|screen|tap|אפליקציה|אפליקציות|מסך|ללחוץ", listOf(R.string.settings_control_hint), SettingsRoute.CONTROL, AppPermission.ACCESSIBILITY),
        HelpTopic("teach|task|tasks|ללמד|מלמדים|משימה|משימות", listOf(R.string.extras_teach_note), EXTRAS, AppPermission.ACCESSIBILITY, on = { it.teachTasks }),
        HelpTopic("shortcut|shortcuts|phrase|קיצור|קיצורים|ביטוי", listOf(R.string.phrases_note), EXTRAS, on = { it.phrases }),
        HelpTopic("rule|rules|automatic|כלל|כללים|אוטומטי", listOf(R.string.rules_note), EXTRAS, on = { it.ifThen }),
        HelpTopic("delay|later command|scheduled command|השהיה|פקודה לאחר כך|מתוזמן", listOf(R.string.later_note), SettingsRoute.EXTRAS) { it.laterOn },
        HelpTopic("dashboard|hud|לוח מחוונים|מחוונים", listOf(R.string.hud_note), SettingsRoute.EXTRAS) { it.hudOn },
        HelpTopic("bored|free time|משעמם|זמן פנוי", listOf(R.string.bored_note), SettingsRoute.EXTRAS) { it.boredOn },
        HelpTopic("gift|present|מתנה|מתנות", listOf(R.string.gifts_note), SettingsRoute.EXTRAS) { it.giftsOn },
        HelpTopic("ringtone|notification sound|צלצול|רינגטון|צליל התראות", listOf(R.string.tones_note), SettingsRoute.EXTRAS) { it.tonesOn },
        HelpTopic("routine|routines|שגרה|שגרות", listOf(R.string.routines_how), SettingsRoute.ROUTINES),
        HelpTopic("calendar|meeting|meetings|יומן|פגישה|פגישות", listOf(R.string.dayplan_note, R.string.hush_note), EXTRAS, AppPermission.CALENDAR),
        HelpTopic("contact|contacts|איש|אנשי", listOf(R.string.contacts_note), EXTRAS, AppPermission.CONTACTS, on = { it.saveContacts }),
        HelpTopic("call|calls|caller|שיחה|שיחות|מתקשר", listOf(R.string.incall_note, R.string.callnote_note), EXTRAS, AppPermission.PHONE, on = { it.callControls }),
        HelpTopic("drive|driving|car|נהיגה|רכב|אוטו", listOf(R.string.driving_note, R.string.driving_never), "drive_settings"),
        HelpTopic("shabbat|sabbath|holiday|שבת|חג|חגים", listOf(R.string.shabbat_mode_note), EXTRAS, on = { it.shabbatMode }),
        HelpTopic("bus|train|transit|אוטובוס|אוטובוסים|רכבת", listOf(R.string.extras_transit_note), EXTRAS, on = { it.transit }),
        HelpTopic("friend|friends|חבר|חברים", listOf(R.string.friends_on_note), EXTRAS, on = { it.friends }),
        HelpTopic("kid|kids|child|children|profile|profiles|ילד|ילדים|פרופיל|פרופילים", listOf(R.string.kids_how), SettingsRoute.PROFILES),
        HelpTopic("backup|גיבוי|לגבות", listOf(R.string.backup_hint), SettingsRoute.BACKUP),
        HelpTopic("core|look|color|colors|theme|ליבה|מראה|צבע|צבעים|עיצוב", listOf(R.string.looks_hint), "looks"),
        HelpTopic("float|floating|צפה|מרחפת", listOf(R.string.float_note), EXTRAS, AppPermission.ACCESSIBILITY, on = { it.floatingCore }),
        HelpTopic("charge|charging|standby|טעינה|בטעינה|המתנה", listOf(R.string.standby_note, R.string.charge_note), EXTRAS, on = { it.standby }),
        HelpTopic("habit|habits|הרגל|הרגלים", listOf(R.string.practice_note), EXTRAS, on = { it.practicesOn }),
        HelpTopic("countdown|countdowns|ספירה|ספירות", listOf(R.string.count_note), EXTRAS, on = { it.countdownsOn }),
        HelpTopic("date|dates|birthday|birthdays|anniversary|תאריך|תאריכים|הולדת|נישואים|נישואין", listOf(R.string.dates_note), "dates", on = { it.datesOn }),
        HelpTopic("shake|flip|gesture|gestures|לנער|ניעור|להפוך|מחווה|מחוות", listOf(R.string.shake_note, R.string.flip_note), EXTRAS, on = { it.shakeTalk || it.flipQuiet }),
        HelpTopic("vibration|vibrations|vibrate|רטט|רטיטה|רטיטות", listOf(R.string.haptics_note), EXTRAS, on = { it.hapticsOn }),
        HelpTopic("translate|translation|תרגום|לתרגם", listOf(R.string.translate_hint), SettingsRoute.TRANSLATE),
        HelpTopic("sound|sounds|צליל|צלילים", listOf(R.string.sounds_note), EXTRAS, on = { it.sounds }),
        HelpTopic("bluetooth|earbuds|headphones|בלוטות'|בלוטוס|בלוטות|אוזניות", listOf(R.string.blue_note), EXTRAS, AppPermission.BLUETOOTH, on = { it.bluetoothVoice }),
        HelpTopic("telegram|whatsapp|sms|טלגרם|וואטסאפ", listOf(R.string.usual_note), EXTRAS, on = { it.usualAppOn }),
        HelpTopic("promise|promised|הבטחה|הבטחתי", listOf(R.string.promises_note), EXTRAS, on = { it.promisesOn }),
        HelpTopic("snippet|snippets|email|address|קטע|קטעים|מייל|כתובת", listOf(R.string.snippets_note), "snippets", on = { it.snippetsOn }),
        HelpTopic("sticker|stickers|מדבקה|מדבקות", listOf(R.string.stickers_note), "stickers", on = { it.stickersOn }),
        HelpTopic("find|word|page|מילה|דף", listOf(R.string.pagefind_note), EXTRAS, AppPermission.ACCESSIBILITY, on = { it.findOnPage }),
        HelpTopic("mirror|mirroring|tv|television|שיקוף|טלוויזיה", listOf(R.string.mirror_note), EXTRAS, on = { it.mirrorOn }),
        HelpTopic("robot|robotic|voice|expression|רובוט|רובוטי|קול|הבעה", listOf(R.string.human_note), SettingsRoute.VOICE, on = { it.humanRobot }),
        HelpTopic("note|notes|keep|samsung notes|פתק|פתקים", listOf(R.string.outnotes_note), EXTRAS, on = { it.outsideNotes }),
        HelpTopic("podcast|episode|פודקאסט|פודקאסטים|פרק", listOf(R.string.podcasts_note), EXTRAS, AppPermission.NOTIFICATION_ACCESS, on = { it.podcastsOn }),
        HelpTopic("sleep|quiet hours|שינה|ישן|ישנה", listOf(R.string.sleeplearn_note), "sleep_times", AppPermission.USAGE, on = { it.sleepLearn }),
        HelpTopic("hum|humming|song|לזמזם|זמזום|שיר", listOf(R.string.hum_note), EXTRAS, on = { it.humOn }),
        HelpTopic("font|letters|גופן|אותיות", listOf(R.string.scifont_note), EXTRAS, on = { it.sciFont }),
        HelpTopic("learn my contacts|contacts|names|אנשי קשר|שמות", listOf(R.string.people_what), "learn_people", AppPermission.CONTACTS),
        HelpTopic("sparks|ניצוצות", listOf(R.string.sparks_note), EXTRAS, on = { it.touchSparks }),
        HelpTopic("data|gigabytes|internet usage|גלישה|נתונים", listOf(R.string.datause_note), "data_use", AppPermission.USAGE, on = { it.dataOn }),
        HelpTopic("translate|translation|language|תרגום|לתרגם|שפה", listOf(R.string.translatein_note), "translate_from", AppPermission.NOTIFICATION_ACCESS, on = { it.translateIn }),
        HelpTopic("notification|notifications|pop up|התראה|התראות", listOf(R.string.popups_note), EXTRAS, on = { it.popupLook }),
        HelpTopic("call|number|מספר|להתקשר", listOf(R.string.screencall_note), EXTRAS, AppPermission.PHONE, on = { it.screenCall }),
        HelpTopic("mute|unmute|chat|group|להשתיק|השתקה|קבוצה", listOf(R.string.mutes_note), EXTRAS, AppPermission.NOTIFICATION_ACCESS, on = { it.mutesOn }),
        HelpTopic("meeting|alarm|wake|פגישה|שעון מעורר", listOf(R.string.meetalarm_note), EXTRAS, AppPermission.CALENDAR, on = { it.meetingAlarm }),
        HelpTopic("saved answer|answers|תשובה|תשובות", listOf(R.string.keptanswers_note), EXTRAS, on = { it.keepAnswers }),
        HelpTopic("story|stories|kids|סיפור|ילדים", listOf(R.string.kidstories_note), EXTRAS, on = { it.kidStories }),
        HelpTopic("calendar|clash|event|יומן|התנגשות|אירוע", listOf(R.string.clash_note), EXTRAS, AppPermission.CALENDAR, on = { it.clashWarn }),
        HelpTopic("card|cards|כרטיס|כרטיסים", listOf(R.string.cards_note), EXTRAS, on = { it.answerCards }),
        HelpTopic("schedule|scheduled|message|later|מתוזמנת|הודעה|תזמון", listOf(R.string.sendlater_note), EXTRAS, on = { it.sendLater }),
        HelpTopic("download|downloads|file|הורדה|הורדות|קובץ", listOf(R.string.lastdownload_note), EXTRAS, on = { it.lastDownload }),
        HelpTopic("whose|number|של מי|מספר", listOf(R.string.whosenumber_note), EXTRAS, AppPermission.CONTACTS, on = { it.whoseNumber }),
        HelpTopic("watch|smartwatch|wrist|שעון חכם|השעון|לשעון|מהשעון", listOf(R.string.watch_note), EXTRAS, on = { it.watchOn }),
        HelpTopic("big|large|text|letters|גדול|אותיות|טקסט", listOf(R.string.bigtext_note), EXTRAS, on = { it.bigText }),
        HelpTopic("location|place|places|מיקום|מקום|מקומות", listOf(R.string.myplace_note), EXTRAS, AppPermission.LOCATION, on = { it.sendPlace }),
        HelpTopic("qr|barcode|ברקוד", listOf(R.string.qr_note), EXTRAS, on = { it.qrCodes }),
        HelpTopic("game|games|משחק|משחקים", listOf(R.string.extras_games_note), EXTRAS, on = { it.games }),
        HelpTopic("name|שם|כינוי", listOf(R.string.callname_note), EXTRAS, on = { it.callNames }),
    )
    private val byWord: List<Pair<HelpTopic, Set<String>>> = ALL.map { it to it.words.split('|').toSet() }

    /** The topic of a question, or null. A question about the world, such as how to boil an egg, has none. */
    fun find(said: String): HelpTopic? {
        val here = said.lowercase().split(Regex("[^\\p{L}\\p{N}']+")).filter { it.isNotEmpty() }
        val whole = here.joinToString(" ")
        // "בטלוויזיה" and "מהתמונות".
        val words = here + here.flatMap { word -> (1..2).mapNotNull { drop -> word.drop(drop).takeIf { word.length > drop + 2 && word.take(drop).all { it in "הבלמושכ" } } } }
        return byWord.map { (topic, known) -> topic to words.toSet().count { it in known } + known.count { ' ' in it && it in whole } }.filter { it.second > 0 }.maxByOrNull { it.second }?.first
    }

    fun text(context: Context, id: Int): LocalizedText {
        fun say(tag: String) = context.createConfigurationContext(Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) }).getString(id)
        return LocalizedText(say("he"), say("en"))
    }
}
