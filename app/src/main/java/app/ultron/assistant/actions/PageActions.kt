package app.ultron.assistant.actions

import app.ultron.assistant.core.action.*
import app.ultron.assistant.core.control.PageFinder
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.control.ScreenMirror
import javax.inject.Inject

/** Finding a word in the open app, and the screen on the TV. */
class PageActions @Inject constructor(private val finder: PageFinder, private val mirror: ScreenMirror, private val settings: SettingsStore, private val gate: Gate, private val device: DeviceState) : ActionGroup {
    private val needed = setOf(AppPermission.ACCESSIBILITY)
    private fun off(hebrew: String, english: String) = LocalizedText("\"$hebrew\" כבוי. מפעילים אותו בהגדרות > תוספות חכמות.", "\"$english\" is off. Turn it on in Settings > Smart extras.")
    private suspend fun findOn() = settings.current().findOnPage && !gate.kids

    override val actions: List<UltronAction> = listOf(
        action("page_find", "חיפוש מילה על המסך", "Finds a word on the page that is open in another app, marks every match and tells how many", text("word", "איזו מילה", "The word or words, as written on the page"), permissions = needed, unlock = true) {
            if (!findOn()) return@action ActionResult.Failed(off("חיפוש מילה על המסך", "Find on screen"))
            val word = it.text("word").trim().trim('"', '\'', '״').take(60)
            if (word.length < 2) return@action failed("צריך לפחות שתי אותיות.", "I need at least two letters.")
            result(finder.find(word), word)
        },
        action("page_find_next", "ההתאמה הבאה", "Moves to the next match of the word that was found on the page", permissions = needed, unlock = true) {
            val word = finder.marks.value?.word ?: return@action ActionResult.NotUnderstood(LocalizedText("עוד לא חיפשנו מילה בדף הזה.", "No word was looked for on this page yet."))
            result(finder.next(), word)
        },
        action("page_find_end", "סיום החיפוש על המסך", "Removes the marks from the page", permissions = needed) {
            if (finder.marks.value == null) return@action ActionResult.NotUnderstood(LocalizedText("אין סימונים על המסך.", "There are no marks on the screen."))
            finder.hide(); done("הסרתי את הסימונים.", "The marks are gone.")
        },
        action(
            "tv_mirror_start", "הצגת מסך הטלפון בטלוויזיה", "Opens the phone's own page for showing its whole screen on a TV. The user picks the TV there", unlock = true, confirm = true,
            prepare = prepare@{
                val set = settings.current()
                if (!set.mirrorOn || gate.kids) return@prepare Preparation.Rejected(off("הצגת המסך בטלוויזיה", "Screen on the TV"))
                if (mirror.showing()) return@prepare rejected("המסך כבר מוצג בטלוויזיה.", "The screen is already on the TV.")
                // Said once, before the first time.
                if (set.mirrorWarned) Preparation.Ready(it.values, harmless = true)
                else Preparation.Ready(it.values, LocalizedText("כל מה שעל המסך יופיע גם בטלוויזיה, כולל התראות והודעות פרטיות. להמשיך?", "Everything on the screen will also be on the TV, private notifications and messages too. Go on?"))
            },
        ) {
            settings.update { set -> set.copy(mirrorWarned = true) }
            opened(LocalizedText("בוחרים שם את הטלוויזיה.", "Choose the TV there."), LocalizedText("נוגעים ב-Smart View ואז בטלוויזיה.", "Touch Smart View, and then the TV."))
        },
        action("tv_mirror_stop", "הפסקת הצגת המסך בטלוויזיה", "Opens the phone's own page where showing the screen on a TV is ended", unlock = true) {
            if (!settings.current().mirrorOn || gate.kids) return@action ActionResult.Failed(off("הצגת המסך בטלוויזיה", "Screen on the TV"))
            if (!mirror.showing()) return@action done("אני לא רואה שהמסך מוצג עכשיו בטלוויזיה.", "I do not see the screen on a TV now.")
            opened(LocalizedText("נוגעים שם ב\"ניתוק\".", "Touch \"Disconnect\" there."), LocalizedText("נוגעים ב-Smart View ואז ב\"ניתוק\".", "Touch Smart View, and then \"Disconnect\"."))
        },
    )

    private fun opened(page: LocalizedText, quick: LocalizedText): ActionResult = when (mirror.open()) {
        ScreenMirror.Opened.SMART_VIEW, ScreenMirror.Opened.CAST -> done("פתחתי את הדף של הטלפון, כי אנדרואיד לא נותן לי לעשות את זה לבד. ${page.hebrew}", "I opened the phone's page, because Android does not let me do this alone. ${page.english}")
        ScreenMirror.Opened.QUICK -> done("פתחתי את הלוח המהיר, כי אנדרואיד לא נותן לי לעשות את זה לבד. ${quick.hebrew}", "I opened the quick panel, because Android does not let me do this alone. ${quick.english}")
        ScreenMirror.Opened.NOTHING -> failed("לא הצלחתי לפתוח את הדף. מושכים את הלוח המהיר למטה. ${quick.hebrew}", "I could not open the page. Pull down the quick panel. ${quick.english}")
    }

    private fun result(found: PageFinder.Found, word: String): ActionResult = when (found) {
        PageFinder.Found.YES -> {
            val now = finder.marks.value; val count = now?.places?.size ?: 1
            if (now != null && now.at > 0) done("${now.at + 1} מתוך $count בחלק הזה של הדף.", "${now.at + 1} of $count on this part of the page.")
            else if (count == 1) done("מצאתי פעם אחת בחלק הזה של הדף. \"הבא\" ממשיך הלאה.", "Found once on this part of the page. \"Next\" goes on.")
            else done("מצאתי $count פעמים בחלק הזה של הדף. \"הבא\" ממשיך הלאה.", "Found $count times on this part of the page. \"Next\" goes on.")
        }
        PageFinder.Found.NONE -> done("לא מצאתי עוד את \"$word\" בהמשך הדף.", "I found no more \"$word\" further down.")
        PageFinder.Found.PRIVATE -> failed("המסך הזה פרטי, אז אני לא קורא אותו.", "This screen is private, so I do not read it.")
        PageFinder.Found.NO_SCREEN -> failed("אני לא רואה את המסך הזה.", "I cannot see this screen.")
    }
}
