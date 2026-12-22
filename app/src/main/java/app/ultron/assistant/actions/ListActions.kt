package app.ultron.assistant.actions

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

class ListActions @Inject constructor(private val lists: Lists) : ActionGroup {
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
        val wanted = arguments.text("item")
        val match = lists.findItem(found, wanted)
        if (match == null) rejected("$wanted לא נמצא ברשימת ${title.hebrew}.", "$wanted is not on the ${title.english} list.")
        else Preparation.Ready(
            mapOf("id" to match.id, "item" to match.text),
            LocalizedText("למחוק את \"${match.text}\" מרשימת ${title.hebrew}?", "Remove \"${match.text}\" from the ${title.english} list?"),
        )
    }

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
        action("list_check", "סימון כבוצע", "Marks an item on a list as done", list, item, prepare = ::existingItem) {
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
        action("list_names", "אילו רשימות יש", "Tells which lists the user has") {
            val names = lists.names()
            done(
                "יש רשימות: " + Say.list(listOf("קניות", "משימות") + names, Language.HEBREW) + ".",
                "You have these lists: " + Say.list(listOf("shopping", "tasks") + names, Language.ENGLISH) + ".",
            )
        },
    )
}
