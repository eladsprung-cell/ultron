package app.ultron.assistant.actions

import android.content.Context
import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.Choice
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.Preparation
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.failed
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.friends.FriendLink
import app.ultron.assistant.core.friends.SendOutcome
import app.ultron.assistant.core.names.NameMatcher
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.Navigator
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Messages to the Ultron of a friend. */
class FriendActions @Inject constructor(@param:ApplicationContext private val context: Context, private val link: FriendLink, private val settings: SettingsStore, private val navigator: Navigator) : ActionGroup {
    private fun no(hebrew: String, english: String) = Preparation.Rejected(LocalizedText(hebrew, english))

    override val actions: List<UltronAction> = listOf(
        action(
            "friend_send", "הודעה לאולטרון של חבר", "Sends a short text to the Ultron of a connected friend, who sees it and may hear it", text("friend", "שם החבר", "The friend's name"), text("message", "ההודעה", "The message, in the user's words"),
            internet = true, unlock = true, confirm = true,
            prepare = prepare@{ arguments ->
                if (!settings.current().friends) return@prepare no("הודעות לחברים כבויות. אפשר להפעיל ב: הגדרות > חברים.", "Messages to friends are off. You can turn them on in Settings > Friends.")
                val message = arguments.text("message").trim()
                if (message.length > FriendLink.MOST_LETTERS) return@prepare no("ההודעה ארוכה מדי. אפשר עד ${FriendLink.MOST_LETTERS} תווים.", "The message is too long. Up to ${FriendLink.MOST_LETTERS} letters.")
                val name = arguments.text("friend").replace(Regex("['’׳]s?$"), "").trim()
                val connected = link.state.value.friends.filter { it.theirBox != null }
                val found = connected.filter { it.id == arguments.textOrNull("id") }.ifEmpty { NameMatcher.find(name, connected) { listOf(it.name) } }
                when (found.size) {
                    0 -> no("$name לא מחובר לאולטרון שלך. מחברים ב: הגדרות > חברים.", "$name is not connected to your Ultron. Connect in Settings > Friends.")
                    1 -> Preparation.Ready(mapOf("friend" to found[0].name, "id" to found[0].id, "message" to message), LocalizedText("לשלוח לאולטרון של ${found[0].name}: \"$message\"?", "Send to ${found[0].name}'s Ultron: \"$message\"?"))
                    else -> Preparation.Choose(LocalizedText("למי?", "To whom?"), found.take(6).map { Choice(LocalizedText(it.name, it.name), mapOf("friend" to it.name, "id" to it.id, "message" to message)) })
                }
            },
        ) {
            val name = it.text("friend")
            when (link.send(it.text("id"), it.text("message"))) {
                SendOutcome.SENT -> done("שלחתי לאולטרון של $name.", "Sent to $name's Ultron.")
                SendOutcome.NO_NETWORK -> failed("ההודעה לא נשלחה, כי השרת לא ענה.", "The message was not sent, because the server did not answer.")
                SendOutcome.TOO_MANY -> failed("נשלחו הרבה הודעות בזמן קצר, אז ההודעה הזו לא נשלחה. אפשר לנסות שוב עוד דקה.", "Many messages were sent in a short time, so this one was not. Try again in a minute.")
                SendOutcome.SAME -> failed("ההודעה הזו כבר נשלחה לפני רגע.", "This message was already sent a moment ago.")
                SendOutcome.NOT_CONNECTED -> failed("$name כבר לא מחובר.", "$name is no longer connected.")
            }
        },
        action("friends_open", "חברים", "Opens the friends whose Ultron is connected, and their messages", unlock = true) {
            navigator.open("friends"); context.openUltron(); done("אלה החברים שלך.", "Here are your friends.")
        },
    )
}
