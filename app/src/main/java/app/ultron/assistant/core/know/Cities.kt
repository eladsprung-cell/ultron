package app.ultron.assistant.core.know

import app.ultron.assistant.core.action.LocalizedText
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Where well-known cities are, to about two kilometers. Enough for a distance in a straight line. */
internal object Cities {
    class City(val name: LocalizedText, val latitude: Double, val longitude: Double, val names: Set<String>)

    private val ALL = """
        Jerusalem|ירושלים|31.78|35.22
        Tel Aviv|תל אביב|32.08|34.78
        Haifa|חיפה|32.79|34.99
        Eilat|אילת|29.56|34.95
        Beersheba,beer sheva,be'er sheva|באר שבע|31.25|34.79
        Netanya|נתניה|32.33|34.86
        Ashdod|אשדוד|31.80|34.65
        Ashkelon|אשקלון|31.67|34.57
        Tiberias|טבריה|32.79|35.53
        Nazareth|נצרת|32.70|35.30
        Rishon LeZion,rishon|ראשון לציון,ראשון|31.97|34.80
        Petah Tikva|פתח תקווה,פתח תקוה|32.09|34.89
        Holon|חולון|32.01|34.78
        Rehovot|רחובות|31.89|34.81
        Herzliya|הרצליה|32.16|34.84
        Kfar Saba|כפר סבא|32.18|34.91
        Ra'anana|רעננה|32.18|34.87
        Hadera|חדרה|32.43|34.92
        Modiin|מודיעין|31.90|35.01
        Nahariya|נהריה|33.01|35.10
        Acre,akko|עכו|32.93|35.08
        Karmiel|כרמיאל|32.92|35.30
        Safed,tzfat|צפת|32.96|35.50
        Kiryat Shmona|קריית שמונה,קרית שמונה|33.21|35.57
        Afula|עפולה|32.61|35.29
        Beit She'an|בית שאן|32.50|35.50
        Dimona|דימונה|31.07|35.03
        Arad|ערד|31.26|35.21
        Mitzpe Ramon|מצפה רמון|30.61|34.80
        London|לונדון|51.51|-0.13
        Paris|פריז|48.86|2.35
        Berlin|ברלין|52.52|13.40
        Rome|רומא|41.90|12.50
        Milan|מילאנו|45.46|9.19
        Madrid|מדריד|40.42|-3.70
        Barcelona|ברצלונה|41.39|2.17
        Lisbon|ליסבון|38.72|-9.14
        Amsterdam|אמסטרדם|52.37|4.90
        Brussels|בריסל|50.85|4.35
        Vienna|וינה|48.21|16.37
        Prague|פראג|50.08|14.44
        Budapest|בודפשט|47.50|19.04
        Warsaw|ורשה|52.23|21.01
        Athens|אתונה|37.98|23.73
        Istanbul|איסטנבול|41.01|28.98
        Larnaca|לרנקה|34.92|33.63
        Nicosia|ניקוסיה|35.17|33.37
        Bucharest|בוקרשט|44.43|26.10
        Sofia|סופיה|42.70|23.32
        Kyiv,kiev|קייב|50.45|30.52
        Moscow|מוסקבה|55.76|37.62
        Zurich|ציריך|47.37|8.54
        Geneva|ז'נבה,זנבה|46.20|6.14
        Munich|מינכן|48.14|11.58
        Frankfurt|פרנקפורט|50.11|8.68
        Copenhagen|קופנהגן|55.68|12.57
        Stockholm|סטוקהולם|59.33|18.07
        Oslo|אוסלו|59.91|10.75
        Helsinki|הלסינקי|60.17|24.94
        Dublin|דבלין|53.35|-6.26
        Reykjavik|רייקיאוויק|64.15|-21.94
        New York|ניו יורק|40.71|-74.01
        Washington|וושינגטון|38.91|-77.04
        Boston|בוסטון|42.36|-71.06
        Miami|מיאמי|25.76|-80.19
        Chicago|שיקגו|41.88|-87.63
        Los Angeles|לוס אנגלס,לוס אנג'לס|34.05|-118.24
        San Francisco|סן פרנסיסקו|37.77|-122.42
        Las Vegas|לאס וגאס|36.17|-115.14
        Toronto|טורונטו|43.65|-79.38
        Mexico City|מקסיקו סיטי|19.43|-99.13
        Rio de Janeiro,rio|ריו דה ז'ניירו,ריו דה זניירו,ריו|-22.91|-43.17
        Buenos Aires|בואנוס איירס|-34.60|-58.38
        Dubai|דובאי|25.20|55.27
        Abu Dhabi|אבו דאבי|24.45|54.38
        Cairo|קהיר|30.04|31.24
        Amman|עמאן|31.95|35.93
        Marrakesh|מרקש|31.63|-8.00
        Cape Town|קייפטאון|-33.92|18.42
        Delhi,new delhi|דלהי,ניו דלהי|28.61|77.21
        Mumbai|מומבאי|19.08|72.88
        Bangkok|בנגקוק|13.76|100.50
        Singapore|סינגפור|1.35|103.82
        Hong Kong|הונג קונג|22.32|114.17
        Beijing|בייג'ינג,בייגינג|39.90|116.41
        Shanghai|שנחאי|31.23|121.47
        Tokyo|טוקיו|35.68|139.69
        Seoul|סיאול|37.57|126.98
        Sydney|סידני|-33.87|151.21
        Melbourne|מלבורן|-37.81|144.96
    """.trimIndent().lines().map { line ->
        val (english, hebrew, latitude, longitude) = line.split('|')
        val names = english.split(',') + hebrew.split(',')
        City(LocalizedText(hebrew.substringBefore(','), english.substringBefore(',')), latitude.toDouble(), longitude.toDouble(), names.map(::plain).toSet())
    }
    val size get() = ALL.size

    private fun plain(name: String) = name.lowercase().filter { it.isLetterOrDigit() }
    fun find(name: String): City? = plain(name.trim().trim('?')).let { said -> ALL.firstOrNull { said in it.names } ?: ALL.firstOrNull { said.removePrefix("העיר") in it.names || said.removePrefix("thecityof") in it.names } }

    /** In a straight line, along the surface of the earth. */
    fun kilometers(from: City, to: City): Double {
        val a = Math.toRadians(from.latitude); val b = Math.toRadians(to.latitude)
        val part = sin((b - a) / 2).pow(2) + cos(a) * cos(b) * sin(Math.toRadians(to.longitude - from.longitude) / 2).pow(2)
        return 2 * 6_371 * asin(sqrt(part))
    }
}
