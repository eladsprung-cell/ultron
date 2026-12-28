package app.ultron.assistant.core.command

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

/** Two commands in one sentence. */
class PairsTest {
    private val engine = CommandEngine()
    private val now = LocalDateTime.of(2026, 12, 22, 10, 0)
    private fun said(text: String) = engine.parse(text, now).joinToString(" + ") { call -> call.id + call.arguments.toSortedMap() }

    @Test fun `the second half may leave words out`() {
        mapOf(
            "קודם תדליק פנס ואז תפתח מצלמה" to "flashlight_on{} + open_camera{mode=photo}",
            "first turn on the flashlight then open the camera" to "flashlight_on{} + open_camera{mode=photo}",
            "אחרי זה תשים טיימר לדקה" to "timer_start{seconds=60.0}",
            "תעיר אותי מחר בשבע ומחרתיים בשמונה" to "alarm_set{time=2026-12-23T07:00} + alarm_set{time=2026-12-24T08:00}",
            "wake me tomorrow at 7 am and on thursday at 8 am" to "alarm_set{time=2026-12-23T07:00} + alarm_set{time=2026-12-24T08:00}",
            "טיימר לביצים שש דקות וטיימר לפסטה עשר דקות" to "timer_start{name=ביצים, seconds=360.0} + timer_start{name=פסטה, seconds=600.0}",
            "כמה זה 5 ועוד 3 וכמה זה 10 כפול 2" to "calculate{expression=5 ועוד 3} + calculate{expression=10 כפול 2}",
            "how much is 5 plus 3 and how much is 10 times 2" to "calculate{expression=5 plus 3} + calculate{expression=10 times 2}",
            "תוסיף חלב לרשימה ותקרא לי אותה" to "list_add{item=חלב, list=shopping} + list_read{list=shopping}",
            "add milk to the list and read it to me" to "list_add{item=milk, list=shopping} + list_read{list=shopping}",
            "תוריד את הווליום לעשרים ואת הבהירות לשלושים" to "volume_set{percent=20.0, stream=media} + brightness_set{percent=30.0}",
            "תכבה את הוויי פיי ואת הבלוטוס" to "phone_switch{kind=wifi, on=false} + phone_switch{kind=bluetooth, on=false}",
            "תשלח לרון ולדני שאני מאחר" to "message_send{contact=רון, message=אני מאחר} + message_send{contact=דני, message=אני מאחר}",
            "ask mom when is dinner" to "message_send{contact=mom, message=when is dinner?}",
            "תשאל את אמא מתי ארוחת ערב" to "message_send{contact=אמא, message=מתי ארוחת ערב?}",
            "answer her that i can't" to "message_reply{message=i can't}",
            "תגיב לו תודה" to "message_reply{message=תודה}",
            "tell dan to come at 8" to "message_send{contact=dan, message=come at 8}",
            "let ron know i'm late" to "message_send{contact=ron, message=i'm late}",
            "turn off the wifi and the bluetooth" to "phone_switch{kind=wifi, on=false} + phone_switch{kind=bluetooth, on=false}",
        ).let { all -> assertEquals(all.entries.joinToString("\n") { "${it.key} -> ${it.value}" }, all.keys.joinToString("\n") { "$it -> ${said(it)}" }) }
    }

    @Test fun `a question about somebody needs other words, so it is not sent as it was said`() {
        mapOf("ask dan where he is" to "where are you?", "ask dan if he is coming" to "are you coming?", "תשאל את דני איפה הוא" to "איפה אתה?", "תשאל את דני אם הוא בא" to "אתה בא?")
            .forEach { (said, sent) -> assertEquals(said, sent, engine.parse(said, now).single { it.id == "message_send" }.arguments["message"]) }
        listOf("ask me what is new", "ask dan why she left him").forEach { said -> assertEquals(said, 0, engine.parse(said, now).count { it.id == "message_send" }) }
    }

    @Test fun `eleven and twelve are two words in Hebrew`() {
        mapOf(
            "תעיר אותי באחת עשרה" to "alarm_set{time=2026-12-22T11:00}",
            "תעיר אותי מחר בשתים עשרה" to "alarm_set{time=2026-12-23T12:00}",
            "תעיר אותי מחר באחת עשרה וחצי" to "alarm_set{time=2026-12-23T11:30}",
            "תזכיר לי באחת עשרה לשתות מים" to "reminder_set{text=לשתות מים, time=2026-12-22T11:00}",
            "תזכיר לי מחר בשתיים עשרה בצהריים לאכול" to "reminder_set{text=לאכול, time=2026-12-23T12:00}",
            "תזכיר לי ברבע לאחת עשרה לצאת" to "reminder_set{text=לצאת, time=2026-12-22T10:45}",
            "תזכיר לי בעשרה לשתים עשרה לצאת" to "reminder_set{text=לצאת, time=2026-12-22T11:50}",
            "תזכיר לי כל יום באחת עשרה בלילה לישון" to "reminder_set{days=MONDAY,TUESDAY,WEDNESDAY,THURSDAY,FRIDAY,SATURDAY,SUNDAY, text=לישון, time=2026-12-22T23:00}",
            "תעיר אותי בשבע ועשרה" to "alarm_set{time=2026-12-23T07:10}",
        ).let { all -> assertEquals(all.entries.joinToString("\n") { "${it.key} -> ${it.value}" }, all.keys.joinToString("\n") { "$it -> ${said(it)}" }) }
    }

    @Test fun `two questions in one sentence`() {
        fun ids(said: String) = CommandEngine().parse(said, java.time.LocalDateTime.of(2026, 12, 22, 10, 0)).map { it.id }
        for (said in listOf("what's the time and the weather", "מה השעה ומזג האוויר")) assertEquals(said, listOf("current_time", "weather"), ids(said))
        for (said in listOf("what's the time and date", "מה השעה והתאריך")) assertEquals(said, listOf("current_time", "current_date"), ids(said))
        assertEquals(listOf("call_contact"), ids("go ahead and call mom")); assertEquals(listOf("flashlight_on", "open_app"), ids("first turn on the flashlight then open spotify"))
    }

    @Test fun `several timers in one sentence`() {
        fun seconds(said: String) = CommandEngine().parse(said, java.time.LocalDateTime.of(2026, 12, 22, 10, 0)).map { if (it.id == "timer_start") (it.arguments["seconds"] as Number).toInt() else -1 }
        for (said in listOf("set two timers for 5 and 10 minutes", "שים שני טיימרים, 5 דקות ו10 דקות", "שים שני טיימרים של 5 ו-10 דקות", "two timers for 5 minutes and 10 minutes")) assertEquals(said, listOf(300, 600), seconds(said))
        assertEquals(listOf(300, 600, 900), seconds("set 3 timers for 5, 10 and 15 minutes"))
        for (nothing in listOf("two timers ,", "set two timers for .", "שני טיימרים ,")) seconds(nothing)
        assertEquals(emptyList<Int>(), seconds("set two timers for me and dan").filter { it > 0 })
    }

    @Test fun `one reminder at two hours is two reminders`() {
        val all = "MONDAY,TUESDAY,WEDNESDAY,THURSDAY,FRIDAY,SATURDAY,SUNDAY"
        mapOf(
            "תזכיר לי כל יום בשמונה בבוקר ובשמונה בערב לקחת כדור" to "reminder_set{days=$all, text=לקחת כדור, time=2026-12-23T08:00} + reminder_set{days=$all, text=לקחת כדור, time=2026-12-22T20:00}",
            "remind me every day at 8 am and 8 pm to take my pill" to "reminder_set{days=$all, text=take my pill, time=2026-12-23T08:00} + reminder_set{days=$all, text=take my pill, time=2026-12-22T20:00}",
            "remind me tomorrow at 9 am and at 5 pm to call the bank" to "reminder_set{text=call the bank, time=2026-12-23T09:00} + reminder_set{text=call the bank, time=2026-12-23T17:00}",
            "remind me at 5 pm to buy bread and milk" to "reminder_set{text=buy bread and milk, time=2026-12-22T17:00}",
        ).let { m -> assertEquals(m.entries.joinToString("\n") { "${it.key} -> ${it.value}" }, m.keys.joinToString("\n") { "$it -> ${said(it)}" }) }
    }

    @Test fun `hours are said in many ways`() {
        mapOf(
            "wake me in seven hours" to "alarm_set{time=2026-12-22T17:00}",
            "get me up at 7" to "alarm_set{time=2026-12-23T07:00}",
            "make sure i'm up by 7" to "alarm_set{time=2026-12-23T07:00}",
            "תעיר אותי עשר דקות לפני שבע" to "alarm_set{time=2026-12-23T06:50}",
            "wake me ten minutes before seven" to "alarm_set{time=2026-12-23T06:50}",
            "תעיר אותי בשבע פחות עשרה" to "alarm_set{time=2026-12-23T06:50}",
            "תעיר אותי בשבע פחות רבע" to "alarm_set{time=2026-12-23T06:45}",
            "תעשה השכמה לשבע" to "alarm_set{time=2026-12-23T07:00}",
            "תעיר אותי בימים ראשון עד חמישי בשבע" to "alarm_set{days=SUNDAY,MONDAY,TUESDAY,WEDNESDAY,THURSDAY, time=2026-12-23T07:00}",
            "wake me every monday to friday at 7" to "alarm_set{days=MONDAY,TUESDAY,WEDNESDAY,THURSDAY,FRIDAY, time=2026-12-23T07:00}",
            "תזכיר לי עשר דקות לפני הפגישה" to "event_alert{event=next, seconds=600.0}",
            "תעיר אותי בעוד שבע שעות" to "alarm_set{time=2026-12-22T17:00}",
            "תעיר אותי בעוד 8 שעות" to "alarm_set{time=2026-12-22T18:00}",
            "תעיר אותי בשבע ארבעים וחמש" to "alarm_set{time=2026-12-23T07:45}",
            "תעיר אותי בשש ארבעים" to "alarm_set{time=2026-12-23T06:40}",
            "תעיר אותי בשמונה אפס אפס" to "alarm_set{time=2026-12-23T08:00}",
            "תעיר אותי בשבע אפס חמש" to "alarm_set{time=2026-12-23T07:05}",
            "wake me at seven oh five" to "alarm_set{time=2026-12-23T07:05}",
            "תעיר אותי בארבע לפנות בוקר" to "alarm_set{time=2026-12-23T04:00}",
            "תזכיר לי בעשרים ושתיים לישון" to "reminder_set{text=לישון, time=2026-12-22T22:00}",
            "תזכיר לי בעשרים ואחת ושלושים לראות סרט" to "reminder_set{text=לראות סרט, time=2026-12-22T21:30}",
            "תזכיר לי בעוד עשרים ושלוש דקות לצאת" to "reminder_set{text=לצאת, time=2026-12-22T10:23}",
            "תעיר אותי בשבע ועשרים ושלוש" to "alarm_set{time=2026-12-23T07:23}",
        ).let { all -> assertEquals(all.entries.joinToString("\n") { "${it.key} -> ${it.value}" }, all.keys.joinToString("\n") { "$it -> ${said(it)}" }) }
    }

    @Test fun `a meeting can have an end`() {
        mapOf(
            "schedule a meeting next thursday from 10 to 11" to listOf("Meeting", "T10:00", 60.0),
            "תקבע פגישה ביום חמישי הבא בעשר עד אחת עשרה" to listOf("פגישה", "T10:00", 60.0),
            "schedule a meeting with dan tomorrow from 3 to 5 pm" to listOf("meeting with dan", "T15:00", 120.0),
            "schedule a workshop tomorrow from 11 am to 2 pm" to listOf("workshop", "T11:00", 180.0),
            "תקבע פגישה עם דני מחר מ-9:00 עד 10:30" to listOf("פגישה עם דני", "T09:00", 90.0),
        ).forEach { (said, wanted) ->
            val call = engine.parse(said, now).single()
            assertEquals(said, listOf("calendar_add") + wanted, listOf(call.id, call.arguments["title"], call.arguments["time"].toString().substring(10), call.arguments["minutes"]))
        }
        assertEquals("reminder_set{text=לקנות מתנה, time=2026-12-24T10:00}", said("תזכיר לי ביום חמישי הבא בעשר לקנות מתנה"))
        // Without a range nothing changes: this is ten minutes before seven.
        assertEquals("alarm_set{time=2026-12-23T06:50}", said("wake me at ten to seven"))
    }

    @Test fun `one command that has an and stays one`() {
        listOf("add bread and milk to the list", "תזכיר לי מחר לקנות מתנה ולהתקשר לסבתא", "text mom that i am tired and hungry", "תשלח לדני שאני אביא חלב ולחם", "remind me to set the table and wash the dishes at 6", "play simon and garfunkel on spotify")
            .forEach { assertEquals(it, 1, engine.parse(it, now).size) }
    }

    @Test fun `people begin again and change their mind`() {
        val engine = CommandEngine(); val now = java.time.LocalDateTime.of(2026, 12, 22, 10, 0)
        fun said(text: String) = engine.parse(text, now).joinToString(" + ") { call -> call.id + call.arguments.toSortedMap() }
        for ((text, expected) in mapOf(
            "תעיר תעיר אותי בשבע" to "alarm_set{time=2026-12-23T07:00}",
            "תעיר אותי בשבע לא בשמונה" to "alarm_set{time=2026-12-23T08:00}",
            "תעיר אותי בשבע, סליחה, בשמונה" to "alarm_set{time=2026-12-23T08:00}",
            "תעיר אותי בשבע בבוקר בעצם בשמונה" to "alarm_set{time=2026-12-23T08:00}",
            "שעון מאורר לשבע בבוקר" to "alarm_set{time=2026-12-23T07:00}",
            "טיימר לעשר דקות לא לחמש דקות" to "timer_start{seconds=300.0}",
            "set a timer for ten no fifteen minutes" to "timer_start{seconds=900.0}",
            "wake me at 7 sorry 8" to "alarm_set{time=2026-12-23T08:00}",
            "remind me to buy milk at 7 pm no 8 pm" to "reminder_set{text=buy milk, time=2026-12-22T20:00}",
            "תזכיר לי בחמש סליחה בשש להתקשר לאמא" to "reminder_set{text=להתקשר לאמא, time=2026-12-22T18:00}",
            "תזכיר לי מחר לא ביום ראשון להתקשר לאמא" to "reminder_set{text=להתקשר לאמא, time=2026-12-27T09:00}",
            "תקבע פגישה מחר בעשר לא באחת עשרה" to "calendar_add{time=2026-12-23T11:00, title=פגישה}",
            "תתקשר לדני לא לדנה" to "call_contact{contact=דנה}", "call dan i mean dana" to "call_contact{contact=dana}", "תפתח וואטסאפ לא יוטיוב" to "open_app{app=יוטיוב}",
            "turn on turn on the flashlight" to "flashlight_on{}",
            "set an um alarm for seven am" to "alarm_set{time=2026-12-23T07:00}",
            "תדליק את הפנס עכשיו" to "flashlight_on{}", "תדליק לי פנס רגע" to "flashlight_on{}", "תגביר תגביר" to "volume_up{}",
            // The words of a message, a memory or a reminder stay as they are.
            "תשלח לאמא אני לא בבית" to "message_send{contact=אמא, message=אני לא בבית}",
            "tell mom no wait for me" to "message_send{contact=mom, message=no wait for me}",
            "remind me to buy milk no sugar" to "reminder_set{text=buy milk no sugar}",
            "תזכיר לי מחר בשבע לקנות חלב לא סויה" to "reminder_set{text=לקנות חלב לא סויה, time=2026-12-23T07:00}",
        )) assertEquals(text, expected, said(text))
        assertEquals("turn on the light", app.ultron.assistant.core.wake.withoutWakeWord("hey ultra turn on the light"))
        assertEquals("תדליק אור", app.ultron.assistant.core.wake.withoutWakeWord("היי אולטרה תדליק אור"))
        assertEquals("ultra bright light", app.ultron.assistant.core.wake.withoutWakeWord("ultra bright light"))
    }
}
