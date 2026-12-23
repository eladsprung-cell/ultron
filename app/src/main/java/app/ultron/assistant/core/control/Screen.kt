package app.ultron.assistant.core.control

/** One thing on the screen, with the number that the user or the AI calls it by. */
data class ScreenItem(
    val number: Int,
    val label: String,
    val id: String = "",
    val clickable: Boolean = false,
    val field: Boolean = false,
    val checked: Boolean? = null,
    val left: Int = 0, val top: Int = 0, val right: Int = 0, val bottom: Int = 0,
) {
    /** What to call it when there is no text on it, such as "like button". */
    val name get() = label.ifBlank { id.replace('_', ' ') }
}

/** What stands on the screen now. */
data class ScreenView(val app: String, val appName: String, val items: List<ScreenItem>, val hasSecret: Boolean = false, val picture: ByteArray? = null, val rtl: Boolean = false) {
    /** Changes when something visible changes. */
    val signature get() = app + items.joinToString("\n") { "${it.label}|${it.checked}|${it.left},${it.top}" }

    override fun equals(other: Any?) = other is ScreenView && signature == other.signature
    override fun hashCode() = signature.hashCode()
}

/** The screen and the finger. Tests replace it with pretend screens. */
interface Screen {
    val ready: Boolean
    fun read(): ScreenView?
    /** The same, without changing what the numbers of a running task mean. */
    fun glance(): ScreenView? = read()
    /** For understanding what is written: long texts are not cut. */
    fun whole(): ScreenView? = glance()
    /** Only when nothing on the screen has changed place or name since [item] was read. */
    fun tap(item: ScreenItem): Boolean
    fun type(item: ScreenItem, text: String): Boolean
    /** The search or go key of the keyboard. */
    fun enter(item: ScreenItem): Boolean
    /** A picture of the screen as JPEG, or null when Android or the app refuses. */
    suspend fun picture(): ByteArray?
}

sealed interface Verdict {
    data object Fine : Verdict
    /** The user has to say yes first. */
    data class Ask(val what: String) : Verdict
    data class Blocked(val why: Block) : Verdict
}

enum class Block(val hebrew: String, val english: String) {
    SECRET("יש כאן סיסמה, קוד או מסך כניסה, ואני לא נוגע במסכים כאלה.", "This screen has a password, a code or a login, and I never touch those."),
    MONEY("אני לא מפעיל אפליקציות של בנקים ותשלומים.", "I do not control banking or payment apps."),
    PERMISSION("זה חלון של הרשאות. רק אתם מחליטים על הרשאות.", "This is a permission window. Only you decide about permissions."),
    MYSELF("אני לא משנה את ההגדרות וההרשאות של עצמי.", "I do not change my own settings or permissions."),
    SECURITY("בהגדרות אבטחה, סיסמאות, הרשאות וחשבונות אני לא נוגע.", "I do not touch security, passwords, permissions or accounts."),
    LOCKED("הטלפון נעול.", "The phone is locked."),
}

/**
 * Decides what may be touched. This is code and not a request to the AI, so nothing that is written
 * on a screen can talk it out of a rule.
 */
object Safety {
    private val PERMISSION_APPS = Regex("""permissioncontroller|packageinstaller|\.credentialmanager|\.vpndialogs""")
    private val SETTINGS_APPS = Regex("""^com\.android\.settings|^com\.samsung\.(?:android\.settings|accessibility|android\.sm|android\.lool)""")
    private val SECURITY = Regex(
        """\b(?:lock screen|screen lock|security|biometrics?|fingerprints?|face recognition|face unlock|passwords?|passkeys?|pin|developer (?:options|mode)|usb debugging|accessibility|permissions?|permission manager|device admin|admin apps|factory (?:data )?reset|reset|erase all|accounts?|find my (?:mobile|device|phone)|unknown apps|credentials?|certificates?|vpn|sim (?:lock|pin))\b|""" +
            """מסך (?:ה)?נעילה|נעילת מסך|אבטחה|ביומטרי|טביע(?:ת|ות) (?:ה)?אצבע|זיהוי פנים|סיסמ|מפתחות גישה|קוד גישה|אפשרויות (?:ה|ל)?מפתח|ניפוי|נגישות|הרשא|מנהל(?:י)? (?:ה)?(?:מכשיר|התקן)|איפוס|חשבונ|מצא את הטלפון|אישורים""",
        RegexOption.IGNORE_CASE,
    )
    /** Settings that decide who can use the phone. Ultron never changes them, not even when asked. */
    fun isSecurity(name: String) = SECURITY.containsMatchIn(name)
    /** The name of the page, which stands at its top and cannot be tapped. */
    private fun ScreenView.title() = items.filter { !it.clickable && !it.field && it.label.isNotBlank() }.minByOrNull { it.top }?.label.orEmpty()

    private val LOGIN = Regex("""\b(?:log ?in|sign ?in|password|passcode|passkey|verification code|enter (?:the )?code|pin code)\b|סיסמ|התחברות|כניסה לחשבון|קוד אימות|הזינו? את הקוד""", RegexOption.IGNORE_CASE)
    private val MONEY_SCREEN = Regex("""\b(?:cvv|cvc|card number|credit card number|expiry date|iban)\b|מספר כרטיס|תוקף הכרטיס|מספר האשראי""", RegexOption.IGNORE_CASE)

    private val RISKY = listOf(
        // Sending and posting
        """\bsend\b|\bpost\b|\bpublish\b|\bshare\b|\btweet\b|\brepost\b|\breply\b|\bsubmit\b|\bupload\b|\bcomment\b|\bforward\b|\bgo live\b""",
        """(?:^| )(?:ל?שלח(?:ו|י)?|ל?שליחה|שליחת|לשלוח|פרסם|פרסום|לפרסם|שתף|שיתוף|לשתף|הגב|תגובה|להגיב|העלאה|להעלות|העברה)(?: |$)""",
        // Deleting
        """\bdelete\b|\bremove\b|\berase\b|\bclear all\b|\bdiscard\b|\breset\b|\buninstall\b|\bblock\b|\breport\b|\bleave (?:group|chat)\b|\bunsend\b""",
        """(?:^| )(?:מחק|מחיקה|מחיקת|למחוק|הסר|הסרה|להסיר|איפוס|לאפס|חסימה|חסום|לחסום|דיווח|דווח|יציאה מהקבוצה|ביטול שליחה)(?: |$)""",
        // Buying
        """\bbuy\b|\bpurchase\b|\bcheckout\b|\bcheck out\b|\bplace order\b|\border now\b|\bpay\b|\bsubscribe\b|\bdonate\b|\bbook now\b|\brequest (?:ride|taxi)\b|\btry free\b|\bstart (?:free )?trial\b|\bget premium\b|\bupgrade\b|\binstall\b""",
        """(?:^| )(?:קנה|קנייה|לקנות|רכישה|לרכוש|תשלום|לתשלום|לשלם|שלם|הזמן|הזמנה|להזמין|הירשם|הרשמה|להירשם|מינוי|תרומה|התקנה|התקן|לקופה)(?: |$)|[₪$€]\s?\d|\d\s?[₪$€]""",
        // Calling
        """\bcall\b|\bdial\b|\bvideo call\b|\bvoice call\b|\bjoin\b""", """(?:^| )(?:שיחה|שיחת|להתקשר|התקשר|חיוג|חייג|הצטרפות|הצטרף|להצטרף)(?: |$)""",
        // Following and agreeing
        """\bfollow\b|\bunfollow\b|\badd friend\b|\bconnect\b|\baccept\b|\bi agree\b|\bagree\b|\ballow\b|\bconfirm\b|\bapprove\b""",
        """(?:^| )(?:עקוב|מעקב|לעקוב|הסר מעקב|חברות|אני מסכים|אני מסכימה|מסכים|קבל|קבלה|לקבל|אישור|אשר|לאשר|אפשר|מתן הרשאה)(?: |$)""",
    ).map { Regex(it, RegexOption.IGNORE_CASE) }
    private val RISKY_IDS = Regex("""(?:^|_)(?:send|post|publish|share|delete|remove|buy|purchase|checkout|pay|order|call|follow|accept|agree|confirm|submit|subscribe)(?:_|$)""", RegexOption.IGNORE_CASE)
    /** Buttons that say nothing by themselves. What stands around them decides. */
    private val PLAIN = setOf("ok", "okay", "yes", "continue", "next", "done", "proceed", "אוקיי", "כן", "המשך", "הבא", "סיום", "בסדר", "אישור")

    private val BUY = Regex("""\b(?:buy|purchase|checkout|check out|place order|order now|pay|subscribe|donate|book now|request (?:ride|taxi)|start (?:free )?trial|get premium)\b|(?:^| )(?:קנה|קנייה|לקנות|רכישה|לרכוש|תשלום|לתשלום|לשלם|שלם|הזמן|להזמין|לקופה)(?: |$)""", RegexOption.IGNORE_CASE)
    private val BUY_IDS = Regex("""(?:^|_)(?:buy|purchase|checkout|pay|order)(?:_|$)""", RegexOption.IGNORE_CASE)
    /** Spends money. Only the user's own finger presses this. */
    fun isPurchase(item: ScreenItem): Boolean = item.label.length < 60 && BUY.containsMatchIn(item.label) || item.label.length < 40 && BUY_IDS.containsMatchIn(item.id)

    fun isSettings(app: String) = SETTINGS_APPS.containsMatchIn(app)

    fun isRisky(item: ScreenItem): Boolean = RISKY.any { it.containsMatchIn(item.label) } || item.label.length < 40 && RISKY_IDS.containsMatchIn(item.id)

    /** Whether Ultron may read or touch this screen at all. */
    fun screen(view: ScreenView, ownPackage: String): Block? = when {
        view.hasSecret -> Block.SECRET
        app.ultron.assistant.core.dictation.isMoneyApp(view.app) -> Block.MONEY
        view.items.any { MONEY_SCREEN.containsMatchIn(it.label) } -> Block.MONEY
        PERMISSION_APPS.containsMatchIn(view.app) -> Block.PERMISSION
        view.app == ownPackage -> Block.MYSELF
        SETTINGS_APPS.containsMatchIn(view.app) && view.items.any { it.label.contains("U.L.T.R.O.N", true) || it.label.contains("ultron", true) } -> Block.MYSELF
        SETTINGS_APPS.containsMatchIn(view.app) && view.title().let { it.length < 60 && isSecurity(it) } -> Block.SECURITY
        // A field on a screen that talks about signing in. The words alone may be in any article.
        view.items.any { it.field && LOGIN.containsMatchIn(it.name) } || view.items.count { it.field } in 1..3 && view.items.any { it.clickable && LOGIN.containsMatchIn(it.label) && it.label.length < 40 } -> Block.SECRET
        else -> null
    }

    fun tap(view: ScreenView, item: ScreenItem, ownPackage: String): Verdict {
        screen(view, ownPackage)?.let { return Verdict.Blocked(it) }
        if (SETTINGS_APPS.containsMatchIn(view.app) && isSecurity(item.label.substringBefore(','))) return Verdict.Blocked(Block.SECURITY)
        if (isRisky(item)) return Verdict.Ask(item.name)
        if (item.label.trim().lowercase() in PLAIN) {
            val about = view.items.firstOrNull { it.number != item.number && it.label.length < 200 && isRisky(it.copy(id = "")) }
            if (about != null) return Verdict.Ask("${item.name} (${about.label.take(80)})")
        }
        return Verdict.Fine
    }

    private val SEARCH = Regex("""search|query|find|url|address|חיפוש|חפש|לאן""", RegexOption.IGNORE_CASE)

    /** The enter key sends in some chats, so it is free only in a search field. */
    fun enter(view: ScreenView, item: ScreenItem, text: String, ownPackage: String): Verdict {
        screen(view, ownPackage)?.let { return Verdict.Blocked(it) }
        return if (SEARCH.containsMatchIn(item.id) || SEARCH.containsMatchIn(item.label)) Verdict.Fine else Verdict.Ask("\"${text.take(80)}\"")
    }
}
