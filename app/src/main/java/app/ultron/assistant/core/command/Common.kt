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
    private const val PLACE = """(?:(?!$MORE) (?:ב|של )(?:(?!$MORE).)+)?"""
    private const val PLACE_EN = """(?:(?!$MORE) (?:in|of|at) (?:(?!$MORE).)+)?"""
    private const val LIGHT = """(ה?(?:אור|אורות|מנורה|מנורות|נורה|נורות|תאורה)$PLACE)"""
    private const val LIGHT_EN = """((?:light|lights|lamp|lamps)$PLACE_EN)"""
    private const val COLOR = """אדום|כחול|ירוק|צהוב|לבן|סגול|ורוד|כתום|תכלת|טורקיז"""
    private const val LAMP = """(ה?(?:אור|אורות|מנורה|מנורות|נורה|נורות|תאורה|מזגן|מזגנים|דוד|מאוורר|חימום|תנור)$PLACE)"""
    private const val LAMP_EN = """((?:light|lights|lamp|lamps|ac|a/c|air conditioner|air conditioning|boiler|fan|heater|heating)$PLACE_EN)"""
    private const val BLIND = """(ה?(?:תריס|תריסים|וילון|ווילון|וילונות|ווילונות)$PLACE)"""
    private const val BLIND_EN = """((?:blind|blinds|shutter|shutters|curtain|curtains)$PLACE_EN)"""
    private const val BRIGHT = """(?:לי )?(?:את )?(?:ה?בהירות(?: של)?(?: ה?מסך)?|ה?תאורה של המסך|תאורת המסך)"""
    private const val BRIGHT_EN = """(?:the |my )?(?:screen |phone |display )?brightness"""
    private const val ONLY_ON = """(?:הפעל|הפעילי|תפעיל|תפעילי|להפעיל|הדלק|הדליקי|תדליק|תדליקי|להדליק|תפתח|תפתחי|פתח|פתחי|חבר|תחבר|תחברי)"""
    private const val ONLY_OFF = """(?:כבה|כבי|תכבה|תכבי|לכבות|סגור|סגרי|תסגור|תסגרי|לסגור|תפסיק|תפסיקי|נתק|נתקי|תנתק|תנתקי|לנתק|בטל|בטלי|תבטל|תבטלי|לבטל)"""
    private const val WIFI = """ה? ?(?:wi-?fi|וו?יי? ?-?פיי?|וואי ?פיי?)"""
    private const val BLUE = """ה? ?(?:bluetooth|בלוטו?ס|בלוטו?ת['’]?|בלו ?טות['’]?)"""
    private const val SPOT = """(?:ה?נקודה ה?חמה|ה?הוטספוט|ה?נקודת גישה)"""
    private const val PLANE = """(?:מצב )?(?:ה?טיסה|מטוס)"""
    private const val NOT_NOW = """(?:מצב )?(?:נא לא להפריע|אל תפריע|אל תפריעו)"""
    private const val QUIET = """(?:מצב )?(?:ה?שקט|שקטה|השתק|השתקה)"""
    private const val CAL_EN = """(?: (?:in|on|to|into) (?:my|the) calendar)?"""

    private val AT_HOME = Regex("$LAMP|$LAMP_EN|$BLIND|$BLIND_EN", RegexOption.IGNORE_CASE)
    fun isAtHome(name: String) = AT_HOME.matches(name.trim().removePrefix("the "))

    /** Any command may come out. */
    val ANY = emptySet<String>()
    private val CALENDAR = setOf("calendar_add"); private val READ = setOf("calendar_read"); private val WEATHER = setOf("weather"); private val HOME = setOf("home_power")
    private val LINK = setOf("open_connection", "phone_switch", "open_settings"); private val RING = setOf("ringer_mode", "volume_mute"); private val DND = setOf("do_not_disturb")
    private val GO = setOf("navigate", "waze_home", "waze_work")
    private val MUSIC = setOf("music_play", "music_search")
    private val MESSAGE = setOf("message_send"); private val VOLUME = setOf("volume_set")

    private const val MINUTES_EN = """two|three|four|five|ten|fifteen|twenty|thirty|forty|forty[- ]five|\d{1,2}"""

    val RULES = listOf(
        // A timer for five is five minutes. Hebrew has a word of its own for hours, "שעתיים", so this is no guess.
        Rule("""((?:(?:$WRITE|$ON|תפעיל|תפעילי|הפעל|תכוון|תכווני) )?(?:לי )?(?:את ה)?טיימר) (?:ל-? ?|של )?(\d{1,2}|חמש|עשר|עשרים|שלושים|ארבעים|חמישים)""", "$1 ל-$2 דקות", setOf("timer_start"), setOf("timer_start", "music_search")),
        Rule("""((?:(?:set|start|put|make|give me|create)(?: me)? )?(?:a |the )?timer) (?:for |to |of )?($MINUTES_EN)""", "$1 for $2 minutes", setOf("timer_start"), setOf("timer_start")),
        Rule("""(.*)(?:כל יום|כל הימים)(.*?),? (?:חוץ|מלבד|פרט) (?:מ|ל)?(?:יום |ב|ל)?שבת(.*)""", "$1בימים ראשון עד שישי$2$3", setOf("alarm_set", "reminder_set"), setOf("alarm_set", "reminder_set")),
        Rule("""(.*)(?:כל יום|כל הימים)(.*?),? (?:חוץ|מלבד|פרט) (?:מ|ל)?(?:סוף ה?שבוע|סופ["״]?ש|שישי ו?שבת|יום שישי ו?שבת)(.*)""", "$1בימים ראשון עד חמישי$2$3", setOf("alarm_set", "reminder_set"), setOf("alarm_set", "reminder_set")),
        Rule("""(.*)every ?day(.*?),? (?:except|but|but not|besides)(?: for)?(?: on)? saturdays?(.*)""", "$1sunday to friday$2$3", setOf("alarm_set", "reminder_set"), setOf("alarm_set", "reminder_set")),
        Rule("""let me (?:sleep|rest|snooze) (?:for )?(?:another )?(.+?)(?: more)? (minutes?|hours?)(?: more)?""", "snooze for $1 $2", setOf("alarm_snooze")),
        Rule("""(?:תרשום|תרשמי|רשום|תכתוב|תכתבי|תכניס|תכניסי|תשים|תשימי) (?:לי )?(?:ביומן|ליומן) (?:את )?(.+)""", "תוסיף ליומן $1", setOf("calendar_add"), setOf("list_add")),
        Rule("""כמה זמן (?:נשאר |יש )?(?:לי )?(?:עד|לפני) ה?(?:פגישה|אירוע|ישיבה)(?: הבאה?| שלי)*|(?:how long|how much time)(?: is left| do i have)? (?:until|till|before) my (?:next )?(?:meeting|appointment|event)""", "מתי הפגישה הבאה", setOf("calendar_next")),
        Rule("""(?:איפה יש|יש|תמצא לי|תמצאי לי|חפש לי) (?:פה|כאן) (.+?)(?: (?:טוב|טובה|פתוח|פתוחה))*(?: עכשיו| כרגע)?""", "$1 בסביבה", setOf("maps_search")),
        Rule("""(בית מרקחת|סופרמרקט|סופר|מסעדה|בית קפה|קיוסק|מכולת|תחנת דלק|כספומט|פיצרייה|מאפייה) (?:פתוח|פתוחה)(?: עכשיו| כרגע| היום| בשבת)?""", "$1 בסביבה", setOf("maps_search")),
        Rule("""(?:where can i (?:eat|get|find)|is there|are there any) (?:a |an |some |any )?(?:good |open )?(pharmacy|supermarket|restaurant|cafe|coffee shop|gas station|atm|pizza place|bakery|bar|hospital|hotel)s?(?: open)?(?: here| around| around here| nearby| near me| now)*""", "$1 nearby", setOf("maps_search"), setOf("maps_search")),
        Rule("""(message|text|write to|tell) (.+?) on (whatsapp|telegram) (?:that |saying )?(.+)""", "send a $3 to $2 saying $4", setOf("message_send"), setOf("message_send")),
        Rule("""(?:תענה|תעני|ענה|עני|תשיב|תשיבי|תגיב|תגיבי) ל(?:ה?הודעה|הודעה)(?: ה?אחרונה)? (?:ש|עם )?(.+)""", "תענה לו ש$1", setOf("message_reply"), setOf("message_reply")),
        // What was forgotten at home, and small changes of what is heard.
        Rule("""(?:אוי[, ]+)?(?:אני )?שכחתי לכבות את (.+)""", "תכבה את $1", setOf("home_power", "flashlight_off")),
        Rule("""(?:oh no[, ]+)?i (?:forgot|didn[’']?t remember) to (?:turn|switch) off (.+)""", "turn off $1", setOf("home_power", "flashlight_off")),
        Rule("""(?:האם )?(?:כיביתי|השארתי|הדלקתי|סגרתי) את (ה?.+?)(?: (?:דולק|דולקת|פתוח|פתוחה))?""", "האם $1 דולק", setOf("home_status")),
        Rule("""did i (?:turn off|switch off|leave|turn on|close) (?:the |my )?(.+?)(?: on| open)?""", "is the $1 on", setOf("home_status")),
        Rule("""(?:תוריד|תורידי|תנמיך|תנמיכי) (?:לי )?(?:קצת|טיפה)(?: יותר)?|(?:קצת|טיפה) (?:יותר )?(?:שקט|חלש|נמוך)(?: יותר)?""", "תנמיך", setOf("volume_down"), setOf("home_close")),
        Rule("""(?:תעלה|תעלי|תרים|תרימי|תגביר|תגבירי) (?:לי )?(?:קצת|טיפה)(?: יותר)?|(?:קצת|טיפה) (?:יותר )?(?:חזק|גבוה)(?: יותר)?""", "תגביר", setOf("volume_up"), setOf("home_open")),
        Rule("""(?:תשים|תשימי|שים|שימי|תנגן|תנגני) (?:לי )?(?:שיר (?:אקראי|רנדומלי|כלשהו)|(?:את )?ה?(?:פלייליסט|רשימת ההשמעה|מוזיקה|שירים) שלי)""", "תנגן מוזיקה", MUSIC, setOf("music_search")),
        Rule("""(?:play )?(?:a )?(?:random song|random music|my playlist|my music|my songs)""", "play music", MUSIC, setOf("music_search")),
        Rule("""((?:music|songs|a playlist) (?:for|to) .+)""", "play $1", MUSIC),
        Rule("""(?:תמשיך|תמשיכי|תפעיל|תפעילי) את הפודקאסט(?: שלי)?""", "תמשיך את המוזיקה", setOf("music_play")),
        Rule("""(?:תשים|תשימי|שים|שימי|תשמיע|תפעיל) (?:לי )?(פודקאסט(?: .+)?)""", "תנגן $1", MUSIC),
        Rule("""(?:תעשה|תעשי|תשים|תשימי|שים|אני רוצה) (?:לי )?(?:את ה)?אור (?:בצבע )?ב?(אדום|כחול|ירוק|צהוב|סגול|ורוד|כתום|לבן) (ב.+)""", "תצבע את האור $2 ב$1", setOf("home_color")),
        Rule("""(?:תעשה|תעשי|תשים|תשימי|שים|אני רוצה) (?:לי )?(?:את ה)?אור (?:בצבע )?ב?(אדום|כחול|ירוק|צהוב|סגול|ורוד|כתום|לבן)""", "תצבע את האור ב$1", setOf("home_color")),
        Rule("""(?:יש לי |נשאר לי )?כמה (?:דיסק|מקום|אחסון|זיכרון) (?:פנוי )?(?:יש|נשאר)(?: לי)?(?: פנוי)?(?: בטלפון)?""", "כמה מקום פנוי", setOf("storage_status")),
        Rule("""(?:תפעיל|תפעילי|להפעיל|תאתחל|תאתחלי)(?: את הטלפון)? מחדש|תאתחל את הטלפון|(?:restart|reboot)""", "restart the phone", emptySet(), setOf("home_power", "open_app")),
        Rule("""(?:כמה זה|מה זה|תחשב|תחשבי)?\s*(\d+(?:\.\d+)?) ?(?:%|אחוז|אחוזים) (?:של )?טיפ (?:על|מ-?|מתוך) ?(\d[\d.,]*)(?: שקל(?:ים)?| ש"?ח| ₪)?""", "כמה זה $1 אחוז מ-$2", setOf("percent_of")),
        Rule("""(?:how much is|what[’']?s|calculate)?\s*(?:a |an )?(\d+(?:\.\d+)?) ?(?:%|percent) tip (?:on|for|of) \$?(\d[\d.,]*)(?: dollars| shekels)?""", "what is $1 percent of $2", setOf("percent_of")),
        Rule("""(?:כמה זה|כמה שווה|מה השער של|כמה עולה) ה?(דולר|יורו|אירו|לירה שטרלינג|ליש"?ט|פרנק|ין)(?: היום| עכשיו)?""", "שער ה$1", setOf("currency")),
        Rule("""(?:please )?(?:don[’']?t let me (?:sleep|oversleep) (?:past|after|later than)|make sure i[’']?m up (?:by|at)|i (?:have to|must|need to) (?:be up|get up|wake up) (?:by|at|before)) (.+)""", "wake me at $1", setOf("alarm_set")),
        Rule("""(?:אל תתן|אל תיתן|אל תתני|אל תיתני) לי לישון (?:אחרי|מעבר ל-?|יותר מ-?) ?(.+)""", "תעיר אותי ב$1", setOf("alarm_set")),
        Rule("""(?:am i|is (?:my |the )?phone|is it) charging|(?:אני|הטלפון|זה) (?:ב)?טעינה|(?:הטלפון|זה) נטען""", "battery status", setOf("battery_status")),
        Rule("""(?:open|launch|start) my camera""", "open the camera", emptySet(), setOf("open_app")),
        Rule("""(?:say (?:that|it) again|repeat(?: that| it)?)[, ]+(?:but )?(?:slower|slowly|louder|more slowly)|(?:תגיד|תגידי|תחזור על) (?:את )?זה (?:שוב|עוד פעם) (?:לאט|יותר לאט|לאט יותר|בקול)""", "say that again", setOf("say_again")),
        Rule("""what(?: is|[’']?s) the date (?:on |of )?((?:next |this )?(?:sun|mon|tues|wednes|thurs|fri|satur)day)""", "what day is $1", setOf("weekday_of")),
        Rule("""what day (?:of the week )?(?:was|is|will be) (?:it on )?((?:january|february|march|april|may|june|july|august|september|october|november|december) \d.*)""", "what day of the week is $1", setOf("weekday_of")),
        // A time that has no hour: what to do is kept, and Ultron asks when.
        Rule("""(?:please )?remind me (?:after|before|when|at|during|on my|in my) (?!an?\b|noon|midnight|\d)(?:.{2,30}?) (to (?!me\b).+)""", "remind me $1", setOf("reminder_set")),
        Rule("""(?:turn |switch )?(?:my |the )?(bluetooth|wi-?fi|hotspot|location|gps) (on|off)""", "turn $2 $1", setOf("open_connection", "phone_switch"), setOf("home_power", "open_app")),
        Rule("""(?:the )?((?:kitchen|bedroom|living ?room|bathroom|hall(?:way)?|kids'? room|dining room|office|balcony|porch|garage) (?:lights?|lamp|fan|ac|air conditioner|heater)) (on|off)""", "turn $2 the $1", setOf("home_power"), setOf("open_app")),
        Rule("""(?:מה (?:המצב של|מצב) הסוללה|כמה סוללה יש)[, ]+.{3,40}""", "מה מצב הסוללה", setOf("battery_status"), setOf("home_status")),
        Rule("""ה?מסך (?:הזה )?(?:חשוך|כהה) (?:מדי|מידי|לי)?[, ]*(?:אני )?(?:לא|בקושי) (?:רואה|רואים)(?: כלום| טוב)?""", "תגביר את הבהירות", setOf("brightness_up"), setOf("brightness_up", "flashlight_on")),
        // Around what is meant: "what's going on with the weather", "enough with the music", "check if I have messages".
        Rule("""(?:מה (?:הולך|קורה|המצב) עם|תבדוק(?:י)?(?: לי)? את|תראה לי את|מה עם) מזג ה?אוויר(.*)""", "מה מזג האוויר$1", setOf("weather")),
        Rule("""(?:check|look up|what[’']?s (?:going on|up) with|how about) the weather(.*)""", "what's the weather$1", setOf("weather")),
        Rule("""(?:תפסיק(?:י)?|די|מספיק|תגמור|תגמרי) (?:כבר )?עם ה(?:מוזיקה|שיר|שירים)(?: הזה| הזאת)?""", "תעצור את המוזיקה", setOf("music_pause")),
        Rule("""(?:enough|stop it|that[’']?s enough) (?:with|of) the (?:music|song|songs)""", "pause the music", setOf("music_pause")),
        Rule("""(?:יש )?(?:מצב|אפשר|בוא|בואי) (?:ל|נשמע |נשים )(?:קצת )?(?:מוזיקה|שירים|שיר)""", "תנגן מוזיקה", MUSIC),
        Rule("""נשמע (?:קצת )?(?:מוזיקה|שירים|שיר)""", "תנגן מוזיקה", MUSIC),
        Rule("""נשים (.+)""", "תשים $1", setOf("timer_start", "alarm_set", "music_play", "music_search")),
        Rule("""(?:אם )?יש לי (?:איזה )?(?:הודעות|התראות)(?: חדשות)?""", "תקריא לי את ההודעות", setOf("notifications_read", "messages_read")),
        Rule("""(?:if|do|if there are) (?:i have|there are)?\s*(?:any )?(?:new )?(?:messages|notifications|texts)""", "read my notifications", setOf("notifications_read", "messages_read")),
        Rule("""(?:שים|שימי|תשים|תשימי|תוסיף|תוסיפי|תרשום|תרשמי) (?:לי )?תזכורת על (.+)""", "תזכיר לי $1", setOf("reminder_set"), setOf("reminder_set")),
        Rule("""ב?איזה יום (יהיה|היה|יוצא|נופל) ה?-?(\d{1,2} ב.+)""", "איזה יום יהיה ה$2", setOf("weekday_of")),
        Rule("""(?:תבחר|תבחרי|בחר|בחרי|תחליט|תחליטי) (?:בשבילי|במקומי|לי):? (.+ או .+)""", "תבחר בין $1", setOf("pick_one")),
        Rule("""(?:pick|choose|decide) for me:? (.+ or .+)""", "pick between $1", setOf("pick_one")),
        // The unit people here know, when none was said.
        Rule("""(?:how (?:much|many|long|far|hot|heavy) (?:is|are)|what(?:[’']?s| is)) (\d+(?:[.,]\d+)?) (miles?)""", "convert $1 $2 to km", setOf("unit_convert")),
        Rule("""(?:how (?:much|many|long|far|hot|heavy) (?:is|are)|what(?:[’']?s| is)) (\d+(?:[.,]\d+)?) ((?:feet|foot|ft))""", "convert $1 $2 to meters", setOf("unit_convert")),
        Rule("""(?:how (?:much|many|long|far|hot|heavy) (?:is|are)|what(?:[’']?s| is)) (\d+(?:[.,]\d+)?) (inch(?:es)?)""", "convert $1 $2 to cm", setOf("unit_convert")),
        Rule("""(?:how (?:much|many|long|far|hot|heavy) (?:is|are)|what(?:[’']?s| is)) (\d+(?:[.,]\d+)?) (yards?)""", "convert $1 $2 to meters", setOf("unit_convert")),
        Rule("""(?:how (?:much|many|long|far|hot|heavy) (?:is|are)|what(?:[’']?s| is)) (\d+(?:[.,]\d+)?) ((?:lbs?|pounds? in weight))""", "convert $1 $2 to kg", setOf("unit_convert")),
        Rule("""(?:how (?:much|many|long|far|hot|heavy) (?:is|are)|what(?:[’']?s| is)) (\d+(?:[.,]\d+)?) ((?:oz|ounces?))""", "convert $1 $2 to grams", setOf("unit_convert")),
        Rule("""(?:how (?:much|many|long|far|hot|heavy) (?:is|are)|what(?:[’']?s| is)) (\d+(?:[.,]\d+)?) ((?:degrees )?fahrenheit)""", "convert $1 $2 to celsius", setOf("unit_convert")),
        Rule("""(?:how (?:much|many|long|far|hot|heavy) (?:is|are)|what(?:[’']?s| is)) (\d+(?:[.,]\d+)?) (gallons?)""", "convert $1 $2 to liters", setOf("unit_convert")),
        Rule("""(?:כמה (?:זה |הם )?|מה זה )(\d+(?:[.,]\d+)?) (מיילים|מייל)""", "$1 $2 לקילומטר", setOf("unit_convert")),
        Rule("""(?:כמה (?:זה |הם )?|מה זה )(\d+(?:[.,]\d+)?) (רגליים|רגל|פיט)""", "$1 $2 למטר", setOf("unit_convert")),
        Rule("""(?:כמה (?:זה |הם )?|מה זה )(\d+(?:[.,]\d+)?) (אינצ'ים|אינץ'?|אינצים)""", "$1 $2 לסנטימטר", setOf("unit_convert")),
        Rule("""(?:כמה (?:זה |הם )?|מה זה )(\d+(?:[.,]\d+)?) (יארדים|יארד)""", "$1 $2 למטר", setOf("unit_convert")),
        Rule("""(?:כמה (?:זה |הם )?|מה זה )(\d+(?:[.,]\d+)?) (ליברות|ליברה|פאונד במשקל)""", "$1 $2 לקילו", setOf("unit_convert")),
        Rule("""(?:כמה (?:זה |הם )?|מה זה )(\d+(?:[.,]\d+)?) (אונקיות|אונקיה|אונקייה)""", "$1 $2 לגרם", setOf("unit_convert")),
        Rule("""(?:כמה (?:זה |הם )?|מה זה )(\d+(?:[.,]\d+)?) ((?:מעלות )?פרנהייט)""", "$1 $2 לצלזיוס", setOf("unit_convert")),
        Rule("""(?:כמה (?:זה |הם )?|מה זה )(\d+(?:[.,]\d+)?) (גלונים|גלון)""", "$1 $2 לליטר", setOf("unit_convert")),
        Rule("""מה הגובה של (\d+) (?:סנטימטר|ס["״]?מ|סנטים) ב(?:רגל|רגליים|פיט)""", "$1 סנטימטר לרגל", setOf("unit_convert")),
        Rule("""(?:תחלק|תחלקי|חלק|חלקי) (\d+(?:[.,]\d+)?) (?:ב-? ?|ל-? ?)(\d+(?:[.,]\d+)?)""", "כמה זה $1 חלקי $2", setOf("calculate")),
        Rule("""(?:binary|the binary) (?:of|for) (\d+)""", "write $1 in binary", setOf("number_write")),
        Rule("""(?:i want|i[’']?d like|i need|let me) to (?:talk|speak) (?:to|with) (?!you|someone|somebody|a |an |the |ultron|gemini)([\p{L} ]{2,30})""", "call $1", setOf("call_contact")),
        Rule("""get me ((?:my )?(?:mom|mum|mommy|dad|daddy|wife|husband|brother|sister|boss|grandma|grandpa))(?: on the phone)?""", "call $1", setOf("call_contact")),
        Rule("""(?:אני )?(?:רוצה|צריך|צריכה|חייב|חייבת) לדבר עם (?!אולטרון|מישהו|מישהי|נציג|שירות)([\p{L} ]{2,30})""", "תתקשר ל$1", setOf("call_contact")),
        Rule("""(?:תשיג|תשיגי|השג|תחייג|תחייגי|חייג) (?:לי )?(?:את |ל)?(אמא|אבא|סבא|סבתא|אשתי|בעלי|אחי|אחותי)(?: בטלפון)?""", "תתקשר ל$1", setOf("call_contact")),
        Rule("""(?:כבר )?יש (?:לי|לנו) (?:כבר (?:את ה)?([\p{L} ]+))""", "קניתי $1", setOf("list_check")),
        Rule("""we already have (?:the |some )?([\p{L} ]+)""", "i bought $1", setOf("list_check")),
        Rule("""(?:תבדוק|תבדקי|בדוק|בדיקת) (?:את )?(?:ה)?מהירות (?:של )?(?:ה)?(?:אינטרנט|גלישה|רשת)""", "תחפש בגוגל בדיקת מהירות אינטרנט", setOf("web_search")),
        Rule("""(?:check|test|run|do) (?:my |the |an? )?(?:internet )?speed(?: test| of (?:my|the) internet)?|(?:internet )?speed ?test""", "search the web for internet speed test", setOf("web_search")),
        Rule("""(?:תעשה|תעשי|עשה|תעשו) שקט(?: רגע)?""", "שקט", setOf("small_talk", "stop_now")),
        Rule("""(?:(?:do i have|are there|have i got|check for) )?(?:any )?new e-?mails?|check my (?:e-?mail|e-?mails|inbox)|(?:do i have|have i got) (?:any )?(?:new )?(?:e-?)?mails?""", "open gmail", setOf("open_app")),
        Rule("""(?:יש|הגיעו|קיבלתי)(?: לי)? (?:מיילים|מייל|אימיילים|אימייל)(?: חדשים| חדש)?|(?:תבדוק|תבדקי|בדוק) (?:לי )?(?:את )?(?:ה)?(?:מיילים|מייל|אימיילים|אימייל)(?: שלי)?""", "תפתח את ג'ימייל", setOf("open_app")),
        Rule("""(?:is there(?: any)?|any|how(?:[’']?s| is)(?: the)?) (?:traffic|traffic jams)(?: now| today| right now)?""", "open waze", setOf("open_app")),
        Rule("""(?:יש|מה עם|איך|מה) (?:ה)?(?:פקקים|תנועה)(?: עכשיו| היום| בכבישים| בכביש)?""", "תפתח את וייז", setOf("open_app")),
        Rule("""(?:השיר הזה|השיר|זה) (?:גרוע|נורא|זוועה|מעצבן|משעמם|לא טוב)(?:,? (?:תעביר|תעבירי|תחליף|תחליפי|הבא))""", "תעביר שיר", setOf("music_next")),
        Rule("""(?:i (?:hate|don[’']?t like) this (?:song|track|one)|this song (?:sucks|is (?:bad|awful|terrible|boring)))(?:,? (?:skip(?: it)?|next(?: one)?))?""", "next song", setOf("music_next")),
        Rule("""(?:אני )?(?:לא אוהב|לא אוהבת|שונא|שונאת) את השיר(?: הזה)?(?:,? (?:תעביר|תעבירי|תחליף|הבא))?""", "תעביר שיר", setOf("music_next")),
        Rule("""(?:תנגן|תנגני|נגן|תשים|תשימי|שים) (?:לי )?את (?:השיר|זה|השיר הזה) (?:מהתחלה|מההתחלה|מחדש)""", "תנגן את השיר מההתחלה", setOf("music_restart"), setOf("music_search")),
        Rule("""(?:המסך |זה )?(?:בוהק|מסנוור|מסנוור אותי|בוהק מדי|חזק מדי בעיניים)""", "המסך בהיר מדי", setOf("brightness_down")),
        Rule("""(?:תנעל|תנעלי|נעל|תקבע|תקפיא) (?:את )?(?:הסיבוב|סיבוב המסך|הסיבוב של המסך)""", "תכבה את סיבוב המסך", setOf("auto_rotate"), setOf("home_lock")),
        Rule("""(?:lock|stop|freeze) (?:the )?(?:screen )?rotation|(?:lock|stop) (?:the )?screen from rotating""", "turn off auto rotate", setOf("auto_rotate"), setOf("home_lock")),
        Rule("""(?:ב?איזה|באיזה) (?:יום|תאריך) (?:יוצא |חל |יהיה |נופל )?(?:ה)?(פסח|ראש השנה|יום כיפור|סוכות|חנוכה|פורים|שבועות|ט["״]?ו בשבט|ל["״]?ג בעומר|יום העצמאות)(?: השנה)?""", "מתי $1", setOf("jewish_holiday")),
        // "How many dollars is 100 shekels": the same question turned round.
        Rule("""כמה (דולר|דולרים|יורו|שקל|שקלים|פאונד|ליש["״]?ט|ין) (?:זה|הם|שווים|יוצא|יוצאים) (\d[\d.,]*) (דולר|דולרים|יורו|שקל|שקלים|ש["״]?ח|פאונד|ליש["״]?ט|ין)""", "כמה זה $2 $3 ב$1", setOf("currency")),
        Rule("""how many (dollars|euros|shekels|pounds|yen) (?:is|are|in|for) (\d[\d.,]*) (dollars|euros|shekels|pounds|yen)""", "how much is $2 $3 in $1", setOf("currency")),
        // "In ten" is ten minutes, and never ten o'clock.
        Rule("""remind me in ($MINUTES_EN)((?: (?:to|that|about) .+)?)""", "remind me in $1 minutes$2", setOf("reminder_set"), setOf("reminder_set")),
        Rule("""wake me (?:up )?in ($MINUTES_EN)""", "wake me up in $1 minutes", setOf("alarm_set"), setOf("alarm_set")),
        Rule("""(תזכיר|תזכירי) לי (?:בעוד|עוד) (חמש|עשר|עשרים|שלושים|ארבעים|\d{1,2}) (ל\p{L}.+)""", "$1 לי בעוד $2 דקות $3", setOf("reminder_set"), setOf("reminder_set")),
        Rule("""(?!.*(?:מסך|טלפון|פלאפון))(?:תגביר|תגבירי|הגבר|הגבירי|תחזק|תחזקי|תבהיר|תבהירי) (?:קצת )?(?:לי )?(?:את )?$LIGHT(?: קצת)?""", "להבהיר את $1", setOf("home_brightness_change"), setOf("brightness_up")),
        Rule("""(?!.*(?:מסך|טלפון|פלאפון))(?:תנמיך|תנמיכי|הנמך|הנמיכי|תחליש|תחלישי|החלש|תחשיך|תחשיכי) (?:קצת )?(?:לי )?(?:את )?$LIGHT(?: קצת)?""", "להחשיך את $1", setOf("home_brightness_change"), setOf("brightness_down")),
        Rule("""(?!.*(?:screen|phone|display))(?:turn up|brighten|raise|increase) (?:the |my )?$LIGHT_EN(?: a (?:bit|little))?|(?:make|turn) (?:the |my )?$LIGHT_EN (?:a (?:bit|little) )?(?:brighter|up)""", "brighten the $1$2", setOf("home_brightness_change"), setOf("home_color")),
        Rule("""(?!.*(?:screen|phone|display))(?:turn down|darken|lower|reduce) (?:the |my )?$LIGHT_EN(?: a (?:bit|little))?|(?:make|turn) (?:the |my )?$LIGHT_EN (?:a (?:bit|little) )?(?:dimmer|darker|less bright|down)""", "darken the $1$2", setOf("home_brightness_change"), setOf("home_color")),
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
        Rule("""$ONLY_ON (?:לי )?(?:את )?$WIFI""", "תדליק את הוויי פיי", LINK),
        Rule("""$ONLY_OFF (?:לי )?(?:את )?$WIFI""", "תכבה את הוויי פיי", LINK),
        Rule("""$ONLY_ON (?:לי )?(?:את )?$BLUE""", "תדליק את הבלוטוס", LINK),
        Rule("""$ONLY_OFF (?:לי )?(?:את )?$BLUE""", "תכבה את הבלוטוס", LINK),
        Rule("""$ONLY_ON (?:לי )?(?:את )?$SPOT""", "תדליק את הנקודה החמה", LINK),
        Rule("""$ONLY_OFF (?:לי )?(?:את )?$SPOT""", "תכבה את הנקודה החמה", LINK),
        Rule("""$ONLY_ON (?:לי )?(?:את )?$PLANE""", "תדליק את מצב טיסה", LINK),
        Rule("""$ONLY_OFF (?:לי )?(?:את )?$PLANE""", "תכבה את מצב טיסה", LINK),
        Rule("""(?:activate|start|connect|open|put on|enable) (?:the |my )?(wi-?fi|bluetooth|hotspot|airplane mode|flight mode|mobile data)""", "turn on $1", LINK),
        Rule("""(?:deactivate|stop|close|kill|shut off|disconnect|cut) (?:the |my )?(wi-?fi|bluetooth|hotspot|airplane mode|flight mode|mobile data)""", "turn off $1", LINK),
        Rule("""(?:$ONLY_ON|שים|שימי|תשים|תשימי|תעבור ל|תעברי ל) ?(?:את )?(?:הטלפון על )?$NOT_NOW""", "תפעיל נא לא להפריע", DND),
        Rule("""$ONLY_OFF (?:את )?$NOT_NOW""", "תכבה נא לא להפריע", DND),
        Rule("""(?:set|put on|start|use|go to) (?:the phone to |my phone to )?(?:do not disturb|dnd)(?: mode)?""", "turn on do not disturb", DND),
        Rule("""(?:תעבור ל|תעברי ל|עבור ל|תעביר ל|תעבירי ל|$ONLY_ON |שים |תשים |תשימי |תשים על |שים על |שים את הטלפון על |תשים את הטלפון על |תעביר את הטלפון ל)(?:את )?$QUIET""", "תעביר למצב שקט", RING),
        Rule("""(?:go silent|phone on silent|phone on mute|be silent mode|silent mode(?: on)?|silent mode please)""", "put my phone on silent", RING, setOf("call_contact")),
        Rule("""silent mode off""", "turn off silent mode", setOf("ringer_mode", "volume_unmute")),
        Rule("""turn (?:the |my )?ringer on|turn on (?:the |my )?ringer|ringer on""", "turn off silent mode", setOf("ringer_mode", "volume_unmute")),
        Rule("""(?:כמה )?(?:ה?בטריי?ה|ה?סוללה)(?: שלי)?(?: נשארה| נשאר| יש| יש לי| נותרה)?|מה (?:ה?בטריי?ה|ה?סוללה)(?: שלי)?|(?:תבדוק|תבדקי|בדוק) (?:לי )?(?:את )?ה?(?:בטריי?ה|סוללה)|(?:האם )?(?:הטלפון|הפלאפון|המכשיר) (?:נטען|טוען|בטעינה)""", "כמה סוללה יש לי", setOf("battery_status")),
        Rule("""(?:battery percentage|battery percent|how(?:[’']?s| is) (?:my|the) battery(?: doing)?|how much (?:charge|power|juice)(?: do i have| is left| have i got)(?: left)?|battery please)""", "how much battery do i have", setOf("battery_status")),
        Rule("""(?:איזה|איזו|כמה) (?:ה)?שעה(?: עכשיו| אצלנו| זה| היא)?|(?:תגיד|תגידי) לי (?:את )?השעה|השעה|מה השעה (?:אצלנו|פה|כאן|בישראל)|(?:אתה |את )?(?:יודע|יודעת) מה השעה|יש לך שעה""", "מה השעה", setOf("current_time")),
        Rule("""(?:do you know |any idea )?what time it is|(?:the )?(?:current )?time|what time is it (?:here|exactly|please)""", "what time is it", setOf("current_time")),
        Rule("""(?:ב?איזה|מה) יום (?:אנחנו|זה|הוא|היום|נמצאים)|מה התאריך (?:של היום|הנוכחי|עכשיו)|איזה תאריך (?:זה|אנחנו)|(?:תגיד|תגידי) לי (?:את )?התאריך""", "מה התאריך", setOf("current_date")),
        Rule("""(?:tell me |give me )?(?:the |today[’']?s )?date|which day (?:is it|is today)|what day (?:are we|is this)""", "what day is it", setOf("current_date")),
        Rule("""(?:(?:תוביל|תובילי|קח|קחי|תיקח|תיקחי|תביא|תביאי|תנווט|תנווטי|נווט|תכוון|תכווני) (?:אותי|אותנו|לי)|איך (?:אני |אנחנו )?(?:מגיע|מגיעים|מגיעה|נוסע|נוסעת|נוסעים|להגיע|לנסוע|חוזר|חוזרת|חוזרים|אגיע)|(?:תתחיל|תתחילי|התחל|תפתח|תפתחי|פתח|תפעיל|הפעל|תעשה)(?: לי)? (?:ניווט|מסלול)|ניווט|מסלול|בואי? ניסע|ניסע|(?:תראה|תראי) לי (?:את )?ה?דרך|מה הדרך|(?:אני )?(?:רוצה|צריך|צריכה) (?:לנסוע|להגיע)) (ל.+|הביתה|אל .+)""", "תנווט $1", GO),
        Rule("""(?:(?:give|show|get|find) me )?(?:the |a )?(?:directions|way|route|navigation) (?:to|for) (.+)""", "navigate to $1", GO),
        Rule("""(?:guide me to|lead me to|direct me to|start navigation to|start navigating to|start driving to|start a route to|how can i get to|how to get to|what(?:[’']?s| is) the way to|i need directions to) (.+)""", "navigate to $1", GO),
        Rule("""(?:i want to go|i need to go|i have to go|i[’']d like to go|let[’']?s go|let[’']?s drive|i want to drive|i need to get) (?:to )?(home|(?<=to )(?!sleep|bed|the bathroom|the toilet|the home screen|settings).+)""", "navigate to $1", GO),
        Rule("""(?:קיבלתי|הגיעו|הגיעה)(?: לי)? (?:הודעות|הודעה)(?: חדשות| חדשה)?|(?:ה?הודעות|הודעה) (?:ה?חדשות|חדשה)|(?:תבדוק|תבדקי|תראה לי|תראי לי|בדוק) (?:את )?(?:ה?הודעות)(?: שלי| החדשות)?""", "יש לי הודעות", setOf("messages_read", "messages_missed")),
        Rule("""(?:check|show|show me|open up|what are|let me hear) my (?:new )?(?:messages|texts)|did i get (?:any|a) (?:new )?(?:messages|message|texts|text)|have i got (?:any )?(?:messages|texts)""", "do i have any messages", setOf("messages_read", "messages_missed")),
        Rule("""(?:איזה|אילו) התראות (?:יש|קיבלתי|הגיעו)(?: לי)?|מה (?:יש )?בהתראות""", "מה ההתראות שלי", setOf("messages_missed")),
        Rule("""(?:תעיף|תעיפי|תוריד|תורידי|העף|תמחק|תמחקי|תעלים|תפנה) (?:לי )?(?:את )?(?:כל )?ה?התראות""", "תנקה את ההתראות", setOf("notifications_dismiss")),
        Rule("""(?:delete|get rid of|remove|wipe|swipe away|clean) (?:all )?(?:of )?(?:my |the )?notifications""", "clear my notifications", setOf("notifications_dismiss")),
        Rule("""בואי? (?:נצלם|נעשה תמונה)""", "תצלם תמונה", setOf("open_camera", "camera_shoot")),
        Rule("""(?:the )?camera|(?:snap|shoot|grab) (?:a |me a )?(?:photo|picture|pic)|take a pic""", "take a photo", setOf("open_camera", "camera_shoot")),
        Rule("""screen off|turn screen off|lock screen|lock it""", "lock the screen", setOf("lock_phone")),
        Rule("""(תפתחי?|תסגרי?|תרים|תרימי|תורידי?) (?:קצת|טיפה|מעט) (את ה?.+)""", "$1 $2", setOf("home_open", "home_close", "open_app"), instead = setOf("open_app")),
        Rule("""(?:תקרר|תקררי|תצנן|תצנני) את ה(\S+)(?: בבקשה)?""", "תדליק את המזגן ב$1", setOf("home_power")),
        Rule("""(?:תחמם|תחממי|תכין|תכיני)(?: לי| לנו)? (?:את ה)?מים(?: חמים)?(?: למקלחת)?""", "תדליק את הדוד", setOf("home_power")),
        Rule("""(?:תפתח|תפתחי|פתח) (?:את )?(?:ה)?(?:ווייז|וייז|וויז|ויז) (ל\S.*)""", "נווט $1", setOf("navigate"), instead = setOf("open_app")),
        Rule("""(?:תפתח|תפתחי|פתח) (?:את )?(?:ה)?(?:ווייז|וייז|וויז|ויז) (?:הביתה|לבית)""", "קח אותי הביתה", setOf("waze_home"), instead = setOf("open_app")),
        Rule("""(?:ל|אל )מסך הבית""", "מסך הבית", setOf("go_home")),
        Rule("""(?:מה זה אומר |מה (?:ה?פירוש|המשמעות) (?:של )?(?:המילה )?|מה אומרת (?:המילה )?)(?!(?:asap|lol|omg|btw|fyi|idk|imo|imho|brb|tldr|diy|faq|rsvp|yolo|fomo|afaik)$)([a-z][a-z '-]{3,})""", "תתרגם $1 לעברית", setOf("translate"), setOf("open_app", "know_about")),
        // "Until July" is until its first day.
        Rule("""(how (?:many|long) (?:days |weeks |months )?(?:(?:are |is it )?left )?(?:until|till|to|before)) (january|february|march|april|may|june|july|august|september|october|november|december)""", "$1 $2 1", setOf("days_until", "time_left")),
        Rule("""(כמה (?:ימים|שבועות|חודשים|זמן) (?:(?:נשארו|נשאר|יש|נותרו) )?(?:עד|ל)) ?(ינואר|פברואר|מרץ|אפריל|מאי|יוני|יולי|אוגוסט|ספטמבר|אוקטובר|נובמבר|דצמבר)""", "$1 1 ב$2", setOf("days_until", "time_left")),
        Rule("""(?:תמיר|תמירי|המר|המירי) לי (\d.*)""", "תמיר $1", setOf("currency", "unit_convert")),
        Rule("""what(?: does|['’]?s| is) (?:the word )?([א-ת][א-ת '"]*?) mean(?: in english)?""", "translate $1 to english", setOf("translate")),
        Rule("""(?:תספר|תספרי|ספר|ספרי|תגיד|תגידי)(?: לי)? משהו (?:מצחיק|משעשע)|(?:עוד )?בדיחה(?: טובה)?""", "ספר לי בדיחה", setOf("joke_tell")),
        Rule("""tell (?:a|us a|another) joke|(?:have you )?got (?:any|a) (?:good )?jokes?|i want (?:to hear )?a joke""", "tell me a joke", setOf("joke_tell")),
        Rule("""(?:מה זה|כמה יוצא|כמה יוצאים|כמה עושה|כמה הם|כמה זה יוצא) (\d+(?:[.,]\d+)? ?(?:אחוז|אחוזים|%) ?(?:מ|של|מתוך).+)""", "כמה זה $1", setOf("percent_of", "calculate")),
        Rule("""(dollars?|euros?|pounds?|usd|eur|gbp|shekels?|ils) (?:to|in) (dollars?|euros?|pounds?|usd|eur|gbp|shekels?|ils)""", "how much is 1 $1 in $2", setOf("currency")),
        Rule("""(?:איך אומרים|מה זה) באנגלית (.+)""", "תתרגם $1 לאנגלית", setOf("translate")),
        Rule("""איך אומרים (.+?)(?: ל| ב)אנגלית""", "תתרגם $1 לאנגלית", setOf("translate")),
        Rule("""(?:how to say|say|how would you say|how do i say) (.+) (?:in|to) (hebrew|english|arabic|russian|french|spanish|german|italian)""", "translate $1 to $2", setOf("translate")),
        Rule("""(?:תגגל|תגגלי|גגל|גגלי|לגגל|תעשה חיפוש על|תעשי חיפוש על|תחפש באינטרנט|חיפוש) (?:לי )?(?:את )?(.+)""", "תחפש בגוגל $1", setOf("web_search")),
        Rule("""(?:look up|do a (?:google )?search (?:for|on)|search up|run a search for|search) (?!my |in |the phone|(?:it|this|that)$)(.+)""", "search the web for $1", setOf("web_search")),

        Rule("""what(?:['’]?s| is) left (?:to buy|on (?:my|the) (?:shopping |grocery )?list)|what do we need(?: from the (?:store|shop|supermarket))?|what do i need from the (?:store|shop|supermarket)""", "what is on my shopping list", setOf("list_read")),
        Rule("""(?:תסמן|תסמני|סמן|סמני) (?:ש?קניתי )?(?:את ה|את )?(?!כ)([\p{L} ]+?)(?: ברשימה)?""", "קניתי $1", setOf("list_check")),
        Rule("""(?:כבר קניתי|קניתי כבר) (?:את ה|את )?(.+)""", "קניתי $1", setOf("list_check")),
        Rule("""i(?:['’]ve)? already (?:bought|got) (?:the )?(.+)""", "i bought $1", setOf("list_check")),
        Rule("""(?:תוציא|תוציאי|הוצא|תעיף|תעיפי|תסיר|תסירי) (?:לי )?(?:את ה|את )?(.+?)(?: מהרשימה| מרשימת הקניות)""", "תמחק $1 מהרשימה", setOf("list_remove")),
        Rule("""(?:תאפס|תאפסי|תמחק|תמחקי|תרוקן|תרוקני|תנקה|תנקי|אפס) (?:לי )?(?:את )?(?:הכל מהרשימה|הכול מהרשימה|כל מה שברשימה|הרשימה|כל הרשימה)|(?:תתחיל|תתחילי|תפתח) רשימה חדשה|רשימה חדשה""", "תנקה את הרשימה", setOf("list_clear"), setOf("list_remove")),
        Rule("""(?:wipe|reset|delete everything (?:on|from|in)|remove everything (?:on|from)|clear everything (?:on|from)) (?:my |the )?(?:shopping |grocery )?list|start (?:a new|my) (?:shopping )?list(?: over)?""", "clear my shopping list", setOf("list_clear"), setOf("list_delete", "list_create", "list_remove")),
        Rule("""(?:מה|מהם|אילו) השעונים(?: המעוררים)?(?: שלי)?|(?:מתי|באיזה שעה|באיזו שעה|לאיזה שעה|לאיזו שעה) (?:ה)?שעון(?: המעורר| מעורר)?(?: שלי)?(?: מצלצל| מכוון| יצלצל| מעורר)?|(?:האם )?השעון(?: המעורר)? (?:מכוון|דולק|פועל|עובד)""", "איזה שעונים יש לי", setOf("alarm_list")),
        Rule("""when (?:does|will) (?:my|the) alarm (?:go off|ring|sound)|when is (?:my|the) (?:next )?alarm going off""", "when is my alarm", setOf("alarm_list", "next_alarm")),
        Rule("""(?:אני )?לא צריך (?:שעון|שעון מעורר|השכמה) מחר|(?:אני )?לא צריכה (?:שעון|השכמה) מחר|בלי (?:שעון|שעון מעורר|השכמה) מחר""", "אל תעיר אותי מחר", setOf("alarm_cancel", "alarm_skip")),
        Rule("""(?:i )?(?:don['’]?t need|do not need|no) (?:an |my |the )?alarm (?:for )?tomorrow""", "don't wake me up tomorrow", setOf("alarm_cancel", "alarm_skip")),
        Rule("""(?:kill|drop|clear|wipe) all (?:of )?(?:my |the )?alarms""", "cancel all my alarms", setOf("alarm_cancel_all")),
        Rule("""(?:כמה|כמה זמן) עוד(?: יש| נשאר)?(?: לטיימר| בטיימר)?|(?:האם )?(?:יש|רץ|פועל) טיימר|(?:מתי|עוד כמה זמן) (?:נגמר|מסתיים|יצלצל|מצלצל) הטיימר|(?:האם )?הטיימר (?:נגמר|עוד רץ|רץ|פועל|הסתיים)""", "כמה זמן נשאר לטיימר", setOf("timer_status")),
        Rule("""is (?:the|my) timer (?:done|running|over|finished|still running|on)|what(?:['’]?s| is) left on (?:the|my) timer|when (?:does|will|is) (?:the|my) timer (?:end|finish|done|go off|ring)|how(?:['’]?s| is) (?:the|my) timer(?: doing)?|timer status|how (?:much|many) (?:longer|time|minutes) (?:is |are )?(?:left )?(?:on|for|in) (?:the|my) timer""", "how much time is left on the timer", setOf("timer_status")),
        Rule("""(?:אני )?(?:לא צריך|לא צריכה|עזוב את|עזבי את) (?:את )?ה?טיימר|(?:תוריד|תורידי|תסגור|תסגרי|תסיר|תסירי) (?:לי )?(?:את )?ה?טיימר""", "תבטל את הטיימר", setOf("timer_cancel")),
        Rule("""(?:never ?mind|forget|kill|turn off|shut off|drop|remove|clear|i don['’]?t need) (?:the|my) timer""", "cancel the timer", setOf("timer_cancel")),
        Rule("""(?:תן לי )?עוד (.+) (?:לטיימר|בטיימר|על הטיימר)""", "תוסיף $1 לטיימר", setOf("timer_add")),
        Rule("""(?:give me |put )?(\w+) (?:more|extra) (minutes?|seconds?|hours?) (?:on|to|for) (?:the|my) timer""", "add $1 $2 to the timer", setOf("timer_add")),
        Rule("""מה (?:אני )?(?:צריך|צריכה) לזכור|מה התזכורות (?:להיום|היום|למחר|של היום)|(?:על )?מה ביקשתי (?:ממך )?שתזכיר(?:י)? לי|(?:יש )?תזכורות (?:להיום|היום)""", "איזה תזכורות יש לי", setOf("reminder_list")),
        Rule("""what did i (?:ask|tell) you to remind me(?: about| of)?|what do i (?:need|have) to remember|any reminders(?: for)?(?: today| tomorrow)?|what are you reminding me about""", "what are my reminders", setOf("reminder_list")),
        Rule("""(?:אני )?(?:לא צריך|לא צריכה|תוריד|תורידי|תסיר|תסירי|תסגור) (?:יותר )?(?:את )?ה?תזכורת""", "תבטל את התזכורת", setOf("reminder_cancel")),
        Rule("""i don['’]?t need (?:the|my|that) reminder(?: anymore)?""", "cancel the reminder", setOf("reminder_cancel")),
        Rule("""(?:תמחק|תמחקי|תנקה|תנקי|מחק) (?:לי )?(?:את )?(?:ה)?תזכורות(?: שלי)?""", "תבטל את כל התזכורות", setOf("reminder_cancel_all")),
        Rule("""(?:תגלגל|תגלגלי|גלגל|תטילי|הטל) (?:לי )?(?:את ה)?קובי+ה""", "תטיל קובייה", setOf("dice_roll")),
        Rule("""(?:a )?random number(?: please)?""", "give me a random number", setOf("random_number")),
        Rule("""(?:ספר|ספרי|תספר|תספרי|תגיד|תגידי) לי (?:משהו חדש|משהו שאני לא יודע|משהו שלא ידעתי|דבר מעניין)""", "ספר לי עובדה", setOf("fun_fact")),
        Rule("""tell me something (?:i don['’]?t know|i didn['’]?t know|new|cool)""", "tell me a fact", setOf("fun_fact")),
        Rule("""(?:תיכנס|תיכנסי|תכנס|תכנסי|תפתח|תפתחי|פתח|תראה לי|תראי לי) (?:ל|את )?ה?הגדרות(?: של)?(?: ה)?(?:טלפון|פלאפון|מכשיר)?""", "תפתח הגדרות", setOf("open_settings")),
        Rule("""(?:show me|take me to|bring up) (?:the |my )?(?:phone )?settings""", "open settings", setOf("open_settings")),
        Rule("""חסוך(?: לי)? (?:ב)?(?:סוללה|בטריה)|(?:תחסוך|תחסכי|תחסוך לי) (?:ב)?(?:סוללה|בטריה)""", "תפעיל חיסכון בסוללה", setOf("open_settings", "phone_switch")),
        Rule("""save (?:my |the )?battery|(?:power|battery) sav(?:ing|er)(?: mode)?(?: on| please)?""", "turn on battery saver", setOf("open_settings", "phone_switch")),
        Rule("""(?:באיזה|באיזו|איזה|איזו) (?:עיר|מקום|שכונה|יישוב) (?:זה|זאת|זו|אני|אנחנו)(?: נמצא(?:ים|ת)?)?|איפה אנחנו(?: נמצאים)?|מה המקום הזה""", "איפה אני", setOf("where_am_i")),
        Rule("""(?:which|what) (?:city|town|place|neighborhood|street) (?:is this|are we in|are we on|am i in)|where are we(?: now)?|what(?:['’]?s| is) this place""", "where am i", setOf("where_am_i")),
        Rule("""(?:תשמור|תשמרי|שמור) (?:לי )?(?:את )?(?:ה)?(?:מיקום|מקום) (?:של )?(?:ה)?(?:רכב|אוטו|מכונית|חניה|חנייה)""", "תשמור את החניה", setOf("parking_save")),
        Rule("""where (?:did i|have i) (?:leave|left|put) (?:the|my) car""", "where is my car", setOf("parking_find"), setOf("memory_list")),
        Rule("""(?:תצלצל|תצלצלי|צלצל) (?:ל|את )?ה?(?:טלפון|פלאפון|נייד)(?: שלי)?|(?:תשמיע|תעשה|תעשי) (?:רעש|קול|צליל)""", "איפה הטלפון שלי", setOf("find_phone"), setOf("call_contact")),
        Rule("""make (?:a |some )?(?:sound|noise)(?: so i can find you)?""", "find my phone", setOf("find_phone")),
        Rule("""(?:סתום|סתמי)(?: ת?ה?פה| את הפה)?|ש{3,}|(?:בסדר|טוב|אוקיי|אוקי) (?:די|מספיק)|שתוק|שתקי|בשקט""", "שקט", setOf("small_talk", "stop_now")),
        Rule("""quiet(?: please)?|sh{2,}|ok(?:ay)? enough""", "be quiet", setOf("small_talk", "stop_now")),

        Rule("""(?:תפעיל|תפעילי|הפעל|הפעילי|תעלה|תעלי|תריץ|תריצי|הרץ|תראה לי|תראי לי|תראה|תראי|תעבור ל|תעברי ל|עבור ל|תיכנס|תיכנסי|היכנס|היכנסי|כנס|כנסי|להיכנס) ?(?:את |ל|אל )?($APPS)""", "תפתח $1", setOf("open_app")),
        Rule("""play (spotify|youtube|youtube music)""", "open $1", setOf("open_app")),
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
        // "Search for a song in Zorba" and "play it in Zorba" name an app of the user.
        val inApp = understood?.startsWith("own_app_") == true && !PLEASE.containsMatchIn(original.trim().trimEnd('.', '!', '?'))
        for (sentence in listOf(said, original.trim().trimEnd('.', '!', '?').replace(PLEASE, "")).distinct()) for (rule in RULES) if (understood in rule.instead || strange && !(certain && rule.ids.isNotEmpty() && rule.ids.all { it.startsWith("home_") }) && !(inApp && (rule.ids == MUSIC || "web_search" in rule.ids))) rule.said.matchEntire(sentence)?.let { found ->
            return NUMBER.replace(rule.usual) { found.groupValues[it.groupValues[1].toInt()] } to rule.ids
        }
        // "תנגן מוזיקה בבקשה" is no app with the name "בקשה", and "tell me what is on my list" asks what is on the list.
        return if (said != original.trim().trimEnd('.', '!', '?') && (understood == null || understood == "own_app_play")) said to ANY else null
    }

    /** These have a level, a color, a mode or a time, and were understood well. */
    private val CERTAIN = setOf("home_brightness", "home_brightness_change", "home_color", "home_mode", "home_temperature", "home_temperature_change", "home_position", "home_power_minutes", "home_scene", "home_status")
    private val LOOSE = listOf("home_", "open_app", "app_close", "own_app_", "music_search")
}
