package app.ultron.assistant.core.mind

import app.ultron.assistant.core.action.LocalizedText

/** Where an answer came from. [page] only when there really is a page to open. */
data class Source(val name: LocalizedText, val page: String? = null)

/** Kept as one short key beside the action in the history, for 30 days, on the phone only. */
object Sources {
    const val ANSWER = "answer"
    const val ANSWER_PHONE = "answer_phone"
    private fun s(hebrew: String, english: String, page: String? = null) = Source(LocalizedText(hebrew, english), page)
    private val CLOUD = s("מ-Gemini, המודל של Google. הוא לא מסר דף שאפשר לפתוח, והוא יכול לטעות.", "From Gemini, Google's model. It gave no page to open, and it can be wrong.")
    private val MODEL = s("מהמודל הקטן שבטלפון, בלי אינטרנט. הוא יכול לטעות.", "From the small model on the phone, without internet. It can be wrong.")
    private val ACTIONS: List<Pair<Regex, Source>> = listOf(
        Regex("^weather|^rain|^forecast") to s("משירות מזג האוויר Open-Meteo.", "From the weather service Open-Meteo.", "https://open-meteo.com"),
        Regex("rate|currency") to s("מבנק ישראל, או מ-Frankfurter כשהוא לא עונה.", "From the Bank of Israel, or from Frankfurter when it does not answer.", "https://boi.org.il"),
        Regex("^news") to s("מהחדשות של האתרים שבחרת.", "From the news of the sites you chose."),
        Regex("^bus|^train|^my_bus|^trip|^leave_alert|^ride") to s("מלוח הזמנים של משרד התחבורה, ומהערכות חיות של Open Bus.", "From the timetable of the Ministry of Transport, and the live estimates of Open Bus.", "https://open-bus-stride-api.hasadna.org.il"),
        Regex("^calendar|^day_plan|^meeting") to s("מהיומן שבטלפון.", "From the calendar on your phone."),
        Regex("^countdown") to s("מהספירות לאחור ומהיומן שבטלפון.", "From your countdowns and the calendar on your phone."),
        Regex("^memory|^talk") to s("ממשהו שביקשת ממני לזכור.", "From something you asked me to remember."),
        Regex("^message|^missed|^notification|^held") to s("מההודעות וההתראות שבטלפון.", "From the messages and notifications on your phone."),
        Regex("^call|^contact|^who_") to s("מאנשי הקשר ומהשיחות שבטלפון.", "From the contacts and calls on your phone."),
        Regex("^list|^note|^reminder|^alarm|^next_alarm|^timer|^saved|^parking") to s("ממה ששמרת אצלי.", "From what you saved with me."),
        Regex("^home_|^device_|^tv_") to s("מהמכשירים שבבית.", "From the devices at home."),
        Regex("^translate") to s("מהתרגום של ML Kit שבטלפון.", "From ML Kit's translation on the phone."),
        Regex("date|days|week|holiday|shabbat|sun|time") to s("חישבתי את זה בטלפון.", "I worked it out on the phone."),
    )
    private val PHONE = s("ממידע שבטלפון, בלי אינטרנט.", "From data on the phone, without internet.")
    fun of(action: String): Source = when {
        action == ANSWER -> CLOUD
        action == ANSWER_PHONE -> MODEL
        else -> ACTIONS.find { it.first.containsMatchIn(action) }?.second ?: PHONE
    }
}
