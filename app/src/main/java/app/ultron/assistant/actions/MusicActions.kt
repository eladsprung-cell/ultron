package app.ultron.assistant.actions

import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.failed
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.music.MusicKey
import app.ultron.assistant.core.music.Players
import app.ultron.assistant.core.permission.AppPermission
import javax.inject.Inject

/** Any player that shows itself to Android. Reading the players needs notification access: that is Android's rule. */
class MusicActions @Inject constructor(private val players: Players) : ActionGroup {
    private val needed = setOf(AppPermission.NOTIFICATION_ACCESS)
    private fun key(id: String, hebrew: String, english: String, key: MusicKey, said: LocalizedText) = action(id, hebrew, english, permissions = needed) {
        if (players.press(key)) ActionResult.Done(said) else failed("אין כרגע נגן פתוח. קודם פותחים אפליקציית מוזיקה.", "No player is open now. Open a music app first.")
    }

    override val actions = listOf(
        key("music_play", "המשך נגינה", "Continues the music", MusicKey.PLAY, LocalizedText("מנגן.", "Playing.")),
        key("music_pause", "עצירת המוזיקה", "Pauses the music", MusicKey.PAUSE, LocalizedText("עצרתי את המוזיקה.", "Paused.")),
        key("music_next", "השיר הבא", "Skips to the next song", MusicKey.NEXT, LocalizedText("השיר הבא.", "Next song.")),
        key("music_previous", "השיר הקודם", "Goes back to the previous song", MusicKey.PREVIOUS, LocalizedText("השיר הקודם.", "Previous song.")),
        action("music_status", "מה מתנגן", "Tells which song is playing", permissions = needed) {
            val now = players.now()
            when {
                now == null -> done("לא מתנגן כלום.", "Nothing is playing.")
                now.title.isBlank() -> done("${now.app} פתוח, אבל לא מגלה מה מתנגן.", "${now.app} is open, but does not say what is playing.")
                else -> { val song = listOf(now.title, now.artist).filter(String::isNotBlank).joinToString(" - "); if (now.playing) done("מתנגן $song, ב-${now.app}.", "Playing $song, on ${now.app}.") else done("בהשהיה: $song, ב-${now.app}.", "Paused: $song, on ${now.app}.") }
            }
        },
        action(
            "music_search", "ניגון שיר או פלייליסט", "Asks a music app to play a song, artist or playlist", text("query", "מה לנגן", "The song, artist or playlist"),
            text("app", "אפליקציה", "spotify or youtube music. The phone's default when left out", required = false), unlock = true,
        ) { arguments ->
            val app = when (arguments.textOrNull("app")?.lowercase()?.replace(" ", "")) { null -> null; "spotify", "ספוטיפיי", "ספוטיפי" -> "com.spotify.music"; else -> "com.google.android.apps.youtube.music" }
            // Android does not tell whether the app found it, so Ultron does not claim that it did.
            if (players.search(arguments.text("query"), app)) done("ביקשתי מאפליקציית המוזיקה לנגן \"${arguments.text("query")}\".", "I asked the music app to play \"${arguments.text("query")}\".")
            else failed("לא מצאתי אפליקציית מוזיקה שמקבלת בקשה כזו.", "I found no music app that accepts this.")
        },
    )
}
