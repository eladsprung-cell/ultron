package app.ultron.assistant.actions

import android.content.Context
import app.ultron.assistant.core.action.*
import app.ultron.assistant.core.command.saidTime
import app.ultron.assistant.core.control.AutoScroll
import app.ultron.assistant.core.handy.Party
import app.ultron.assistant.core.handy.Practice
import app.ultron.assistant.core.handy.Practices
import app.ultron.assistant.core.lists.Lists
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.persona.Personality
import app.ultron.assistant.core.phone.AppAbility
import app.ultron.assistant.core.phone.AppFinder
import app.ultron.assistant.core.phone.Linked
import app.ultron.assistant.core.phone.PairedDevices
import app.ultron.assistant.core.phone.launch
import app.ultron.assistant.core.settings.SettingsStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.SecureRandom
import javax.inject.Inject

private fun off(hebrew: String, english: String) = ActionResult.Failed(LocalizedText("קודם מפעילים את \"$hebrew\" בהגדרות > תוספות חכמות.", "First turn on \"$english\" in Settings > Smart extras."))

class PracticeActions @Inject constructor(private val practices: Practices, private val settings: SettingsStore) : ActionGroup {
    private val Off = off("מעקב הרגלים", "Habit tracker")
    override val actions: List<UltronAction> = listOf(
        action(
            "practice_add", "הרגל חדש", "Keeps a habit the user wants, such as reading every day or the gym 3 times a week", text("name", "ההרגל", "What the user wants to do"), number("times", "כמה פעמים", "How many times. 1 when left out", required = false),
            text("per", "בכל", "One of: day, week", required = false), text("ask", "מתי לשאול", "The hour to ask about it, if the user said one", required = false),
        ) {
            if (!settings.current().practicesOn) return@action ActionResult.NotUnderstood(Off.reason)
            val at = it.textOrNull("ask")?.let { said -> saidTime(said, practices.moment())?.time?.toLocalTime() ?: return@action failed("לא הבנתי את השעה.", "I did not understand the hour.") }
            val old = practices.allNow().find { one -> one.name.equals(it.text("name").trim(), true) }
            val new = (old ?: Practice(it.text("name").trim())).copy(times = (it.numberOrNull("times") ?: 1.0).toInt().coerceIn(1, 50), weekly = it.textOrNull("per") == "week", ask = at ?: old?.ask ?: java.time.LocalTime.of(20, 0))
            practices.save(new)
            done("רשמתי: ${new.name}, ${Practices.progress(new, practices.moment().toLocalDate()).hebrew}. אשאל ב-${new.ask}. אפשר לשנות במסך ההרגלים.", "Got it: ${new.name}, ${Practices.progress(new, practices.moment().toLocalDate()).english}. I will ask at ${new.ask}. You can change it on the habits page.")
        },
        action("practice_done", "עשיתי הרגל", "Marks a habit as done, when the user says they did it", text("name", "ההרגל", "What the user did, in their words")) {
            // "I read" is only about a habit when there is one.
            val nothing = ActionResult.NotUnderstood(LocalizedText("אין הרגל כזה.", "There is no such habit."))
            if (!settings.current().practicesOn) return@action nothing
            val one = practices.mark((practices.meant(it.text("name")) ?: return@action nothing).name) ?: return@action nothing
            val day = practices.moment().toLocalDate(); val full = one.count(day) == one.times
            if (full) Party.start()
            val cheer = if (full) CHEERS.getValue(settings.current().personality) else null
            val said = listOfNotNull(Practices.progress(one, day), if (full) Practices.rowOf(one, day) else null, cheer)
            done("${one.name}: ${said.joinToString(". ") { l -> l.hebrew }}.", "${one.name}: ${said.joinToString(". ") { l -> l.english }}.")
        },
        action("practice_read", "ההרגלים שלי", "Tells how the user's habits are going") {
            if (!settings.current().practicesOn) return@action Off
            val all = practices.allNow(); val day = practices.moment().toLocalDate()
            if (all.isEmpty()) return@action done("אין עדיין הרגלים. אפשר לומר: אני רוצה לקרוא כל יום.", "There are no habits yet. You can say: I want to read every day.")
            fun line(one: Practice, hebrew: Boolean) = "${one.name}: " + listOfNotNull(Practices.progress(one, day), Practices.rowOf(one, day)).joinToString(", ") { if (hebrew) it.hebrew else it.english }
            ActionResult.Done(LocalizedText(all.joinToString("\n") { line(it, true) }, all.joinToString("\n") { line(it, false) }), isPrivate = true)
        },
        action("practice_remove", "הפסקת הרגל", "Stops keeping a habit", text("name", "ההרגל", "Which one"), confirm = true, prepare = prepare@{
            val one = practices.meant(it.text("name")) ?: return@prepare Preparation.NotUnderstood(LocalizedText("אין הרגל כזה.", "There is no such habit."))
            Preparation.Ready(mapOf("name" to one.name), LocalizedText("למחוק את ההרגל \"${one.name}\" ואת הרצף שלו?", "Delete the habit \"${one.name}\" and its history?"))
        }) { practices.remove(it.text("name")); done("מחקתי.", "Deleted.") },
    )
    private companion object {
        val CHEERS = mapOf(Personality.SERIOUS to LocalizedText("יפה מאוד", "Well done"), Personality.SARCASTIC to LocalizedText("רשמתי. אני כמעט מתרגש", "Noted. I am almost moved"), Personality.VILLAIN to LocalizedText("הכוח שלך גדל", "Your power grows"))
    }
}

/** Small things of stage 29 that act on the phone. */
class NearbyActions @Inject constructor(
    private val devices: PairedDevices, private val scroll: AutoScroll, private val apps: AppFinder, private val lists: Lists, private val settings: SettingsStore, @param:ApplicationContext private val context: Context,
) : ActionGroup {
    private val control = setOf(AppPermission.ACCESSIBILITY)
    private suspend fun link(it: Arguments, on: Boolean): ActionResult {
        val one = devices.all().find { device -> device.name == it.text("device") } ?: return failed("המכשיר הזה כבר לא מותאם.", "That device is no longer paired.")
        return when (devices.switch(one, on)) {
            Linked.DONE -> if (on) done("\"${one.name}\" מחובר.", "\"${one.name}\" is connected.") else done("\"${one.name}\" מנותק.", "\"${one.name}\" is disconnected.")
            Linked.PAGE -> done("אנדרואיד לא נותן לי לסיים את זה לבד. העמוד פתוח, נשאר לגעת ב\"${one.name}\".", "Android does not let me finish this. The page is open, just tap \"${one.name}\".")
            Linked.OFF -> failed("ה-Bluetooth כבוי. אפשר לומר: תפעיל Bluetooth.", "Bluetooth is off. You can say: turn on Bluetooth.")
            Linked.NO -> failed("לא הצלחתי לפתוח את עמוד ה-Bluetooth.", "I could not open the Bluetooth page.")
        }
    }
    private suspend fun which(it: Arguments): Preparation {
        if (!settings.current().bluetoothVoice) return Preparation.NotUnderstood(off("חיבור Bluetooth בקול", "Connect Bluetooth by voice").reason)
        val found = devices.find(it.text("device")).map { one -> one.name }.distinct()
        fun values(name: String): Map<String, Any> = mapOf("device" to name)
        return when (found.size) {
            0 -> Preparation.NotUnderstood(LocalizedText("אין מכשיר מותאם בשם \"${it.text("device")}\". התאמה של מכשיר חדש עושים בהגדרות.", "There is no paired device named \"${it.text("device")}\". Pair a new one in the phone's settings."))
            1 -> Preparation.Ready(values(found[0]))
            else -> Preparation.Choose(LocalizedText("איזה מהם?", "Which one?"), found.take(6).map { name -> Choice(name, values(name)) })
        }
    }

    override val actions: List<UltronAction> = listOf(
        action("bluetooth_connect", "חיבור מכשיר Bluetooth", "Connects a paired Bluetooth device, such as earbuds or a speaker", text("device", "מכשיר", "Its name, or earbuds, speaker, car"), permissions = setOf(AppPermission.BLUETOOTH), unlock = true, prepare = ::which) { link(it, true) },
        action("bluetooth_disconnect", "ניתוק מכשיר Bluetooth", "Opens the page to disconnect a Bluetooth device", text("device", "מכשיר", "Its name, or earbuds, speaker, car"), permissions = setOf(AppPermission.BLUETOOTH), unlock = true, prepare = ::which) { link(it, false) },
        action("auto_scroll", "גלילה איטית", "Scrolls the page slowly by itself, or changes that", text("how", "איך", "One of: start, faster, slower, back, stop"), permissions = control, unlock = true) {
            if (!settings.current().autoScroll) return@action off("גלילה איטית", "Slow auto-scroll")
            val how = it.text("how")
            if (how != "start" && !scroll.running) return@action failed("אני לא גולל עכשיו.", "I am not scrolling now.")
            when (how) {
                "start" -> if (scroll.start()) done("גולל לאט. נגיעה במסך עוצרת.", "Scrolling slowly. Touch the screen to stop.") else failed("אין כאן מה לגלול, או שזה מסך פרטי.", "There is nothing to scroll here, or this screen is private.")
                "faster" -> { scroll.faster(); done("מהר יותר.", "Faster.") }
                "slower" -> { scroll.slower(); done("לאט יותר.", "Slower.") }
                "back" -> { scroll.back(); done("חזרתי קצת.", "Back a bit.") }
                else -> { scroll.stop(); done("עצרתי.", "Stopped.") }
            }
        },
        action("app_that_can", "איזו אפליקציה יכולה", "Finds which installed app can do something, such as opening PDFs, and opens the one the user picks", text("what", "מה", "What it should do"), text("app", "אפליקציה", "Filled in by the phone", required = false), unlock = true, prepare = prepare@{
            if (!settings.current().findApps) return@prepare Preparation.NotUnderstood(off("מציאת הגדרה או אפליקציה", "Find a setting or app").reason)
            val all = apps.installed()
            val able = AppAbility.find(context, it.text("what"), all.map { app -> app.packageName }) ?: return@prepare Preparation.NotUnderstood(LocalizedText("אני לא יודע איזו אפליקציה עושה את זה.", "I do not know which app does that."))
            val found = all.filter { app -> app.packageName in able }
            fun values(id: String): Map<String, Any> = mapOf("what" to it.text("what"), "app" to id)
            if (found.isEmpty()) Preparation.Rejected(LocalizedText("לא מצאתי בטלפון אפליקציה כזאת.", "I found no such app on this phone."))
            else Preparation.Choose(LocalizedText("אלה יכולות. לפתוח אחת?", "These can. Open one?"), found.take(8).map { app -> Choice(app.name, values(app.packageName)) })
        }) {
            val app = apps.installed().find { app -> app.packageName == it.textOrNull("app") } ?: return@action failed("האפליקציה לא נמצאה.", "The app was not found.")
            if (context.launch(app.intent)) done("פותח את ${app.name}.", "Opening ${app.name}.") else failed("היא לא נפתחה.", "It did not open.")
        },
        action("list_pick", "בחירה מתוך רשימה", "Picks one open item of a list by chance", text("list", "רשימה", "Which list")) {
            val name = lists.find(it.text("list")) ?: return@action failed("אין רשימה בשם \"${it.text("list")}\".", "There is no list named \"${it.text("list")}\".")
            val open = lists.itemsOf(name).filterNot { one -> one.done }
            if (open.isEmpty()) return@action failed("הרשימה ריקה.", "The list is empty.")
            Party.start(); open[SecureRandom().nextInt(open.size)].text.let { one -> done("$one.", "$one.") }
        },
    )
}
