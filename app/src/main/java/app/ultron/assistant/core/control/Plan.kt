package app.ultron.assistant.core.control

/** What a free task is going to do. [texts] are the only things that may be typed without asking the normal AI. */
internal data class Plan(val app: String = "", val steps: List<String> = emptyList(), val texts: List<String> = emptyList(), val done: String = "", val name: String = "") {
    fun forAi() = if (steps.isEmpty()) "" else "\nPLAN:\n" + steps.mapIndexed { i, it -> "${i + 1}. $it" }.joinToString("\n")

    companion object {
        private val NUMBER = Regex("""^\s*(?:\d+[.)]|[-•*])\s*""")
        private fun lines(text: Any?, most: Int) = (text as? String).orEmpty().lines().map { it.replace(NUMBER, "").trim() }.filter { it.isNotEmpty() }.take(most)

        fun from(arguments: Map<String, Any>) = Plan(
            (arguments["app"] as? String).orEmpty().trim().take(60),
            lines(arguments["steps"], 8).map { it.take(120) },
            (arguments["texts"] as? String).orEmpty().lines().map { it.trim() }.filter { it.isNotEmpty() }.take(6),
            (arguments["done"] as? String).orEmpty().trim().take(300),
            (arguments["name"] as? String).orEmpty().trim().take(40),
        )
    }
}

/** Everything that can be done on this screen, as options to choose from. */
internal object TaskOptions {
    /** Google allows 255. A shorter list is also easier to choose from. */
    private const val MOST_TAPS = 150

    /** The name of each option, with the step it stands for and what it means. */
    fun of(view: ScreenView, texts: List<String>): Map<String, Pair<Pair<String, Map<String, Any>>, String>> = buildMap {
        fun option(name: String, about: String, id: String, vararg arguments: Pair<String, Any>) { put(name, (id to mapOf(*arguments)) to about) }
        view.items.filter { it.clickable && !it.field && it.name.isNotBlank() }.take(MOST_TAPS).forEach { item ->
            val state = when (item.checked) { true -> " (on now)"; false -> " (off now)"; null -> "" }
            option("tap_${item.number}", "Tap \"${shown(item.name)}\"$state", "screen_tap", "number" to item.number)
        }
        view.items.filter { it.field }.take(8).forEach { field ->
            val name = shown(field.name).ifBlank { "the text field" }
            texts.forEachIndexed { i, text -> if (field.label != text) option("type_${i + 1}_in_${field.number}", "Type \"${text.take(120)}\" into \"$name\"", "screen_type", "number" to field.number, "text" to text) }
            option("enter_${field.number}", "Press the search key for \"$name\"", "screen_type", "number" to field.number, "enter" to true)
        }
        option("scroll_down", "Scroll down, when what is needed is not on the screen yet", "scroll", "direction" to "down")
        option("scroll_up", "Scroll up", "scroll", "direction" to "up")
        option("back", "Go back, when this is the wrong screen", "go_back")
        option("wait", "Wait, because the screen is still loading", "task_wait")
        option("something_else", "None of the other options fits", "task_done")
    }

    private fun shown(name: String) = if (app.ultron.assistant.core.messages.MessageFilter.hasCode(name)) "(hidden)" else name.take(100)
}
