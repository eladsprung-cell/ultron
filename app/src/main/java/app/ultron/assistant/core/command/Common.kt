package app.ultron.assistant.core.command

/**
 * The commands that are used most, said with other everyday verbs: "תשלח סמס לאמא", "תרים את הווליום", "crank up the volume", "כתוב חלב ברשימה".
 * Each one is said again in its usual form, and counts only when that is really understood as the same kind of command.
 */
internal object Common {
    /** [instead]: what this may replace, besides a device, an app or a song with a strange name. */
    class Rule(pattern: String, val usual: String, val ids: Set<String>, val instead: Set<String> = emptySet()) { val said = Regex("^(?:$pattern)$", RegexOption.IGNORE_CASE) }

    private const val ON = """שים|שימי|תשים|תשימי|הדלק|הדליקי|תדליק|תדליקי|להדליק|הפעל|הפעילי|תפעיל|תפעילי|להפעיל|פתח|פתחי|תפתח|תפתחי|לפתוח|האר|האירי|תאיר|תאירי|להאיר"""
    private const val OFF = """כבה|כבי|תכבה|תכבי|לכבות|סגור|סגרי|תסגור|תסגרי|לסגור|תפסיק|תפסיקי|להפסיק"""
    private const val PHONE = """(?:של ה|ב)(?:טלפון|פלאפון|פלפון|נייד|סלולרי|מכשיר)"""
    private const val TORCH = """(?:לי )?(?:את )?(?:ה?(?:פנס|פלאש)(?: $PHONE)?|ה?אור $PHONE)"""
    private const val TORCH_EN = """(?:the |my )?(?:(?:phone(?:[’']?s)? )?(?:flash ?light|torch)|phone(?:[’']?s)? (?:light|flash)|(?:flash ?light|torch|light|flash) (?:on|of) (?:the|my) phone)"""
    private const val SOUND = """(?:לי )?(?:את )?(?:ה?ווליום|ה?וליום|ה?קול|ה?סאונד|ה?צליל|ה?עוצמה|עוצמת ה(?:קול|שמע|צליל)|ה?מוזיקה)"""
    private const val SOUND_EN = """(?:the |my |phone )?(?:volume|sound|music|audio)"""
    private const val HOW_MUCH = """\d{1,3}|\p{L}+|\p{L}+ ו\p{L}+"""
    private const val LIST = """(?:ל|ב)(?:רשימה|קניות|רשימת ה?קניות)(?: שלי)?"""
    private const val WRITE = """שים|שימי|תשים|תשימי|כתוב|כתבי|תכתוב|תכתבי|לכתוב|רשום|רשמי|תרשום|תרשמי|לרשום|הכנס|הכניסי|תכניס|תכניסי|להכניס"""
    private const val APPS = """וואטסאפ|ווטסאפ|אינסטגרם|פייסבוק|טיקטוק|טלגרם|ספוטיפיי|ספוטיפי|יוטיוב|ווייז|וויז|גוגל|כרום|נטפליקס|מסנג'ר|סנאפצ'אט|דיסקורד|זום|ג'ימייל"""
    private const val APPS_EN = """whatsapp|instagram|facebook|tik ?tok|telegram|spotify|youtube|waze|google|google maps|chrome|netflix|messenger|snapchat|discord|zoom|gmail"""

    private val MESSAGE = setOf("message_send"); private val VOLUME = setOf("volume_set")

    val RULES = listOf(
        Rule("(?:$ON) $TORCH", "תדליק את הפנס", setOf("flashlight_on")),
        Rule("(?:$OFF) $TORCH", "תכבה את הפנס", setOf("flashlight_off")),
        Rule("(?:turn on|switch on|put on|enable|activate|light up|open|start|use) $TORCH_EN|(?:turn|switch|put) $TORCH_EN on", "turn on the flashlight", setOf("flashlight_on")),
        Rule("(?:turn off|switch off|shut off|disable|deactivate|close|kill|stop) $TORCH_EN|(?:turn|switch|shut) $TORCH_EN off", "turn off the flashlight", setOf("flashlight_off")),

        Rule("""(?:תעשה|תעשי|עשה|עשי|לעשות|תרים|תרימי|הרם|הרימי|להרים|תן|תני) (?:לי )?(?:שיחה|שיחת טלפון|טלפון|צלצול) (?:ל|אל |עם )(.+)""", "תתקשר ל$1", setOf("call_contact")),
        Rule("""(?:תצלצל|תצלצלי|צלצל|צלצלי|לצלצל|תטלפן|תטלפני|טלפן|טלפני) (?:ל|אל )(.+)""", "תתקשר ל$1", setOf("call_contact")),
        Rule("""i (?:need|have|want|would like|[’']d like) to (?!.*\b(?:tomorrow|later|tonight|today|at \d+|at noon|\w+day|week|soon)\b)((?:call|phone|ring) .+)""", "$1", setOf("call_contact")),
        Rule("""(?:give|make|place) (?:me )?a (?:phone |quick )?call to (.+)""", "call $1", setOf("call_contact")),

        Rule("""(?:תשלח|תשלחי|שלח|שלחי|לשלוח|תכתוב|תכתבי|כתוב|כתבי|לכתוב|תרשום|תרשמי|רשום|רשמי) (?:לי )?(?:אס אם אס|סמס|sms|מסר|מסרון|הודעה|הודעונת) (?:ל|אל )(.+)""", "תשלח הודעה ל$1", MESSAGE),
        Rule("""(?:תסמס|תסמסי|סמס|סמסי|לסמס) (?:ל|אל )(.+)""", "תשלח הודעה ל$1", MESSAGE),
        Rule("""(?:תעדכן|תעדכני|עדכן|עדכני|לעדכן) (?:את |ל)(.+? ש(?!ל(?:י|ך|ו|ה|נו|כם|הם)?(?:\s|$)).+)""", "תשלח הודעה ל$1", MESSAGE),
        Rule("""(?:תגיד|תגידי|תמסור|תמסרי) ל(\S+) ((?:אני|אנחנו|הוא|היא|יש לי|אין לי) .+)""", "תשלח הודעה ל$1 $2", MESSAGE),
        Rule("""(?:send|shoot|drop|write) (?:a|an) (?:quick )?(?:text|text message|sms|message|line|note) to (.+)""", "send a message to $1", MESSAGE),

        Rule("""(?:$WRITE) (?:לי )?(.+) $LIST""", "תוסיף $1 לרשימת הקניות", setOf("list_add")),
        Rule("""(?:write|include|throw|stick|place|note|jot)(?: down)? (.+) (?:to|on|in|onto) (?:the|my) (?:shopping |grocery )?list""", "add $1 to the shopping list", setOf("list_add")),

        Rule("""(?:שים|שימי|תשים|תשימי|לשים|תעביר|תעבירי|העבר|העבירי|תעלה|תעלי|העלה|העלי|תוריד|תורידי|הורד|הורידי|תקבע|תקבעי|קבע|קבעי|תכוון|תכווני|כוון|כווני|תגדיר|תגדירי|הגדר|הגדירי|תגביר|תגבירי|הגבר|הגבירי|תנמיך|תנמיכי|הנמך|הנמיכי|תחליש|תחלישי|תרים|תרימי|תשנה|תשני) $SOUND (?:ל-?\s?|על |עד |ב-?)($HOW_MUCH)(?: אחוז| אחוזים|%)?""", "תשים ווליום על $1", VOLUME, setOf("volume_up", "volume_down")),
        Rule("""(?:change|make|set|turn|put|bring|raise|lower) $SOUND_EN (?:to|at) (?:the )?(max|maximum|full|half|minimum|\d{1,3})(?: ?%| percent)?""", "set the volume to $1", VOLUME),
        Rule("""(?:תרים|תרימי|הרם|הרימי|תגביר|תגבירי|הגבר|הגבירי|להגביר|תעלה|תעלי|העלה|העלי|להעלות|תחזק|תחזקי) $SOUND(?: (?:קצת|טיפה|עוד|עוד קצת))?""", "תגביר את הווליום", setOf("volume_up")),
        Rule("""(?:תנמיך|תנמיכי|הנמך|הנמיכי|להנמיך|תוריד|תורידי|הורד|הורידי|להוריד|תחליש|תחלישי|החלש|החלישי|להחליש) $SOUND(?: (?:קצת|טיפה|עוד|עוד קצת))?""", "תנמיך את הווליום", setOf("volume_down")),
        Rule("""(?:raise|boost|increase|crank up|pump up|bump up|turn up|bring up) $SOUND_EN(?: (?:a bit|a little|a little bit|more))?|(?:turn|crank|pump|bump|bring) $SOUND_EN up""", "turn up the volume", setOf("volume_up")),
        Rule("""(?:lower|reduce|decrease|turn down|bring down|drop) $SOUND_EN(?: (?:a bit|a little|a little bit|more))?|(?:turn|bring) $SOUND_EN down""", "turn down the volume", setOf("volume_down")),

        Rule("""(?:תפעיל|תפעילי|הפעל|הפעילי|תעלה|תעלי|תריץ|תריצי|הרץ|תראה לי|תראי לי|תראה|תראי|תעבור ל|תעברי ל|עבור ל|תיכנס|תיכנסי|היכנס|היכנסי|כנס|כנסי|להיכנס) ?(?:את |ל|אל )?($APPS)""", "תפתח $1", setOf("open_app")),
        Rule("""(?:bring up|pull up|show me|switch to|load|load up|go into|hop on|fire up|jump to|take me to) (?:the |my )?($APPS_EN)(?: app)?""", "open $1", setOf("open_app")),
    )

    /** The usual forms of [text] that may count, given what it was understood as. */
    fun of(text: String, understood: String?): Pair<String, Set<String>>? {
        val said = text.trim().trimEnd('.', '!', '?').replace(Regex("""\s+"""), " ")
        val strange = understood == null || LOOSE.any { understood.startsWith(it) }
        for (rule in RULES) if (strange || understood in rule.instead) rule.said.matchEntire(said)?.let { found ->
            return Regex("""\$(\d)""").replace(rule.usual) { found.groupValues[it.groupValues[1].toInt()] } to rule.ids
        }
        return null
    }

    private val LOOSE = listOf("home_", "open_app", "app_close", "own_app_", "music_search")
}
