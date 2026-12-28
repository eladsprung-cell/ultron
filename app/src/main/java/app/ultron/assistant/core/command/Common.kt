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

    private const val DAY = """(?:היום|מחר|מחרתיים|הערב|הלילה|השבוע|בסוף השבוע|בסופש|ביום \p{L}+|בשבת|בראשון|בשני|בשלישי|ברביעי|בחמישי|בשישי)"""
    private const val DAY_EN = """(?:today|tomorrow|tonight|this weekend|this week|(?:on |this |next )?(?:sunday|monday|tuesday|wednesday|thursday|friday|saturday))"""
    private const val WHERE = """($DAY(?: .+)?|ב\p{L}.*)"""
    private const val WHERE_EN = """(?:for )?($DAY_EN(?: in .+)?|in (?!here\b|there\b|this\b|the (?:house|room)\b)\p{L}.*)"""
    /** A name ends where a level, a color, a mode or a time begins: "האור בסלון על 50", "the fan in the kitchen in 10 minutes". */
    private const val MORE = """\d|%| על | עד | אחוז| בעוד | בשעה | לשעה| לחצי| דקות| (?:ב|ל)(?:אדום|כחול|ירוק|צהוב|לבן|סגול|ורוד|כתום|תכלת|טורקיז|אחת|שתיים|שלוש|ארבע|חמש|שש|שבע|שמונה|תשע|עשר|בוקר|ערב|לילה|קירור|חימום|חצי)(?!\p{L})| (?:to|for|until|when|if|after|before|percent) | (?:now|later|tomorrow|tonight)(?!\p{L})| in (?:a|an|half|five|ten|twenty|thirty) | at (?:noon|midnight|one|two|three|four|five|six|seven|eight|nine|ten)(?!\p{L})"""
    private const val PLACE = """(?: (?:ב|של )(?:(?!$MORE).)+)?"""
    private const val PLACE_EN = """(?: (?:in|of|at) (?:(?!$MORE).)+)?"""
    private const val LIGHT = """(ה?(?:אור|אורות|מנורה|מנורות|נורה|נורות|תאורה)$PLACE)"""
    private const val LIGHT_EN = """((?:light|lights|lamp|lamps)$PLACE_EN)"""
    private const val COLOR = """אדום|כחול|ירוק|צהוב|לבן|סגול|ורוד|כתום|תכלת|טורקיז"""
    private const val LAMP = """(ה?(?:אור|אורות|מנורה|מנורות|נורה|נורות|תאורה|מזגן|מזגנים|דוד|מאוורר|חימום|תנור)$PLACE)"""
    private const val LAMP_EN = """((?:light|lights|lamp|lamps|ac|a/c|air conditioner|air conditioning|boiler|fan|heater|heating)$PLACE_EN)"""
    private const val BLIND = """(ה?(?:תריס|תריסים|וילון|ווילון|וילונות|ווילונות)$PLACE)"""
    private const val BLIND_EN = """((?:blind|blinds|shutter|shutters|curtain|curtains)$PLACE_EN)"""
    private const val BRIGHT = """(?:לי )?(?:את )?(?:ה?בהירות(?: של)?(?: ה?מסך)?|ה?תאורה של המסך|תאורת המסך)"""
    private const val BRIGHT_EN = """(?:the |my )?(?:screen |phone |display )?brightness"""
    private const val CAL_EN = """(?: (?:in|on|to|into) (?:my|the) calendar)?"""

    /** Any command may come out. */
    val ANY = emptySet<String>()
    private val CALENDAR = setOf("calendar_add"); private val READ = setOf("calendar_read"); private val WEATHER = setOf("weather"); private val HOME = setOf("home_power")
    private val MUSIC = setOf("music_play", "music_search")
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

        Rule("""(?:שים|שימי|תשים|תשימי|תעביר|תעבירי|תכוון|תכווני|תקבע|תקבעי|תגביר|תגבירי|תנמיך|תנמיכי|תעמעם|תעמעמי|תעלה|תוריד|תדליק|הדלק) (?:לי )?(?:את )?$LIGHT (?:על |ל-?\s?|ב-?)(\d{1,3}|חצי|\p{L}+ ו\p{L}+|עשרים|שלושים|ארבעים|חמישים|שישים|שבעים|שמונים|תשעים|מאה)(?: אחוז| אחוזים|%)?""", "תשים את $1 על $2 אחוז", setOf("home_brightness")),
        Rule("""(?:put|set|turn|change|dim|bring) (?:the |my )?$LIGHT_EN(?: down| up)? (?:to|at) (\d{1,3})(?: ?%| percent)?""", "set the $1 to $2 percent", setOf("home_brightness"), setOf("home_brightness")),
        Rule("""(?:שים|שימי|תשים|תשימי|תעשה|תעשי|תצבע|תצבעי|תשנה|תשני|תחליף|תחליפי|תהפוך|תדליק|תדליקי|הדלק) (?:לי )?(?:את )?$LIGHT (?:ב|על |ל)(?:צבע )?($COLOR)""", "תצבע את $1 ב$2", setOf("home_color"), HOME),
        Rule("""(?:שים|שימי|תשים|תשימי|תעביר|תעבירי|תקבע|תקבעי|תכוון|תוריד|תורידי|תעלה|תעלי|תגדיר|תשנה|תפעיל|תפעילי|הפעל|תדליק|תדליקי|הדלק) (?:לי )?(?:את )?(ה?מזגן$PLACE) (?:על |ל-?\s?|ב-?)([12]\d|3[0-2])(?: מעלות)?""", "תשים את $1 על $2 מעלות", setOf("home_temperature"), HOME),
        Rule("""(?:תפעיל|תפעילי|הפעל|תדליק|תדליקי|הדלק|תעביר|תעבירי) (?:לי )?(?:את )?(ה?מזגן$PLACE) (?:על |ל|ב)(קירור|חימום)""", "תשים את $1 על $2", setOf("home_mode"), HOME),
        Rule("""(?:תפתח|תפתחי|פתח|תעלה|תעלי|תרים|תרימי|תסגור|תסגרי|תוריד|תורידי|שים|תשים) (?:את )?$BLIND (?:ל-?\s?|על |עד ל?-?|ב-?)(\d{1,3})(?: אחוז| אחוזים|%)?""", "תפתח את $1 ב$2 אחוז", setOf("home_position")),
        Rule("""(?:סגור|סגרי|תסגור|תסגרי|לסגור|תפסיק|תפסיקי) (?:לי )?(?:את )?$LAMP""", "תכבה את $1", HOME),
        Rule("""(?:תפעיל|תפעילי|הפעל|הפעילי|להפעיל|תאיר|תאירי|תפתח|תפתחי|פתח|פתחי|שים|תשים) (?:לי )?(?:את )?$LAMP""", "תדליק את $1", HOME),
        Rule("""(?:put on|light up|start|activate|fire up|power on) (?:the |my )?$LAMP_EN""", "turn on the $1", HOME),
        Rule("""(?:shut off|kill|stop|shut down|power off|cut) (?:the |my )?$LAMP_EN""", "turn off the $1", HOME),
        Rule("""(?:תפתח|תפתחי|פתח|פתחי|לפתוח|תעלה|תעלי|העלה|העלי|להעלות) (?:לי )?(?:את )?$BLIND""", "תרים את $1", setOf("home_open")),
        Rule("""(?:תסגור|תסגרי|סגור|סגרי|לסגור) (?:לי )?(?:את )?$BLIND""", "תוריד את $1", setOf("home_close")),
        Rule("""(?:open|open up|pull up|roll up) (?:the |my )?$BLIND_EN""", "raise the $1", setOf("home_open")),
        Rule("""(?:pull down|roll down|shut) (?:the |my )?$BLIND_EN""", "close the $1", setOf("home_close")),
        Rule("""(?:תקבע|תקבעי|קבע|קבעי|תשנה|תשני|שנה|הגדר|הגדירי) (?:את )?(ה?מזגן(?: ב\p{L}.*?)?) (?:ל-?\s?|על )(\d{2}|\p{L}+ ו\p{L}+|עשרים)(?: מעלות)?""", "תשים את $1 על $2", setOf("home_temperature")),
        Rule("""(?:put|set|turn|change|adjust|bring) (?:the |my )?(ac|a/c|air conditioner|air conditioning)(?: down| up)? (?:to|at|on) (\d{2})(?: degrees)?""", "set the $1 to $2 degrees", setOf("home_temperature"), setOf("later_add")),

        Rule("""(?:תגביר|תגבירי|הגבר|הגבירי|תעלה|תעלי|העלה|העלי|תרים|תרימי|תחזק) $BRIGHT(?: (?:קצת|טיפה|עוד|עוד קצת))?""", "תגביר את הבהירות", setOf("brightness_up")),
        Rule("""(?:תנמיך|תנמיכי|הנמך|הנמיכי|תוריד|תורידי|הורד|הורידי|תחליש|תחלישי|החלש|תעמעם|עמעם) $BRIGHT(?: (?:קצת|טיפה|עוד|עוד קצת))?""", "תנמיך את הבהירות", setOf("brightness_down")),
        Rule("""(?:raise|increase|boost|turn up|bring up) $BRIGHT_EN(?: (?:a bit|a little|a little bit|more))?""", "turn up the brightness", setOf("brightness_up")),
        Rule("""(?:lower|reduce|decrease|dim|turn down|bring down) $BRIGHT_EN(?: (?:a bit|a little|a little bit|more))?""", "turn down the brightness", setOf("brightness_down")),
        Rule("""(?:שים|שימי|תשים|תשימי|תעביר|תעבירי|תעלה|תוריד|תורידי|תקבע|תקבעי|קבע|תכוון|תכווני|תגדיר|תגדירי|הגדר|תגביר|תנמיך|תשנה|תרים|תרימי|העלה|הורד) $BRIGHT (?:ל-?\s?|על |עד )($HOW_MUCH)(?: אחוז| אחוזים|%)?""", "תשים בהירות על $1", setOf("brightness_set"), setOf("brightness_up", "brightness_down")),
        Rule("""(?:change|make|set|turn|put|bring|raise|lower) $BRIGHT_EN (?:to|at) (?:the )?(max|maximum|full|half|minimum|\d{1,3})(?: ?%| percent)?""", "set the brightness to $1", setOf("brightness_set")),

        Rule("""(?:מה (?:ה?תחזית(?: מזג האוויר| ל?מזג האוויר)?|הטמפרטורה|הטמפ|מזג האוויר|יהיה מזג האוויר|מזג האוויר יהיה)|איך (?:יהיה )?מזג האוויר|איזה מזג אוויר(?: יהיה| צפוי| יש)?|כמה (?:מעלות|חם|קר))(?: יש| יהיו| יהיה| תהיה| צפויה| צפוי)? $WHERE""", "מה מזג האוויר $1", WEATHER),
        Rule("""(?:האם )?(?:יהיה|ירד|יירד|צפוי|צפוי לרדת|אמור לרדת|עומד לרדת|אמור להיות|הולך להיות) (?:חם|קר|גשם|גשום|שמש|רוח|שלג|שרב|חמסין|נעים) $WHERE""", "מה מזג האוויר $1", WEATHER),
        Rule("""(?:what(?:[’']?s| is| will)? |how(?:[’']?s| is| will)? )?(?:the )?(?:weather|forecast|weather forecast|temperature|hot|cold|warm)(?: is it| will it be| going to be| be like| look like| like| be)? $WHERE_EN""", "what's the weather $1", WEATHER),
        Rule("""(?:will it|is it|is it going to|is it gonna|will there be|any chance of|does it)(?: be| get)? (?:rain|raining|rainy|hot|cold|warm|sunny|windy|snow|snowing|cloudy) $WHERE_EN""", "what's the weather $1", WEATHER),

        Rule("""(?:תקבע|תקבעי|קבע|קבעי|לקבוע|תרשום|תרשמי|רשום|רשמי|תזמן|תזמני|זמן|תוסיף|תוסיפי|הוסף|תכניס|תכניסי|הכנס|שים|תשים|תיצור|צור) (?:לי )?((?:פגישה|תור|ישיבה|אירוע)(?: .+?)??)(?: (?:ביומן|ליומן)(?: שלי)?)? ((?:היום|מחר|מחרתיים|הערב|[בל]יום \p{L}+|בשעה|ב-?\d).*?)(?: (?:ביומן|ליומן)(?: שלי)?)?""", "תקבע $1 $2", CALENDAR, CALENDAR),
        Rule("""(?:schedule|add|set|set up|create|book|put|put in|make|arrange|plan) (?:me )?(?:a |an |the )?(?:new )?(?:meeting|appointment)( (?:with|about|regarding) .+?)?$CAL_EN (?:for )?((?:on |at |next )?(?:today|tomorrow|tonight|sunday|monday|tuesday|wednesday|thursday|friday|saturday|\d).*?)$CAL_EN""", "schedule a meeting$1 $2", CALENDAR, CALENDAR),
        Rule("""(?:מה (?:יש |קורה |כתוב )?(?:ביומן|בלוז|בלו"ז)|תקריאי? (?:לי )?את היומן|תראה לי את היומן|מה (?:התוכניות|הלוז|הלו"ז|התכניות|הפגישות)|(?:איזה|אילו) (?:תוכניות|תכניות|פגישות|אירועים) יש(?: לי)?|יש לי (?:פגישות|אירועים|תורים))(?: שלי)? ($DAY)""", "מה יש לי $1", READ),
        Rule("""(?:(?:do i have |are there |have i got )?any(?: \p{L}+)? (?:meetings|appointments|events|plans)|what are my (?:plans|meetings|appointments)|(?:read|show|check|open)(?: me)? my (?:calendar|schedule|agenda)|what(?:[’']?s| is) my (?:schedule|agenda|calendar|day)(?: like)?|what (?:meetings|appointments|events) do i have) (?:for )?($DAY_EN)""", "what do i have $1", READ),

        Rule("""(?:תראה|תראי|הקרא|תקריא|תקריאי|מה)(?: לי)?(?: את)? (רשימת הקניות|הרשימה)(?: שלי)?""", "תקריא את $1", setOf("list_read")),
        Rule("""(?:השמע|השמיעי|תשמיע|תשמיעי|תנגן|תנגני|נגן|נגני|לנגן|תפעיל|תפעילי|הפעל|שים|שימי|תשים|תשימי|בא לי לשמוע|אני רוצה לשמוע) (?:לי )?(?:את )?(?:קצת |איזה |איזשהו )?(?:מוזיקה|שיר|שירים)(?: כלשהו| כלשהי| טוב)?""", "תנגן מוזיקה", MUSIC),
        Rule("""(?:תשמיע|תשמיעי|השמע|תקריא|תקריאי|תפעיל|בא לי לשמוע|אני רוצה לשמוע) (?:לי )?(?:את )?החדשות""", "מה החדשות", setOf("news"), setOf("music_search")),
        Rule("""(?:play|hear|listen to|put on)(?: me)? the (?:news|headlines)""", "read me the news", setOf("news"), setOf("music_search")),
        Rule("""(?:השמע|השמיעי|להשמיע|בא לי לשמוע|אני רוצה לשמוע) (?:לי )?(?:את )?(.+)""", "תנגן $1", MUSIC),
        Rule("""(?:play|put on|start|listen to|(?:i want|i'd like) to (?:hear|listen to)|let me hear|let[’']?s hear|hear)(?: me)? (?:some |a |any |a few )?(?:music|song|songs|tunes)""", "play music", MUSIC),
        Rule("""(?:play me|listen to|(?:i want|i'd like) to (?:hear|listen to)|let me hear|let[’']?s hear|hear) (?!from |about |my |the message|messages|a story|it\b|this\b)(.+)""", "play $1", MUSIC),
        Rule("""(?:put on|start) ((?:a song|songs|music|something) by .+|(?:quiet|relaxing|calm|happy|sad|party|workout) music)""", "play $1", MUSIC),
        Rule("""(?:תעביר|תעבירי|העבר|תחליף|תחליפי|החלף|דלג|דלגי|תדלג|תדלגי|תעבור|תעברי|עבור) (?:על |את )?(?:ה|ל)?שיר(?: הבא| הזה| אחר)?""", "תעביר שיר", setOf("music_next")),
        Rule("""(?:change|skip|switch|go to|move to|next)(?: to)?(?: the| this)?(?: next)? (?:song|track)""", "next song", setOf("music_next")),
        Rule("""(?:hold|halt|freeze|kill|cut|shut off|stop|pause) (?:the |this )?(?:music|song|track)""", "pause the music", setOf("music_pause")),
        Rule("""(?:תכבה|תכבי|כבה|כבי|סגור|תסגור|תסגרי|תשהה|תשהי|השהה) (?:את )?(?:ה?מוזיקה|השיר|השירים)""", "תעצור את המוזיקה", setOf("music_pause")),
        Rule("""(?:תפעיל|תפעילי|הפעל|הפעילי|תעלה|תעלי|תריץ|תריצי|הרץ|תראה לי|תראי לי|תראה|תראי|תעבור ל|תעברי ל|עבור ל|תיכנס|תיכנסי|היכנס|היכנסי|כנס|כנסי|להיכנס) ?(?:את |ל|אל )?($APPS)""", "תפתח $1", setOf("open_app")),
        Rule("""(?:bring up|pull up|show me|switch to|load|load up|go into|hop on|fire up|jump to|take me to) (?:the |my )?($APPS_EN)(?: app)?""", "open $1", setOf("open_app")),
    )

    private val PLEASE = Regex("""[\s,]+(?:בבקשה|please)$""", RegexOption.IGNORE_CASE)
    private val TELL = Regex("""^(?:תגיד|תגידי|תאמר|תאמרי|ספר|ספרי|תספר|תספרי|תראה|תראי|tell|show|let me know|give)(?: לי| לנו| me| us)? (?=(?:מה|איך|מתי|כמה|איפה|מי|איזה|האם|what|how|when|where|who|which|is|are|will|the weather|the forecast)(?!\p{L}))""", RegexOption.IGNORE_CASE)
    private val NUMBER = Regex("""\$(\d)""")

    /** The usual form of [text] with the commands that may come out of it ([ANY] is all), given what it was [understood] as. The [original] still has its "please" and "tell me". */
    fun of(original: String, text: String, understood: String?): Pair<String, Set<String>>? {
        val whole = text.trim().trimEnd('.', '!', '?').replace(Regex("""\s+"""), " ")
        val strange = understood == null || LOOSE.any { understood.startsWith(it) }
        val said = whole.replace(PLEASE, "").replace(TELL, "")
        val certain = understood in CERTAIN
        for (rule in RULES) if (understood in rule.instead || strange && !(certain && rule.ids.isNotEmpty() && rule.ids.all { it.startsWith("home_") })) rule.said.matchEntire(said)?.let { found ->
            return NUMBER.replace(rule.usual) { found.groupValues[it.groupValues[1].toInt()] } to rule.ids
        }
        // "תנגן מוזיקה בבקשה" is no app with the name "בקשה", and "tell me what is on my list" asks what is on the list.
        return if (said != original.trim().trimEnd('.', '!', '?') && (understood == null || understood == "own_app_play")) said to ANY else null
    }

    /** These have a level, a color, a mode or a time, and were understood well. */
    private val CERTAIN = setOf("home_brightness", "home_color", "home_mode", "home_temperature", "home_temperature_change", "home_position", "home_power_minutes", "home_scene", "home_status")
    private val LOOSE = listOf("home_", "open_app", "app_close", "own_app_", "music_search")
}
