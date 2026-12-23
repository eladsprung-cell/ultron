package app.ultron.assistant.ui.friends

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.ultron.assistant.R
import app.ultron.assistant.core.ErrorLog
import app.ultron.assistant.core.action.ActionRegistry
import app.ultron.assistant.core.friends.CodeOutcome
import app.ultron.assistant.core.friends.Friend
import app.ultron.assistant.core.friends.FriendLink
import app.ultron.assistant.core.friends.FriendMode
import app.ultron.assistant.core.friends.NoteState
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.settings.UltronSettings
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.ChoiceRow
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.components.SectionTitle
import app.ultron.assistant.ui.components.SwitchRow
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import dagger.hilt.android.lifecycle.HiltViewModel
import java.text.DateFormat
import java.util.Date
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class FriendsViewModel @Inject constructor(private val link: FriendLink, private val registry: ActionRegistry, private val settings: SettingsStore) : ViewModel() {
    val state = link.state
    val saved = settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UltronSettings())
    val message = MutableStateFlow<Int?>(null)
    val busy = MutableStateFlow(false)
    val kids get() = registry.kids

    private fun work(block: suspend () -> Int?) = viewModelScope.launch { busy.value = true; message.value = null; message.value = try { block() } finally { busy.value = false } }
    fun invite() = work { if (link.invite(saved.value.friendsName)) null else R.string.friends_offline }
    fun use(code: String) = work {
        when (link.useCode(code)) {
            CodeOutcome.FOUND -> null
            CodeOutcome.NOT_FOUND -> R.string.friends_no_code
            CodeOutcome.NO_NETWORK -> R.string.friends_offline
            CodeOutcome.OWN -> R.string.friends_own_code
            CodeOutcome.ALREADY -> R.string.friends_already
        }
    }
    fun agree() = work { if (link.agree(saved.value.friendsName)) null else R.string.friends_offline }
    fun refuse() = link.refuse()
    fun mode(friend: Friend, mode: FriendMode) = link.change(friend.id) { it.copy(mode = mode) }
    fun rename(friend: Friend, name: String) = link.rename(friend.id, name)
    fun disconnect(friend: Friend, block: Boolean) = viewModelScope.launch { link.disconnect(friend.id, block) }
    fun unblock(id: String) = link.unblock(id)
    fun deleteNotes() = link.deleteNotes()
    fun change(edit: (UltronSettings) -> UltronSettings) = viewModelScope.launch { settings.update(edit) }
}

@Composable
fun FriendsScreen(onBack: () -> Unit, viewModel: FriendsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val saved by viewModel.saved.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    var typed by rememberSaveable { mutableStateOf("") }
    // The saved name comes back a moment later, which would move the cursor.
    var my by rememberSaveable { mutableStateOf<String?>(null) }
    val context = LocalContext.current

    Page(R.string.friends_title, onBack) {
        Hint(stringResource(R.string.friends_what))
        if (viewModel.kids) { Panel { Text(stringResource(R.string.friends_kids)) }; return@Page }
        Panel { SwitchRow(R.string.friends_on, R.string.friends_on_note, saved.friends) { on -> viewModel.change { it.copy(friends = on) } } }
        if (!saved.friends) return@Page
        message?.let { Panel { Text(stringResource(it), Modifier.semantics { liveRegion = LiveRegionMode.Polite }) } }

        val meeting = state.meeting
        val invite = state.invite
        if (meeting != null) Panel {
            SectionTitle(R.string.friends_agree_title)
            Text(stringResource(if (meeting.byOurCode) R.string.friends_agree_theirs else R.string.friends_agree_ours, meeting.name), style = MaterialTheme.typography.titleMedium)
            Text(meeting.safety, style = MaterialTheme.typography.headlineSmall.copy(textDirection = TextDirection.Ltr))
            Hint(stringResource(R.string.friends_safety))
            BigButton(R.string.friends_agree, enabled = !busy, onClick = viewModel::agree)
            BigButton(R.string.friends_refuse, enabled = !busy, onClick = viewModel::refuse)
        } else if (invite != null) Panel {
            SectionTitle(R.string.friends_code_title)
            Qr("ultron:${invite.code}")
            Text(invite.code.chunked(4).joinToString(" "), style = MaterialTheme.typography.headlineMedium.copy(textDirection = TextDirection.Ltr))
            Hint(stringResource(R.string.friends_code_how))
            BigButton(R.string.friends_code_close, onClick = viewModel::refuse)
        } else Panel {
            SectionTitle(R.string.friends_connect)
            OutlinedTextField(my ?: saved.friendsName, { new -> my = new.take(24); viewModel.change { it.copy(friendsName = new.take(24)) } }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.friends_my_name)) }, singleLine = true)
            BigButton(R.string.friends_show_code, enabled = !busy && saved.friendsName.isNotBlank(), onClick = viewModel::invite)
            BigButton(R.string.friends_scan, enabled = !busy && saved.friendsName.isNotBlank()) {
                // Google's own scanner has the camera. Ultron gets only the text of the code.
                GmsBarcodeScanning.getClient(context, GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()).startScan()
                    .addOnSuccessListener { code -> code.rawValue?.let(viewModel::use) }
                    .addOnFailureListener { ErrorLog.note("scanner", it); viewModel.message.value = R.string.friends_no_scanner }
            }
            OutlinedTextField(typed, { typed = it.take(20) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.friends_type_code)) }, singleLine = true)
            BigButton(R.string.friends_use_code, enabled = !busy && typed.count(Char::isLetterOrDigit) == 12 && saved.friendsName.isNotBlank()) { viewModel.use(typed); typed = "" }
        }

        state.friends.forEach { friend -> FriendPanel(friend, viewModel) }
        if (state.friends.isEmpty()) Hint(stringResource(R.string.friends_none))

        if (state.notes.isNotEmpty()) Panel {
            SectionTitle(R.string.friends_messages)
            val time = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
            state.notes.takeLast(20).reversed().forEach { note ->
                val name = state.friends.find { it.id == note.friend }?.name.orEmpty()
                Text(if (note.mine) stringResource(R.string.friends_to, name, note.text) else "$name: ${note.text}")
                Hint(time.format(Date(note.at)) + " · " + stringResource(when (note.state) { NoteState.SENT -> R.string.friends_sent; NoteState.FAILED -> R.string.friends_failed; NoteState.DELIVERED -> R.string.friends_delivered; NoteState.HEARD -> R.string.friends_heard; NoteState.RECEIVED -> R.string.friends_received }))
            }
            BigButton(R.string.friends_delete, onClick = viewModel::deleteNotes)
        }

        Panel {
            SwitchRow(R.string.friends_fast, R.string.friends_fast_note, saved.friendsFast) { on -> viewModel.change { it.copy(friendsFast = on) } }
            SwitchRow(R.string.friends_locked, R.string.friends_locked_note, saved.friendsLocked) { on -> viewModel.change { it.copy(friendsLocked = on) } }
        }
        if (state.blocked.isNotEmpty()) Panel {
            SectionTitle(R.string.friends_blocked)
            state.blocked.forEach { (id, name) -> Text(name); BigButton(R.string.friends_unblock) { viewModel.unblock(id) } }
        }
    }
}

@Composable
private fun FriendPanel(friend: Friend, viewModel: FriendsViewModel) = Panel {
    var name by rememberSaveable(friend.id, friend.name) { mutableStateOf(friend.name) }
    Text(friend.name, style = MaterialTheme.typography.titleLarge)
    if (friend.theirBox == null) Hint(stringResource(R.string.friends_pending))
    else {
        ChoiceRow(stringResource(R.string.friends_say), friend.mode == FriendMode.SAY, stringResource(R.string.friends_say_note)) { viewModel.mode(friend, FriendMode.SAY) }
        ChoiceRow(stringResource(R.string.friends_show), friend.mode == FriendMode.SHOW) { viewModel.mode(friend, FriendMode.SHOW) }
        ChoiceRow(stringResource(R.string.friends_mute), friend.mode == FriendMode.OFF, stringResource(R.string.friends_mute_note)) { viewModel.mode(friend, FriendMode.OFF) }
        OutlinedTextField(name, { name = it.take(24) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.friends_rename)) }, singleLine = true)
        if (name.trim() != friend.name && name.isNotBlank()) BigButton(R.string.friends_rename_save) { viewModel.rename(friend, name) }
    }
    BigButton(R.string.friends_disconnect) { viewModel.disconnect(friend, block = false) }
    BigButton(R.string.friends_block) { viewModel.disconnect(friend, block = true) }
}

/** Dark squares on white, because many cameras cannot read the opposite. */
@Composable
private fun Qr(text: String) {
    val code = remember(text) { QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0) }
    val label = stringResource(R.string.friends_code_title)
    Canvas(Modifier.size(220.dp).background(Color.White).padding(8.dp).semantics { contentDescription = label }) {
        val side = size.minDimension / code.width
        for (x in 0 until code.width) for (y in 0 until code.height) if (code[x, y]) drawRect(Color.Black, Offset(x * side, y * side), Size(side + .5f, side + .5f))
    }
}
