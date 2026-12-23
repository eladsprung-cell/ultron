package app.ultron.assistant.actions

import app.ultron.assistant.core.Navigator
import app.ultron.assistant.core.action.ActionGroup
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
import app.ultron.assistant.core.action.number
import app.ultron.assistant.core.action.rejected
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.files.FileFinder
import app.ultron.assistant.core.files.FileKind
import app.ultron.assistant.core.files.FileSender
import app.ultron.assistant.core.files.FileSent
import app.ultron.assistant.core.files.FileShelf
import app.ultron.assistant.core.files.FileWish
import app.ultron.assistant.core.files.FoundFile
import app.ultron.assistant.core.files.about
import app.ultron.assistant.core.messages.Alerts
import app.ultron.assistant.core.messages.ChatApp
import app.ultron.assistant.core.messages.MessageSender
import app.ultron.assistant.core.messages.Recipient
import app.ultron.assistant.core.messages.findRecipients
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.phone.CameraVoice
import app.ultron.assistant.core.phone.Contacts
import app.ultron.assistant.core.schedule.Scheduler
import app.ultron.assistant.core.settings.SettingsStore
import java.time.LocalDate
import java.time.LocalDateTime
import javax.inject.Inject

/** The camera by voice, photos and files by voice, and the user's birthday. */
class MediaActions @Inject constructor(
    private val camera: CameraVoice, private val finder: FileFinder, private val shelf: FileShelf, private val files: FileSender, private val sender: MessageSender, private val contacts: Contacts, private val alerts: Alerts,
    private val settings: SettingsStore, private val device: DeviceState, private val scheduler: Scheduler, private val navigator: Navigator,
) : ActionGroup {
    private val kind = text("kind", "איזה סוג", "photo, video, screenshot, pdf or file")
    private val which = text("which", "איזה", "When it is from, or words of its name, such as: yesterday, invoice. Leave out for the newest", required = false)

    override val actions: List<UltronAction> = listOf(
        action(
            "camera_shoot", "צילום בקול", "Opens the phone's camera, counts down aloud and takes a photo or a selfie, or starts a video", text("mode", "photo או video", "photo or video"),
            text("side", "front או back", "front for a selfie", required = false), number("seconds", "ספירה לאחור", "Seconds to count down", required = false), unlock = true,
        ) { chosen ->
            val video = chosen.text("mode") == "video"
            if (!settings.current().cameraVoice || !camera.ready) {
                if (!camera.onlyOpen(video, chosen.textOrNull("side") == "front")) return@action failed("לא מצאתי אפליקציית מצלמה.", "I found no camera app.")
                return@action if (settings.current().cameraVoice) done("המצלמה פתוחה. כדי שאלחץ בעצמי צריך את שירות הנגישות.", "The camera is open. For me to press the button, I need the accessibility service.")
                else done("המצלמה פתוחה.", "The camera is open.")
            }
            val seconds = (chosen.numberOrNull("seconds") ?: if (video) 0.0 else 3.0).toInt().coerceIn(0, 30)
            camera.shoot(video, chosen.textOrNull("side") == "front", seconds)
            if (video) done("מתחיל לצלם.", "Starting the video.") else done("מוכנים?", "Ready?")
        },
        action("camera_stop", "סיום צילום הסרטון", "Stops the video that the camera is recording", permissions = setOf(AppPermission.ACCESSIBILITY), unlock = true) {
            if (camera.cancel()) done("עצרתי.", "Stopped.") else if (camera.stopVideo()) done("הסרטון נשמר בגלריה.", "The video is saved in your gallery.") else failed("לא מצאתי צילום שאפשר לעצור.", "I found no recording to stop.")
        },
        action("file_find", "חיפוש תמונות וקבצים", "Finds photos, videos, screenshots, PDFs or files on the phone and shows them. Nothing leaves the phone", kind, which, unlock = true, prepare = { ready(it) ?: Preparation.Ready(it.values) }) { chosen ->
            val kind = kindOf(chosen.text("kind")); val found = finder.find(FileWish.read(kind, chosen.textOrNull("which").orEmpty(), scheduler.localNow()))
            shelf.found.value = kind to found
            if (found.isEmpty()) return@action ActionResult.Done(LocalizedText("לא מצאתי.${only(kind).hebrew}", "I found nothing.${only(kind).english}"))
            navigator.open("files")
            done("מצאתי ${found.size}. הנה.", "Found ${found.size}. Here.")
        },
        action(
            "file_send", "שליחת תמונה או קובץ", "Sends one photo, video, screenshot or file to a person. The user sees the file, the person and the app first", kind, which, text("contact", "למי", "A contact's name. Leave out when the user wants to choose, or sends it to themselves", required = false),
            text("app", "באיזו אפליקציה", "One of: whatsapp, sms, telegram. WhatsApp when left out", required = false), unlock = true, confirm = true, prepare = ::prepare,
        ) { chosen ->
            val file = FoundFile(chosen.text("uri"), chosen.text("name"), chosen.text("type"), 0)
            val app = chosen.textOrNull("app")?.let(ChatApp::valueOf)
            val to = chosen.textOrNull("contact")?.let { Recipient(it, chosen.textOrNull("number")) }
            when (files.send(file, app, to)) {
                FileSent.SENT -> done("שלחתי ל-${to!!.name}.", "Sent to ${to.name}.")
                FileSent.WAITING -> if (to == null) done("אפשר לבחור למי.", "Choose who gets it.") else done("הקובץ מוכן שם. לוודא שזה ${to.name} וללחוץ על שליחה, אני לא לחצתי.", "The file is ready there. Check that it is ${to.name} and press Send. I did not press it.")
                FileSent.NOT_POSSIBLE -> failed("האפליקציה לא קיבלה את הקובץ. לא נשלח דבר.", "The app did not take the file. Nothing was sent.")
            }
        },
        action("birthday_set", "יום ההולדת שלי", "Keeps the user's birthday on the phone, for a small celebration", text("day", "התאריך", "The day and month, as yyyy-MM-dd"), prepare = { arguments ->
            if (day(arguments.text("day")) == null) Preparation.NotUnderstood(LocalizedText("איזה תאריך?", "Which date?")) else Preparation.Ready(arguments.values)
        }) { chosen ->
            val day = day(chosen.text("day"))!!
            settings.update { it.copy(birthday = "%02d-%02d".format(java.util.Locale.ROOT, day.monthValue, day.dayOfMonth)) }
            if (settings.current().celebrations) done("אזכור: ${day.dayOfMonth}.${day.monthValue}.", "I will remember: ${day.dayOfMonth}.${day.monthValue}.")
            else done("אזכור: ${day.dayOfMonth}.${day.monthValue}. כדי שגם נחגוג: הגדרות > תוספות חכמות.", "I will remember: ${day.dayOfMonth}.${day.monthValue}. To celebrate it: Settings > Smart extras.")
        },
        action("birthday_forget", "שכחת יום ההולדת", "Forgets the user's birthday") { settings.update { it.copy(birthday = null) }; done("שכחתי.", "Forgotten.") },
    )

    private fun day(text: String): LocalDate? = runCatching { LocalDate.parse(text.take(10)) }.getOrNull()
    private fun kindOf(text: String) = when (text.lowercase()) { "photo", "picture", "image" -> FileKind.PHOTO; "video" -> FileKind.VIDEO; "screenshot" -> FileKind.SCREENSHOT; "pdf" -> FileKind.PDF; else -> FileKind.FILE }
    private fun document(kind: FileKind) = kind == FileKind.PDF || kind == FileKind.FILE
    private fun only(kind: FileKind) = if (document(kind)) LocalizedText(" חיפשתי רק בתיקיות שבחרת.", " I looked only in the folders you picked.") else LocalizedText("", "")

    /** What is missing before anything can be searched, or null. */
    private suspend fun ready(arguments: Arguments): Preparation? = when {
        !settings.current().filesVoice -> rejected("חיפוש קבצים בקול כבוי. מפעילים אותו בהגדרות > תוספות חכמות.", "Files by voice is off. Turn it on in Settings > Smart extras.")
        document(kindOf(arguments.text("kind"))) -> if (finder.folders().isEmpty()) rejected("כדי לחפש מסמכים צריך לבחור תיקייה: הגדרות > תוספות חכמות > התיקיות שלי.", "To look for documents, pick a folder first: Settings > Smart extras > My folders.") else null
        !device.isGranted(AppPermission.PHOTOS) -> rejected("כדי לחפש תמונות צריך הרשאה: הגדרות > הרשאות.", "To look for photos I need a permission: Settings > Permissions.")
        else -> null
    }

    private suspend fun prepare(arguments: Arguments): Preparation {
        ready(arguments)?.let { return it }
        val kind = kindOf(arguments.text("kind"))
        val found = finder.find(FileWish.read(kind, arguments.textOrNull("which").orEmpty(), scheduler.localNow()), most = 6)
        val file = found.firstOrNull() ?: return rejected("לא מצאתי קובץ כזה.${only(kind).hebrew}", "I found no such file.${only(kind).english}")
        val what = file.about(kind)
        fun values(app: ChatApp?, to: Recipient?) = buildMap { put("uri", file.uri); put("name", file.name); put("type", file.type); app?.let { put("app", it.name) }; to?.let { put("contact", it.name); it.number?.let { number -> put("number", number) } } }
        val wanted = arguments.textOrNull("contact")?.takeIf { it.lowercase() !in ME }
            ?: return Preparation.Ready(values(null, null), LocalizedText("לפתוח את חלון השיתוף עם ${what.hebrew}? שם בוחרים למי.", "Open the share window with the ${what.english}? You choose there who gets it."))
        val app = arguments.textOrNull("app").let { if (it == null) if (sender.installed(ChatApp.WHATSAPP)) ChatApp.WHATSAPP else ChatApp.SMS else ChatApp.named(it) ?: return Preparation.NotUnderstood(LocalizedText("אני שולח בוואטסאפ, SMS או טלגרם.", "I can send with WhatsApp, SMS or Telegram.")) }
        if (!sender.installed(app)) return rejected("${app.hebrew} לא מותקן בטלפון.", "${app.english} is not on this phone.")
        val mayRead = device.isGranted(AppPermission.CONTACTS)
        val people = findRecipients(wanted, contacts, mayRead, alerts.now.value.filter { it.app in app.packages }).filter { it.number != null }.take(6)
        fun question(name: String) = LocalizedText("לשלוח ל-$name ב-${app.hebrew} את ${what.hebrew}?", "Send $name the ${what.english} with ${app.english}?")
        return when {
            people.isEmpty() && !mayRead -> rejected("כדי למצוא את $wanted אני צריך הרשאה לאנשי הקשר: הגדרות > הרשאות.", "To find $wanted I need the contacts permission: Settings > Permissions.")
            people.isEmpty() -> Preparation.NotUnderstood(LocalizedText("לא מצאתי את $wanted באנשי הקשר.", "I could not find $wanted in your contacts."))
            people.size == 1 -> Preparation.Ready(values(app, people[0]), question("${people[0].name} (${people[0].number})"))
            else -> Preparation.Choose(question(wanted), people.map { Choice("${it.name} · ${it.number}", values(app, it), question("${it.name} (${it.number})")) })
        }
    }

    private companion object { val ME = setOf("me", "myself", "my self", "עצמי", "לעצמי", "אליי", "אלי") }
}
