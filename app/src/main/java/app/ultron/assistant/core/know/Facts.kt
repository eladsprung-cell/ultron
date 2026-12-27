package app.ultron.assistant.core.know

import app.ultron.assistant.core.action.LocalizedText

/** Things that stay true. Anything that changes with the years, such as populations and records of people, is not here. */
object Facts {
    private fun t(hebrew: String, english: String) = LocalizedText(hebrew, english)
    val all: Map<String, LocalizedText> = mapOf(
        "tallest_mountain" to t("האוורסט, 8,849 מטר מעל פני הים.", "Mount Everest, 8,849 metres above sea level."),
        "deepest_ocean" to t("שקע מריאנה באוקיינוס השקט, כ-11 קילומטר עומק.", "The Mariana Trench in the Pacific, about 11 kilometres deep."),
        "largest_ocean" to t("האוקיינוס השקט.", "The Pacific Ocean."),
        "largest_country" to t("רוסיה, כ-17 מיליון קמ\"ר.", "Russia, about 17 million square kilometres."),
        "smallest_country" to t("קריית הוותיקן, פחות מחצי קמ\"ר.", "Vatican City, less than half a square kilometre."),
        "largest_continent" to t("אסיה.", "Asia."),
        "smallest_continent" to t("אוסטרליה.", "Australia."),
        "largest_desert" to t("אנטארקטיקה, כי מדבר הוא מקום שכמעט לא יורדים בו משקעים. המדבר החם הגדול ביותר הוא הסהרה.", "Antarctica, because a desert is a place with almost no rain or snow. The largest hot desert is the Sahara."),
        "longest_river" to t("לפי רוב המקורות הנילוס, כ-6,650 קילומטר. יש מדידות שלפיהן האמזונס ארוך ממנו.", "The Nile by most sources, about 6,650 kilometres. Some measurements put the Amazon first."),
        "lowest_place" to t("חוף ים המלח, יותר מ-430 מטר מתחת לפני הים.", "The shore of the Dead Sea, more than 430 metres below sea level."),
        "continents" to t("שבע: אסיה, אפריקה, אמריקה הצפונית, אמריקה הדרומית, אנטארקטיקה, אירופה ואוסטרליה.", "Seven: Asia, Africa, North America, South America, Antarctica, Europe and Australia."),
        "oceans" to t("חמישה: השקט, האטלנטי, ההודי, הדרומי והארקטי.", "Five: the Pacific, Atlantic, Indian, Southern and Arctic."),
        "planets" to t("שמונה: חמה, נוגה, כדור הארץ, מאדים, צדק, שבתאי, אורנוס ונפטון.", "Eight: Mercury, Venus, Earth, Mars, Jupiter, Saturn, Uranus and Neptune."),
        "largest_planet" to t("צדק.", "Jupiter."),
        "smallest_planet" to t("חמה.", "Mercury."),
        "closest_planet" to t("חמה.", "Mercury."),
        "moon_distance" to t("כ-384,400 קילומטר בממוצע.", "About 384,400 kilometres on average."),
        "sun_distance" to t("כ-150 מיליון קילומטר בממוצע.", "About 150 million kilometres on average."),
        "earth_around" to t("כ-40,075 קילומטר לאורך קו המשווה.", "About 40,075 kilometres around the equator."),
        "light_speed" to t("299,792 קילומטר בשנייה.", "299,792 kilometres per second."),
        "sound_speed" to t("כ-343 מטר בשנייה באוויר של 20 מעלות.", "About 343 metres per second in air at 20 degrees Celsius."),
        "boiling_water" to t("100 מעלות צלזיוס בגובה פני הים. גבוה בהרים, פחות.", "100 degrees Celsius at sea level. Lower high in the mountains."),
        "freezing_water" to t("0 מעלות צלזיוס.", "0 degrees Celsius."),
        "body_temperature" to t("בערך 37 מעלות צלזיוס, וזה משתנה קצת מאדם לאדם ובמשך היום.", "About 37 degrees Celsius. It differs a little between people and during the day."),
        "body_bones" to t("206 אצל רוב המבוגרים.", "206 in most adults."),
        "teeth" to t("32 אצל מבוגר, כולל שיני הבינה. לילדים יש 20 שיני חלב.", "32 in an adult, with the wisdom teeth. Children have 20 milk teeth."),
        "largest_animal" to t("הלווייתן הכחול. הוא יכול להגיע ל-30 מטר.", "The blue whale. It can reach 30 metres."),
        "largest_land_animal" to t("הפיל האפריקאי.", "The African elephant."),
        "fastest_animal" to t("הבז הנודד, יותר מ-300 קמ\"ש בצלילה. ביבשה, הצ'יטה.", "The peregrine falcon, over 300 km/h in a dive. On land, the cheetah."),
        "tallest_animal" to t("הג'ירפה.", "The giraffe."),
        "spider_legs" to t("שמונה.", "Eight."),
        "insect_legs" to t("שש.", "Six."),
        "rainbow" to t("אדום, כתום, צהוב, ירוק, תכלת, כחול וסגול.", "Red, orange, yellow, green, blue, indigo and violet."),
        "pi" to t("3.14159265 בערך.", "About 3.14159265."),
        "alphabet_en" to t("26.", "26."),
        "alphabet_he" to t("22, ועוד 5 אותיות סופיות.", "22, and 5 more shapes for the end of a word."),
        "year_days" to t("365, ובשנה מעוברת 366.", "365, and 366 in a leap year."),
        "moon_landing" to t("ב-20 ביולי 1969, במשימת אפולו 11. ניל ארמסטרונג היה הראשון.", "On July 20, 1969, with Apollo 11. Neil Armstrong was first."),
        "world_war_two" to t("מ-1939 עד 1945.", "From 1939 to 1945."),
        "world_war_one" to t("מ-1914 עד 1918.", "From 1914 to 1918."),
        "israel_founded" to t("ב-14 במאי 1948, ה' באייר תש\"ח.", "On May 14, 1948."),
        "egg" to t("ממים רותחים: כ-6 דקות לביצה רכה, 8 לחצי קשה, ו-10 עד 12 לקשה.", "From boiling water: about 6 minutes for a soft egg, 8 for a medium one, and 10 to 12 for a hard one."),
        "color_green" to t("כחול וצהוב.", "Blue and yellow."), "color_orange" to t("אדום וצהוב.", "Red and yellow."), "color_purple" to t("אדום וכחול.", "Red and blue."),
    )

    class Element(val symbol: String, val number: Int, val name: LocalizedText)
    val elements: List<Element> = """H 1 מימן hydrogen|He 2 הליום helium|Li 3 ליתיום lithium|Be 4 בריליום beryllium|B 5 בור boron|C 6 פחמן carbon|N 7 חנקן nitrogen|O 8 חמצן oxygen|F 9 פלואור fluorine|Ne 10 ניאון neon|Na 11 נתרן sodium|Mg 12 מגנזיום magnesium|Al 13 אלומיניום aluminium|Si 14 צורן silicon|P 15 זרחן phosphorus|S 16 גופרית sulfur|Cl 17 כלור chlorine|Ar 18 ארגון argon|K 19 אשלגן potassium|Ca 20 סידן calcium|Ti 22 טיטניום titanium|Cr 24 כרום chromium|Mn 25 מנגן manganese|Fe 26 ברזל iron|Co 27 קובלט cobalt|Ni 28 ניקל nickel|Cu 29 נחושת copper|Zn 30 אבץ zinc|Ga 31 גליום gallium|As 33 ארסן arsenic|Se 34 סלניום selenium|Br 35 ברום bromine|Kr 36 קריפטון krypton|Ag 47 כסף silver|Cd 48 קדמיום cadmium|Sn 50 בדיל tin|I 53 יוד iodine|Xe 54 קסנון xenon|Ba 56 בריום barium|W 74 טונגסטן tungsten|Pt 78 פלטינה platinum|Au 79 זהב gold|Hg 80 כספית mercury|Pb 82 עופרת lead|Rn 86 ראדון radon|Ra 88 רדיום radium|U 92 אורניום uranium|Pu 94 פלוטוניום plutonium"""
        .split('|').map { line -> line.split(' ').let { (symbol, number, hebrew, english) -> Element(symbol, number.toInt(), LocalizedText(hebrew, english)) } }
    fun element(name: String): Element? = name.trim().trimEnd('?', '.').lowercase().let { said -> elements.firstOrNull { said == it.name.hebrew || said.removePrefix("ה") == it.name.hebrew || said == it.name.english || said == "aluminum" && it.symbol == "Al" || said == "sulphur" && it.symbol == "S" } }
    fun bySymbol(symbol: String): Element? = symbol.trim().trimEnd('?', '.').let { said -> elements.firstOrNull { it.symbol.equals(said, ignoreCase = true) } }
}
