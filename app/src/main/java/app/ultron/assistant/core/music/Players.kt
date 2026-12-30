package app.ultron.assistant.core.music

import android.media.Rating
import app.ultron.assistant.core.phone.launch
import android.app.SearchManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.provider.MediaStore
import app.ultron.assistant.core.messages.UltronNotificationService
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

data class Playing(val app: String, val title: String, val artist: String, val playing: Boolean)
enum class MusicKey { PLAY, PAUSE, NEXT, PREVIOUS }

/** Every player that shows itself to Android: Spotify, YouTube Music and others. */
interface Players {
    fun now(): Playing?
    fun press(key: MusicKey): Boolean
    /** Asks a music app to search and play. Returns false when no app accepts it. */
    fun search(query: String, app: String?): Boolean
    /** Whether any app makes music now. Needs no permission, but does not tell which song. */
    fun active(): Boolean = false
    /** Where the song is and how long it is, in milliseconds. Null when the player does not tell. */
    fun position(): Pair<Long, Long>? = null
    fun seek(to: Long): Boolean = false
    fun speed(times: Float): Boolean = false
    /** Presses a button of the player's own, such as shuffle. Android has no such command for every app, but each app may show its buttons. */
    fun button(which: PlayerButton): Pressed = Pressed.MISSING
    /** Likes what is playing, with the player's own way of doing it. False when the app offers none to Android. */
    fun like(): Boolean = false
    /** Another episode, from the list that the player shows to Android. False when it shows none, because "next" is often only a jump of 30 seconds in podcasts. */
    fun episode(next: Boolean): Boolean = false
    /** Brings the player to the front, for its own buttons. */
    fun show(): Boolean = false
}

/** The names that players give to their own "like" button. Taking a like away is never pressed. */
internal object LikeNames {
    private val LIKE = Regex("""\b(?:like|love|heart|favou?rites?|thumbs?[ _]?up|liked songs|save|add to (?:your )?(?:library|liked songs))\b|אהבתי|לייק|מועדפים|לשמור|הוספה ל(?:ספרייה|שירים)""", RegexOption.IGNORE_CASE)
    private val NOT = Regex("""\b(?:un-?like|dislike|un-?save|un-?favou?rite|remove|delete|thumbs?[ _]?down|liked)\b(?! songs)|הסר|לא אהבתי|ביטול""", RegexOption.IGNORE_CASE)
    fun fits(name: String): Boolean { val said = name.replace('_', ' '); return LIKE.containsMatchIn(said) && !NOT.containsMatchIn(said) }
}

class AndroidPlayers @Inject constructor(@param:ApplicationContext private val context: Context) : Players {
    /** Android gives the list only to an app with notification access. */
    private fun controller(): MediaController? = runCatching {
        val all = context.getSystemService(MediaSessionManager::class.java).getActiveSessions(ComponentName(context, UltronNotificationService::class.java))
        all.firstOrNull { it.isPlaying() } ?: all.firstOrNull()
    }.getOrNull()

    private fun MediaController.isPlaying() = playbackState?.state in setOf(PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING)

    override fun now(): Playing? = controller()?.let {
        val about = it.metadata
        val name = runCatching { context.packageManager.run { getApplicationLabel(getApplicationInfo(it.packageName, 0)).toString() } }.getOrDefault(it.packageName)
        Playing(name, about?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty(), about?.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty(), it.isPlaying())
    }

    override fun position(): Pair<Long, Long>? = controller()?.let { player ->
        val state = player.playbackState ?: return null
        val length = player.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.takeIf { it > 0 } ?: return null
        val since = if (player.isPlaying()) ((android.os.SystemClock.elapsedRealtime() - state.lastPositionUpdateTime) * state.playbackSpeed).toLong() else 0
        (state.position + since).coerceIn(0, length) to length
    }

    private fun can(action: Long) = controller()?.takeIf { (it.playbackState?.actions ?: 0) and action != 0L }?.transportControls
    override fun seek(to: Long) = can(PlaybackState.ACTION_SEEK_TO)?.seekTo(to) != null
    override fun speed(times: Float) = can(PlaybackState.ACTION_SET_PLAYBACK_SPEED)?.setPlaybackSpeed(times) != null

    override fun like(): Boolean {
        val player = controller() ?: return false
        val own = player.playbackState?.customActions?.singleOrNull { LikeNames.fits(it.name.toString()) }
        if (own != null) { player.transportControls.sendCustomAction(own, own.extras); return true }
        val rating = when (player.ratingType) { Rating.RATING_HEART -> Rating.newHeartRating(true); Rating.RATING_THUMB_UP_DOWN -> Rating.newThumbRating(true); else -> null }
        return if (rating == null) false else can(PlaybackState.ACTION_SET_RATING)?.setRating(rating) != null
    }

    override fun episode(next: Boolean): Boolean {
        val player = controller() ?: return false
        val list = player.queue.orEmpty(); val at = list.indexOfFirst { it.queueId == player.playbackState?.activeQueueItemId }
        val item = if (at < 0) null else list.getOrNull(if (next) at + 1 else at - 1)
        return item != null && can(PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM)?.skipToQueueItem(item.queueId) != null
    }

    override fun show(): Boolean {
        val name = controller()?.packageName ?: return false
        return context.packageManager.getLaunchIntentForPackage(name)?.let { context.launch(it) } == true
    }

    override fun button(which: PlayerButton): Pressed {
        val player = controller() ?: return Pressed.NO_PLAYER
        val shown = player.playbackState?.customActions.orEmpty()
        val index = which.find(shown.map { it.action to it.name?.toString().orEmpty() })
        if (index == null) return if (which == PlayerButton.LIKE && PlayerButton.alreadyLiked(shown.map { it.action to it.name?.toString().orEmpty() })) Pressed.ALREADY else Pressed.MISSING
        player.transportControls.sendCustomAction(shown[index], null)
        return Pressed.DONE
    }

    override fun press(key: MusicKey): Boolean {
        val controls = controller()?.transportControls ?: return false
        when (key) {
            MusicKey.PLAY -> controls.play()
            MusicKey.PAUSE -> controls.pause()
            MusicKey.NEXT -> controls.skipToNext()
            MusicKey.PREVIOUS -> controls.skipToPrevious()
        }
        return true
    }

    override fun active() = context.getSystemService(android.media.AudioManager::class.java).isMusicActive

    override fun search(query: String, app: String?): Boolean {
        val request = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
            .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*").putExtra(SearchManager.QUERY, query)
            .setPackage(app).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(request) }.isSuccess
    }
}

enum class Pressed { DONE, ALREADY, MISSING, NO_PLAYER }

/** What music apps call their own buttons, by the name for the app and by the name on the screen, in English and in Hebrew. */
enum class PlayerButton(private val words: Regex) {
    SHUFFLE(Regex("shuffle|ערבוב|ערבב|אקראי", RegexOption.IGNORE_CASE)),
    REPEAT(Regex("repeat|loop|חזרה|חזור על|לולאה", RegexOption.IGNORE_CASE)),
    LIKE(Regex("like|heart|favou?rite|thumbs?[ _-]?up|collection|library|אהבתי|לייק|מועדפים|לספרייה|לספריה", RegexOption.IGNORE_CASE));

    /** The place of the button in the list. Each one is its id and its name. */
    fun find(shown: List<Pair<String, String>>): Int? = shown.indexOfFirst { (id, name) -> (words.containsMatchIn(id) || words.containsMatchIn(name)) && (this != LIKE || !NOT_LIKE.containsMatchIn(id) && !NOT_LIKE.containsMatchIn(name)) }.takeIf { it >= 0 }

    companion object {
        private val NOT_LIKE = Regex("dislike|unlike|un[ _-]?(?:heart|favou?rite)|thumbs?[ _-]?down|remove|delete|לא אהבתי|הסר|ביטול", RegexOption.IGNORE_CASE)
        private val REMOVE = Regex("unlike|un[ _-]?(?:heart|favou?rite)|remove.*(?:collection|library|like|favou?rite)|הסר.*(?:ספריי?ה|מועדפים|אהבתי)", RegexOption.IGNORE_CASE)
        /** Only a button that takes the like away means that it is there. */
        fun alreadyLiked(shown: List<Pair<String, String>>) = shown.any { (id, name) -> REMOVE.containsMatchIn(id) || REMOVE.containsMatchIn(name) }
    }
}
