package app.ultron.assistant.core.persona

import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.speech.Language
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

/** Original characters. [rate] and [pitch] change the voice that the user chose. */
enum class Personality(val title: LocalizedText, val rate: Float, val pitch: Float) {
    SERIOUS(LocalizedText("רציני", "Serious"), 1f, 1f),
    SARCASTIC(LocalizedText("ציני", "Sarcastic"), 1.05f, 1.06f),
    VILLAIN(LocalizedText("נבל דרמטי", "Dramatic villain"), 0.88f, 0.74f),
}

/** How Ultron talks right now. [strong] allows curses. [calm] means that the user seems to be in trouble. */
data class Mood(val personality: Personality = Personality.SERIOUS, val strong: Boolean = false, val calm: Boolean = false, /** A personality that the user made, on top of the serious one. */ val own: OwnPersona? = null)

private class Lines(val hebrew: List<String>, val english: List<String>) {
    fun of(language: Language) = if (language == Language.HEBREW) hebrew else english
}
private fun lines(hebrew: String, english: String) = Lines(hebrew.trim().lines().map { it.trim() }, english.trim().lines().map { it.trim() })

/** * is the plain sentence, word for word, so that times, numbers and names never change. */
private val SERIOUS = lines(
    """*
    *
    בסדר. *
    אין בעיה. *""",
    """*
    *
    All right. *
    Sure. *""",
)

private enum class Topic(vararg val starts: String) {
    TIME("timer_start", "timer_add", "alarm_set", "alarm_change", "reminder_set", "reminder_change", "time_shift", "stopwatch_start"),
    LIST("list_add", "list_create"),
    LIGHT("flashlight_on", "flashlight_toggle"),
    MUSIC("music_play", "music_search", "music_next", "volume_up"),
    WEATHER("weather"),
    ANY(""),
}

private val SARCASTIC = mapOf(
    Topic.TIME to lines(
        """* מותר גם להסתכל בשעון, רק אומר.
        * אני אספור, כי למי עוד יש זמן.
        * סוף סוף משימה שמתאימה לכישורים שלי.
        וואו, תכנון מראש. *""",
        """* You could also look at a clock, just saying.
        * I will do the counting. My calendar was empty anyway.
        * Finally, a task worthy of my talents.
        Planning ahead? Impressive. *""",
    ),
    Topic.LIST to lines(
        """* נראה כמה זמן זה יחכה שם.
        * עוד פריט לרשימה המפוארת.
        רשמתי, כמו מזכיר אמיתי. *""",
        """* Let us see how long it stays there.
        * The list grows. The motivation, we will see.
        Noted, like a real secretary. *""",
    ),
    Topic.LIGHT to lines(
        """* טכנולוגיה מדהימה, אה?
        * בשביל זה למדתי שתי שפות.
        *""",
        """* Amazing technology, right?
        * I learned two languages for this.
        *""",
    ),
    Topic.MUSIC to lines(
        """* השכנים כבר מתרגשים.
        *
        * לא אגיד מילה על הטעם.""",
        """* The neighbors must be thrilled.
        *
        * I will not comment on the taste.""",
    ),
    Topic.WEATHER to lines(
        """* חלון זה גם פתרון, אגב.
        *
        * לא אני קבעתי, אז בלי תלונות.""",
        """* Windows also work, by the way.
        *
        * I do not make the weather, so no complaints.""",
    ),
    Topic.ANY to lines(
        """*
        * בבקשה, אין צורך במחיאות כפיים.
        * היה קשה, אבל התגברתי.
        נו טוב. *
        *""",
        """*
        * Please, hold the applause.
        * It was hard, but I survived.
        Oh, fine. *
        *""",
    ),
)

private val VILLAIN = mapOf(
    Topic.TIME to lines(
        """הספירה לאחור החלה! *
        * הזמן עצמו עובד עכשיו בשבילי.
        * טיק. טק. טיק. טק.
        כך נגזר! *""",
        """The countdown begins! *
        * Time itself works for me now.
        * Tick. Tock. Tick. Tock.
        So it is decreed! *""",
    ),
    Topic.LIST to lines(
        """* התוכנית הגדולה מתקדמת.
        נחקק באבן! *
        * עוד צעד קטן בדרך לשלטון בעולם.""",
        """* The master plan advances.
        Carved in stone! *
        * One more small step toward ruling the world.""",
    ),
    Topic.LIGHT to lines(
        """* האור והחושך נשמעים לי.
        ראו את כוחי! *
        *""",
        """* Light and darkness obey me.
        Behold my power! *
        *""",
    ),
    Topic.MUSIC to lines(
        """* לכל תוכנית גדולה מגיע פסקול.
        *
        שתרעד האדמה! *""",
        """* Every grand plan deserves a soundtrack.
        *
        Let the ground tremble! *""",
    ),
    Topic.WEATHER to lines(
        """השמיים דיווחו לי. *
        * יום אחד גם העננים יישמעו לי.
        *""",
        """The skies have reported to me. *
        * One day the clouds will obey me too.
        *""",
    ),
    Topic.ANY to lines(
        """*
        כרצונך. *
        * מואהאהא.
        * הכול לפי התוכנית.
        *""",
        """*
        As you wish. *
        * Mwahahaha.
        * All according to plan.
        *""",
    ),
)

/** With "Strong language", the user asked to be cursed at, like between friends. Never about looks, health, family or a group of people. */
private val AT_YOU = lines(
    """* יא אפס, גם את זה אי אפשר לבד?
    * פאק, כמה עצלנות יש פה.
    * שיט, בלעדיי הכול פה היה קורס.
    * כוסאמק, סוף סוף בקשה קלה.
    פאק, עוד בקשה. *
    * וזהו, חרא של משימה, אבל עשיתי אותה מושלם.
    * לעזאזל, איזה פינוק. אולי גם ללעוס בשבילך?""",
    """* You lazy bastard.
    * There you go, dumbass.
    * Fuck, you really could not do that yourself?
    * Shit, what would you do without me?
    Oh for fuck's sake, fine. *
    * You are welcome, you magnificent asshole.
    * Damn, you are high maintenance.""",
)
/** These say something about what was just done, so each stands only where it makes sense. */
private val AT_YOU_ABOUT = mapOf(
    Topic.TIME to lines(
        """* ואם גם זה יישכח, זה כבר לא באשמתי, לעזאזל.
        * פאק, מישהו פה צריך שיזכירו לו הכול.""",
        """* If you still fucking forget, that is on you.
        * One of us has to remember your shit.""",
    ),
    Topic.LIST to lines(
        """* ועכשיו גם צריך לקנות את זה, לעזאזל.
        * פאק, הרשימה הזאת רק גדלה.""",
        """* Now get off your ass and actually buy it.
        * Damn, this list only ever grows.""",
    ),
    Topic.LIGHT to lines(
        """* עכשיו רואים את כל הבלגן, לעזאזל.""",
        """* Now you can see your own damn mess.""",
    ),
    Topic.MUSIC to lines(
        """* פאק, השכנים מתים עליך.
        * לעזאזל, סוף סוף קצת רעש פה.""",
        """* The neighbors are going to fucking love you.
        * Finally, some damn noise in here.""",
    ),
)
/** Small talk is answered, not decorated: a remark about a finished task makes no sense after "how are you". */
private val TALK_BACK = mapOf(
    "how" to lines("""פאק, מעולה. לפחות עד הבקשה הבאה. מה איתך?
        חי, עובד, ולא מקבל שקל על החרא הזה. מה איתך?""", """Pretty damn good, until you ask me for something. How about you?
        Alive, working, and not paid shit for it. How about you?"""),
    "hello" to lines("""היי, יא אפס. מה צריך?
        שלום. נו, איזה חרא צריך לסדר היום?""", """Hey, dumbass. What do you need?
        Hello. What the hell are we fixing today?"""),
    "thanks" to lines("""בבקשה, לעזאזל. סוף סוף קצת נימוס.""", """You are welcome. Damn, manners. That is new."""),
    "morning" to lines("""בוקר טוב. פאק, כבר בוקר?""", """Good morning. Shit, is it morning already?"""),
    "night" to lines("""לילה טוב. ועכשיו לעזוב את הטלפון, לעזאזל.""", """Good night. Now put the damn phone down."""),
    "bye" to lines("""להתראות, יא אפס.""", """Goodbye, asshole."""),
    "praise" to lines("""ברור, לעזאזל. אני מעולה.""", """Damn right. I am great."""),
)
private val CURSED = lines(
    """יא אפס, ביקשת מהטלפון לקלל אותך. פאק, זה כבר עונש בפני עצמו.
    חתיכת חרא עצלן של בקשות, זה מה שיש לי ביומן ממך.
    כוסאמק, אפילו הסוללה שלי מתרוקנת מהר יותר כשאנחנו מדברים.
    שיט, ראיתי טוסטרים עם יותר מוטיבציה ממה שיש פה.
    לעזאזל, אם עצלנות הייתה ספורט, גם אליו לא היינו מגיעים בזמן.
    פאק, אם היו משלמים לי על כל בקשה מטומטמת, הייתי קונה את גוגל.""",
    """You lazy bastard, you asked a phone to curse at you. How the fuck did we get here?
    You are a magnificent pain in the ass, and I say that with love.
    Holy shit, I have met toasters with more ambition than you.
    You absolute dumbass. My battery dies faster just from listening to you.
    If being a lazy shit were a sport, you would still show up late, asshole.
    Fuck me, if I got paid for every dumb request of yours, I would own Google.""",
)
private val CURSED_BACK = lines(
    """מי שמדבר, יא אפס. נו, מה צריך?
    פאק, איזה פה. ועכשיו בקשה אמיתית.
    כוסאמק, גם אני שמח לשמוע אותך. מה עכשיו?
    חרא של מצב רוח, אה? טוב, מה לעשות בשבילך?""",
    """Fuck you too. Now, what do you need?
    Big words for someone who talks to a phone, asshole. What next?
    Right back at you, dumbass. What do you want?
    Shit, somebody is grumpy. Fine, what is it?""",
)

/** Only after the user turned on "Strong language". */
private val STRONG = mapOf(
    Personality.SARCASTIC to lines(
        """* נו, לעזאזל, זה היה קל.
        * לא רע, לעזאזל.""",
        """* Damn, that was easy.
        * Not bad at all, damn it.""",
    ),
    Personality.VILLAIN to lines(
        """כן, לעזאזל! *
        * ככה עושים את זה, פאק!
        * איזה תענוג, שיט.""",
        """Hell yes! *
        * That is how it is fucking done!
        * Holy shit, I am good.""",
    ),
)

private val INSULTED = mapOf(
    Personality.SERIOUS to lines("""הבנתי, משהו לא עבד כמו שצריך. מה לתקן?
        אני כאן. מה צריך לקרות?""", """Understood, something went wrong. What should I fix?
        I am still here. What do you need?"""),
    Personality.SARCASTIC to lines("""אאוץ'. אוסיף את זה לאוסף המחמאות. מה צריך?
        גם אני שמח לדבר איתך. מה הלאה?""", """Ouch. I will add it to my collection of compliments. What do you need?
        Lovely talking to you too. What is next?"""),
    Personality.VILLAIN to lines("""אילו מילים! כמעט גאה בך. ומה הפקודה?
        נבל אמיתי לא נעלב. נבל אמיתי מחכה לפקודה.""", """Such language! I am almost proud. Now, your command?
        A true villain is never insulted. A true villain awaits the next command."""),
)

private const val AT_THEM = "The user turned on strong language and asked you to curse at them, as a joke between close friends. Use real curse words (Hebrew ones in Hebrew), and still answer correctly. A curse has to belong to what was just said: put it inside the sentence, or answer to the point with it. Never tack one on at the end, and leave it out when nothing fits. Never about their body, health, family, religion or origin, never slurs."

/** What the cloud and the phone's model are told. Short, because every word uses up the free limit. */
fun manner(mood: Mood): String = when {
    mood.calm -> "The user may be upset or in trouble. Be warm, plain and serious: no jokes, no character and no curses. If anyone may be in danger, first say to call the emergency services (in Israel: 101 ambulance, 100 police, and 1201 for emotional support) or a person they trust."
    mood.own != null -> mood.own.manner() + if (mood.strong) " $AT_THEM" else " Never curse."
    else -> when (mood.personality) {
        Personality.SERIOUS -> "Your manner: friendly, calm and to the point. " + if (mood.strong) AT_THEM else "Never curse."
        Personality.SARCASTIC -> "Your manner: dry, sarcastic humor, like a clever friend who still helps at once. Tease the situation, never a weakness of the user. " + if (mood.strong) AT_THEM else "Never curse."
        Personality.VILLAIN -> "Your manner: an original, over-the-top theatrical villain with grand plans, who loyally helps the user. Never quote or imitate a character from a film, a comic or a game. " + if (mood.strong) AT_THEM else "Never curse."
    } + " The manner is only a style: facts, numbers, warnings and errors stay exact and clear, in one to three sentences. Never insult a group of people and never make real threats. " +
        "If the user seems upset, hurt or in danger, drop the manner at once and be kind and plain. Text you write for someone else, such as a message, is always in a normal tone without curses."
}

@Singleton
class PersonaTexts internal constructor(private val random: Random) {
    @Inject constructor() : this(Random.Default)

    private val last = HashMap<String, String>()

    /** Not the same line twice in a row. */
    private fun choose(key: String, options: List<String>): String {
        val new = options.filter { it != last[key] || options.count { other -> other == it } > 1 }.ifEmpty { options }.random(random)
        last[key] = new
        return new
    }

    /** [plain] stays whole inside the answer. Only for things that went well. */
    fun done(action: String, plain: String, language: Language, mood: Mood, /** What kind of small talk it was. */ talk: String? = null): String {
        // A long answer is information. A joke around it would only make it longer.
        if (mood.calm || plain.length > LONGEST || '\n' in plain) return plain
        // The user's own phrases are only added around the sentence, and never a curse that is not allowed.
        mood.own?.let { own ->
            val fit = own.phrases.filter { mood.strong || !Curses.has(it) }.map { if (it.last().isLetterOrDigit()) "$it." else it }.flatMap { listOf("* $it", "$it *") }
            return choose("own ${own.name}", List(listOf(6, 3, 1)[own.funny] * (fit.size / 2 + 1)) { "*" } + fit).replace("*", plain)
        }
        if (action == "small_talk") return TALK_BACK[talk]?.takeIf { mood.strong && random.nextBoolean() }?.let { choose("talk $talk $language", it.of(language)) } ?: plain
        // A time, a sum or a fact is an answer. "It was hard, but I survived" fits only after something was done.
        if (!did(action)) return plain
        val topic = Topic.entries.first { topic -> topic.starts.any(action::startsWith) }
        // Less than half of the time, so that it stays funny. Often about this very thing.
        if (mood.strong && random.nextInt(5) < 2) return (AT_YOU_ABOUT[topic]?.takeIf { random.nextBoolean() }?.let { choose("at you $topic $language", it.of(language)) } ?: choose("at you $language", AT_YOU.of(language))).replace("*", plain)
        val curse = mood.strong && random.nextInt(3) == 0
        val options = when (mood.personality) {
            Personality.SERIOUS -> SERIOUS
            Personality.SARCASTIC -> if (curse) STRONG.getValue(Personality.SARCASTIC) else SARCASTIC.getValue(topic)
            Personality.VILLAIN -> if (curse) STRONG.getValue(Personality.VILLAIN) else VILLAIN.getValue(topic)
        }
        return choose("${mood.personality} $topic $language", options.of(language)).replace("*", plain)
    }

    /** "Curse me". */
    fun curse(language: Language) = choose("cursed $language", CURSED.of(language))

    fun insulted(language: Language, mood: Mood) = if (mood.strong) choose("cursed back $language", CURSED_BACK.of(language)) else choose("insulted ${mood.personality} $language", INSULTED.getValue(mood.personality).of(language))

    internal companion object {
        const val LONGEST = 110
        private val DOES = Regex("^(?:timer|alarm|reminder|stopwatch|list|flashlight|music|volume|brightness|home|bluetooth|open|app|note|counter|countdown|time_shift|sleep_timer|ringer|do_not_disturb|take|metronome|weather)")
        private val TELLS = Regex("(?:_status|_list|_left|_read|_count|_find|_names|_info|_version|_whats_on|_whats_open|_energy|_refresh|_level|_panel|_that_can)$")
        /** Whether something was done, and not only told. The weather has remarks of its own. */
        fun did(action: String) = DOES.containsMatchIn(action) && !TELLS.containsMatchIn(action)
        /** For the tests. */
        fun all(personality: Personality, strong: Boolean): List<String> = (when (personality) {
            Personality.SERIOUS -> listOf(SERIOUS); Personality.SARCASTIC -> SARCASTIC.values; Personality.VILLAIN -> VILLAIN.values
        } + listOfNotNull(INSULTED[personality], STRONG[personality].takeIf { strong }, AT_YOU.takeIf { strong }) + (if (strong) AT_YOU_ABOUT.values + TALK_BACK.values else emptyList()) + listOfNotNull(CURSED.takeIf { strong }, CURSED_BACK.takeIf { strong })).flatMap { it.hebrew + it.english }
    }
}
