package app.ultron.assistant.core.speech

import app.ultron.assistant.core.action.ActionCall

/**
 * How long to wait after the last word. Silence is only needed when more words can come: "turn on the flashlight" is complete,
 * and "remind me to buy" is not. The numbers were measured by cutting 23,000 known sentences after every word (`docs/SPEED.md`).
 */
object SentenceEnd {
    /** Milliseconds without a new word, or null for the silence that the user chose in the settings. */
    fun after(text: String, calls: List<ActionCall>): Long? {
        val words = text.lowercase().trim().trimEnd('.', '!', '?', ',').split(Regex("""\s+"""))
        val last = words.last()
        val call = calls.lastOrNull() ?: return null
        // "כמה סוללה יש לי" ends with a word that others go on after.
        val goesOn = words.size > 1 && last in GOES_ON && !(call.id in FAST && last == "לי")
        if (goesOn || call.id in OPEN || OPEN_KINDS.any(call.id::startsWith)) return null
        if (call.id in NEEDS && NEEDS.getValue(call.id) !in call.arguments) return null
        if (words.size == 1 && call.id !in ONE_WORD) return null
        val atHome = call.id == "open_app" || call.id.startsWith("home_")
        // "Turn on another" and "תפתח שעון" begin an alarm or a timer, and are no lamp and no app.
        if (atHome && (last in CLOCKS || words.size == 2 && last in GOES_ON)) return null
        // The last word belongs to a name, and a name can have more words: "the light" and then "in the kitchen".
        val inName = call.arguments.values.any { it is String && it.lowercase().split(' ').last().let { end -> end == last || last.length > 2 && last.drop(1) == end } }
        if (inName && !atHome && call.id !in SHORT_NAMES) return null
        return if (call.id in FAST && !inName && last.none(Char::isDigit)) COMPLETE else UNSURE
    }

    const val COMPLETE = 600L
    const val UNSURE = 1_300L
    /** A yes or no to a question. */
    const val ANSWER = 500L

    private val OPEN = setOf("message_send", "send_text", "call_answer", "call_decline_text", "home_color", "reminder_set", "calendar_add", "list_add", "translate", "web_search", "music_search", "calculate", "dictation_start", "email_write", "routine_create", "teach_start", "app_task", "share_text", "screen_type")
    private val OPEN_KINDS = listOf("memory_", "note_", "friends_", "game_")
    private val NEEDS = mapOf("alarm_set" to "time", "timer_start" to "seconds")
    private val SHORT_NAMES = setOf("open_app", "call_contact", "navigate", "weather")
    private val ONE_WORD = setOf("music_next", "flashlight_on", "flashlight_off", "music_pause")
    private val CLOCKS = "clock alarm timer reminder new another next wake up call שעון מעורר טיימר תזכורת אזעקה התראה השכמה חדש חדשה עוד שיר song".split(' ').toSet()
    /** Commands whose meaning did not change when more words came. */
    private val FAST = setOf(
        "flashlight_on", "flashlight_off", "music_next", "music_previous", "music_pause", "battery_status", "current_time", "current_date", "volume_mute", "volume_unmute", "lock_phone", "go_home", "go_back",
        "take_screenshot", "timer_cancel", "timer_status", "timer_pause", "timer_resume", "coin_flip", "dice_roll", "joke_tell", "fun_fact", "open_camera", "camera_shoot", "where_am_i", "parking_find", "alarm_list", "reminder_list",
        "list_read", "notifications_dismiss", "find_phone", "volume_up", "volume_down", "open_connection", "phone_switch", "ringer_mode", "alarm_snooze", "brightness_up", "brightness_down",
    )
    /** After these words something always comes. */
    private val GOES_ON = ("and or to the a an in on at for of with my from by until about that is then but because me another next new " +
        "ו או את של על עם אל עד לא אם כי ב ל מ ה ש זה בעוד עוד כל בשעה בין לפני אחרי ואז גם לי לו לה לנו של").split(' ').toSet()
}
