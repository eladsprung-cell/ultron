package app.ultron.assistant.core.command

/** Small words that belong to the sentence and not to the name in it: "תוסיף לי חלב", "call Mom now", "open up WhatsApp". */
internal object Tidy {
    private val AT_ONCE = Regex("""[\s,]+(?:right now|now|immediately|asap|please|on (?:the )?(?:loud)?speaker|עכשיו|מיד|בבקשה|דחוף|(?:ב|על )רמקול)$""", RegexOption.IGNORE_CASE)
    private val LOUD = Regex("""speaker$|רמקול$""", RegexOption.IGNORE_CASE)
    private val THAT = Regex("""\s+(?:that|saying|to say|and say)$""", RegexOption.IGNORE_CASE)
    private val TO_LIST = Regex("""\s+(?:to|on|in|onto) (?:the|my) (?:shopping |grocery )?list$""", RegexOption.IGNORE_CASE)
    private val FOR_ME = Regex("""^(?:לי|לנו)\s+(?=\S)""")
    private val UP = Regex("""^up\s+(?=\S)(?:the\s+)?""", RegexOption.IGNORE_CASE)

    fun fix(found: Grammar.Match): Grammar.Match {
        val (key, change) = when (found.call.id) {
            "list_add" -> "item" to { item: String -> item.replace(TO_LIST, "").replace(FOR_ME, "") }
            "call_contact" -> "contact" to { name: String -> name.replace(AT_ONCE, "") }
            "message_send" -> "contact" to { name: String -> name.replace(THAT, "") }
            "open_app" -> "app" to { name: String -> name.replace(UP, "") }
            else -> return found
        }
        val old = found.call.arguments[key] as? String ?: return found
        val new = change(old).trim()
        if (new.isEmpty() || new == old) return found
        val loud = if (found.call.id == "call_contact" && LOUD.containsMatchIn(old)) mapOf("speaker" to true) else emptyMap()
        return found.with(found.call.copy(arguments = found.call.arguments + (key to new) + loud))
    }
}
