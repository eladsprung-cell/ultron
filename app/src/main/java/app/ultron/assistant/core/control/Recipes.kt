package app.ultron.assistant.core.control

/** One line of a recipe. */
sealed interface RecipeStep {
    /** Opens an address in one app. Text in {braces} comes from the user. */
    data class Link(val address: String) : RecipeStep
    data object OpenApp : RecipeStep
    /** Taps the first thing whose id or text is one of [names]. */
    data class Tap(val names: List<String>, val optional: Boolean) : RecipeStep
    data class Type(val names: List<String>, val text: String) : RecipeStep
    data class Wait(val names: List<String>) : RecipeStep
    data object Enter : RecipeStep
    data class Scroll(val direction: String) : RecipeStep
}

data class Recipe(val id: String, val apps: List<String>, val steps: List<RecipeStep>)

/**
 * Reads recipes.txt. It is data, so that a changed app needs only a changed line:
 *
 * ```
 * [instagram_reels] com.instagram.android
 * open
 * tap #clips_tab | Reels | רילס
 * ```
 * "#name" is the id that the app gave a button, and other names are the text on it.
 */
class Recipes(text: String) {
    val all: Map<String, Recipe>

    init {
        val found = linkedMapOf<String, Recipe>()
        var current: Recipe? = null
        text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("//") }.forEach { line ->
            if (line.startsWith("[")) {
                val id = line.substring(1, line.indexOf(']'))
                current = Recipe(id, line.substringAfter(']').split(',').map { it.trim() }.filter { it.isNotEmpty() }, emptyList()).also { found[id] = it }
            } else {
                val recipe = checkNotNull(current) { "A step before the first recipe: $line" }
                current = recipe.copy(steps = recipe.steps + step(line)).also { found[it.id] = it }
            }
        }
        all = found
    }

    private fun names(text: String) = text.split('|').map { it.trim() }.filter { it.isNotEmpty() }
    private fun step(line: String): RecipeStep {
        val rest = line.substringAfter(' ', "").trim()
        return when (line.substringBefore(' ')) {
            "link" -> RecipeStep.Link(rest)
            "open" -> RecipeStep.OpenApp
            "tap" -> RecipeStep.Tap(names(rest), false)
            "maybe" -> RecipeStep.Tap(names(rest), true)
            "type" -> RecipeStep.Type(names(rest.substringAfter(" in ")), rest.substringBefore(" in "))
            "wait" -> RecipeStep.Wait(names(rest))
            "enter" -> RecipeStep.Enter
            "scroll" -> RecipeStep.Scroll(rest)
            else -> error("Unknown step: $line")
        }
    }

    companion object {
        val builtIn by lazy { Recipes(checkNotNull(Recipes::class.java.classLoader?.getResource("recipes.txt")).readText()) }

        /** The thing on the screen that a recipe means. Exact names win over longer texts that start with them. */
        fun find(view: ScreenView, names: List<String>, field: Boolean = false): ScreenItem? {
            val items = view.items.filter { if (field) it.field else it.clickable || it.label.isNotEmpty() }
            for (name in names) {
                val match = if (name.startsWith("#")) items.firstOrNull { it.id == name.drop(1) }
                else items.firstOrNull { it.label.equals(name, true) } ?: items.firstOrNull { it.label.startsWith(name, true) && !it.label.getOrElse(name.length) { ' ' }.isLetter() }
                if (match != null) return match
            }
            return null
        }
    }
}
