package app.ultron.assistant.core.command

import app.ultron.assistant.core.action.ActionCall

/** Small words that belong to the sentence and not to the name in it: "תוסיף לי חלב", "call Mom now", "open up WhatsApp". */
internal object Tidy {
    private val AT_ONCE = Regex("""[\s,]+(?:right now|now|immediately|asap|please|on (?:the )?(?:loud)?speaker|עכשיו|מיד|בבקשה|דחוף|(?:ב|על )רמקול|(?:ו?(?:תשים|תשימי|שים|תפעיל|תפעילי|תעביר) )(?:אותו |אותה |את זה )?(?:על |ל|ב)?רמקול|and (?:put|turn) (?:it |her |him |the call )?on (?:the )?speaker)$""", RegexOption.IGNORE_CASE)
    private val LOUD = Regex("""speaker$|רמקול$""", RegexOption.IGNORE_CASE)
    private val NUMBER = Regex("""^(?:ה?מספר|the number|number)\s+(?=[\d+*])""", RegexOption.IGNORE_CASE)
    private val THAT = Regex("""\s+(?:that|saying|to say|and say)$""", RegexOption.IGNORE_CASE)
    private val TO_LIST = Regex("""\s+(?:to|on|in|onto) (?:the|my) (?:shopping |grocery )?list$""", RegexOption.IGNORE_CASE)
    private val FOR_ME = Regex("""^(?:לי|לנו)\s+(?=\S)""")
    private val UP = Regex("""^up\s+(?=\S)(?:the\s+)?""", RegexOption.IGNORE_CASE)

    private val PLEASE = Regex("""[\s,]+(?:please|בבקשה)$""", RegexOption.IGNORE_CASE)
    private val ANY_MUSIC = Regex("""(?:some |a |any |קצת |איזה )?(?:music|song|songs|מוזיקה|שיר|שירים)""", RegexOption.IGNORE_CASE)
    private val ROOM = Regex("""(?:the |my |our )?(?:living ?room|kitchen|bed ?room|bath ?room|kids[’']? room|office|house|garage|room|baby[’']?s room)|ה?(?:סלון|מטבח|חדר|חדר .+|מקלחת|אמבטיה|בית|מרפסת|משרד|ממד|ממ"ד)""", RegexOption.IGNORE_CASE)
    private val PLACE_AND_COLOR = Regex("""(\p{L}[\p{L} ]*) (?:ב|ל)(?:צבע )?(\p{L}+)""")
    private val WEEKEND = Regex("""סוף ה?שבוע|סופ"?ש""")

    private const val ANY_SONG = """(?:something|anything|(?:some |a |any )?(?:songs?|music|tracks?))"""
    private val NO_SONG = Regex(ANY_SONG, RegexOption.IGNORE_CASE)
    private val NO_SONG_BY = Regex("""$ANY_SONG (?:by|from) (.+)""", RegexOption.IGNORE_CASE)
    private val TORCH = Regex("""(?:the |my )?(?:flashlight|torch)|ה?פנס(?: של הטלפון)?""", RegexOption.IGNORE_CASE)
    fun fix(found: Grammar.Match, text: String = ""): Grammar.Match {
        val said = found.call.arguments
        when (found.call.id) {
            "music_search" -> {
                val query = said["query"].toString()
                // "The last album of" and "a playlist of" are words to search for too.
                val kind = when { query.startsWith("של ") && "פלייליסט" in text -> "פלייליסט " + query.removePrefix("של "); (query.startsWith("האחרון") || query.startsWith("החדש")) && "אלבום" in text -> "האלבום $query"; (query.startsWith("האחרון") || query.startsWith("החדש")) && "שיר" in text -> "השיר $query"; else -> null }
                if (kind != null) return found.with(found.call.copy(arguments = said + ("query" to kind)))
                val clean = said.mapValues { (key, value) -> if (value is String && key in setOf("query", "artist")) value.replace(PLEASE, "").removePrefix("את ").removePrefix("me ") else value }
                // "Something by Coldplay" names no song. Only the singer is worth a search.
                (if (NO_SONG.matches(clean["query"].toString())) clean["artist"] as? String else NO_SONG_BY.matchEntire(clean["query"].toString())?.groupValues?.get(1))?.let { return found.with(found.call.copy(arguments = clean - "artist" + ("query" to it))) }
                val any = "artist" !in clean && "app" !in clean && ANY_MUSIC.matches(clean["query"].toString())
                return if (any) found.with(ActionCall("music_play", emptyMap())) else if (clean == said) found else found.with(found.call.copy(arguments = clean))
            }
            // "מה הטמפרטורה בסלון" asks a sensor at home. No city has the name "the living room".
            "weather" -> if (ROOM.matches(said["city"].toString())) return found.with(ActionCall("home_status", mapOf("device" to if (said["city"].toString().any { it in 'א'..'ת' }) "טמפרטורה ${said["city"].toString().removePrefix("ה")}" else "${said["city"].toString().removePrefix("the ")} temperature")))
            else if (WEEKEND.matches(said["city"].toString())) return found.with(found.call.copy(arguments = said - "city" + ("day" to "שבת")))
            // No lamp at home has the name "flashlight".
            "home_power_minutes" -> if (TORCH.matches(said["device"].toString())) (said["minutes"] as? Number)?.let { return found.with(ActionCall("flashlight_on", mapOf("seconds" to it.toDouble() * 60))) }
            // "תצבע את האור בסלון בכחול": the room belongs to the light.
            "home_color" -> PLACE_AND_COLOR.matchEntire(said["color"].toString())?.let { return found.with(found.call.copy(arguments = said + mapOf("device" to "${said["device"]} ב${it.groupValues[1]}", "color" to it.groupValues[2]))) }
            // Every kind of appointment is read as a meeting, and keeps its own name.
            "calendar_add" -> if (said["title"].toString().startsWith("Meeting") && text.contains("appointment", ignoreCase = true)) return found.with(found.call.copy(arguments = said + ("title" to said["title"].toString().replaceFirst("Meeting", "Appointment"))))
        }
        val (key, change) = when (found.call.id) {
            "list_add" -> "item" to { item: String -> item.replace(TO_LIST, "").replace(FOR_ME, "") }
            "call_contact" -> "contact" to { name: String -> name.replace(AT_ONCE, "").replace(NUMBER, "") }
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
