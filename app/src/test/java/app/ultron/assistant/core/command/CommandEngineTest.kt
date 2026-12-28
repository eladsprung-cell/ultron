package app.ultron.assistant.core.command

import app.ultron.assistant.core.action.ActionCall
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandEngineTest {
    private val engine = CommandEngine()

    /** A Tuesday, at ten in the morning. */
    private val now = LocalDateTime.of(2026, 12, 22, 10, 0)

    private fun check(said: String, vararg expected: ActionCall) = assertEquals(said, expected.toList(), engine.parse(said, now))
    private fun call(id: String, vararg arguments: Pair<String, Any>) = ActionCall(id, arguments.toMap())
    private fun timer(seconds: Int, vararg more: Pair<String, Any>) = call("timer_start", "seconds" to seconds.toDouble(), *more)

    @Test fun `understands natural sentences`() {
        check("Ultron, turn on the flashlight please", call("flashlight_on"))
        check("אולטרון, תדליקי את הפנס בבקשה", call("flashlight_on"))
        check("Can you set the volume to 50%?", call("volume_set", "stream" to "media", "percent" to 50.0))
        check("תשים את הווליום על חמישים אחוז", call("volume_set", "stream" to "media", "percent" to 50.0))
        check("Set the volume to thirty five percent", call("volume_set", "stream" to "media", "percent" to 35.0))
        check("תפתח את וואטסאפ", call("open_app", "app" to "וואטסאפ"))
        check("תפתחי YouTube Music", call("open_app", "app" to "YouTube Music"))
        check("תתקשר לדני כהן", call("call_contact", "contact" to "דני כהן"))
        check("תפתח את ההגדרות", call("open_settings", "page" to "main"))
        check("Turn off the Wi-Fi", call("phone_switch", "kind" to "wifi", "on" to false))
        check("תכבה את ה-WiFi", call("phone_switch", "kind" to "wifi", "on" to false))
        check("איפה הטלפון שלי?", call("find_phone"))
        check("מה את יודעת לעשות?", call("capabilities"))
    }

    @Test fun `a message keeps its first letter when it begins with the Hebrew that`() {
        fun send(message: String) = call("message_send", "contact" to "דני", "message" to message)
        check("תגיד לדני שלום", send("שלום"))
        check("תשלח הודעה לדני שמח לשמוע", send("שמח לשמוע"))
        check("תגידי לדני ששכחתי את המפתח", send("שכחתי את המפתח"))
        check("תגיד לדני שאני מאחר", send("אני מאחר"))
        check("תגיד לדני שהשיעור התחיל", send("השיעור התחיל"))
        check("תענה לדני שלום", call("message_reply", "contact" to "דני", "message" to "שלום"))
        check("תענה לו שאני בדרך", call("message_reply", "message" to "אני בדרך"))
        check("תענה לו שלום", call("message_reply", "message" to "שלום"))
        val rule = app.ultron.assistant.core.routine.IfThenParser.read("אם דני כותב לי תגיד לו שלום", now) { false }
        assertEquals("שלום", rule?.text)
    }

    @Test fun `the words around a name do not become a part of it`() {
        check("What's the weather in Tel Aviv tomorrow", call("weather", "city" to "Tel Aviv", "day" to "2026-12-23"))
        check("what's the weather in Tel Aviv", call("weather", "city" to "Tel Aviv"))
        check("מה מזג האוויר בתל אביב מחר", call("weather", "city" to "תל אביב", "day" to "2026-12-23"))
        check("מה מזג האוויר מחר בתל אביב", call("weather", "city" to "תל אביב", "day" to "2026-12-23"))
        check("Call mom on speaker", call("call_contact", "contact" to "mom", "speaker" to true))
        check("Send an email to Dana saying hi", call("email_write", "contact" to "Dana", "text" to "hi"))
        check("תשלח מייל לדנה שאני מאחר", call("email_write", "contact" to "דנה", "text" to "אני מאחר"))
        check("translate this page", call("screen_translate"))
        check("translate this page to Hebrew", call("screen_translate", "to" to "Hebrew"))
        check("תתרגם את הדף הזה", call("screen_translate"))
        check("translate good morning to Hebrew", call("translate", "text" to "good morning", "to" to "Hebrew"))
        check("speak Hebrew", call("answer_language", "language" to "hebrew"))
        check("תדבר באנגלית", call("answer_language", "language" to "english"))
        check("make the bedroom lights blue", call("home_color", "device" to "bedroom lights", "color" to "blue"))
        check("set the AC to 22", call("home_temperature", "device" to "AC", "degrees" to 22.0))
        check("תדליק ג'י פי אס", call("phone_switch", "kind" to "location", "on" to true))
        check("תשים את המזגן על 22", call("home_temperature", "device" to "מזגן", "degrees" to 22.0))
        check("what's the weather this weekend", call("weather", "day" to "weekend"))
        check("call back mom", call("call_contact", "contact" to "mom"))
        check("Skip tomorrow's alarm", call("alarm_skip", "time" to "2026-12-23"))
        check("skip Thursday's alarm", call("alarm_skip", "time" to "2026-12-24"))
        check("אל תעיר אותי מחר", call("alarm_skip", "time" to "2026-12-23"))
        check("add 3 tomatoes to the list", call("list_add", "list" to "shopping", "item" to "3 tomatoes"))
        check("תדליק את הדוד לחצי שעה", call("home_power_minutes", "device" to "הדוד", "seconds" to 1800.0))
        check("change your voice", call("open_screen", "screen" to "settings/voice"))
        check("Call Dani on WhatsApp", call("call_whatsapp", "contact" to "Dani"))
        check("video call Dani on WhatsApp", call("call_whatsapp", "contact" to "Dani", "video" to true))
        check("video call Dani", call("call_whatsapp", "contact" to "Dani", "video" to true))
        check("תתקשר לדני בוואטסאפ", call("call_whatsapp", "contact" to "דני"))
        check("שיחת וידאו עם דני בוואטסאפ", call("call_whatsapp", "contact" to "דני", "video" to true))
        check("Call Dani", call("call_contact", "contact" to "Dani"))
        check("תתקשר לאמא ברמקול", call("call_contact", "contact" to "אמא", "speaker" to true))
        check("תשלח ללאה הודעה שאני מאחר", call("message_send", "contact" to "לאה", "message" to "אני מאחר"))
        check("send Dani a message hello", call("message_send", "contact" to "Dani", "message" to "hello"))
        check("answer him that I'm busy", call("message_reply", "message" to "I'm busy"))
        check("Cancel tomorrow's alarm", call("alarm_cancel", "time" to "2026-12-23"))
        check("תבטל את השעון המעורר של מחר", call("alarm_cancel", "time" to "2026-12-23"))
        check("cancel the 7:30 alarm", call("alarm_cancel", "time" to "2026-12-22T19:30"))
        check("add dentist tomorrow at 4 to my calendar", call("calendar_add", "title" to "dentist", "time" to "2026-12-23T16:00"))
        check("תוסיף רופא שיניים מחר בארבע ליומן", call("calendar_add", "title" to "רופא שיניים", "time" to "2026-12-23T16:00"))
        check("how do I get to the airport", call("navigate", "place" to "the airport"))
        check("what's the date tomorrow", call("date_after", "days" to 1.0))
        check("any new messages from mom", call("messages_read", "from" to "mom"))
        check("יש הודעות חדשות מאמא", call("messages_read", "from" to "אמא"))
    }

    @Test fun `every example is clean and means its own action`() {
        val problems = mutableListOf<String>()
        for (id in engine.phrases.map { it.action }.distinct()) for (language in app.ultron.assistant.core.speech.Language.entries) for (say in engine.examples(id, language)) {
            if (say.any { it in "{}[]|<>" }) problems += "$id: $say"
            // "Open the blinds" becomes a device when there is no such app.
            val means = engine.parse(say, now).map { it.id }
            if (means != listOf(id) && !(id == "home_open" && means == listOf("open_app"))) problems += "$id: \"$say\" is $means"
        }
        assertEquals("", problems.joinToString("\n"))
    }

    @Test fun `a name is not part of the answer`() {
        check("תענה לדני כן", call("message_reply", "contact" to "דני", "message" to "כן"))
        check("תענה לדני שאני בדרך", call("message_reply", "contact" to "דני", "message" to "אני בדרך"))
        check("תענה לו שאני בדרך", call("message_reply", "message" to "אני בדרך"))
        check("תענה כן", call("message_reply", "message" to "כן"))
        check("reply yes to dan", call("message_reply", "message" to "yes", "contact" to "dan"))
        check("reply I am on my way", call("message_reply", "message" to "I am on my way"))
    }

    @Test fun `an alarm is never moved to an hour that has passed`() {
        val ten = LocalDateTime.of(2026, 12, 22, 10, 0)
        for (said in listOf("move my alarm to 8", "תזיז את השעון המעורר לשמונה")) assertEquals(said, "~08:00", CommandEngine().parse(said, ten).single().arguments["to"]) // The action finds the next one: HandyActionsTest.
        assertEquals("2026-12-23T06:30", CommandEngine().parse("תעיר אותי כל יום חול בשש וחצי", ten).single().arguments["time"])
        assertEquals("2026-12-23T07:00", CommandEngine().parse("תדאג שאקום בשבע", ten).single().arguments["time"])
    }

    @Test fun `a meeting is written for the day that was said`() {
        fun event(said: String) = CommandEngine().parse(said, LocalDateTime.of(2026, 12, 22, 10, 0)).single().let { listOf(it.id, it.arguments["title"], it.arguments["time"]) }
        assertEquals(listOf("calendar_add", "meeting with dan", "2026-12-23T15:00"), event("schedule a meeting with dan tomorrow at 3"))
        assertEquals(listOf("calendar_add", "meeting with dan", "2026-12-24T10:00"), event("schedule a meeting with dan on thursday at 10"))
        assertEquals(listOf("calendar_add", "lunch with dan", "2026-12-23T13:00"), event("add lunch with dan tomorrow at 1"))
        assertEquals(listOf("calendar_add", "פגישה עם דני", "2026-12-23T15:00"), event("קבע פגישה עם דני מחר בשלוש"))
    }

    @Test fun `half is fifty percent, and twice a day is two reminders`() {
        fun all(said: String) = CommandEngine().parse(said, LocalDateTime.of(2026, 12, 22, 10, 0))
        for (said in listOf("set brightness to half", "תוריד את הבהירות לחצי")) assertEquals(said, 50.0, all(said).single().arguments["percent"])
        for ((said, text) in listOf("remind me twice a day to take my pill" to "take my pill", "תזכיר לי פעמיים ביום לקחת כדור" to "לקחת כדור")) {
            assertEquals(said, listOf("2026-12-22T09:00", "2026-12-22T20:00"), all(said).map { it.arguments["time"] }); assertEquals(setOf<Any?>(text), all(said).map { it.arguments["text"] }.toSet())
        }
    }

    @Test fun `moving an alarm keeps its day and its half of the day`() {
        fun to(said: String) = CommandEngine().parse(said, LocalDateTime.of(2026, 12, 22, 10, 0)).single().also { assertEquals(said, "alarm_change", it.id) }.arguments["to"]
        assertEquals("08:00", to("move my 7 am alarm to 8")); assertEquals("~08:00", to("תזיז את השעון משבע לשמונה")); assertEquals("~08:00", to("move my alarm to 8"))
        assertEquals("20:00", to("move my alarm to 8 pm")); assertEquals("2026-12-23T08:00", to("move my alarm to tomorrow at 8"))
    }

    @Test fun `for me is no part of the command`() {
        fun one(said: String) = CommandEngine().parse(said, LocalDateTime.of(2026, 12, 22, 10, 0)).singleOrNull()
        assertEquals("volume_down", one("תוריד לי את הצלצול")?.id); assertEquals("next", one("move the meeting to 5")?.arguments?.get("event"))
        assertEquals("home_power", one("תדליק לי את האור")?.id); assertTrue(one("תגיד לי משהו על קופים")?.id != "say_text"); assertTrue(one("call me boss")?.id != "call_contact")
    }

    @Test fun `a second alarm, and a color that is none`() {
        fun all(said: String) = CommandEngine().parse(said, LocalDateTime.of(2026, 12, 22, 10, 0)).map { it.id to (it.arguments["time"] ?: it.arguments["query"]) }
        val both = listOf<Pair<String, Any?>>("alarm_set" to "2026-12-23T07:00", "alarm_set" to "2026-12-23T08:00")
        assertEquals(both, all("set an alarm for 7 am and another one for 8 am")); assertEquals(both, all("שים שעון לשבע בבוקר ועוד אחד לשמונה בבוקר"))
        assertEquals(listOf<Pair<String, Any?>>("volume_down" to null, "music_search" to "jazz"), all("turn the volume down and play jazz"))
        assertEquals(listOf("music_search", "volume_up"), all("play jazz and turn the volume up").map { it.first }); assertEquals(listOf("music_play", "volume_up"), all("play some music and turn the volume up").map { it.first })
        assertEquals(listOf("music_search"), all("play stop and stare by onerepublic").map { it.first }); assertEquals(listOf("current_time", "weather"), all("מה השעה ומה מזג האוויר").map { it.first })
        for (said in listOf("set a timer for 5 minutes and another one for 10", "טיימר לחמש דקות ועוד אחד לעשר דקות")) assertEquals(said, listOf<Any?>(300.0, 600.0), CommandEngine().parse(said, LocalDateTime.of(2026, 12, 22, 10, 0)).map { it.arguments["seconds"] })
        assertEquals("home_color", all("set the lamp to light blue").single().first)
    }

    @Test fun `a name ends where the message begins`() {
        fun one(said: String) = CommandEngine().parse(said, LocalDateTime.of(2026, 12, 22, 10, 0)).single().let { listOf(it.id, it.arguments["contact"], it.arguments["app"], it.arguments["message"]) }
        assertEquals(listOf("message_send", "אמא", "whatsapp", "אני כבר בא"), one("תשלח וואטסאפ לאמא אני כבר בא"))
        assertEquals(listOf("message_send", "דני", "whatsapp", "אני בדרך"), one("תגיד לדני בוואטסאפ שאני בדרך"))
        assertEquals(listOf("message_send", "דני", "whatsapp", null), one("תשלח לדני ווטסאפ"))
        assertEquals(listOf("message_send", "דני כהן", null, null), one("תשלח הודעה לדני כהן"))
        assertEquals(listOf("message_send", "אמא של דני", null, null), one("תשלח הודעה לאמא של דני"))
        assertEquals(listOf("call_contact", "אמא", null, null), one("תתקשר לאמא שלי"))
        assertEquals(listOf("call_contact", "mom", null, null), one("call my mom"))
        assertEquals(listOf("message_send", "dan", "whatsapp", "i'm late"), one("whatsapp dan i'm late"))
        assertEquals(listOf("message_send", "mom", null, "i'm on my way"), one("send mom a text saying i'm on my way"))
    }

    @Test fun `every Monday is one day, and a month has an end`() {
        val now = LocalDateTime.of(2026, 12, 22, 10, 0)
        fun one(said: String) = CommandEngine().parse(said, now).single().also { assertEquals(said, "reminder_set", it.id) }.arguments
        for (said in listOf("תזכיר לי כל יום שני לזרוק את הזבל", "תזכיר לי לזרוק את הזבל כל יום שני", "תזכיר לי כל יום שני בשמונה לזרוק את הזבל", "remind me every monday to take out the trash"))
            assertEquals(said, "MONDAY", one(said)["days"])
        for (said in listOf("תזכיר לי בסוף החודש לשלם ארנונה", "remind me at the end of the month to pay rent")) assertEquals(said, "2026-12-31T09:00", one(said)["time"])
        assertEquals("2027-01-01T09:00", one("תזכיר לי בתחילת החודש הבא לשלם ארנונה")["time"])
        assertEquals(mapOf("name" to "הזבל", "to" to "2026-12-23"), CommandEngine().parse("תדחה את התזכורת על הזבל למחר", now).single().arguments)
        assertEquals("2026-12-22T14:00", one("תזכיר לי היום בשתיים לזרוק את הזבל")["time"])
    }

    @Test fun `every hour is not every day`() {
        check("תזכיר לי לשתות כל שעה", call("reminder_every", "text" to "לשתות", "seconds" to 3600.0))
        val days = "MONDAY,TUESDAY,WEDNESDAY,THURSDAY,FRIDAY,SATURDAY,SUNDAY"
        for (said in listOf("תזכיר לי לקחת כדור כל יום בשמונה", "תזכיר לי כל יום בשמונה לקחת כדור"))
            CommandEngine().parse(said, LocalDateTime.of(2026, 12, 22, 10, 0)).single().let { assertEquals(said, listOf("reminder_set", "לקחת כדור", days), listOf(it.id, it.arguments["text"], it.arguments["days"])) }
        check("tell mom that I'm late", call("message_send", "contact" to "mom", "message" to "I'm late"))
        check("tell dad I love him", call("message_send", "contact" to "dad", "message" to "I love him"))
        check("text my wife I'm on my way", call("message_send", "contact" to "wife", "message" to "I'm on my way"))
        for (said in listOf("tell mom that I am late and turn on the flashlight", "tell Dan I am late and turn on the flashlight"))
            assertEquals(said, listOf("message_send", "flashlight_on"), CommandEngine().parse(said, LocalDateTime.of(2026, 12, 22, 10, 0)).map { it.id })
        for (said in listOf("tell me a joke", "tell us something", "tell me about Rome", "text me", "tell the time")) assertTrue(said, CommandEngine().parse(said, LocalDateTime.of(2026, 12, 22, 10, 0)).none { it.id == "message_send" })
    }

    @Test fun `understands durations`() {
        check("טיימר לדקה", timer(60))
        check("timer for 1 minute", timer(60))
        check("תשים טיימר לחמש דקות", timer(300))
        check("תפעיל טיימר ל-5 דקות", timer(300))
        check("set a timer for half an hour", timer(1_800))
        check("טיימר לשעה וחצי", timer(5_400))
        check("טיימר לחצי שעה", timer(1_800))
        check("טיימר לשעתיים ועשר דקות", timer(7_800))
        check("תשימי טיימר לרבע שעה", timer(900))
        check("timer for an hour and a half", timer(5_400))
        check("set a timer for two and a half hours", timer(9_000))
        check("set a pasta timer for 9 minutes", timer(540, "name" to "pasta"))
        check("תשים טיימר לפסטה ל-9 דקות", timer(540, "name" to "פסטה"))
        check("טיימר לדקה ועשרים שניות", timer(80))
    }

    @Test fun `Hebrew as people say it, from a friend's report`() {
        fun alarm(time: String) = call("alarm_set", "time" to time)
        check("תפעיל שעון מעורר", call("alarm_set"))
        check("תדליק את השעון המעורר", call("alarm_set"))
        check("תפעיל טיימר", call("timer_start"))
        listOf("אתה יכול לשים לי שעון מעורר לשבע בבוקר", "אני צריך שעון מעורר לשבע בבוקר", "תעשה לי שעון מעורר לשבע בבוקר", "תעזור לי לשים שעון מעורר לשבע בבוקר", "אח שלי תדליק שעון מעורר לשבע בבוקר", "אני רוצה שעון מעורר לשבע בבוקר")
            .forEach { check(it, alarm("2026-12-23T07:00")) }
        check("תבטל את השעון מעורר", call("alarm_cancel"))
        check("תדליק את הפנס בבקשה", call("flashlight_on"))
        check("turn on the flashlight please", call("flashlight_on"))
        check("אתה יכול לשלוח הודעה לדני שאני מאחר", call("message_send", "contact" to "דני", "message" to "אני מאחר"))
        check("אתה מוכן להעיר אותי בשש", alarm("2026-12-23T06:00"))
        check("wake me up at 2", alarm("2026-12-22T14:00"))
        check("תשים שיר של עומר אדם", call("music_search", "query" to "עומר אדם"))
        check("play Hey Jude by the Beatles", call("music_search", "query" to "Hey Jude", "artist" to "the Beatles"))
        check("תעלה את המזגן בשתי מעלות", call("home_temperature_change", "device" to "המזגן", "degrees" to 2.0, "down" to false))
        check("turn the AC down by 3 degrees", call("home_temperature_change", "device" to "AC", "degrees" to 3.0, "down" to true))
    }

    @Test fun `understands times`() {
        fun alarm(time: String) = call("alarm_set", "time" to time)
        check("תעיר אותי בשבע", alarm("2026-12-23T07:00"))
        check("wake me up at 2", alarm("2026-12-22T14:00"))
        check("תעירי אותי מחר בשבע", alarm("2026-12-23T07:00"))
        check("wake me up at 7 am", alarm("2026-12-23T07:00"))
        check("set an alarm for quarter to eight in the evening", alarm("2026-12-22T19:45"))
        check("תשים שעון מעורר לרבע לשמונה", alarm("2026-12-22T19:45"))
        check("תשים שעון מעורר למחר בשש וחצי בבוקר", alarm("2026-12-23T06:30"))
        check("set an alarm for half past six tomorrow morning", alarm("2026-12-23T06:30"))
        check("alarm at 23:15", alarm("2026-12-22T23:15"))
        check("תשים שעון מעורר כל יום בשבע בבוקר", call("alarm_set", "time" to "2026-12-23T07:00", "days" to "MONDAY,TUESDAY,WEDNESDAY,THURSDAY,FRIDAY,SATURDAY,SUNDAY"))
    }

    @Test fun `what repeats, and an alarm for another day, does not depend on when it was said`() {
        for (hour in listOf(5, 9, 14, 19, 23)) {
            val at = LocalDateTime.of(2026, 12, 22, hour, 10)
            fun time(said: String) = engine.parse(said, at).single().arguments["time"].toString().let(LocalDateTime::parse).also { assertTrue("$said at $hour: $it", it > at) }
            for (said in listOf("wake me every day at 7", "wake me up at 7 on weekdays", "תעיר אותי כל יום בשבע", "wake me tomorrow at 7", "wake me every morning at 7", "תעיר אותי כל בוקר בשבע")) assertEquals("$said at $hour", 7, time(said).hour)
            for (said in listOf("wake me tomorrow at 6", "תעיר אותי מחר בשש", "wake me every day at 6:15")) assertEquals("$said at $hour", 6, time(said).hour)
            for (said in listOf("wake me every day at 7 pm", "wake me every evening at 7", "wake me every evening at 19:00", "תזכיר לי כל ערב בשבע לשתות מים", "wake me every day at 19:00", "תעיר אותי כל יום בשבע בערב", "remind me every day at 7 pm to say good morning")) assertEquals("$said at $hour", 19, time(said).hour)
            for (said in listOf("remind me every day at 8 to take a pill", "תזכיר לי כל יום בשמונה לקחת כדור", "remind me every day at 8 to say good night")) assertEquals("$said at $hour", 8, time(said).hour)
            assertEquals(17, time("remind me every day at 5 to feed the dog").hour)
        }
    }

    @Test fun `a meeting goes to the calendar, on the day that was said`() {
        fun event(title: String, time: String) = call("calendar_add", "title" to title, "time" to time)
        check("add a meeting with Dana tomorrow at 10", event("meeting with Dana", "2026-12-23T10:00"))
        check("schedule a meeting called budget tomorrow at 10", event("budget", "2026-12-23T10:00"))
        check("schedule an event called party for Friday at 8pm", event("party", "2026-12-25T20:00"))
        check("add a dentist appointment for Monday at 9", event("dentist appointment", "2026-12-28T09:00"))
        check("תקבע פגישה עם דנה מחר ב-10", event("פגישה עם דנה", "2026-12-23T10:00"))
        // Nobody meets at five in the morning, and an hour alone stays on the day of the event.
        assertEquals(17, engine.parse("add a meeting with Dana tomorrow at 5", LocalDateTime.of(2026, 12, 22, 10, 0)).single().arguments["time"].toString().let(LocalDateTime::parse).hour)
        for (hour in listOf(8, 14, 20)) {
            fun time(said: String) = engine.parse(said, LocalDateTime.of(2026, 12, 22, hour, 10)).single().let { it.arguments["time"] ?: it.arguments["to"] }
            assertEquals("11:00", time("move the meeting with Dana to 11")); assertEquals("16:00", time("move the meeting with Dana to 4"))
            assertEquals("2026-12-23T11:00", time("move the meeting with Dana to tomorrow at 11"))
            assertEquals("~06:00", time("move my alarm to 6")); assertEquals("18:00", time("move my alarm to 6 pm"))
        }
        for (other in listOf("add a timer tomorrow at 9", "add milk tomorrow at 9", "add milk to the shopping list")) assertTrue(other, engine.parse(other, LocalDateTime.of(2026, 12, 22, 10, 0)).none { it.id == "calendar_add" })
    }

    @Test fun `tell someone is a message, and tell me is not`() {
        check("tell Mom I'll be late", call("message_send", "contact" to "Mom", "message" to "I'll be late"))
        check("write to Dani that dinner is ready", call("message_send", "contact" to "Dani", "message" to "dinner is ready"))
        for (said in listOf("tell me a joke", "tell us something", "tell me about Rome", "text me")) assertTrue(said, engine.parse(said, now).none { it.id == "message_send" })
        assertEquals("2026-12-22T20:15", engine.parse("remind me to call Mom this evening", LocalDateTime.of(2026, 12, 22, 19, 15)).single().arguments["time"])
        assertEquals("2026-12-22T20:15", engine.parse("תזכיר לי להתקשר לאמא הערב", LocalDateTime.of(2026, 12, 22, 19, 15)).single().arguments["time"])
        assertEquals("2026-12-22T19:00", engine.parse("remind me to call Mom this evening", now).single().arguments["time"])
    }

    @Test fun `reads many ways to say a time`() {
        mapOf(
            "tomorrow evening" to "2026-12-23T19:00", "מחר בערב" to "2026-12-23T19:00", "הערב" to "2026-12-22T19:00",
            "in 20 minutes" to "2026-12-22T10:20", "בעוד שעתיים" to "2026-12-22T12:00", "עוד רבע שעה" to "2026-12-22T10:15",
            "ביום שלישי בעשר בבוקר" to "2026-12-29T10:00", "on friday at 3" to "2026-12-25T15:00",
            "tonight at 9" to "2026-12-22T21:00", "ב-5 בינואר בשמונה בערב" to "2027-01-05T20:00",
            "january 5th at 8 pm" to "2027-01-05T20:00", "מחרתיים בצהריים" to "2026-12-24T12:00",
            "at midnight" to "2026-12-23T00:00", "07:30" to "2026-12-23T07:30", "שמונה ועשרים" to "2026-12-22T20:20",
            "חמש דקות לשמונה בערב" to "2026-12-22T19:55", "seven thirty pm" to "2026-12-22T19:30",
            "24/12 at 14:00" to "2026-12-24T14:00", "מחר בשלוש" to "2026-12-23T15:00", "ten past eight" to "2026-12-22T20:10",
            "שמונה וחצי בערב" to "2026-12-22T20:30", "today at 5" to "2026-12-22T17:00",
        ).forEach { (said, time) -> assertEquals(said, LocalDateTime.parse(time), parseTime(words(said), now)) }
        listOf("milk", "the car", "מחר חלב", "25:00", "at", "קניות").forEach { assertNull(it, parseTime(words(it), now)) }
    }

    @Test fun `reads numbers in words`() {
        mapOf(
            "עשרים וחמש" to 25, "twenty five" to 25, "מאה וחמישים" to 150, "a hundred and fifty" to 150, "שלוש מאות" to 300,
            "two thousand five hundred" to 2_500, "אלפיים" to 2_000, "שמונה עשרה" to 18, "1,000" to 1_000, "100" to 100,
            "שלושת אלפים" to 3_000, "מאתיים ועשרים" to 220,
        ).forEach { (said, number) -> assertEquals(said, number.toDouble(), parseNumber(words(said))!!, 0.0) }
        assertEquals(2.5, parseNumber(words("שתיים וחצי"))!!, 0.0)
        listOf("five six", "hello", "and", "").forEach { assertNull(it, parseNumber(words(it))) }
    }

    @Test fun `reminders keep the text and find the time`() {
        check("Remind me to buy milk and eggs tomorrow at 9", call("reminder_set", "text" to "buy milk and eggs", "time" to "2026-12-23T09:00"))
        check("תזכיר לי מחר בעשר לקנות חלב", call("reminder_set", "time" to "2026-12-23T10:00", "text" to "לקנות חלב"))
        check("תזכירי לי לצאת עם הכלב בעוד שעה", call("reminder_set", "text" to "לצאת עם הכלב", "time" to "2026-12-22T11:00"))
        check("remind me in 10 minutes to call Dana", call("reminder_set", "time" to "2026-12-22T10:10", "text" to "call Dana"))
        check("תזכיר לי לשלם חשבון", call("reminder_set", "text" to "לשלם חשבון"))
    }

    @Test fun `two commands in one sentence`() {
        check("turn on the flashlight and set a timer for 5 minutes", call("flashlight_on"), timer(300))
        check("תדליק את הפנס ותפעיל טיימר ל-5 דקות", call("flashlight_on"), timer(300))
        check("open YouTube and turn on the flashlight", call("open_app", "app" to "YouTube"), call("flashlight_on"))
        check("תפתח את Spotify ותגביר את הווליום, ואז תכבה את הפנס", call("open_app", "app" to "Spotify"), call("volume_up"), call("flashlight_off"))
        check("Add milk and eggs to the shopping list", call("list_add", "list" to "shopping", "item" to "milk and eggs"))
        check("תוסיף חלב וביצים לרשימת הקניות", call("list_add", "list" to "shopping", "item" to "חלב וביצים"))
        check(
            "add milk to the shopping list and add bread to the shopping list",
            call("list_add", "list" to "shopping", "item" to "milk"), call("list_add", "list" to "shopping", "item" to "bread"),
        )
        check("remind me to buy milk and call mom at 9 pm", call("reminder_set", "text" to "buy milk and call mom", "time" to "2026-12-22T21:00"))
        check("set a timer for an hour and 20 minutes", timer(4_800))
    }

    @Test fun `lists`() {
        check("Put batteries on my camping list", call("list_add", "item" to "batteries", "list" to "camping"))
        check("תוסיפי לחם לרשימת הסופר", call("list_add", "list" to "shopping", "item" to "לחם"))
        check("מה יש ברשימת הקניות?", call("list_read", "list" to "shopping"))
        check("new task call the bank", call("list_add", "list" to "tasks", "item" to "call the bank"))
    }

    @Test fun `ordinary sentences are not commands`() {
        listOf(
            "I turned on the flashlight yesterday and it broke",
            "אתמול הדלקתי את הפנס", "How does an alarm clock work?", "איך עובד שעון מעורר?", 
            "Why is the volume of a sphere 4/3 pi r cubed?", "The timer on my oven is broken", "הטיימר בתנור שלי מקולקל",
            "I like to scroll through photos", "Is it safe to lock a phone in a car?", "מה דעתך על הטלפון החדש?",
            "Who invented the bicycle?", "מי המציא את האופניים?", "I have five minutes", "יש לי חמש דקות",
            "My brightness in the morning is coffee", "כמה עולה סוללה לרכב?", "Write a poem about going home",
            "תכתוב שיר על מסך הבית", "What should I paste on the wall?", "Can you explain how Bluetooth works?",
            "אני אוהב את הצליל של הגשם", 
            "מה זה אומר serendipity", "It is time to go", "The list of kings of England", "רשימת מלכי ישראל", "Silence is golden", "שתיקה שווה זהב",
            "I will call you later", "אני אתקשר אליך אחר כך", "He said turn on the flashlight", "הוא אמר תדליק את הפנס",
        ).forEach { check(it) }
    }

    @Test fun `opening what is on the screen is a task inside the app`() {
        val engine = CommandEngine()
        for (said in listOf("open the first video", "play the second video", "tap on the first result", "תפתח את הסרטון הראשון", "תלחץ על הסרטון השני", "תיכנס לתוצאה הראשונה")) {
            val calls = engine.parse(said)
            assertEquals(said, listOf("app_task"), calls.map { it.id })
            assertEquals(said, calls.single().arguments["task"])
        }
        assertEquals("youtube_search", engine.parse("search youtube cats").single().id)
        assertEquals("youtube_search", engine.parse("תחפש יוטיוב חתולים").single().id)
    }

    @Test fun `a sentence with do not never runs the command`() {
        val now = LocalDateTime.of(2026, 12, 22, 10, 0)
        for (said in listOf("don't call mom", "do not set a timer for 5 minutes", "don't delete the shopping list and don't call dan", "never open whatsapp", "אל תתקשר לאמא", "אל תמחק את הרשימה", "אל תשלח את ההודעה לדני", "אל תפתח את הדלת", "אל תבטל את הטיימר"))
            assertEquals(said, emptyList<String>(), CommandEngine().parse(said, now).map { it.id }.filter { it != "small_talk" })
    }

    @Test fun `the thing of the first room is meant in the second one too`() {
        fun devices(said: String) = CommandEngine().parse(said, LocalDateTime.of(2026, 12, 22, 10, 0)).map { "${it.arguments["on"]} ${it.arguments["device"]}" }
        assertEquals(listOf("true האור בסלון", "false האור במטבח"), devices("תדליק את האור בסלון ותכבה במטבח"))
        assertEquals(listOf("true האור בסלון", "false הטלוויזיה"), devices("תדליק את האור בסלון ותכבה את הטלוויזיה"))
    }

    @Test fun `five more minutes are five, and WhatsApp is no part of a name`() {
        fun one(said: String) = CommandEngine().parse(said, LocalDateTime.of(2026, 12, 22, 10, 0)).single()
        for ((said, seconds) in listOf("five more minutes" to 300.0, "עוד חמש דקות" to 300.0, "תן לי עוד חמש דקות לישון" to 300.0, "עוד עשר דקות" to 600.0, "עוד רבע שעה" to 900.0))
            one(said).let { assertEquals(said, "alarm_snooze" to seconds, it.id to it.arguments["seconds"]) }
        for (said in listOf("תשלח לדני וואטסאפ אני מגיע בחמש", "תשלח וואטסאפ לדני", "תשלח whatsapp לדני")) one(said).let { assertEquals(said, listOf("message_send", "דני", "whatsapp"), listOf(it.id, it.arguments["contact"], it.arguments["app"])) }
        assertEquals("דני", one("תשלח לדני הודעה").arguments["contact"])
    }
}
