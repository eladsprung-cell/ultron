package app.ultron.assistant.actions

import app.ultron.assistant.core.action.flag
import app.ultron.assistant.core.speech.Say
import app.ultron.assistant.core.action.number
import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.failed
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.music.MusicKey
import app.ultron.assistant.core.music.PlayerButton
import app.ultron.assistant.core.music.Players
import app.ultron.assistant.core.music.Pressed
import app.ultron.assistant.core.music.SongStarter
import app.ultron.assistant.core.music.Started
import app.ultron.assistant.core.permission.AppPermission
import javax.inject.Inject

/** Any player that shows itself to Android. Reading the players needs notification access: that is Android's rule. */
class MusicActions @Inject constructor(private val players: Players, private val buttons: app.ultron.assistant.core.music.PlayerButtons? = null, private val songs: SongFinder? = null, private val settings: app.ultron.assistant.core.settings.SettingsStore? = null, private val metronome: app.ultron.assistant.core.phone.Metronome? = null, private val starter: SongStarter? = null) : ActionGroup {
    private val needed = setOf(AppPermission.NOTIFICATION_ACCESS)
    private fun key(id: String, hebrew: String, english: String, key: MusicKey, said: LocalizedText) = action(id, hebrew, english, permissions = needed) {
        if (players.press(key)) ActionResult.Done(said) else failed("אין כרגע נגן פתוח. קודם פותחים אפליקציית מוזיקה.", "No player is open now. Open a music app first.")
    }

    private val cannot = failed("האפליקציה שמנגנת לא מאפשרת את זה, או שלא מתנגן כלום.", "The app that is playing does not allow this, or nothing is playing.")

    override val actions = listOf(
        key("music_play", "המשך נגינה", "Continues the music", MusicKey.PLAY, LocalizedText("מנגן.", "Playing.")),
        key("music_pause", "עצירת המוזיקה", "Pauses the music", MusicKey.PAUSE, LocalizedText("עצרתי את המוזיקה.", "Paused.")),
        // Android may already have paused the song while Ultron listens, so this never claims that something was playing.
        action("stop_now", "עצירה", "Stops what is playing on the phone, after a single word such as stop") { if (metronome?.stop() != true) players.press(MusicKey.PAUSE); done("בסדר.", "All right.") },
        action("music_next", "השיר הבא", "Skips to the next song, or over several", number("times", "כמה שירים", "How many songs. 1 when left out", required = false), permissions = needed) {
            val times = (it.numberOrNull("times")?.toInt() ?: 1).coerceIn(1, 20)
            if (!players.press(MusicKey.NEXT)) return@action failed("אין כרגע נגן פתוח. קודם פותחים אפליקציית מוזיקה.", "No player is open now. Open a music app first.")
            // A player needs a moment between two songs, or it skips only one.
            repeat(times - 1) { kotlinx.coroutines.delay(400); players.press(MusicKey.NEXT) }
            if (times == 1) done("השיר הבא.", "Next song.") else done("דילגתי על $times שירים.", "Skipped $times songs.")
        },
        key("music_previous", "השיר הקודם", "Goes back to the previous song", MusicKey.PREVIOUS, LocalizedText("השיר הקודם.", "Previous song.")),
        action("music_restart", "השיר מההתחלה", "Plays the song again from its beginning", permissions = needed) { if (players.seek(0)) done("מההתחלה.", "From the beginning.") else cannot },
        action(
            "music_button", "ערבוב, חזרה או לייק", "Presses the shuffle, repeat or like button of the app that is playing, if it has one. Limited: each app decides which buttons it shows",
            text("button", "כפתור", "shuffle, repeat or like"), permissions = needed,
        ) {
            val which = PlayerButton.entries.firstOrNull { one -> one.name.equals(it.text("button"), ignoreCase = true) } ?: return@action cannot
            val app = players.now()?.app.orEmpty()
            when (players.button(which)) {
                Pressed.NO_PLAYER -> failed("אין כרגע נגן פתוח. קודם פותחים אפליקציית מוזיקה.", "No player is open now. Open a music app first.")
                Pressed.MISSING -> failed("$app לא נותן לי את הכפתור הזה.", "$app does not give me that button.")
                Pressed.ALREADY -> done("השיר כבר שמור אצלך ב-$app.", "This song is already saved in $app.")
                // The app does not say whether it is on or off now, so Ultron does not either.
                Pressed.DONE -> when (which) {
                    PlayerButton.SHUFFLE -> done("לחצתי על ערבוב ב-$app.", "I pressed shuffle in $app.")
                    PlayerButton.REPEAT -> done("לחצתי על חזרה ב-$app.", "I pressed repeat in $app.")
                    PlayerButton.LIKE -> done("סימנתי שאהבת את השיר, ב-$app.", "I liked the song in $app.")
                }
            }
        },
        action("music_seek", "קפיצה קדימה או אחורה", "Jumps forward or back in a song, a video or a podcast", number("seconds", "שניות", "Seconds. Below zero goes back"), flag("back", "אחורה", "True to go back", required = false), permissions = needed) {
            val seconds = it.number("seconds") * if (it.values["back"] == true) -1 else 1; val (at, length) = players.position() ?: return@action cannot
            if (!players.seek((at + (seconds * 1000).toLong()).coerceIn(0, length))) cannot else Say.duration(kotlin.math.abs(seconds).toLong()).let { said -> if (seconds < 0) done("${said.hebrew} אחורה.", "Back ${said.english}.") else done("${said.hebrew} קדימה.", "Forward ${said.english}.") }
        },
        action("music_speed", "מהירות הנגינה", "Changes how fast a podcast or video plays, if the app allows it", number("times", "פי כמה", "1 is normal, 1.5 is faster"), permissions = needed) {
            val times = it.number("times").toFloat(); if (times !in 0.25f..3f) return@action failed("המהירות היא בין רבע לפי 3.", "The speed is between a quarter and 3 times.")
            if (players.speed(times) || buttons?.speed(it.number("times")) == true) done("המהירות: $times.", "Speed: $times.") else cannot
        },
        action("music_left", "כמה נשאר בשיר", "How much of the song, video or podcast is left", permissions = needed) {
            val (at, length) = players.position() ?: return@action failed("האפליקציה לא מגלה את זה.", "The app does not tell that."); Say.duration((length - at) / 1000).let { said -> done("נשארו ${said.hebrew}.", "${said.english} left.") }
        },
        action("music_status", "מה מתנגן", "Tells which song is playing", permissions = needed) {
            val now = players.now()
            // Nothing plays on the phone, so "what is this song" is about the room.
            if (now?.playing != true && settings?.current()?.humOn == true && songs != null) return@action songs.open()
            when {
                now == null -> done("לא מתנגן כלום.", "Nothing is playing.")
                now.title.isBlank() -> done("${now.app} פתוח, אבל לא מגלה מה מתנגן.", "${now.app} is open, but does not say what is playing.")
                else -> { val song = listOf(now.title, now.artist).filter(String::isNotBlank).joinToString(" - "); if (now.playing) done("מתנגן $song, ב-${now.app}.", "Playing $song, on ${now.app}.") else done("בהשהיה: $song, ב-${now.app}.", "Paused: $song, on ${now.app}.") }
            }
        },
        action(
            "music_search", "ניגון שיר או פלייליסט", "Asks a music app to play a song, artist or playlist", text("query", "מה לנגן", "The song, artist or playlist"),
            text("app", "אפליקציה", "spotify or youtube music. The phone's default when left out", required = false), text("artist", "אמן", "The artist, if the user said one", required = false), unlock = true,
        ) { arguments ->
            val query = listOfNotNull(arguments.text("query"), arguments.textOrNull("artist")).joinToString(" ")
            val app = when (arguments.textOrNull("app")?.lowercase()?.replace(" ", "")) { null -> null; "spotify", "ספוטיפיי", "ספוטיפי" -> "com.spotify.music"; else -> "com.google.android.apps.youtube.music" }
            when (val now = starter?.play(query, app) ?: if (players.search(query, app)) Started.Unknown else Started.NoApp) {
                is Started.Playing -> listOf(now.now.title, now.now.artist).filter(String::isNotBlank).joinToString(" - ").let { song -> done("מתנגן $song.", "Playing $song.") }
                // Android does not tell whether the app found it, so Ultron does not claim that it did.
                Started.Unknown -> done("ביקשתי מאפליקציית המוזיקה לנגן \"${query}\".", "I asked the music app to play \"${query}\".")
                Started.OnlySearch -> failed("אפליקציית המוזיקה פתחה את החיפוש של \"${query}\", אבל השיר לא התחיל. צריך לגעת בו.", "The music app opened the search for \"${query}\", but the song did not start. Tap it to play.")
                Started.NoApp -> failed("לא מצאתי אפליקציית מוזיקה שמקבלת בקשה כזו.", "I found no music app that accepts this.")
            }
        },
    )
}
