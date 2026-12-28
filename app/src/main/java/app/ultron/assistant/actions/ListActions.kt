package app.ultron.assistant.actions

import app.ultron.assistant.core.action.failed
import dagger.hilt.android.qualifiers.ApplicationContext
import app.ultron.assistant.core.phone.launch
import android.content.Intent
import android.content.Context
import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.Arguments
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.Preparation
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.rejected
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.lists.Lists
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.speech.Say
import javax.inject.Inject

fun listTitle(list: String) = when (list) {
    Lists.TASKS -> LocalizedText("משימות", "tasks")
    Lists.SHOPPING -> LocalizedText("קניות", "shopping")
    else -> LocalizedText(list, list)
}

private val EVERYTHING = setOf("הכל", "הכול", "כל", "כול", "כל הרשימה", "כל המשימות", "everything", "all of it", "all", "it all")

class ListActions @Inject constructor(private val lists: Lists, @param:ApplicationContext private val context: Context) : ActionGroup {
    private val list = text("list", "שם הרשימה", "tasks, shopping, or the name of a list the user made")
    private val item = text("item", "הפריט", "The item, in the user's words")

    /** Finds the real list, so a name said in the other language still works. */
    private suspend fun existing(arguments: Arguments, then: suspend (String, LocalizedText) -> Preparation): Preparation {
        val wanted = arguments.text("list")
        val found = lists.find(wanted)
            ?: return Preparation.NotUnderstood(LocalizedText("אין רשימה בשם $wanted. אפשר לומר: צור רשימה $wanted.", "There is no list called $wanted. You can say: create a list called $wanted."))
        return then(found, listTitle(found))
    }

    private suspend fun ready(arguments: Arguments) = existing(arguments) { found, _ -> Preparation.Ready(arguments + ("list" to found)) }

    private suspend fun existingItem(arguments: Arguments) = existing(arguments) { found, title ->
        val wanted = arguments.text("item").replace(Regex("^(?:my|the) ", RegexOption.IGNORE_CASE), "")
        val match = lists.findItem(found, wanted) ?: lists.itemsOf(found).filter { !it.done }.maxByOrNull { it.id }.takeIf { LAST.matches(wanted) }
        if (match == null) rejected("$wanted לא נמצא ברשימת ${title.hebrew}.", "$wanted is not on the ${title.english} list.")
        else Preparation.Ready(
            mapOf("id" to match.id, "item" to match.text),
            LocalizedText("למחוק את \"${match.text}\" מרשימת ${title.hebrew}?", "Remove \"${match.text}\" from the ${title.english} list?"),
        )
    }

    private val LAST = Regex("(?:the )?last (?:one|item|thing)|(?:ה?פריט |ה?דבר )?האחרון", RegexOption.IGNORE_CASE)

    private fun Arguments.id() = (values.getValue("id") as Number).toLong()

    override val actions: List<UltronAction> = listOf(
        action("list_add", "הוספה לרשימה", "Adds to the shopping list, the tasks, or a list the user made", list, item, prepare = ::ready) {
            val title = listTitle(it.text("list"))
            val added = lists.add(it.text("list"), it.text("item"))
            done("הוספתי לרשימת ${title.hebrew}: ${Say.list(added, Language.HEBREW)}.", "Added to the ${title.english} list: ${Say.list(added, Language.ENGLISH)}.")
        },
        action("list_read", "מה יש ברשימה", "Reads a list to the user. The content is shown only on the phone", list, unlock = true, prepare = ::ready) {
            val title = listTitle(it.text("list"))
            val open = lists.itemsOf(it.text("list")).filter { item -> !item.done }.map { item -> item.text }
            if (open.isEmpty()) done("רשימת ${title.hebrew} ריקה.", "The ${title.english} list is empty.")
            else ActionResult.Done(
                LocalizedText("ברשימת ${title.hebrew}: ${Say.list(open, Language.HEBREW)}.", "On the ${title.english} list: ${Say.list(open, Language.ENGLISH)}."),
                isPrivate = true,
            )
        },
        action("list_check", "סימון כבוצע", "Marks an item on a list as done, or everything on it", list, item, prepare = { arguments ->
            // "I bought everything". A mark can be taken back, so there is no question.
            if (arguments.text("item").trim().lowercase() in EVERYTHING) existing(arguments) { found, title ->
                if (lists.itemsOf(found).none { !it.done }) rejected("אין מה לסמן ברשימת ${title.hebrew}.", "There is nothing to mark on the ${title.english} list.")
                else Preparation.Ready(mapOf("list" to found, "all" to true))
            } else existingItem(arguments).let { found ->
                // "I finished eating" is talk, and no task.
                if (found is Preparation.Ready || arguments.text("list") != "tasks") found
                else Preparation.NotUnderstood(LocalizedText("יפה. זה לא היה ברשימת המשימות.", "Nice. That was not on your task list."))
            }
        }) {
            if (it.values["all"] == true) {
                val open = lists.itemsOf(it.text("list")).filter { item -> !item.done }
                open.forEach { item -> lists.setDone(item.id, true) }
                return@action done("סימנתי הכול: ${open.size}.", "Marked everything as done: ${open.size}.")
            }
            lists.setDone(it.id(), true)
            done("סימנתי: ${it.text("item")}.", "Done: ${it.text("item")}.")
        },
        action("list_remove", "מחיקה מרשימה", "Deletes one item from a list", list, item, unlock = true, confirm = true, prepare = ::existingItem) {
            lists.delete(it.id())
            done("מחקתי את ${it.text("item")}.", "Removed ${it.text("item")}.")
        },
        action(
            "list_clear", "ריקון רשימה", "Deletes everything on a list", list, unlock = true, confirm = true,
            prepare = { arguments ->
                existing(arguments) { found, title ->
                    val count = lists.itemsOf(found).size
                    Preparation.Ready(mapOf("list" to found), LocalizedText("למחוק את כל $count הפריטים מרשימת ${title.hebrew}?", "Delete all $count items from the ${title.english} list?"))
                }
            },
        ) {
            lists.clear(it.text("list"))
            done("הרשימה ריקה.", "The list is empty.")
        },
        action("list_create", "רשימה חדשה", "Creates a new list", text("list", "שם", "The new list's name")) {
            val name = it.text("list").trim()
            // "Make a new list": nobody means a list that is called "new".
            if (name.lowercase() in setOf("חדשה", "new")) return@action failed("איך לקרוא לרשימה? למשל: תיצור רשימה בשם טיול.", "What should the list be called? For example: create a list called trip.")
            lists.create(name)
            done("יצרתי את הרשימה $name.", "Created the list $name.")
        },
        action(
            "list_delete", "מחיקת רשימה", "Deletes a list the user made, with everything on it", list, unlock = true, confirm = true,
            prepare = { arguments ->
                existing(arguments) { found, title ->
                    if (found == Lists.TASKS || found == Lists.SHOPPING) rejected("הרשימה הזו קבועה. אפשר לרוקן אותה.", "This list always exists. You can empty it.")
                    else Preparation.Ready(mapOf("list" to found), LocalizedText("למחוק את הרשימה ${title.hebrew} עם כל מה שבה?", "Delete the list ${title.english} and everything on it?"))
                }
            },
        ) {
            lists.deleteList(it.text("list"))
            done("מחקתי את הרשימה.", "The list is deleted.")
        },
        action("list_count", "כמה פריטים ברשימה", "Counts what is still open on a list", list, prepare = ::ready) {
            val title = listTitle(it.text("list")); val open = lists.itemsOf(it.text("list")).count { item -> !item.done }
            done("ברשימת ${title.hebrew} יש $open פריטים פתוחים.", "The ${title.english} list has $open open items.")
        },
        action("list_uncheck", "ביטול סימון", "Marks an item as not done yet", list, item, prepare = ::existingItem) { lists.setDone(it.id(), false); done("החזרתי: ${it.text("item")}.", "Open again: ${it.text("item")}.") },
        action("list_clear_done", "מחיקת מה שסומן", "Deletes the items that are already done", list, unlock = true, confirm = true, prepare = { arguments ->
            existing(arguments) { found, title ->
                val count = lists.itemsOf(found).count { it.done }
                if (count == 0) rejected("אין פריטים מסומנים.", "Nothing is marked as done.") else Preparation.Ready(mapOf("list" to found), LocalizedText("למחוק $count פריטים מסומנים מרשימת ${title.hebrew}?", "Delete $count done items from the ${title.english} list?"))
            }
        }) { lists.itemsOf(it.text("list")).filter { item -> item.done }.forEach { item -> lists.delete(item.id) }; done("מחקתי את מה שסומן.", "The done items are deleted.") },
        action("list_find", "האם זה ברשימה", "Tells whether something is on a list", list, item, unlock = true, prepare = { arguments -> existing(arguments) { found, _ -> Preparation.Ready(mapOf("list" to found, "item" to arguments.text("item"))) } }) {
            val title = listTitle(it.text("list")); val found = lists.findItem(it.text("list"), it.text("item"))
            when { found == null -> done("לא, ${it.text("item")} לא ברשימת ${title.hebrew}.", "No, ${it.text("item")} is not on the ${title.english} list."); found.done -> done("כן, וזה כבר מסומן.", "Yes, and it is already done."); else -> done("כן, ${found.text} ברשימת ${title.hebrew}.", "Yes, ${found.text} is on the ${title.english} list.") }
        },
        action("list_move", "העברה לרשימה אחרת", "Moves an item to another list", item, text("list", "מאיזו רשימה", "The list it is on now"), text("to", "לאיזו רשימה", "The other list"), prepare = { arguments ->
            existing(arguments) { from, title ->
                val to = lists.find(arguments.text("to")); val found = lists.findItem(from, arguments.text("item"))
                when { to == null -> rejected("אין רשימה בשם ${arguments.text("to")}.", "There is no list called ${arguments.text("to")}."); found == null -> rejected("${arguments.text("item")} לא נמצא ברשימת ${title.hebrew}.", "${arguments.text("item")} is not on the ${title.english} list."); else -> Preparation.Ready(mapOf("item" to found.text, "list" to from, "to" to to)) }
            }
        }) {
            val found = lists.findItem(it.text("list"), it.text("item")) ?: return@action failed("הפריט כבר לא שם.", "The item is no longer there.")
            lists.move(found, it.text("to")); listTitle(it.text("to")).let { title -> done("העברתי את ${found.text} לרשימת ${title.hebrew}.", "Moved ${found.text} to the ${title.english} list.") }
        },
        action("list_rename", "שינוי שם של רשימה", "Gives a list another name", list, text("name", "שם חדש", "The new name"), unlock = true, prepare = { arguments ->
            existing(arguments) { found, _ -> if (found == Lists.TASKS || found == Lists.SHOPPING) rejected("לרשימה הזו יש שם קבוע.", "This list has a fixed name.") else if (arguments.text("name").trim() == found || lists.names().any { it == arguments.text("name").trim() }) rejected("כבר יש רשימה בשם הזה.", "There already is a list with that name.") else Preparation.Ready(mapOf("list" to found, "name" to arguments.text("name").trim())) }
        }) { lists.rename(it.text("list"), it.text("name")); done("עכשיו קוראים לה ${it.text("name")}.", "It is called ${it.text("name")} now.") },
        action("list_share", "שיתוף רשימה", "Opens Android's share window with a list. The user chooses who gets it", list, unlock = true, prepare = ::ready) {
            val open = lists.itemsOf(it.text("list")).filter { item -> !item.done }
            if (open.isEmpty()) return@action failed("הרשימה ריקה.", "The list is empty.")
            if (context.launch(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, open.joinToString("\n") { item -> "• ${item.text}" }), null))) done("הרשימה מוכנה. למי לשלוח?", "The list is ready. Who gets it?") else failed("אין לאן לשתף.", "There is no app to share with.")
        },
        action("list_names", "אילו רשימות יש", "Tells which lists the user has") {
            val names = lists.names()
            done(
                "יש רשימות: " + Say.list(listOf("קניות", "משימות") + names, Language.HEBREW) + ".",
                "You have these lists: " + Say.list(listOf("shopping", "tasks") + names, Language.ENGLISH) + ".",
            )
        },
    )
}
