package app.ultron.assistant.actions

import app.ultron.assistant.core.Navigator
import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.Preparation
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.rejected
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.offline.ModelStore
import app.ultron.assistant.core.offline.ModelUse
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.settings.ThinkWith
import javax.inject.Inject

/** Which parts of Ultron work without internet. */
class OfflineActions @Inject constructor(private val models: ModelStore, private val settings: SettingsStore, private val navigator: Navigator) : ActionGroup {
    override val actions: List<UltronAction> = listOf(
        action("offline_status", "מה עובד בלי אינטרנט", "Tells what works without internet on this phone") {
            val hebrew = buildList { if (models.ready(ModelUse.HEAR_HEBREW) != null) add("עברית"); if (models.ready(ModelUse.HEAR_ENGLISH) != null) add("אנגלית") }
            val english = buildList { if (models.ready(ModelUse.HEAR_HEBREW) != null) add("Hebrew"); if (models.ready(ModelUse.HEAR_ENGLISH) != null) add("English") }
            val chat = models.ready(ModelUse.CHAT)
            done(
                "בלי אינטרנט עובדים הטיימרים, השעונים, התזכורות, הפנס, האפליקציות, הרשימות והזיכרונות. " +
                    (if (hebrew.isEmpty()) "עוד לא הורדת שפה לדיבור בלי אינטרנט. " else "דיבור: ${hebrew.joinToString(" ו")}. ") + if (chat == null) "שיחה: עוד לא הורד מודל." else "שיחה: ${chat.name}.",
                "Timers, alarms, reminders, the flashlight, apps, lists and memories work without internet. " +
                    (if (english.isEmpty()) "No language for speaking without internet is downloaded yet. " else "Speech: ${english.joinToString(" and ")}. ") + if (chat == null) "Chat: no model is downloaded yet." else "Chat: ${chat.name}.",
            )
        },
        action("offline_models", "הורדות לעבודה בלי אינטרנט", "Opens the screen with the downloads for working without internet", unlock = true) {
            navigator.open("offline")
            done("כאן מורידים ומוחקים מודלים.", "Here you download and delete models.")
        },
        action(
            "brain_choose", "מי עונה בצ'אט", "Chooses who answers in the chat: the cloud, the phone or automatic", text("who", "auto, cloud או phone", "auto, cloud or phone"), unlock = true,
            prepare = { arguments ->
                val who = ThinkWith.entries.find { it.name.equals(arguments.text("who"), ignoreCase = true) }
                if (who == null) rejected("אפשר לבחור ענן, טלפון או אוטומטי.", "Choose cloud, phone or automatic.")
                else if (who == ThinkWith.PHONE && models.ready(ModelUse.CHAT) == null) rejected("קודם צריך להוריד מודל לשיחה: הגדרות > בלי אינטרנט.", "First download a chat model: Settings > Without internet.")
                else Preparation.Ready(mapOf("who" to who.name))
            },
        ) { chosen ->
            val who = ThinkWith.valueOf(chosen.text("who"))
            settings.update { it.copy(thinkWith = who) }
            when (who) {
                ThinkWith.AUTO -> done("מעכשיו זה אוטומטי: ענן כשיש אינטרנט, וטלפון כשאין.", "Automatic from now on: the cloud with internet, and the phone without.")
                ThinkWith.CLOUD -> done("מעכשיו הענן עונה.", "The cloud answers from now on.")
                ThinkWith.PHONE -> done("מעכשיו הטלפון עונה, והמילים לא יוצאות ממנו.", "The phone answers from now on, and your words stay on it.")
            }
        },
    )
}
