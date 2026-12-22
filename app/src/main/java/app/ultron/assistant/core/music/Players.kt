package app.ultron.assistant.core.music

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

    override fun search(query: String, app: String?): Boolean {
        val request = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
            .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*").putExtra(SearchManager.QUERY, query)
            .setPackage(app).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(request) }.isSuccess
    }
}
