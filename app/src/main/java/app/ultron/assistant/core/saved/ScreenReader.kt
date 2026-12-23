package app.ultron.assistant.core.saved

import app.ultron.assistant.core.brain.Secrets
import app.ultron.assistant.core.control.Block
import app.ultron.assistant.core.control.Safety
import app.ultron.assistant.core.control.ScreenView
import app.ultron.assistant.core.memory.MemoryRepository
import app.ultron.assistant.core.messages.MessageFilter

sealed interface ScreenFacts {
    data class Found(val item: SavedItem) : ScreenFacts
    data class Refused(val why: Block) : ScreenFacts
    /** The app shows nothing that Android can read. */
    data object Unreadable : ScreenFacts
}

/** Picks what matters out of the text on a screen, with rules on the phone. The text is only data. */
object ScreenReader {
    private const val MOST_TEXT = 3_000
    private val LINK = Regex("""(?:https?://|www\.)[^\s"'<>]+|(?<![\w@.])(?:[a-z0-9-]{1,60}\.){1,5}(?:com|co\.il|org\.il|gov\.il|org|net|io|app|info|shop|me|tv)(?:/[^\s"'<>]*)?(?![\w@])""", RegexOption.IGNORE_CASE)
    private val PHONE = Regex("""(?<![\d.,/])(?:\+\d{1,3}[ -]?\(?\d{1,3}\)?|0\d{1,2}|1[ -]?[78]00)[ -]?\d{3}[ -]?\d{3,4}(?![\d/])""")
    private val PRICE = Regex("""[₪$€£]\s?\d[\d,]*(?:\.\d{1,2})?|(?<![\d.,])\d[\d,]*(?:\.\d{1,2})?\s?(?:₪|€|£|\$|ש["״']?ח(?![א-ת])|(?:NIS|ILS|USD|EUR)\b)""")
    private val ADDRESS_EN = Regex("""\b\d{1,5} (?:[A-Z][\w'.-]* ){1,3}(?:Street|St|Avenue|Ave|Road|Rd|Boulevard|Blvd|Lane|Ln|Drive|Dr|Square|Sq|Way|Place|Pl)\b\.?(?:, ?[A-Z][\w .'-]{1,30})?""")
    private val ADDRESS_HE = Regex("""(?:רחוב|רח['׳]|שדרות|שד['׳]|דרך|כיכר|סמטת)\s[א-ת"'׳״ -]{2,30}?\s?\d{1,3}(?!\d)(?:, ?[א-ת][א-ת "'׳״-]{1,24})?""")
    private const val MONTHS = """(?:January|February|March|April|May|June|July|August|September|October|November|December|Jan|Feb|Mar|Apr|Jun|Jul|Aug|Sept?|Oct|Nov|Dec)"""
    private const val MONTHS_HE = """(?:ינואר|פברואר|מרץ|מרס|אפריל|מאי|יוני|יולי|אוגוסט|ספטמבר|אוקטובר|נובמבר|דצמבר)"""
    private const val TIME = """(?:,? (?:at |ב-?|בשעה )?\d{1,2}:\d{2})?"""
    // A rating such as 4.5 is not a date, so a point needs a year or two digits on both sides.
    private val DATE = Regex(
        """\b$MONTHS\.? \d{1,2}(?:st|nd|rd|th)?\b(?:,? \d{4})?$TIME|(?<!\d)\d{1,2}(?:st|nd|rd|th)? $MONTHS\b(?: \d{4})?$TIME|(?<!\d)\d{1,2} ב?$MONTHS_HE(?: \d{4})?$TIME|""" +
            """(?<![\d./])(?:0?[1-9]|[12]\d|3[01])[./](?:0?[1-9]|1[0-2])[./](?:20)?\d{2}(?![\d./])$TIME|(?<![\d./])(?:0[1-9]|[12]\d|3[01])[./](?:0[1-9]|1[0-2])(?![\d./])$TIME""",
    )
    /** What stands on buttons in every app. */
    private val BUTTONS = setOf(
        "home", "search", "share", "like", "comment", "comments", "save", "saved", "send", "back", "menu", "more", "more options", "options", "close", "next", "previous", "play", "pause", "follow", "following",
        "message", "reply", "profile", "settings", "refresh", "download", "copy", "edit", "ok", "cancel", "done", "tabs", "new tab", "directions", "call", "website", "overview", "reviews", "photos", "reels", "explore",
        "navigate up", "camera", "video call", "voice call", "add", "emoji", "attach", "translate", "see translation", "for you", "notifications", "install", "open", "add to cart", "buy now", "liked", "repost",
        "בית", "חיפוש", "שיתוף", "שתף", "לייק", "תגובה", "תגובות", "שמירה", "שמור", "שליחה", "חזרה", "תפריט", "עוד", "אפשרויות נוספות", "אפשרויות", "סגירה", "סגור", "הבא", "הקודם", "הפעלה", "השהיה", "מעקב", "במעקב",
        "הודעה", "פרופיל", "הגדרות", "רענון", "הורדה", "העתקה", "עריכה", "אישור", "ביטול", "סיום", "כרטיסיות", "כרטיסייה חדשה", "מסלול", "התקשרות", "אתר", "סקירה כללית", "ביקורות", "תמונות", "ניווט למעלה", "מצלמה",
        "שיחת וידאו", "שיחה קולית", "הוספה", "צירוף", "תרגום", "הצגת התרגום", "התראות", "התקנה", "פתיחה", "הוספה לסל", "קנייה",
    )
    private val NO_WORDS = Regex("""[\d\s:.,%/+KMkm-]+""")

    fun address(text: String): String? = (ADDRESS_HE.find(text) ?: ADDRESS_EN.find(text))?.value?.trim()
    fun link(text: String): String? = LINK.find(text)?.value?.trimEnd('.', ',', ')', '…')
    fun phone(text: String): String? = PHONE.find(text)?.value?.trim()

    fun read(view: ScreenView, ownPackage: String, now: Long): ScreenFacts {
        Safety.screen(view, ownPackage)?.let { return ScreenFacts.Refused(it) }
        // A number alone may be a count of likes. An app with codes shows them as "123 456".
        if (view.items.any { item -> MessageFilter.hasCode(item.label) && (item.label.any(Char::isLetter) || ' ' in item.label.trim()) }) return ScreenFacts.Refused(Block.SECRET)
        val labels = view.items.filterNot { it.field && !isAddressBar(it.id) }.map { it.label.trim() }.filter { it.isNotEmpty() && !MemoryRepository.looksSecret(it) }.distinct()
        val content = labels.filter { it.lowercase() !in BUTTONS && !NO_WORDS.matches(it) }
        if (content.isEmpty()) return ScreenFacts.Unreadable
        val all = labels.joinToString("\n")
        val bar = view.items.firstOrNull { it.field && isAddressBar(it.id) }?.label?.trim()?.takeIf { ' ' !in it && '.' in it }
        val link = (bar ?: LINK.find(all)?.value)?.trimEnd('.', ',', ')', '…')?.let { if (it.startsWith("http", true)) it else "https://$it" }
        val title = content.firstOrNull { it.length in 2..100 && it != bar && it != view.appName && !LINK.matches(it) && it.any(Char::isLetter) } ?: content.first().take(100)
        return ScreenFacts.Found(
            SavedItem(
                title = Secrets.hide(title), text = Secrets.hide(content.filter { it != title && it != bar }.joinToString("\n")).take(MOST_TEXT), link = link,
                address = (ADDRESS_HE.find(all) ?: ADDRESS_EN.find(all))?.value?.trim(), phone = PHONE.find(all)?.value?.trim(),
                date = DATE.find(all)?.value?.trim(), price = PRICE.find(all)?.value?.trim(), app = view.app, appName = view.appName, savedAt = now,
            ),
        )
    }

    private fun isAddressBar(id: String) = id.contains("url", true) || id.contains("location_bar", true) || id.contains("address_bar", true)
}
