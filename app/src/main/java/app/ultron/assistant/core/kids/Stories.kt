package app.ultron.assistant.core.kids

import kotlin.random.Random
import kotlinx.coroutines.flow.MutableStateFlow

/** A hero of the stories. Every Hebrew hero is "he", and the child is spoken to in the past tense, which is written the same for boys and girls. */
class Hero(
    val key: Regex, val hebrew: String, val english: String, val hebrewName: String, val englishName: String, val hebrewPlace: String, val englishPlace: String,
    val hebrewWish: String, val englishWish: String, val hebrewTry: String, val englishTry: String, val hebrewEnd: String, val englishEnd: String,
)

/** Bedtime stories from ready-made parts, all written for this app. Nothing scary or sad, no AI and no internet. */
object Stories {
    /** True while a story is told, for the night look. */
    val telling = MutableStateFlow(false)

    private fun k(words: String) = Regex(words, RegexOption.IGNORE_CASE)
    val HEROES = listOf(
        Hero(k("dragon|דרקון"), "דרקון קטן וירוק", "a small green dragon", "ניצוץ", "Spark", "בעמק ירוק, בין גבעות עגולות כמו כריות", "in a green valley, between hills as round as pillows",
            "לנשוף בועות סבון צבעוניות במקום עשן", "to blow colorful soap bubbles instead of smoke", "נשף בזהירות, אבל יצא רק ענן קטן בצורת כבשה", "blew very carefully, but only a little cloud shaped like a sheep came out",
            "נשף לאט לאט, ומאות בועות עלו לשמיים, אדומות, כחולות וזהובות", "blew slowly, slowly, and hundreds of bubbles rose into the sky, red, blue and gold"),
        Hero(k("football|soccer|ball|goal|כדורגל|כדור|משחק"), "ארנב קטן שאהב כדורגל", "a little rabbit who loved football", "קופצי", "Hoppy", "במגרש קטן ליד היער, עם דשא רך ושערים מענפים", "on a small field by the forest, with soft grass and goals made of branches",
            "לבעוט את הכדור ישר אל השער במשחק של החיות", "to kick the ball straight into the goal in the animals' game", "בעט, אבל הכדור התגלגל לצד השני ונעצר ליד ברווז מנומנם", "kicked, but the ball rolled the other way and stopped beside a sleepy duck",
            "נשם עמוק, בעט, והכדור התגלגל לאט וישר עד לתוך השער, וכל החיות מחאו כפיים", "took a deep breath and kicked, and the ball rolled slowly and straight into the goal, and all the animals clapped"),
        Hero(k("space|rocket|robot|star|moon|חלל|רובוט|כוכב|ירח|חללית"), "רובוט קטן וכסוף", "a small silver robot", "פיפ", "Pip", "בתחנה שקטה בין הכוכבים, עם חלון עגול גדול", "in a quiet station between the stars, with a big round window",
            "להדליק מחדש כוכב אחד קטן שנרדם מוקדם מדי", "to light up one little star that had fallen asleep too early", "ניגב את הכוכב במטלית רכה, אבל הכוכב רק פיהק והמשיך לישון", "wiped the star with a soft cloth, but the star only yawned and slept on",
            "שר לכוכב שיר שקט, והכוכב פתח עין אחת, חייך, והתחיל לזרוח באור חם", "sang the star a quiet song, and the star opened one eye, smiled, and began to shine with a warm light"),
        Hero(k("sea|dolphin|fish|ocean|beach|ים|דולפין|דג"), "דולפין קטן וכחול", "a little blue dolphin", "גלי", "Wavy", "במפרץ רגוע, שבו המים צלולים כמו זכוכית", "in a calm bay, where the water is as clear as glass",
            "לאסוף צדפים ולעשות מהם פעמון שמנגן ברוח", "to collect shells and make a chime that plays in the wind", "קשר את הצדפים באצות, אבל הן החליקו וצפו להן לדרכן", "tied the shells with seaweed, but they slipped and floated away",
            "קשר את הצדפים בקשר מיוחד, והרוח ניגנה בהם מנגינה רכה", "tied the shells with a special knot, and the wind played a soft tune with them"),
        Hero(k("cat|kitten|חתול"), "חתול קטן ואפור", "a small gray cat", "פיצי", "Pitzi", "על גג חמים, מעל רחוב שקט עם עציצים", "on a warm roof, above a quiet street with flower pots",
            "למצוא את המקום הנעים ביותר בעולם לנמנם בו", "to find the coziest place in the world for a nap", "התכרבל בתוך עציץ, אבל הפרחים דגדגו לו באף", "curled up in a flower pot, but the flowers tickled his nose",
            "גילה שהמקום הנעים ביותר הוא שמיכה רכה, ליד חברים טובים", "found out that the coziest place is a soft blanket, next to good friends"),
        Hero(k("dino|דינוזאור"), "דינוזאור קטן עם צוואר ארוך", "a little dinosaur with a long neck", "דינו", "Dino", "ביער עתיק, עם עצים גבוהים ונחל מפכפך", "in an old forest, with tall trees and a bubbling stream",
            "להגיע אל העלה המתוק שבראש העץ הגבוה ביותר", "to reach the sweet leaf at the top of the tallest tree", "נמתח ונמתח, אבל העלה נשאר גבוה ורק רקד ברוח", "stretched and stretched, but the leaf stayed high and only danced in the wind",
            "עלה על סלע שטוח, נמתח עוד קצת, וקטף את העלה, וחילק אותו לכולם", "climbed on a flat rock, stretched a little more, picked the leaf, and shared it with everyone"),
        Hero(k("train|car|truck|רכבת|קטר|מכונית|משאית"), "קטר קטן ואדום", "a little red engine", "טוטו", "Toto", "בתחנה קטנה עם שעון עגול וספסל כחול", "at a small station with a round clock and a blue bench",
            "להביא חלומות טובים לכל התחנות לפני הלילה", "to bring good dreams to all the stations before night", "צפר חזק מדי, וכל החלומות התעופפו מהקרון כמו נוצות", "whistled too loudly, and all the dreams flew out of the wagon like feathers",
            "נסע לאט ובשקט, ובכל תחנה השאיר חלום אחד ליד כל כרית", "went slowly and quietly, and at every station left one dream beside each pillow"),
        Hero(k("forest|bear|animal|יער|דוב|חיה|חיות"), "דוב קטן וחום", "a little brown bear", "דובי", "Honey", "במערה קטנה ונעימה, עם שטיח של עלים", "in a cozy little cave, with a carpet of leaves",
            "להכין עוגת דבש לכל החברים ביער", "to bake a honey cake for all the friends in the forest", "ערבב מהר מדי, והקמח כיסה אותו עד שנראה כמו דוב קוטב", "stirred too fast, and the flour covered him until he looked like a polar bear",
            "ערבב לאט ובסבלנות, והעוגה יצאה זהובה וריחנית", "stirred slowly and patiently, and the cake came out golden and smelled wonderful"),
    )

    private val HEBREW: List<List<String>> = listOf(
        listOf(
            "ערב אחד, {n}, כשהשמיים היו סגולים והציפורים כבר אמרו זו לזו לילה טוב, יצאת לטיול מיוחד. לא טיול ברגליים, אלא טיול בדמיון. עצמת עיניים, נשמת עמוק, והגעת לשם: {p}.",
            "לפני הרבה לילות, או אולי רק לפני לילה אחד, קרה דבר נחמד. {n}, מצאת דלת קטנה בצבע זהב. מאחורי הדלת חיכה מקום יפה במיוחד. הגעת לשם: {p}.",
            "{n}, הסיפור הזה מתחיל בצליל קטן: טיק, טיק, טיק. זה היה שעון של חלומות, והוא הראה לך את הדרך. הלכת אחרי הצליל, צעד ועוד צעד, עד שהגעת. הגעת לשם: {p}.",
        ),
        listOf(
            "שם גר {d}, ושמו {h}. הוא הסתכל עליך בעיניים גדולות וחייך. \"שלום {n},\" אמר, \"חיכיתי בדיוק לך.\" הושטת לו יד, ומאותו רגע הייתם חברים.",
            "פתאום שמעת צחוק קטן. מאחורי שיח הציץ {d}. \"קוראים לי {h},\" אמר בקול רך. \"ואני יודע שקוראים לך {n}, כי הרוח סיפרה לי.\" צחקתם שניכם, וישבתם זה ליד זה.",
            "על אבן שטוחה ישב {d} ושר לעצמו שיר. כשראה אותך, הוא הפסיק וקד קידה קטנה. \"{n}! איזה כיף שבאת. אני {h}. רוצים לעשות משהו ביחד?\" הנהנת בראש, והוא קפץ משמחה.",
        ),
        listOf(
            "\"יש לי חלום,\" לחש {h}. \"אני רוצה {w}. זה חלום קטן, אבל בשבילי הוא גדול.\" חשבת רגע ואמרת: \"חלומות קטנים הם הכי נעימים. ננסה ביחד.\"",
            "{h} סיפר לך סוד: כבר הרבה זמן הוא רצה {w}. \"לבד זה קצת קשה,\" אמר. אמרת לו שביחד הכול קל יותר, והאוזניים שלו זזו משמחה.",
        ),
        listOf(
            "אז ניסיתם. {h} {t}. לרגע היה שקט, ואז התחלתם לצחוק, צחוק ארוך וטוב. \"לא נורא,\" אמרת, \"כל דבר טוב לוקח קצת זמן.\"",
            "בפעם הראשונה {h} {t}. הוא הסתכל עליך, ואתם צחקתם יחד. ידעת מה לומר: \"בפעם הראשונה רק לומדים. בפעם השנייה כבר יודעים קצת יותר.\"",
            "{h} התרכז, ספר עד שלוש, ו... הוא {t}. \"אופס,\" אמר. \"אופס זו מילה מצוינת,\" אמרת, \"היא אומרת שניסינו.\" ושניכם הרגשתם טוב.",
        ),
        listOf(
            "אז הגיע צב זקן וחכם, שהלך לאט כי לא מיהר לשום מקום. \"אתם יודעים,\" אמר, \"אני תמיד מגיע, כי אני אף פעם לא ממהר. נשימה אחת, ואז עוד אחת.\" נשמתם יחד איתו, לאט, פנימה והחוצה.",
            "על ענף ישבה ינשופה עם משקפיים עגולים. \"הו הו,\" אמרה, \"סוד קטן: מי שעושה דברים ברוגע, מגלה שהם נעשים קלים.\" אמרתם לה תודה, והיא קרצה לכם וסידרה את הנוצות.",
            "גחלילית אחת עפה סביבכם והאירה את הדרך. \"בואו אחריי,\" זמזמה, \"אבל לאט, כדי שלא נפספס שום דבר יפה.\" הלכתם אחריה, והאור הקטן שלה היה חם ונעים.",
        ),
        listOf(
            "בדרך ראיתם פרחים שנסגרים לקראת הלילה, ונחל ששר לאבנים שיר ערש. כל דבר סביבכם נעשה שקט יותר. ספרתם יחד כוכבים: אחד, שניים, שלושה, ארבעה, חמישה.",
            "עברתם על גשר קטן מעץ, והוא חרק כאילו אמר שלום. מתחתיו המים זרמו לאט, ובתוכם השתקף הירח. נופפתם לירח, והוא נופף בחזרה, ככה לפחות זה נראה.",
            "ישבתם לנוח על דשא רך. {h} חילק איתך עוגייה, חצי לך וחצי לו. היא הייתה חמה ומתוקה. הרוח עברה בין העצים ואמרה: ששש, ששש.",
        ),
        listOf(
            "ואז הגיע הרגע. ניסיתם שוב, והפעם ברוגע. {h} {e}. \"הצלחנו!\" קרא {h}. \"לא רק אני. שנינו ביחד. {n}, בלי העזרה שלך זה לא היה קורה.\"",
            "\"עכשיו,\" לחשת, \"לאט ובשקט.\" {h} חייך אליך, ואז {e}. עמדתם והסתכלתם, והלב של שניכם היה מלא בשמחה חמה ושקטה.",
        ),
        listOf(
            "כל החברים באו לראות. הצב הביא תה חם, והגחליליות עשו עיגול של אור. לא הייתה מסיבה רועשת, אלא מסיבה שקטה, מהסוג שבו כולם יושבים קרוב ומחייכים.",
            "{h} נתן לך מתנה קטנה: אבן חלקה שזוהרת בחושך. \"כשרוצים להיזכר בי,\" אמר, \"חושבים עליה, והיא מאירה מבפנים.\" שמת אותה בכיס, ליד הלב.",
            "שרתם יחד שיר קצר, שהמילים שלו היו רק \"תודה\" ו\"לילה טוב\". מישהו פיהק, ואז עוד מישהו, ואפילו הירח פיהק פיהוק גדול ועגול.",
        ),
        listOf(
            "ואז, {n}, חזרת הביתה בלי שום מאמץ, כמו שחוזרים מחלום. המיטה חיכתה לך, רכה וחמימה. אי שם, {p}, גם {h} עצם עיניים. הוא חשב עליך וחייך. לילה טוב, {n}. חלומות מתוקים.",
            "{h} ליווה אותך עד הדלת הזהובה. \"נתראה בחלום,\" לחש. חזרת אל הכרית שלך, והשמיכה חיבקה אותך. הנשימה נעשתה איטית, והעיניים כבדות ונעימות. לילה טוב, {n}. הכול שקט, והכול בסדר.",
            "הלילה כיסה את הכול בשמיכה כחולה. {h} נרדם ראשון, ועל הפנים שלו היה חיוך. ועכשיו גם אצלך שקט ונעים. מחר יהיה יום חדש, עם הרפתקה חדשה. לילה טוב, {n}. שינה מתוקה.",
        ),
    )
    private val ENGLISH: List<List<String>> = listOf(
        listOf(
            "One evening, {n}, when the sky was purple and the birds were already saying good night to each other, you went on a special trip. Not a trip with your feet, but a trip in your imagination. You closed your eyes, took a deep breath, and there you were: {p}.",
            "Many nights ago, or maybe only one night ago, something nice happened. {n}, you found a tiny golden door. Behind the door a very beautiful place was waiting. It was {p}.",
            "{n}, this story begins with a little sound: tick, tick, tick. It was a clock of dreams, and it showed you the way. You followed the sound, step by step, until you arrived. It was {p}.",
        ),
        listOf(
            "That was the home of {d}, and his name was {h}. He looked at you with big eyes and smiled. \"Hello {n},\" he said, \"I was waiting for a friend just like you.\" You held out your hand, and from that moment you were friends.",
            "Suddenly you heard a tiny laugh. From behind a bush peeked {d}. \"My name is {h},\" he said in a soft voice. \"And I know you are {n}, because the wind told me.\" You both laughed and sat down side by side.",
            "On a flat stone sat {d}, singing to himself. When he saw you he stopped and made a little bow. \"{n}! How nice that you came. I am {h}. Shall we do something together?\" You nodded, and he jumped for joy.",
        ),
        listOf(
            "\"I have a dream,\" whispered {h}. \"I want {w}. It is a small dream, but for me it is big.\" You thought for a moment and said: \"Small dreams are the nicest ones. Let's try together.\"",
            "{h} told you a secret: for a long time he had wanted {w}. \"Alone it is a little hard,\" he said. You told him that together everything is easier, and his ears wiggled with joy.",
        ),
        listOf(
            "So you tried. {h} {t}. For a moment it was quiet, and then you both began to laugh, a long and happy laugh. \"Never mind,\" you said, \"every good thing takes a little time.\"",
            "The first time, {h} {t}. He looked at you, and you laughed together. You knew what to say: \"The first time we only learn. The second time we already know a little more.\"",
            "{h} concentrated, counted to three, and... he {t}. \"Oops,\" he said. \"Oops is an excellent word,\" you said. \"It means that we tried.\" And you both felt good.",
        ),
        listOf(
            "Then along came a wise old turtle, who walked slowly because he was in no hurry. \"You know,\" he said, \"I always arrive, because I never rush. One breath, and then another.\" You breathed with him, slowly, in and out.",
            "On a branch sat an owl with round glasses. \"Hoo hoo,\" she said, \"a little secret: when we do things calmly, they become easy.\" You thanked her, and she winked and tidied her feathers.",
            "A firefly flew around you and lit the way. \"Follow me,\" she hummed, \"but slowly, so that we do not miss anything beautiful.\" You followed her, and her little light was warm and cozy.",
        ),
        listOf(
            "On the way you saw flowers closing for the night, and a stream singing a lullaby to the stones. Everything around you grew quieter. Together you counted stars: one, two, three, four, five.",
            "You crossed a small wooden bridge, and it creaked as if it were saying hello. Below it the water flowed slowly, with the moon shining in it. You waved to the moon, and it waved back, or so it seemed.",
            "You sat down to rest on soft grass. {h} shared a cookie with you, half for you and half for him. It was warm and sweet. The wind passed between the trees and said: shhh, shhh.",
        ),
        listOf(
            "And then the moment came. You tried again, and this time calmly. {h} {e}. \"We did it!\" called {h}. \"Not just me and not just you. We did. {n}, without your help it would not have happened.\"",
            "\"Now,\" you whispered, \"slowly and quietly.\" {h} smiled at you, and then he {e}. You stood and watched, and both your hearts were full of warm, quiet joy.",
        ),
        listOf(
            "All the friends came to see. The turtle brought warm tea, and the fireflies made a circle of light. It was not a noisy party but a quiet one, the kind where everyone sits close and smiles.",
            "{h} gave you a small present: a smooth stone that glows in the dark. \"When you want to remember me,\" he said, \"think of it, and it will shine from inside.\" You put it in your pocket, close to your heart.",
            "Together you sang a short song, and its only words were \"thank you\" and \"good night\". Somebody yawned, and then somebody else, and even the moon gave a big round yawn.",
        ),
        listOf(
            "And then, {n}, you came home without any effort, the way we come back from a dream. Your bed was waiting, soft and warm. Far away, {p}, {h} closed his eyes too. He thought of you and smiled. Good night, {n}. Sweet dreams.",
            "{h} walked you to the golden door. \"See you in a dream,\" he whispered. You came back to your pillow, and the blanket hugged you. Your breath became slow, and your eyes heavy and cozy. Good night, {n}. Everything is quiet, and everything is well.",
            "The night covered everything with a blue blanket. {h} fell asleep first, with a smile on his face. And now it is quiet and cozy for you too. Tomorrow is a new day, with a new adventure. Good night, {n}. Sleep tight.",
        ),
    )

    fun hero(topic: String): Hero? = HEROES.find { it.key.containsMatchIn(topic) }

    fun tell(hero: Hero, name: String?, hebrew: Boolean, random: Random = Random): String {
        val called = name ?: if (hebrew) "כוכב קטן" else "my friend"
        return (if (hebrew) HEBREW else ENGLISH).joinToString("\n\n") { parts ->
            parts.random(random).replace("{n}", called).replace("{h}", if (hebrew) hero.hebrewName else hero.englishName).replace("{d}", if (hebrew) hero.hebrew else hero.english).replace("{p}", if (hebrew) hero.hebrewPlace else hero.englishPlace)
                .replace("{w}", if (hebrew) hero.hebrewWish else hero.englishWish).replace("{t}", if (hebrew) hero.hebrewTry else hero.englishTry).replace("{e}", if (hebrew) hero.hebrewEnd else hero.englishEnd)
        }
    }
}
