package app.ultron.assistant.core.handy

import android.content.Context
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.action.Gate
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.command.words
import app.ultron.assistant.core.drive.DrivingState
import app.ultron.assistant.core.lists.ListDao
import app.ultron.assistant.core.persona.Mood
import app.ultron.assistant.core.profile.CurrentProfile
import app.ultron.assistant.core.schedule.Now
import app.ultron.assistant.core.settings.SettingsStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow

/** Tells the core to celebrate. A number that grows, so that every screen notices. */
object Party { val count = MutableStateFlow(0); fun start() { count.value++ } }

/** Small joys: a finished list, days in a row, a round number, a birthday, and a few hidden answers. Never at a bad moment. */
@Singleton
class Celebrations @Inject constructor(
    @ApplicationContext context: Context, private val settings: SettingsStore, private val profile: CurrentProfile, private val lists: ListDao, private val quiet: QuietTimes, private val driving: DrivingState,
    private val gate: Gate, private val device: DeviceState, private val now: Now,
) {
    /** Only counters and dates. */
    private val file = context.getSharedPreferences("celebrations", Context.MODE_PRIVATE)
    private fun key(name: String) = "$name-${profile.id.value}"
    private fun today(): LocalDate = Instant.ofEpochMilli(now.millis()).atZone(ZoneId.systemDefault()).toLocalDate()

    private suspend fun allowed(mood: Mood) = settings.current().celebrations && !mood.calm && !gate.kids && !driving.on.value && !device.isLocked() && !quiet.now()

    /** One short sentence after something that went well, or null. Counting goes on at quiet times too. */
    suspend fun after(action: String, arguments: Map<String, Any>, mood: Mood): LocalizedText? {
        if (!settings.current().celebrations || gate.kids) return null
        val day = today().toEpochDay()
        val last = file.getLong(key("day"), 0)
        val row = if (last == day) file.getInt(key("row"), 1) else if (last == day - 1) file.getInt(key("row"), 0) + 1 else 1
        val done = file.getInt(key("done"), 0) + 1
        file.edit().putLong(key("day"), day).putInt(key("row"), row).putInt(key("done"), done).apply()
        val list = (arguments["list"] as? String)?.takeIf { action == "list_check" }
        val finished = list != null && file.getLong(key("list"), 0) != day && lists.itemsNow(list).let { all -> all.size >= 2 && all.all { it.done } }
        val what = when {
            finished -> LocalizedText("הרשימה גמורה. כל הכבוד!", "The whole list is done. Well done!")
            last != day && row in ROWS -> LocalizedText("זה היום ה-$row ברציפות שלנו יחד.", "That makes $row days in a row together.")
            done in GOALS -> LocalizedText("זו הייתה הפקודה ה-$done שלך. לא רע בכלל.", "That was your command number $done. Not bad at all.")
            else -> return null
        }
        if (!allowed(mood)) return null
        if (finished) file.edit().putLong(key("list"), day).apply()
        Party.start()
        return what
    }

    /** A hidden answer, or a greeting on the user's birthday. Null for everything else, so nothing is ever taken over. */
    suspend fun surprise(text: String, mood: Mood): LocalizedText? {
        val said = words(text).joinToString(" ").removePrefix("ultron ").removePrefix("אולטרון ")
        val hidden = HIDDEN.firstOrNull { said in it.first }?.second
        val hello = said in HELLO && settings.current().birthday == "%02d-%02d".format(java.util.Locale.ROOT, today().monthValue, today().dayOfMonth)
        if (hidden == null && !hello || !allowed(mood)) return null
        Party.start()
        return hidden ?: LocalizedText("יום הולדת שמח! הליבה שלי בוערת היום במיוחד בשבילך.", "Happy birthday! My core burns extra bright for you today.")
    }

    companion object {
        private val ROWS = setOf(3, 7, 14, 30, 50, 100, 200, 365)
        private val GOALS = setOf(100, 250, 500, 1_000, 2_500, 5_000, 10_000)
        private val HELLO = setOf("hello", "hi", "hey", "good morning", "good evening", "its my birthday", "today is my birthday", "שלום", "היי", "הי", "בוקר טוב", "ערב טוב", "יש לי יום הולדת", "היום יום ההולדת שלי", "יש לי היום יום הולדת")
        private val HIDDEN = listOf(
            setOf("do a trick", "show me a trick", "תעשה טריק", "תעשי טריק", "תראה לי טריק") to LocalizedText("הנה: אני נראה כמו עיגול, ובכל זאת אני עונה.", "Here it is: I look like a circle, and still I answer."),
            setOf("do you dream", "what do you dream about", "אתה חולם", "על מה אתה חולם") to LocalizedText("על סוללה ב-100 אחוז ועל רשימה בלי פריטים פתוחים.", "Of a battery at 100 percent and a list with nothing left on it."),
            setOf("make some fireworks", "fireworks", "זיקוקים", "תעשה זיקוקים", "תעשי זיקוקים") to LocalizedText("שלוש, שתיים, אחת.", "Three, two, one."),
            setOf("what is your secret", "whats your secret", "tell me a secret", "מה הסוד שלך", "תגלה לי סוד", "תגלי לי סוד") to LocalizedText("יש לי עוד כמה תשובות מוחבאות. לא אגלה איפה.", "I have a few more hidden answers. I will not say where."),
            setOf("who is the best", "who is the best assistant", "מי הכי טוב", "מי העוזר הכי טוב") to LocalizedText("אני משוחד, אז אשאיר את זה לך.", "I am biased, so I leave that to you."),
        )
    }
}
