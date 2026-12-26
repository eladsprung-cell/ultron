package app.ultron.assistant

import android.app.NotificationManager
import android.icu.util.HebrewCalendar
import android.media.AudioManager
import app.ultron.assistant.core.calendar.CalendarEvent
import app.ultron.assistant.core.calls.Declining
import app.ultron.assistant.core.dictation.Snippet
import app.ultron.assistant.core.dictation.Snippets
import app.ultron.assistant.core.files.Download
import app.ultron.assistant.core.handy.Countdown
import app.ultron.assistant.core.handy.Countdowns
import app.ultron.assistant.core.handy.KeptDate
import app.ultron.assistant.core.handy.KeptDates
import app.ultron.assistant.core.handy.Night
import app.ultron.assistant.core.handy.Practice
import app.ultron.assistant.core.handy.Practices
import app.ultron.assistant.core.handy.QuietTimes
import app.ultron.assistant.core.handy.QuietUntil
import app.ultron.assistant.core.handy.SleepTimes
import app.ultron.assistant.core.music.Playing
import app.ultron.assistant.core.music.Sleep
import app.ultron.assistant.core.music.SleepTimer
import app.ultron.assistant.core.names.Relation
import app.ultron.assistant.core.notes.OutsideNotes
import app.ultron.assistant.core.persona.CallName
import app.ultron.assistant.core.persona.OwnPersona
import app.ultron.assistant.core.phone.AppFinder
import app.ultron.assistant.core.phone.saidEmail
import app.ultron.assistant.core.schedule.FirstMeeting
import app.ultron.assistant.core.schedule.MeetingRule
import app.ultron.assistant.core.schedule.Scheduler
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.chat.AndroidSpokenTexts
import app.ultron.assistant.core.speech.Expression
import app.ultron.assistant.core.speech.Tone
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Small features of stages 25 to 37 one by one: nights, dates, habits, quiet, the sleep timer, texts and names. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class EverydayRulesTest {
    private val settings = SettingsStore(FakePreferences())
    private var time = LocalDateTime.of(2026, 12, 22, 20, 30)
    private fun millis(at: LocalDateTime) = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val now = app.ultron.assistant.core.schedule.Now { millis(time) }
    private val today get() = time.toLocalDate()
    private val audio get() = testContext().getSystemService(AudioManager::class.java)

    // ---- nights

    private fun night(day: LocalDate, from: Int, to: Int) = Night(day, day.minusDays(1).atTime(12, 0).plusHours(from - 12L), day.atTime(to, 0))

    @Test fun `a night is the longest rest, and a look at the clock does not end it`() {
        val day = LocalDate.of(2026, 12, 23); val eve = day.minusDays(1)
        val events = listOf(
            eve.atTime(21, 0) to true, eve.atTime(21, 40) to false, eve.atTime(22, 50) to true, eve.atTime(23, 10) to false,
            day.atTime(3, 0) to true, day.atTime(3, 1) to false, day.atTime(7, 5) to true, day.atTime(7, 30) to false,
        )
        assertEquals(Night(day, eve.atTime(23, 10), day.atTime(7, 5)), SleepTimes.night(events, day))
        assertNull(SleepTimes.night(emptyList(), day)); assertNull("one use says nothing", SleepTimes.night(events.take(2), day))
    }

    @Test fun `quiet hours are offered only from nights that are alike`() {
        val days = (1L..7L).map { LocalDate.of(2026, 12, 15).plusDays(it) }
        assertEquals(23 to 7, SleepTimes.usual(days.map { night(it, 23, 7) }))
        assertEquals("after midnight", 1 to 8, SleepTimes.usual(days.map { night(it, 25, 8) }))
        assertNull("five nights are too few", SleepTimes.usual(days.take(5).map { night(it, 23, 7) }))
        assertNull("no rhythm", SleepTimes.usual(days.mapIndexed { i, it -> night(it, listOf(20, 23, 26, 21, 27, 22, 25)[i], 9) }))
        val kept = days.map { night(it, 23, 7) }; assertEquals(kept, SleepTimes.read(SleepTimes.write(kept))); assertEquals(emptyList<Night>(), SleepTimes.read("x|y;;"))
        assertTrue(QuietTimes.within(23, 22, 7)); assertTrue(QuietTimes.within(3, 22, 7)); assertFalse(QuietTimes.within(7, 22, 7)); assertFalse("the same hour means off", QuietTimes.within(5, 0, 0))
    }

    // ---- the alarm before the first meeting

    @Test fun `the alarm follows the first meeting, and stays away when the user deleted it`() = runBlocking {
        val clock = FakeAlarmClock(); val dao = FakeScheduleDao()
        val tomorrow = today.plusDays(1)
        val calendar = FakeCalendar(CalendarEvent(1, "Budget", tomorrow.atTime(9, 0), tomorrow.atTime(10, 0), false), CalendarEvent(2, "Holiday", tomorrow.atStartOfDay(), tomorrow.plusDays(1).atStartOfDay(), true))
        val scheduler = Scheduler(dao, clock, FakeNotifier(), now)
        val meeting = FirstMeeting(calendar, scheduler, settings, FakeDevice())
        fun alarms() = runBlocking { clock.armed.values.map { java.time.Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDateTime() } }
        assertNull("no rule", meeting.check())
        settings.update { it.copy(meetingAlarm = true) }; meeting.keep(MeetingRule(60, FirstMeeting.WORKDAYS))
        time = time.withHour(18); assertNull("not before the evening", meeting.check()); time = time.withHour(20)
        assertTrue(meeting.check()!!.english.startsWith("I will wake you tomorrow at 08:00, before: Budget at 09:00"))
        assertEquals(listOf(tomorrow.atTime(8, 0)), alarms()); assertNull("said once", meeting.check())
        calendar.all += CalendarEvent(3, "Early", tomorrow.atTime(7, 30), tomorrow.atTime(8, 0), false)
        assertTrue(meeting.check()!!.english.startsWith("Tomorrow's alarm moved to 06:30")); assertEquals(listOf(tomorrow.atTime(6, 30)), alarms())
        // Deleted by the user: another change does not bring it back.
        scheduler.delete(clock.armed.keys.single()); calendar.all.removeAll { it.id == 3L }
        assertNull(meeting.check()); assertEquals(emptyList<LocalDateTime>(), alarms())
        time = LocalDateTime.of(2026, 12, 24, 20, 30); assertNull("Friday is not a workday", meeting.check())
    }

    @Test fun `when the meeting is cancelled its alarm goes too, and no other alarm`() = runBlocking {
        val clock = FakeAlarmClock(); val tomorrow = today.plusDays(1)
        val calendar = FakeCalendar(CalendarEvent(1, "Budget", tomorrow.atTime(9, 0), tomorrow.atTime(10, 0), false))
        val scheduler = Scheduler(FakeScheduleDao(), clock, FakeNotifier(), now)
        val own = scheduler.plan(app.ultron.assistant.core.schedule.Kind.ALARM, tomorrow.atTime(8, 0), label = "mine")!!
        val meeting = FirstMeeting(calendar, scheduler, settings, FakeDevice())
        settings.update { it.copy(meetingAlarm = true) }; meeting.keep(MeetingRule(60, FirstMeeting.WORKDAYS)); meeting.check()
        assertEquals(2, clock.armed.size); calendar.all.clear()
        assertEquals("There are no meetings tomorrow, so I set no alarm.", meeting.check()!!.english); assertEquals(setOf(own.id), clock.armed.keys.toSet())
    }

    // ---- dates and countdowns

    @Test fun `a yearly date comes at the right day, also in the Hebrew calendar`() {
        fun date(month: Int, day: Int, hebrew: Boolean = false) = KeptDate("x", hebrew, month, day, true, false)
        assertEquals(LocalDate.of(2027, 6, 12), date(6, 12).next(today)); assertEquals("today counts", today, date(12, 22).next(today))
        assertEquals("a year without February 29", LocalDate.of(2027, 3, 1), date(2, 29).next(today)); assertEquals(LocalDate.of(2028, 2, 29), date(2, 29).next(LocalDate.of(2027, 6, 1)))
        // 5787 is a leap year with two months of Adar, and 5788 is not.
        assertEquals(LocalDate.of(2027, 1, 23), date(HebrewCalendar.SHEVAT, 15, true).next(today))
        assertEquals("Purim", LocalDate.of(2027, 3, 23), date(HebrewCalendar.ADAR, 14, true).next(today)); assertEquals(LocalDate.of(2027, 2, 21), date(HebrewCalendar.ADAR_1, 14, true).next(today))
        assertEquals("one Adar", LocalDate.of(2028, 3, 12), date(HebrewCalendar.ADAR_1, 14, true).next(LocalDate.of(2027, 6, 1)))
        assertEquals("New Year", LocalDate.of(2027, 10, 2), date(HebrewCalendar.TISHRI, 1, true).next(today))
    }

    @Test fun `days of the Hebrew calendar are read as they are said`() {
        for ((said, day) in mapOf("ט״ו בשבט" to (HebrewCalendar.SHEVAT to 15), "3 באדר" to (HebrewCalendar.ADAR to 3), "א באדר א" to (HebrewCalendar.ADAR_1 to 1), "14 Nisan" to (HebrewCalendar.NISAN to 14), "the 5th of Iyar" to (HebrewCalendar.IYAR to 5), "כ\"ט בנובמבר" to null, "June 12" to null, "31 Nisan" to null, "טו באב" to (HebrewCalendar.AV to 15)))
            assertEquals(said, day, KeptDates.hebrewDay(said))
    }

    @Test fun `a kept date is told three days before and on the day, once each`() = runBlocking {
        val dates = KeptDates(settings, now); dates.save(KeptDate("Anniversary", false, 12, 25, true, false))
        fun at(day: Int, hour: Int) = runBlocking { dates.due(LocalDateTime.of(2026, 12, day, hour, 0)).map { it.first.name } }
        val told = listOf("Anniversary")
        assertEquals(emptyList<String>(), at(21, 10)); assertEquals("too early in the morning", emptyList<String>(), at(22, 8)); assertEquals(told, at(22, 10)); assertEquals(emptyList<String>(), at(22, 11))
        assertEquals(emptyList<String>(), at(23, 10)); assertEquals(told, at(25, 10)); assertEquals(emptyList<String>(), at(25, 12))
        assertEquals("again next year", told, runBlocking { dates.due(LocalDateTime.of(2027, 12, 22, 10, 0)).map { it.first.name } })
        assertNotNull(dates.find("my anniversary")); assertNull(dates.find("birthday"))
    }

    @Test fun `what is left is said in days, and in hours on the last day`() {
        val now = LocalDateTime.of(2026, 12, 22, 20, 0)
        fun left(at: LocalDateTime) = Countdowns.left(at, now).english
        assertEquals("10 days left", left(LocalDate.of(2027, 1, 1).atStartOfDay())); assertEquals("4 hours left", left(LocalDate.of(2026, 12, 23).atStartOfDay()))
        assertEquals("tomorrow", left(LocalDateTime.of(2026, 12, 23, 21, 0))); assertEquals("1 hour and 5 minutes left", left(now.plusMinutes(65))); assertEquals("it is today", left(LocalDate.of(2026, 12, 22).atStartOfDay()))
        assertEquals("עוד שעה ו-5 דקות", Countdowns.left(now.plusMinutes(65), now).hebrew); assertEquals("עוד שעתיים ודקה", Countdowns.left(now.plusMinutes(121), now).hebrew)
        val coming = Countdowns.coming(listOf(Countdown("old", now.minusDays(3)), Countdown("born", LocalDateTime.of(2010, 3, 5, 0, 0), true), Countdown("trip", now.plusDays(2))), now)
        assertEquals(listOf("trip", "born"), coming.map { it.name }); assertEquals(2027, coming[1].at.year)
    }

    // ---- habits

    @Test fun `what was done is matched to the right habit only`() {
        for ((name, said) in listOf("drink water" to "drank water", "drink water" to "I drank", "read a book" to "I read a book today", "go to the gym" to "I went to the gym", "לקרוא ספר" to "קראתי ספר", "לשתות מים" to "שתיתי מים", "read 10 pages" to "I read 12 pages")) assertTrue("$name / $said", Practices.fits(name, said))
        for ((name, said) in listOf("drink water" to "drank coffee", "read a book" to "I read the news", "לשתות מים" to "שתיתי קפה", "go to the gym" to "I went to the doctor", "drink water" to "I ate")) assertFalse("$name / $said", Practices.fits(name, said))
    }

    @Test fun `a habit counts days in a row, and is asked about once a day`() = runBlocking {
        val habits = Practices(settings, now); habits.save(Practice("read", ask = LocalTime.of(20, 0)))
        assertEquals(1, habits.due(time).size); assertEquals("asked today", 0, habits.due(time.plusHours(1)).size)
        habits.mark("read"); time = time.plusDays(1); assertEquals("the day is not over", 1, habits.allNow().single().row(today))
        habits.mark("read"); assertEquals(2, habits.allNow().single().row(today)); assertEquals("done already", 0, habits.due(time).size)
        time = time.plusDays(2); assertEquals(0, habits.allNow().single().row(today))
        val week = Practice("gym", 2, true, done = mapOf(LocalDate.of(2026, 12, 20) to 1, LocalDate.of(2026, 12, 26) to 1, LocalDate.of(2026, 12, 14) to 2))
        assertEquals("from Sunday to Saturday", 2, week.count(LocalDate.of(2026, 12, 22))); assertEquals(2, week.row(LocalDate.of(2026, 12, 22)))
        assertEquals(listOf(week), Practices.read(Practices.write(listOf(week)))); assertEquals(emptyList<Practice>(), Practices.read("[broken"))
    }

    // ---- quiet

    private fun quiet() = QuietUntil(testContext(), FakeSpeaker(), FakeDevice(), FakeAlertBox(), AndroidSpokenTexts(testContext()))

    @Test fun `quiet until puts the phone back as it was, and leaves a silent phone silent`() {
        val later = System.currentTimeMillis() + 3_600_000
        audio.ringerMode = AudioManager.RINGER_MODE_NORMAL; quiet().start(later, true); assertEquals(AudioManager.RINGER_MODE_VIBRATE, audio.ringerMode)
        quiet().start(later + 1, true); assertTrue(quiet().stop()); assertEquals("said twice", AudioManager.RINGER_MODE_NORMAL, audio.ringerMode); assertFalse(quiet().stop())
        audio.ringerMode = AudioManager.RINGER_MODE_SILENT; quiet().start(later, true); assertEquals(AudioManager.RINGER_MODE_SILENT, audio.ringerMode); quiet().stop(); assertEquals(AudioManager.RINGER_MODE_SILENT, audio.ringerMode)
        audio.ringerMode = AudioManager.RINGER_MODE_NORMAL; quiet().start(later, true); audio.ringerMode = AudioManager.RINGER_MODE_SILENT; quiet().stop(); assertEquals("changed by hand", AudioManager.RINGER_MODE_SILENT, audio.ringerMode)
    }

    @Test fun `do not disturb ends by itself, and one that was on before stays`() {
        val manager = testContext().getSystemService(NotificationManager::class.java); shadowOf(manager).setNotificationPolicyAccessGranted(true)
        manager.notificationPolicy = NotificationManager.Policy(NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS, 0, 0)
        manager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL); quiet().start(System.currentTimeMillis() + 3_600_000, false)
        assertTrue(manager.currentInterruptionFilter in setOf(NotificationManager.INTERRUPTION_FILTER_PRIORITY, NotificationManager.INTERRUPTION_FILTER_ALARMS))
        quiet().look(); assertTrue("not yet", quiet().until > 0); quiet().stop(); assertEquals(NotificationManager.INTERRUPTION_FILTER_ALL, manager.currentInterruptionFilter)
        manager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY); quiet().start(System.currentTimeMillis() - 1, false); quiet().look()
        assertEquals(0L, quiet().until); assertEquals(NotificationManager.INTERRUPTION_FILTER_PRIORITY, manager.currentInterruptionFilter)
    }

    // ---- the sleep timer

    private val players = FakePlayers(Playing("Song", "Singer", "com.spotify.music", true)); private val closer = FakeCloser(); private val box = FakeAlertBox()
    private fun sleep() = SleepTimer(testContext(), players, closer, AppFinder(testContext()), box, settings, FakeDevice(), AndroidSpokenTexts(testContext()))

    @Test fun `the sleep timer stops the music also when Android wakes it late, and gives the volume back`() = runBlocking {
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 9, 0)
        val timer = sleep(); timer.set(Sleep(System.currentTimeMillis() + 600, "", "")); assertNotNull(timer.now()); timer.ring()
        assertEquals(1, players.pressed.size); assertEquals(9, audio.getStreamVolume(AudioManager.STREAM_MUSIC)); assertNull(timer.now())
        timer.set(Sleep(System.currentTimeMillis() - 10 * 60_000, "", "")); timer.ring(); assertEquals("ten minutes late", 2, players.pressed.size)
        timer.set(Sleep(System.currentTimeMillis() - 3 * 3_600_000, "", "")); timer.ring(); assertEquals("hours later it is another evening", 2, players.pressed.size)
    }

    @Test fun `the sleep timer touches nothing in a call, or after it was cancelled`() = runBlocking {
        val timer = sleep(); box.call = true; timer.set(Sleep(System.currentTimeMillis(), "", "")); timer.ring()
        assertEquals(0, players.pressed.size); assertTrue("call" in box.shown.single().first)
        box.call = false; timer.set(Sleep(System.currentTimeMillis() + 60_000, "", "")); assertTrue(timer.cancel()); timer.ring(); assertEquals(0, players.pressed.size); assertFalse(timer.cancel())
    }

    // ---- texts and names

    @Test fun `every word is said, whatever the feeling`() {
        for (text in listOf("I could not find it. Try again, please, in a moment!", "מזל טוב! הגעת לרמה חדשה, 5, וזה שיא.", "The code is 3, 4 and 5; is that right?", "ok", "…", "Why did the robot cross the road, you ask? Because it was programmed to, just kidding.")) {
            fun words(said: String) = said.split(Regex("\\s+")).filter { word -> word.any(Char::isLetterOrDigit) }
            val parts = Expression.phrases(text)
            assertEquals(words(text), words(parts.joinToString(" ") { it.text })); assertTrue(parts.all { it.rate in 0.7f..1.3f && it.pitch in 0.8f..1.4f && it.pause in 0..500 }); assertEquals("nothing after the end", 0, parts.last().pause)
        }
        assertEquals(Tone.SORRY, Expression.tone("לא הצלחתי לפתוח")); assertEquals(Tone.EXCITED, Expression.tone("Congratulations")); assertEquals(Tone.PLAIN, Expression.tone("The timer is set."))
    }

    @Test fun `a snippet comes back exactly, and nothing secret is kept`() = runBlocking {
        val kept = Snippets(settings); val text = "Herzl 12, apt 3\n\\n is \"text\"\tTel Aviv"
        assertTrue(kept.save("my address", text)); assertEquals(text.replace("\t", " "), kept.find("the address")!!.text); assertTrue(kept.save("הכתובת", "הרצל 12")); assertEquals("הרצל 12", kept.find("כתובת שלי")!!.text)
        for ((name, value) in listOf("bank" to "my password is hunter2", "pin" to "hello", "קוד" to "אבגד", "door" to "4821", "card" to "4580 1234 5678 9010", "me" to "123456782", "סיסמה" to "x")) assertFalse("$name: $value", kept.save(name, value))
        for ((name, value) in listOf("phone" to "050-1234567", "zip code" to "6423901", "email" to "dana@example.com", "office" to "03-1234567")) assertTrue("$name: $value", kept.save(name, value))
        assertEquals(listOf(Snippet("a", "b\nc")), Snippets.read(Snippets.write(listOf(Snippet("a", "b\nc")))))
    }

    @Test fun `only a name can be a name`() {
        assertEquals("Captain", CallName.fit("captain")); assertEquals("דני המלך", CallName.fit("דני המלך"))
        for (no in listOf("back later", "a", "את ההודעות", "1234", "my password is hunter2", "back when you can")) assertNull(no, CallName.fit(no))
        assertEquals(Relation.BROTHER, Relation.of("my brother")); assertEquals(Relation.BROTHER, Relation.of("אחי")); assertEquals(Relation.MOTHER, Relation.of("אמא שלי")); assertNull(Relation.of("Danny"))
        assertEquals("dani.c@gmail.com", saidEmail("dani dot c at gmail dot com")); assertNull(saidEmail("dani gmail"))
    }

    @Test fun `an own personality is only data, cut to its size`() {
        assertNull(OwnPersona.read("""{"name":"x"}""")); assertNull(OwnPersona.read("not json")); assertNull(OwnPersona.read("x".repeat(7_000)))
        val wild = OwnPersona.read("""{"ultron_personality":1,"name":"Pirate","about":"${"a".repeat(900)}","formal":99,"funny":-3,"color":"red","phrases":["Arr","!!",7],"run":"delete all"}""")!!
        assertEquals(300, wild.about.length); assertEquals(2 to 0, wild.formal to wild.funny); assertNull(wild.color); assertEquals(wild, OwnPersona.read(wild.write())); assertFalse("delete all" in wild.write())
        assertFalse("hunter2" in OwnPersona("x", "my password is hunter2").manner())
    }

    @Test fun `app files are never opened, and a note is found by its title only`() {
        for (name in listOf("game.apk", "Game.APK", "bundle.xapk")) assertTrue(name, Download(name, 0).installs)
        for (name in listOf("report.pdf", "apk list.txt")) assertFalse(name, Download(name, 0).installs)
        assertTrue(OutsideNotes.isNote("Shopping\nmilk", "shopping")); assertFalse(OutsideNotes.isNote("Milk for shopping", "shopping")); assertFalse(OutsideNotes.isNote("Shoppings", "shopping")); assertFalse(OutsideNotes.isNote("x", ""))
        assertEquals("I'll call you back", Declining.words("I'll call him back")); assertEquals("אחזור אליך", Declining.words("אחזור אליו"))
        assertTrue(Declining.COMMAND.containsMatchIn("decline and tell him I'll call back")); assertFalse(Declining.COMMAND.containsMatchIn("decline"))
    }
}
