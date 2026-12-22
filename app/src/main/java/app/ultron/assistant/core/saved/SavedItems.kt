package app.ultron.assistant.core.saved

import android.content.Context
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.profile.CurrentProfile
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.translate.Translated
import app.ultron.assistant.core.translate.Translator
import app.ultron.assistant.di.MainScope
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What each person saved from the screen. */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class SavedItems @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val dao: SavedDao,
    private val profile: CurrentProfile,
    private val translator: Translator,
    private val device: DeviceState,
    @param:MainScope private val scope: CoroutineScope,
) {
    val all: Flow<List<SavedItem>> = profile.id.flatMapLatest(dao::all)
    /** The small card after saving. */
    val card = MutableStateFlow<SavedItem?>(null)
    /** Opened for editing from the card. */
    val editing = MutableStateFlow<Long?>(null)
    /** What the Saved screen looks for when it is opened by a question. */
    val searched = MutableStateFlow("")

    suspend fun allNow() = dao.allNow(profile.id.value)
    suspend fun find(query: String) = SavedSearch.find(query, allNow(), LocalDate.now())

    suspend fun add(item: SavedItem, picture: ByteArray? = null, card: Boolean = true): SavedItem {
        val name = picture?.let { "${item.savedAt}.jpg" }
        if (name != null) withContext(Dispatchers.IO) { folder().mkdirs(); File(folder(), name).writeBytes(picture) }
        val new = item.copy(profile = profile.id.value, picture = name)
        val saved = new.copy(id = dao.add(new))
        if (card) this.card.value = saved
        translate(saved)
        return saved
    }

    suspend fun edit(item: SavedItem) { dao.update(item.copy(translated = null)); translate(item) }

    suspend fun delete(item: SavedItem) {
        withContext(Dispatchers.IO) { pictureOf(item)?.delete() }
        dao.delete(item.id)
        if (card.value?.id == item.id) card.value = null
    }

    suspend fun deleteProfile(person: Int) = dao.allNow(person).forEach { delete(it) }

    fun pictureOf(item: SavedItem) = item.picture?.let { File(folder(), it) }
    private fun folder() = File(context.filesDir, "saved")

    /** Done while there is internet, because the language files may have to be downloaded. The search itself never waits for this. */
    private fun translate(item: SavedItem) {
        if (!device.isOnline()) return
        scope.launch {
            val text = "${item.title}\n${item.text.take(400)}"
            val from = Language.of(if (text.count { it in 'א'..'ת' } * 2 > text.count(Char::isLetter)) "he" else "en") ?: return@launch
            val to = if (from == Language.HEBREW) Language.ENGLISH else Language.HEBREW
            val done = translator.translate(text, from, to) as? Translated.Text ?: return@launch
            // It may have been edited or deleted meanwhile.
            dao.find(item.id)?.takeIf { it.title == item.title && it.text == item.text }?.let { dao.update(it.copy(translated = done.text)) }
        }
    }
}
