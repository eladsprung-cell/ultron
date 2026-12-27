package app.ultron.assistant.ui.look

import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.relocation.BringIntoViewRequester
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.ultron.assistant.R
import app.ultron.assistant.core.chat.SpokenTexts
import app.ultron.assistant.core.look.PictureReader
import app.ultron.assistant.core.look.PictureState
import app.ultron.assistant.core.look.PictureTalk
import app.ultron.assistant.core.saved.SavedItem
import app.ultron.assistant.core.saved.SavedItems
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.speech.ListenOptions
import app.ultron.assistant.core.speech.Speaker
import app.ultron.assistant.core.speech.SpeechError
import app.ultron.assistant.core.speech.SpeechEvent
import app.ultron.assistant.core.speech.SpeechToText
import app.ultron.assistant.ui.chat.message
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

private val CALENDAR = Regex("""\b(?:to|in) (?:my|the) calendar\b|ליומן|ביומן""", RegexOption.IGNORE_CASE)

data class LookHearing(val listening: Boolean = false, val heard: String = "", val error: SpeechError? = null)

@HiltViewModel
class LookViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val talk: PictureTalk,
    private val reader: PictureReader,
    private val ears: SpeechToText,
    private val speaker: Speaker,
    private val settings: SettingsStore,
    private val texts: SpokenTexts,
    private val saved: SavedItems,
    private val events: app.ultron.assistant.core.look.PictureEvents,
) : ViewModel() {
    /** True once the events of the picture are ready to be looked at. */
    val calendar = MutableStateFlow(false)

    val state = talk.state
    val hearing = MutableStateFlow(LookHearing())
    val unreadable = MutableStateFlow(false)
    private var listening: Job? = null
    private var asking: Job? = null

    /** The camera app writes here. It needs no camera permission for Ultron. */
    private val file get() = File(File(context.cacheDir, "camera").apply { mkdirs() }, "look.jpg")
    fun target(): Uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)

    fun taken() {
        viewModelScope.launch {
            val picture = reader.load(target())
            file.delete()
            unreadable.value = picture == null
            if (picture != null) { stop(); talk.start(picture) }
        }
    }

    fun ask(question: String, aloud: Boolean) {
        asking?.cancel()
        asking = viewModelScope.launch {
            val picture = talk.state.value.picture
            if (picture != null && CALENDAR.containsMatchIn(question) && settings.current().pictureEvents) {
                events.fromPicture(picture)
                calendar.value = true
                return@launch
            }
            val language = Language.dominant(question) ?: texts.screenLanguage
            talk.ask(question, language)?.let { if (aloud || settings.current().speakTypedReplies) speaker.say(it) }
        }
    }

    fun listen() {
        if (hearing.value.listening) return stop()
        speaker.stop()
        listening = viewModelScope.launch {
            val now = settings.current()
            hearing.value = LookHearing(listening = true)
            try {
                ears.listen(ListenOptions(now.speechLanguage, texts.screenLanguage, now.silenceSeconds)).collect { event ->
                    when (event) {
                        is SpeechEvent.Partial -> hearing.value = hearing.value.copy(heard = event.text)
                        is SpeechEvent.Final -> ask(event.text, aloud = true)
                        is SpeechEvent.Failed -> hearing.value = hearing.value.copy(error = event.error)
                        else -> Unit
                    }
                }
            } finally {
                hearing.value = LookHearing(error = hearing.value.error)
            }
        }
    }

    fun stop() { listening?.cancel(); asking?.cancel(); speaker.stop() }

    fun save() {
        val now = state.value
        val picture = now.picture ?: return
        viewModelScope.launch {
            val answers = now.answers.joinToString("\n\n") { "${it.question}\n${it.answer}" }
            val title = now.answers.firstOrNull()?.answer?.lineSequence()?.first()?.take(80) ?: context.getString(R.string.look_picture)
            saved.add(SavedItem(title = title, text = answers, appName = context.getString(R.string.look_camera), savedAt = System.currentTimeMillis()), picture, card = false)
            talk.saved()
        }
    }

    /** Leaving the screen forgets the picture. */
    override fun onCleared() { speaker.stop(); file.delete(); talk.clear() }
}

@Composable
fun LookScreen(onBack: () -> Unit, openEvents: () -> Unit = {}, viewModel: LookViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val hearing by viewModel.hearing.collectAsStateWithLifecycle()
    val unreadable by viewModel.unreadable.collectAsStateWithLifecycle()
    val calendar by viewModel.calendar.collectAsStateWithLifecycle()
    LaunchedEffect(calendar) { if (calendar) { viewModel.calendar.value = false; openEvents() } }
    var noCamera by remember { mutableStateOf(false) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { if (it) viewModel.taken() }
    val shoot = { noCamera = runCatching { camera.launch(viewModel.target()) }.isFailure }
    // The camera opens by itself once, because that is what the user asked for.
    var opened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (!opened && state.picture == null) { opened = true; shoot() } }
    LookContent(state, hearing, if (noCamera) R.string.look_no_camera else if (unreadable) R.string.look_unreadable else null, onBack, shoot, viewModel::ask, viewModel::listen, viewModel::save)
}

@Composable
internal fun LookContent(state: PictureState, hearing: LookHearing, problem: Int?, onBack: () -> Unit, shoot: () -> Unit, ask: (String, Boolean) -> Unit, listen: () -> Unit, save: () -> Unit) = Page(R.string.look_title, onBack) {
    val picture = state.picture
    problem?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
    if (picture == null) {
        Hint(stringResource(R.string.look_intro))
        BigButton(R.string.look_take, onClick = shoot)
        return@Page
    }
    val image = remember(picture) { BitmapFactory.decodeByteArray(picture, 0, picture.size)?.asImageBitmap() }
    if (image != null) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Image(image, stringResource(R.string.look_picture), Modifier.heightIn(max = 280.dp)) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(shoot, Modifier.weight(1f).heightIn(min = 52.dp)) { Text(stringResource(R.string.look_again)) }
        OutlinedButton(save, Modifier.weight(1f).heightIn(min = 52.dp), enabled = !state.saved) { Text(stringResource(if (state.saved) R.string.look_saved else R.string.look_save)) }
    }
    Hint(stringResource(R.string.look_note))
    state.answers.forEach { one ->
        Panel {
            Text(one.question, style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content))
            Text(one.answer, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content))
            Hint(stringResource(if (one.onPhone) R.string.look_by_phone else R.string.look_by_cloud))
        }
    }
    val language = app.ultron.assistant.ui.lists.screenLanguage()
    // The keyboard hides half of the screen, so whatever is new is brought into view.
    val news = remember { BringIntoViewRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(state.asking, state.answers.size, state.problem) { if (state.asking != null) keyboard?.hide(); if (state.asking != null || state.problem != null || state.answers.isNotEmpty()) { delay(200); news.bringIntoView() } }
    Spacer(Modifier.bringIntoViewRequester(news))
    state.asking?.let { Text(it, style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content)); LinearProgressIndicator(Modifier.fillMaxWidth()); Hint(stringResource(R.string.look_working)) }
    state.problem?.let { Text(it.inLanguage(language), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error) }
    if (hearing.listening) Text(hearing.heard.ifEmpty { stringResource(R.string.core_listening) }, color = MaterialTheme.colorScheme.primary)
    hearing.error?.let { Text(stringResource(it.message()), color = MaterialTheme.colorScheme.error) }
    var text by rememberSaveable { mutableStateOf("") }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
        OutlinedTextField(
            text, { text = it }, Modifier.weight(1f).heightIn(min = 56.dp), placeholder = { Hint(stringResource(R.string.look_ask)) }, singleLine = true,
            // The key of the keyboard sends, instead of starting a new line.
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { if (text.isNotBlank()) { ask(text.trim(), false); text = "" } }),
            textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content), shape = RoundedCornerShape(28.dp),
        )
        val typed = text.isNotBlank()
        FilledIconButton({ if (typed) { ask(text.trim(), false); text = "" } else listen() }, Modifier.size(56.dp)) {
            Icon(painterResource(if (typed) R.drawable.ic_send else if (hearing.listening) R.drawable.ic_stop else R.drawable.ic_mic), stringResource(if (typed) R.string.chat_send else if (hearing.listening) R.string.chat_stop else R.string.chat_speak))
        }
    }
}
