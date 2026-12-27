package app.ultron.assistant.core.know

import app.ultron.assistant.core.action.LocalizedText

/** Fixed facts of everyday sums. */
internal object Everyday {
    /** Six, five and four sleep cycles of 90 minutes, and about a quarter of an hour to fall asleep. */
    val SLEEP = listOf(540L, 450L, 360L)
    const val FALLING_ASLEEP = 15L

    private val ANIMALS = listOf("העכברוש" to "rat", "השור" to "ox", "הטיגריס" to "tiger", "הארנב" to "rabbit", "הדרקון" to "dragon", "הנחש" to "snake", "הסוס" to "horse", "העז" to "goat", "הקוף" to "monkey", "התרנגול" to "rooster", "הכלב" to "dog", "החזיר" to "pig")
    /** 2020 was a year of the rat. */
    fun chineseYear(year: Int) = ANIMALS[Math.floorMod(year - 2020, 12)].let { (hebrew, english) -> LocalizedText(hebrew, english) }

    /** About how many grams fill a cup of 240 milliliters. */
    class Ingredient(val grams: Int, val english: String, val hebrew: String, val names: Set<String>)
    private val INGREDIENTS = listOf(
        Ingredient(240, "water", "מים", setOf("water", "מים")),
        Ingredient(245, "milk", "חלב", setOf("milk", "חלב")),
        Ingredient(125, "flour", "קמח", setOf("flour", "white flour", "all purpose flour", "קמח", "קמח לבן")),
        Ingredient(200, "sugar", "סוכר", setOf("sugar", "white sugar", "סוכר", "סוכר לבן")),
        Ingredient(215, "brown sugar", "סוכר חום", setOf("brown sugar", "סוכר חום")),
        Ingredient(120, "powdered sugar", "אבקת סוכר", setOf("powdered sugar", "icing sugar", "אבקת סוכר")),
        Ingredient(227, "butter", "חמאה", setOf("butter", "חמאה")),
        Ingredient(215, "oil", "שמן", setOf("oil", "olive oil", "שמן", "שמן זית")),
        Ingredient(340, "honey", "דבש", setOf("honey", "דבש")),
        Ingredient(190, "rice", "אורז", setOf("rice", "אורז")),
        Ingredient(90, "oats", "שיבולת שועל", setOf("oats", "oatmeal", "שיבולת שועל", "קוואקר")),
        Ingredient(85, "cocoa", "קקאו", setOf("cocoa", "cocoa powder", "קקאו", "אבקת קקאו")),
        Ingredient(290, "salt", "מלח", setOf("salt", "מלח")),
    )
    fun ingredient(said: String) = said.trim().lowercase().removePrefix("of ").let { name -> INGREDIENTS.find { name in it.names } }
}
