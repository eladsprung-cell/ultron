package app.ultron.assistant.core.helper

import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.brain.Secrets
import app.ultron.assistant.core.command.SaidTime
import app.ultron.assistant.core.control.Safety
import app.ultron.assistant.core.control.ScreenItem
import app.ultron.assistant.core.control.ScreenView
import app.ultron.assistant.core.messages.CatchUpRules
import app.ultron.assistant.core.messages.ChatApp
import app.ultron.assistant.core.messages.MessageFilter
import app.ultron.assistant.core.saved.ScreenReader
import app.ultron.assistant.core.speech.Language
import java.time.LocalDateTime

/** Its name in the settings, what the card asks, and what stands on its button, so that it is clear what a tap does. */
enum class OfferKind(val label: LocalizedText, val question: LocalizedText, val button: LocalizedText, val needsCloud: Boolean = false) {
    REMINDER(LocalizedText("תזכורות", "Reminders"), LocalizedText("לקבוע תזכורת לזה?", "Set a reminder for this?"), LocalizedText("לקבוע תזכורת", "Set reminder")),
    EVENT(LocalizedText("אירועים ליומן", "Calendar events"), LocalizedText("להוסיף את זה ליומן?", "Add this to your calendar?"), LocalizedText("להוסיף ליומן", "Add to calendar")),
    NAVIGATE(LocalizedText("ניווט לכתובות", "Navigation to addresses"), LocalizedText("לנווט לכתובת הזאת?", "Navigate to this address?"), LocalizedText("לנווט", "Navigate")),
    CALL(LocalizedText("שיחות למספרים", "Calls to numbers"), LocalizedText("להתקשר למספר הזה?", "Call this number?"), LocalizedText("להתקשר", "Call")),
    TRACK(LocalizedText("מעקב אחרי משלוחים", "Parcel tracking"), LocalizedText("לעקוב אחרי המשלוח הזה?", "Track this parcel?"), LocalizedText("לעקוב", "Track")),
    REPLY(LocalizedText("הצעות תשובה", "Suggested replies"), LocalizedText("להציע תשובות להודעה הזאת?", "Suggest replies to this message?"), LocalizedText("להציע תשובות", "Suggest replies"), true),
    TRANSLATE(LocalizedText("תרגום", "Translation"), LocalizedText("לתרגם את הטקסט הזה?", "Translate this text?"), LocalizedText("לתרגם", "Translate")),
    /** Without Gemini the phone picks the main sentences itself. */
    SUMMARIZE(LocalizedText("סיכום", "Summaries"), LocalizedText("לסכם את הטקסט הזה?", "Summarize this text?"), LocalizedText("לסכם", "Summarize")),
    EXPLAIN(LocalizedText("הסבר על הודעות ארוכות", "Explaining long messages"), LocalizedText("להסביר את ההודעה במילים פשוטות?", "Explain this message in simple words?"), LocalizedText("להסביר", "Explain"), true),
}

/** [text] is what stands on the screen. It lives only in memory. */
data class Offer(val kind: OfferKind, val text: String, val app: String, val value: String = text, val time: SaidTime? = null) {
    /** The same offer again, also when the screen moved a little. Never written anywhere. */
    val key get() = "$kind|$app|${value.lowercase().filter(Char::isLetterOrDigit).take(80)}"
}

/** Finds useful things on a screen with rules on the phone. The text is only data. */
object OfferRules {
    private val VAULT = Regex("""(?:^|\.)(?:the_?)?vault(?:\.|$)""", RegexOption.IGNORE_CASE)
    private val PASSWORDS = Regex("""bitwarden|lastpass|1password|onepassword|dashlane|keepass|keeper|nordpass|enpass|roboform|passwordmanager|samsungpass|proton\.android\.pass|authenticator|\.authy""", RegexOption.IGNORE_CASE)
    private val PRIVATE_TAB = Regex("""\b(?:incognito|private (?:tab|browsing|window|mode)|secret mode|inprivate)\b|גלישה בסתר|כרטיסייה פרטית|מצב סודי|גלישה פרטית""", RegexOption.IGNORE_CASE)

    /** True for screens that the helper never looks at. The reason is not kept. */
    fun isPrivate(view: ScreenView, ownPackage: String, skipped: Set<String>): Boolean =
        view.app == ownPackage || view.app in skipped || VAULT.containsMatchIn(view.app) || view.appName.trim().equals("The Vault", true) || PASSWORDS.containsMatchIn(view.app) ||
            Safety.screen(view, ownPackage) != null || view.items.any { it.label.length < 120 && PRIVATE_TAB.containsMatchIn(it.label) } || view.items.any { it.label.any(Char::isLetter) && MessageFilter.hasCode(it.label) }

    private val PROMISE = Regex(
        """\b(?:i'?ll|i will|i'm going to|i am going to|i'm gonna|let me|remind me to|i need to|i have to|i must) (?!be (?:ok|fine)|think|see\b)\w+|(?<![א-ת])(?:אני )?(?:אתקשר|אשלח|אביא|אבדוק|אדבר|אחזור|אקנה|אכתוב|אזמין|אעביר|אשלם|אגיע|אסדר|אכין|אעדכן|אקבע|אקח|אאסוף)(?![א-ת])|(?<![א-ת])אני (?:צריך|צריכה|חייב|חייבת) ל""",
        RegexOption.IGNORE_CASE,
    )
    private val NOT_REALLY = Regex("""\b(?:won'?t|will not|don'?t|never|if i|maybe)\b|(?<![א-ת])(?:לא|אולי|אם)(?![א-ת])""", RegexOption.IGNORE_CASE)
    private val INVITE = Regex(
        """\b(?:meet|meeting|come over|my place|your place|dinner|lunch|breakfast|party|coffee|drinks|movie|game|practice|appointment|see you|join us)\b|נפגש|ניפגש|אצלי|אצלך|אצלנו|פגישה|ארוחת|ארוחה|מסיבה|קפה|סרט|אימון|תור ל|נתראה|בואו|בוא|בואי""",
        RegexOption.IGNORE_CASE,
    )
    private val TRACKING = Regex("""\b(?:1Z[0-9A-Z]{16}|[A-Z]{2}\d{9}[A-Z]{2})\b""")
    private val EN_WORDS = setOf("the", "and", "of", "to", "in", "is", "for", "with", "that", "on", "are", "was", "this", "it", "as", "at", "by", "from", "have", "has")
    private val VAGUE = Regex("""\b(?:tonight|evening|morning|afternoon|noon|weekend|after|before|next|later|soon)\b|בערב|בבוקר|בצהריים|אחר הצהריים|אחרי|לפני|סופ"?ש|שבוע הבא|בלילה|מחר|היום""", RegexOption.IGNORE_CASE)
    private const val LONG = 900
    private const val SHOWN = 130

    private fun messages(view: ScreenView) = view.items.filter { !it.field && it.label.length > 3 && it.label.any(Char::isLetter) }.takeLast(8)
    fun isChat(app: String) = ChatApp.of(app) != null || app in OTHER_CHATS

    /** A message that is probably a plan or a promise, with a time that the rules cannot read. */
    fun unsure(view: ScreenView, now: LocalDateTime): String? {
        if (!isChat(view.app)) return null
        return messages(view).asReversed().take(3).firstOrNull { item ->
            val text = clean(item.label)
            CatchUpRules.time(text, now).let { it == null || it.onlyDay } && VAGUE.containsMatchIn(text) && !refuses(text) && !NOT_REALLY.containsMatchIn(text) && (INVITE.containsMatchIn(text) || PROMISE.containsMatchIn(text) && isMine(item, view))
        }?.let { clean(it.label) }
    }

    /** Reads "EVENT|2026-12-24T19:00" from a model. Anything else is thrown away. */
    fun answer(line: String, text: String, app: String, now: LocalDateTime): Offer? {
        val found = Regex("""(EVENT|REMINDER)\s*\|\s*(\d{4}-\d{2}-\d{2}T\d{2}:\d{2})""").find(line) ?: return null
        val time = runCatching { LocalDateTime.parse(found.groupValues[2]) }.getOrNull()?.takeIf { it.isAfter(now) && it.isBefore(now.plusMonths(3)) } ?: return null
        return Offer(OfferKind.valueOf(found.groupValues[1]), text, app, time = SaidTime(time, false))
    }

    /** Best first, at most three. [mine] is the language of the user's screens, [off] the kinds that are turned off. */
    fun find(view: ScreenView, now: LocalDateTime, mine: Language, off: Set<String> = emptySet()): List<Offer> {
        val chat = isChat(view.app)
        val texts = view.items.filter { !it.field && it.label.length > 1 }
        val offers = mutableListOf<Offer>()
        val messages = if (chat) messages(view) else emptyList()
        messages.asReversed().forEach { item ->
            val text = clean(item.label)
            val time = CatchUpRules.time(text, now)
            if (time != null && !time.onlyDay && INVITE.containsMatchIn(text) && !refuses(text)) offers += Offer(OfferKind.EVENT, text, view.app, time = time)
            else if (PROMISE.containsMatchIn(text) && !NOT_REALLY.containsMatchIn(text) && isMine(item, view) && time != null) offers += Offer(OfferKind.REMINDER, text, view.app, time = time)
        }
        val facts = texts.map { it.label }
        facts.firstNotNullOfOrNull { TRACKING.find(it)?.value }?.let { offers += Offer(OfferKind.TRACK, it, view.app) }
        // Buttons for these are already on the screen in maps and in the phone app.
        if (!view.app.contains("maps") && !view.app.contains("waze")) facts.firstNotNullOfOrNull(ScreenReader::address)?.let { offers += Offer(OfferKind.NAVIGATE, it, view.app) }
        if (!view.app.contains("dialer") && !view.app.contains("contacts")) facts.filter { chat || it.length < 300 }.firstNotNullOfOrNull(ScreenReader::phone)?.let { offers += Offer(OfferKind.CALL, it, view.app) }
        if (chat) {
            val last = messages.lastOrNull()
            if (last != null && !isMine(last, view) && last.label.contains('?') && offers.none { it.kind == OfferKind.EVENT && it.kind.name !in off }) offers += Offer(OfferKind.REPLY, messages.joinToString("\n") { (if (isMine(it, view)) "ME: " else "THEM: ") + clean(it.label) }, view.app, value = clean(last.label))
        }
        val body = (if (chat) texts.filter { !isMine(it, view) }.takeLast(1) else texts.filter { it.label.length > 40 }).joinToString("\n") { it.label }
        val language = Language.dominant(body)
        if (mine == Language.HEBREW && language == Language.ENGLISH && isEnglish(body) && body.length > (if (chat) 60 else 200)) offers += Offer(OfferKind.TRANSLATE, body.take(3_000), view.app, value = start(body))
        else if (mine == Language.ENGLISH && language == Language.HEBREW && body.length > (if (chat) 40 else 200)) offers += Offer(OfferKind.TRANSLATE, body.take(3_000), view.app, value = start(body))
        if (!chat && body.length > LONG) offers += Offer(OfferKind.SUMMARIZE, body.take(8_000), view.app, value = start(body))
        if (chat && (messages.lastOrNull()?.label?.length ?: 0) > 350) offers += Offer(OfferKind.EXPLAIN, clean(messages.last().label), view.app)
        return offers.filter { it.kind.name !in off }.distinctBy { it.kind }.sortedBy { it.kind }.take(3)
    }

    /** The beginning of a long text, cut after a whole word. */
    private fun start(text: String) = text.replace(Regex("""\s+"""), " ").let { if (it.length <= SHOWN) it else it.take(SHOWN).substringBeforeLast(' ') + "…" }

    /** WhatsApp and others put the time into the text of a message. */
    private fun clean(text: String) = text.replace(Regex(""",\s*\d{1,2}:\d{2}(?: ?[AP]M)?(?:[, ]+(?:read|delivered|sent|seen|נקרא|נמסר|נשלח))?\s*$""", RegexOption.IGNORE_CASE), "").trim()
    private fun refuses(text: String) = Regex("""\b(?:can'?t|cannot|not coming|cancel)|לא יכול|לא יכולה|לא מגיע|מבטל|בוטל""", RegexOption.IGNORE_CASE).containsMatchIn(text)
    private fun isEnglish(text: String) = text.lowercase().split(Regex("[^a-z']+")).filter { it.isNotEmpty() }.let { all -> all.size > 6 && all.count { it in EN_WORDS } * 8 >= all.size }

    /** The user's own messages stand at the end of the line: right in English, left in Hebrew. */
    fun isMine(item: ScreenItem, view: ScreenView): Boolean {
        // Only the user's own messages say whether they were read.
        if (Regex("""[,\s](?:read|delivered|sent|seen|נקרא|נקראה|נמסר|נמסרה|נשלח|נשלחה)\s*$""", RegexOption.IGNORE_CASE).containsMatchIn(item.label)) return true
        val width = view.items.maxOfOrNull { it.right } ?: return false
        val fromLeft = item.left
        val fromRight = width - item.right
        return if (view.rtl) fromLeft < fromRight else fromRight < fromLeft
    }

    private val EMAIL = Regex("""[\w.+-]+@[\w-]+\.[\w.-]+""")
    private val NUMBER = Regex("""(?<![\w₪$€£.,:])\+?\d[\d -]{5,}\d(?!\w)""")
    /** What goes to Gemini: no secrets, numbers of people, addresses of mail or codes. */
    fun forCloud(text: String): String = Secrets.hide(text).lines().filterNot(MessageFilter::hasCode).joinToString("\n").replace(EMAIL, "•••").replace(NUMBER) { if (it.value.count(Char::isDigit) >= 7) "•••" else it.value }

    val OTHER_CHATS = setOf("com.facebook.orca", "com.instagram.android.direct", "org.thoughtcrime.securesms", "com.google.android.apps.messaging", "com.samsung.android.messaging", "com.discord", "com.viber.voip", "com.snapchat.android", "com.microsoft.teams", "com.Slack")
}
