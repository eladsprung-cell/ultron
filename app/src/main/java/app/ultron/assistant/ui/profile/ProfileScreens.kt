package app.ultron.assistant.ui.profile

import androidx.activity.compose.BackHandler
import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.ultron.assistant.R
import app.ultron.assistant.core.ErrorLog
import app.ultron.assistant.core.action.ActionRegistry
import app.ultron.assistant.core.backup.Backup
import app.ultron.assistant.core.backup.BackupContents
import app.ultron.assistant.core.backup.Diagnostics
import app.ultron.assistant.core.chat.ChatEngine
import app.ultron.assistant.core.language.AppLanguage
import app.ultron.assistant.core.offline.ModelStore
import app.ultron.assistant.core.offline.ModelUse
import app.ultron.assistant.core.offline.SpeechComparison
import app.ultron.assistant.core.phone.AppFinder
import app.ultron.assistant.core.phone.AppEntry
import app.ultron.assistant.core.profile.KID_CHOICES
import app.ultron.assistant.core.profile.OWNER
import app.ultron.assistant.core.profile.OwnerCheck
import app.ultron.assistant.core.profile.Profile
import app.ultron.assistant.core.profile.ProfileKind
import app.ultron.assistant.core.profile.Profiles
import app.ultron.assistant.core.profile.ProfilesState
import app.ultron.assistant.core.profile.WhoSpeaks
import app.ultron.assistant.core.wake.Wake
import app.ultron.assistant.ui.chat.QuestionCard
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.ChoiceRow
import app.ultron.assistant.ui.components.ConfirmDialog
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.components.SectionTitle
import app.ultron.assistant.ui.components.SwitchRow
import app.ultron.assistant.ui.core.UltronCore
import app.ultron.assistant.ui.core.CoreState
import app.ultron.assistant.ui.lists.screenLanguage
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Recording a voice: which sentence, and how it went. */
data class Learning(val person: Int, val done: Int = 0, val recording: Boolean = false, val failed: Boolean = false, val finished: Boolean = false)

@HiltViewModel
class ProfilesViewModel @Inject constructor(
    private val profiles: Profiles, private val check: OwnerCheck, private val who: WhoSpeaks, private val models: ModelStore, private val recorder: SpeechComparison,
    private val wake: Wake, private val finder: AppFinder, registry: ActionRegistry,
) : ViewModel() {
    val state = profiles.state
    val learning = MutableStateFlow<Learning?>(null)
    val noLock = MutableStateFlow(false)
    val apps = MutableStateFlow<List<AppEntry>>(emptyList())
    val kidActions = KID_CHOICES.mapNotNull(registry::find)
    val canRecognize get() = models.ready(ModelUse.WHO) != null
    private var job: Job? = null
    private val sentences = mutableListOf<List<ShortArray>>()

    init { viewModelScope.launch { apps.value = finder.installed().sortedBy { it.name.lowercase() } } }

    fun change(change: (ProfilesState) -> ProfilesState) = profiles.change(change)
    fun add(name: String) { profiles.add(name) }
    fun choose(profile: Profile) = viewModelScope.launch {
        if (profile.kind == ProfileKind.KID && !check.possible) { noLock.value = true; return@launch }
        profiles.choose(profile.id, AppLanguage.current())
    }
    fun kidsOn() = choose(state.value.people.find { it.kind == ProfileKind.KID } ?: profiles.add("", ProfileKind.KID))
    fun leaveKids() = viewModelScope.launch { if (check.ask()) profiles.choose(OWNER, AppLanguage.current()) }
    fun delete(profile: Profile) = viewModelScope.launch { profiles.delete(profile.id) }
    fun forgetVoice(profile: Profile) = profiles.keepVoice(profile.id, null)

    fun agree(profile: Profile) { sentences.clear(); learning.value = Learning(profile.id) }
    fun stopLearning() { job?.cancel(); sentences.clear(); learning.value = null }

    fun record() {
        val now = learning.value ?: return
        job?.cancel()
        job = viewModelScope.launch {
            wake.testing.value = true // Only one listener can have the microphone.
            learning.value = now.copy(recording = true, failed = false)
            try {
                val sound = try { recorder.record() } catch (_: IllegalStateException) { emptyList() } catch (_: SecurityException) { emptyList() }
                if (sound.sumOf { it.size } < 16_000 * 2) { learning.value = now.copy(recording = false, failed = true); return@launch }
                sentences += sound
                if (sentences.size < SENTENCES) { learning.value = now.copy(done = sentences.size, recording = false); return@launch }
                val worked = who.learn(now.person, sentences.toList())
                sentences.clear() // Only the numbers are kept, never the sound.
                learning.value = now.copy(done = if (worked) SENTENCES else 0, recording = false, failed = !worked, finished = worked)
            } finally {
                wake.testing.value = false
            }
        }
    }

    override fun onCleared() { sentences.clear() }
    companion object { const val SENTENCES = 5 }
}

@Composable
private fun Profile.title() = name.ifEmpty { stringResource(when (kind) { ProfileKind.OWNER -> R.string.profile_owner; ProfileKind.GUEST -> R.string.profile_guest; ProfileKind.KID -> R.string.kids; ProfileKind.PERSON -> R.string.profiles }) }

@Composable
fun ProfilesScreen(onBack: () -> Unit, openOffline: () -> Unit, viewModel: ProfilesViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val learning by viewModel.learning.collectAsStateWithLifecycle()
    val noLock by viewModel.noLock.collectAsStateWithLifecycle()
    var name by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<Profile?>(null) }
    var agreeing by remember { mutableStateOf<Profile?>(null) }
    learning?.let { now -> BackHandler { viewModel.stopLearning() }; return LearnScreen(state.find(now.person) ?: return viewModel.stopLearning(), now, viewModel) }
    Page(R.string.profiles, onBack) {
        Hint(stringResource(R.string.profiles_how))
        Panel {
            Column(Modifier.selectableGroup()) { state.people.filter { it.kind != ProfileKind.KID }.forEach { person -> ChoiceRow(person.title(), state.chosen == person.id) { viewModel.choose(person) } } }
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.profile_name)) }, singleLine = true)
            BigButton(R.string.profile_add, enabled = name.isNotBlank()) { viewModel.add(name); name = "" }
        }
        Panel {
            SectionTitle(R.string.profile_voice)
            Text(stringResource(R.string.profile_voice_how))
            if (!viewModel.canRecognize) {
                BigButton(R.string.profile_voice_download, onClick = openOffline)
            } else {
                SwitchRow(R.string.profile_voice_on, R.string.profile_voice_note, state.recognize) { on -> if (state.people.any { it.hasVoice }) viewModel.change { it.copy(recognize = on) } }
                state.people.filter { it.kind == ProfileKind.OWNER || it.kind == ProfileKind.PERSON }.forEach { person ->
                    Text(person.title(), style = MaterialTheme.typography.titleMedium)
                    if (person.hasVoice) TextButton({ viewModel.forgetVoice(person) }) { Text(stringResource(R.string.profile_voice_delete)) }
                    else TextButton({ agreeing = person }) { Text(stringResource(R.string.profile_voice_record)) }
                }
            }
        }
        KidsPanel(state, noLock, viewModel)
        state.people.filter { it.kind == ProfileKind.PERSON }.forEach { person -> OutlinedButton({ deleting = person }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.profile_delete, person.name)) } }
    }
    deleting?.let { person -> ConfirmDialog(person.name, stringResource(R.string.profile_delete_note), R.string.delete, { deleting = null }) { viewModel.delete(person) } }
    agreeing?.let { person -> ConfirmDialog(person.title(), stringResource(R.string.profile_agree), R.string.profile_agree_yes, { agreeing = null }) { viewModel.agree(person) } }
}

@Composable
private fun LearnScreen(person: Profile, now: Learning, viewModel: ProfilesViewModel) {
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) viewModel.record() }
    val sentences = listOf(R.string.profile_say_1, R.string.profile_say_2, R.string.profile_say_3, R.string.profile_say_4, R.string.profile_say_5)
    Page(R.string.profile_voice, { viewModel.stopLearning() }) {
        Text(person.title(), style = MaterialTheme.typography.titleLarge)
        if (now.finished) {
            Text(stringResource(R.string.profile_learned))
            BigButton(R.string.dictation_done) { viewModel.stopLearning() }
        } else Panel {
            Hint(stringResource(R.string.profile_read, now.done + 1, sentences.size))
            Text(stringResource(sentences[now.done.coerceAtMost(sentences.lastIndex)]), style = MaterialTheme.typography.headlineSmall)
            BigButton(if (now.recording) R.string.offline_test_listening else R.string.offline_test_read, enabled = !now.recording) { ask.launch(Manifest.permission.RECORD_AUDIO) }
            if (now.failed) Text(stringResource(R.string.profile_failed), color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun KidsPanel(state: ProfilesState, noLock: Boolean, viewModel: ProfilesViewModel) = Panel {
    val language = screenLanguage()
    val apps by viewModel.apps.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    SectionTitle(R.string.kids)
    Text(stringResource(R.string.kids_how))
    BigButton(R.string.kids_start) { viewModel.kidsOn() }
    if (noLock) Text(stringResource(R.string.kids_no_lock), color = MaterialTheme.colorScheme.error)
    TextButton({ open = !open }) { Text(stringResource(R.string.kids_choose)) }
    if (!open) return@Panel
    @Composable fun Pick(label: String, on: Boolean, change: (Boolean) -> Unit) = androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(on, change, Modifier.semantics { contentDescription = label }); Text(label) }
    app.ultron.assistant.ui.settings.KidNames(state.people.filter { it.kind == ProfileKind.KID }.map { it.id to it.name })
    SwitchRow(R.string.kids_chat, R.string.kids_chat_note, state.kidChat) { on -> viewModel.change { it.copy(kidChat = on) } }
    viewModel.kidActions.forEach { action -> Pick(action.description.inLanguage(language), action.id in state.kidActions) { on -> viewModel.change { it.copy(kidActions = if (on) it.kidActions + action.id else it.kidActions - action.id) } } }
    if ("open_app" in state.kidActions) {
        SectionTitle(R.string.kids_apps)
        apps.forEach { app -> Pick(app.name, app.packageName in state.kidApps) { on -> viewModel.change { it.copy(kidApps = if (on) it.kidApps + app.packageName else it.kidApps - app.packageName) } } }
    }
}

@HiltViewModel
class KidsViewModel @Inject constructor(private val engine: ChatEngine) : ViewModel() {
    val state = engine.state
    val speaking = engine.speaking
    fun send(text: String) = engine.send(text)
    fun listen() = engine.listen()
    fun stop() = engine.stop()
    fun answer(option: Int?) = engine.answerQuestion(option)
}

/** The whole app in Kids Mode. There is no way from here to chats, memories, messages or settings. */
@Composable
fun KidsScreen(viewModel: KidsViewModel = hiltViewModel(), profiles: ProfilesViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val speaking by viewModel.speaking.collectAsStateWithLifecycle()
    var text by remember { mutableStateOf("") }
    var mind by remember { mutableStateOf(false) }
    if (mind) { BackHandler { mind = false }; return Surface(Modifier.fillMaxSize().safeDrawingPadding()) { app.ultron.assistant.ui.mind.MindScreen(onBack = { mind = false }, open = {}) } }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) viewModel.listen() }
    val now = when { state.listening -> CoreState.LISTENING; state.thinking -> CoreState.THINKING; speaking -> CoreState.SPEAKING; else -> CoreState.IDLE }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.spacedBy(20.dp), Alignment.CenterHorizontally) {
            Text(stringResource(R.string.kids_hello), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
            UltronCore(now)
            Text(state.heard.ifEmpty { state.answer ?: state.reply.orEmpty() }, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            state.question?.let { QuestionCard(it, viewModel::answer) }
            BigButton(if (now == CoreState.IDLE) R.string.kids_talk else R.string.chat_stop) { if (now == CoreState.IDLE) ask.launch(Manifest.permission.RECORD_AUDIO) else viewModel.stop() }
            OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.chat_input)) }, singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { viewModel.send(text); text = "" }))
            OutlinedButton({ mind = true }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.kids_mind)) }
            OutlinedButton({ profiles.leaveKids() }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.kids_leave)) }
            Hint(stringResource(R.string.kids_limit))
        }
    }
}

enum class BackupStep { READY, WORKING, SAVED, RESTORED, WRONG, FAILED }

@HiltViewModel
class BackupViewModel @Inject constructor(@param:ApplicationContext private val context: Context, private val backup: Backup) : ViewModel() {
    val step = MutableStateFlow(BackupStep.READY)
    val contents = MutableStateFlow<BackupContents?>(null)

    private fun work(block: suspend () -> BackupStep) = viewModelScope.launch {
        step.value = BackupStep.WORKING
        step.value = try { block() } catch (e: IOException) { ErrorLog.note("backup", e); BackupStep.FAILED } catch (e: SecurityException) { ErrorLog.note("backup", e); BackupStep.FAILED }
        // An empty password or a damaged file must show a failure, not close the app.
        catch (e: java.security.GeneralSecurityException) { ErrorLog.note("backup", e); BackupStep.FAILED } catch (e: IllegalArgumentException) { ErrorLog.note("backup", e); BackupStep.FAILED }
        catch (e: org.json.JSONException) { ErrorLog.note("backup", e); BackupStep.FAILED } catch (e: NoSuchElementException) { ErrorLog.note("backup", e); BackupStep.FAILED }
    }

    fun save(to: Uri, password: String) = work {
        val file = backup.create(password)
        withContext(Dispatchers.IO) { (context.contentResolver.openOutputStream(to, "wt") ?: throw IOException()).use { it.write(file) } }
        BackupStep.SAVED
    }

    fun open(from: Uri, password: String) = work {
        val file = withContext(Dispatchers.IO) { (context.contentResolver.openInputStream(from) ?: throw IOException()).use { it.readBytes() } }
        contents.value = backup.open(file, password)
        if (contents.value == null) BackupStep.WRONG else BackupStep.READY
    }

    fun restore(replace: Boolean) = work { contents.value?.let { backup.restore(it, replace) }; contents.value = null; BackupStep.RESTORED }
    fun close() { contents.value = null }
}

@Composable
fun BackupScreen(onBack: () -> Unit, viewModel: BackupViewModel = hiltViewModel()) {
    val step by viewModel.step.collectAsStateWithLifecycle()
    val contents by viewModel.contents.collectAsStateWithLifecycle()
    var password by remember { mutableStateOf("") }
    var replacing by remember { mutableStateOf(false) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { it?.let { to -> if (password.length >= 8) viewModel.save(to, password) } }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let { from -> if (password.length >= 8) viewModel.open(from, password) } }
    Page(R.string.backup, onBack) {
        Panel { Text(stringResource(R.string.backup_what)); Hint(stringResource(R.string.backup_not)) }
        Panel {
            OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.backup_password)) }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
            Hint(stringResource(R.string.backup_password_note))
            val ready = password.length >= 8 && step != BackupStep.WORKING
            BigButton(R.string.backup_save, ready) { save.launch("ultron-${LocalDate.now()}.ultron") }
            OutlinedButton({ open.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled = ready) { Text(stringResource(R.string.backup_open)) }
            val note = when (step) { BackupStep.READY -> null; BackupStep.WORKING -> R.string.backup_working; BackupStep.SAVED -> R.string.backup_saved; BackupStep.RESTORED -> R.string.backup_restored; BackupStep.WRONG -> R.string.backup_wrong; BackupStep.FAILED -> R.string.backup_failed }
            note?.let { Text(stringResource(it), Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        }
        contents?.let { found ->
            Panel {
                SectionTitle(R.string.backup_inside)
                Text(stringResource(R.string.backup_counts, found.date, found.memories, found.lists, found.items, found.routines, found.places, found.people))
                BigButton(R.string.backup_merge) { viewModel.restore(false) }
                Hint(stringResource(R.string.backup_merge_note))
                OutlinedButton({ replacing = true }, Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(stringResource(R.string.backup_replace)) }
                TextButton({ viewModel.close() }) { Text(stringResource(R.string.cancel)) }
            }
        }
    }
    if (replacing) ConfirmDialog(stringResource(R.string.backup_replace), stringResource(R.string.backup_replace_note), R.string.backup_replace, { replacing = false }) { viewModel.restore(true) }
}

@HiltViewModel
class FeedbackViewModel @Inject constructor(private val diagnostics: Diagnostics) : ViewModel() {
    val text = MutableStateFlow("")
    init { viewModelScope.launch { text.update { diagnostics.text() } } }
}

@Composable
fun FeedbackScreen(onBack: () -> Unit, viewModel: FeedbackViewModel = hiltViewModel()) {
    val text by viewModel.text.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(text) { copied = false }
    Page(R.string.feedback, onBack) {
        Text(stringResource(R.string.feedback_how))
        Panel { SelectionContainer { Text(text, style = MaterialTheme.typography.bodySmall) } }
        BigButton(R.string.feedback_copy) { context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Ultron", text)); copied = true }
        if (copied) Text(stringResource(R.string.feedback_copied), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
}
