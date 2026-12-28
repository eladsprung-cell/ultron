package app.ultron.assistant.core.command

/**
 * Words that speech recognition often gets wrong: "sat a timer", "what's the whether", "תאיר אותי בשבע". Only the words of the
 * command are changed, never a name, a message or what goes on a list. [fix] is asked only when the sentence meant nothing as it was heard.
 */
internal object Misheard {
    private fun rule(pattern: String, instead: String) = Regex(pattern, RegexOption.IGNORE_CASE) to instead

    private const val HOURS = """אחת|שתיים|שתים|שלוש|ארבע|חמש|שש|שבע|שמונה|תשע|עשר"""
    private const val VERBS = """תדליקי?|תכב[הי]|תגבירי?|תנמיכי?|תחלישי?|תפתחי?|תסגרי|תסגור|תעצור|תעצרי|תפסיקי?|תבטלי?|תשתיקי?|תעבירי?|תפעילי?|תקריאי?|תקרא"""

    /** These are wrong in every sentence that begins so. */
    private val ALWAYS = listOf(
        rule("""^(תשתיקי?|תפסיקי?|תעצור|תעצרי) (טלפון|מוזיקה|שיר)$""", "$1 את ה$2"),
        rule("""(?<!\p{L})(?:teh|hte)(?!\p{L})""", "the"),
        rule("""^(open|launch|start) (?:what[’']?s up|what sap|whats sap|watts ?app|what[’']?s app|whats app)$""", "$1 whatsapp"),
        rule("""^(open|launch|start) you tube$""", "$1 youtube"),
        rule("""^(open|launch|start) insta gram$""", "$1 instagram"),
        rule("""^(remind me (?:to|too|two)) by (?=\p{L})""", "remind me to buy "),
        rule("""^remind me (?:too|two) (?!(?:hours?|minutes?|days?|weeks?|months?) )(?=\p{L})""", "remind me to "),
        rule("""^(תזכיר|תזכירי|תעיר|תעירי) (לי|אותי) (?:מכר|מחאר|מאחר) (?=[לב])""", "$1 $2 מחר "),
        rule("""(?<!\p{L})(ה?)(?:שון|שאון|שעונ) (ה?מעורר)(?!\p{L})""", "$1שעון $2"),
    )

    private val RULES = listOf(
        rule("""^(?:sat|said|sent|sad|sit|sets?) (?:a|an|the|in|and|up a|up an) (timer|alarm|reminder)(?!\p{L})""", "set a $1"),
        rule("""^set (?:a|the) time (for .*(?:seconds?|minutes?|hours?|mins?|secs?))$""", "set a timer $1"),
        rule("""^wake (?:me|may|my|me an|them) (?:app|op|of|apps|a) (?=at |in )""", "wake me up "),
        rule("""^(turn|switch) (?:of|off of|odd|oft) (?=the |my |all |it)""", "$1 off "),
        rule("""^(turn|switch) (?:own|an|in) (?=the |my |all |it)""", "$1 on "),
        rule("""^(turn (?:it|the volume|the music|the brightness)) (?:app|op|a)$""", "$1 up"),
        rule("""^(turn (?:it|the volume|the music|the brightness)) (?:dawn|town|dow|done|don)$""", "$1 down"),
        rule("""^volume (?:app|op)$""", "volume up"), rule("""^volume (?:dawn|town)$""", "volume down"),
        rule("""(?<!\p{L})(?:an?|the|my) flash ?(?:light|lite|like|lights|flight|life)(?!\p{L})|(?<!\p{L})flash ?(?:lite|flight)(?!\p{L})""", "the flashlight"),
        rule("""^(what[’']?s|what is|how[’']?s|how is) the (?:whether|wether|wheather|leather)(?!\p{L})""", "$1 the weather"),
        rule("""^what time (?:his|is|it|this) (?:it|is|eat)$|^what[’']?s the thyme$|^what time (?:is|it)$""", "what time is it"),
        rule("""^(?:cold|cool|coal|col|called) (?=(?:my )?(?:mom|mum|dad|mother|father|wife|husband|brother|sister|grandma|grandpa)$)""", "call "),
        rule("""^(next|skip|skip this|skip the|previous) (?:sung|son|sun|sang|some)$""", "$1 song"),
        rule("""^(?:paws|pose|pours|boss|pulse) (?=(?:the |this )?(?:music|song|video)$)""", "pause "),
        rule("""^play musi[ck]k?$""", "play music"),
        rule("""^(?:at|ad|and|had|adds?|edit) (.+) (?:to|two|too) (my|the) (shopping|grocery|groceries|to ?do|task) (?:list|lest|least|lists|last)$""", "add $1 to $2 $3 list"),

        rule("""^(?:תאיר|טעיר|תהיר|תעייר|תעיד|תעי) אותי""", "תעיר אותי"),
        rule("""^(תעירי?) אותך""", "$1 אותי"),
        rule("""^(תעירי? אותי .*)בבוקור""", "$1בבוקר"),
        rule("""^((?:תעירי?|להעיר) אותי (?:מחר )?ב-?)(?:שבה|שבא|שווה)(?!\p{L})""", "$1שבע"),
        rule("""^((?:תעירי?|להעיר) אותי (?:מחר )?ב-?)(?:שמונא|שמנה|שמונע)(?!\p{L})""", "$1שמונה"),
        rule("""^((?:תעירי?|להעיר) אותי (?:מחר )?ב-?)(?:ארבה|ארבא)(?!\p{L})""", "$1ארבע"),
        rule("""^((?:תעירי?|להעיר) אותי (?:מחר )?ב-?)(?:תשעה|תישע|תשה)(?!\p{L})""", "$1תשע"),
        rule("""^((?:תעירי?|להעיר) אותי (?:מחר )?ב-?(?:$HOURS)) בבוקור""", "$1 בבוקר"),
        rule("""^תדלי[גכח](?!\p{L})|^תגליק(?!\p{L})|^טדליק(?!\p{L})""", "תדליק"),
        rule("""^תכבא(?!\p{L})|^תחבה(?!\p{L})|^טכבה(?!\p{L})""", "תכבה"),
        rule("""^תזקיר(?!\p{L})|^תסכיר(?!\p{L})|^טזכיר(?!\p{L})""", "תזכיר"),
        rule("""^(?:טוסיף|תוסף|תוציף|תוסיב)(?!\p{L})""", "תוסיף"),
        rule("""^(?:תאביר|טעביר)(?= (?:שיר|לשיר|את השיר))""", "תעביר"),
        rule("""^(?:טתקשר|תיתקשר|תתקשרר|תקשר|תתקשור)(?!\p{L})""", "תתקשר"),
        rule("""^(תתקשרי?|תחייגי?) (?:עם|אל) (?=\p{L})""", "$1 ל"),
        rule("""^(תשלחי?|שלחי?|תכתבי|תכתוב) (?:אודעה|הודאה|הודה|הודע|עודעה|הדעה)(?!\p{L})""", "$1 הודעה"),
        rule("""^(תשיםי?|תשימי|שימי?|תפעילי?) (?:טימר|תיימר|טאימר|טיימאר|תימר|טיימל)(?!\p{L})""", "$1 טיימר"),
        rule("""(?<=[\p{L}\d] )(?:דקוט|דקוד|דכות)$""", "דקות"),
        rule("""^מה ה(?:שאה|שע|שעא|סעה|שאא|שאעה)$""", "מה השעה"),
        rule("""^מה ה?(?:תריך|תאריכ|טאריך|תעריך)(?= |$)""", "מה התאריך"),
        rule("""מזג ה?(?:אביר|אוור|עוויר|אוביר|אוירה|האביר)(?!\p{L})""", "מזג האוויר"),
        rule("""^(כמה אחוז(?:י|ים)?) (?:סולה|סוללא|סולל)$""", "$1 סוללה"),
        rule("""ה(?:וולום|בוליום|ווליומ|וואליום|ולום|בלום)(?!\p{L})""", "הווליום"),
        rule("""ה(?:פנאס|פנאז|פנש|פאנס|פנז)(?!\p{L})""", "הפנס"),
        // "תדליק תפנס" is how "את הפנס" sounds when it is said fast.
        rule("""^($VERBS) ת['’׳]?(?=\p{L}{3})""", "$1 את ה"),
    )

    private const val SLOW = 90

    fun always(text: String): String = if (text.length > SLOW) text else ALWAYS.fold(text) { said, (pattern, instead) -> pattern.replace(said, instead) }

    /** What was probably said, or null when nothing here fits. */
    fun fix(text: String): String? {
        val said = text.trim().trimEnd('.', '!', '?')
        if (said.length > SLOW) return null
        return RULES.fold(said) { now, (pattern, instead) -> pattern.replace(now, instead) }.takeIf { it != said }
    }
}
