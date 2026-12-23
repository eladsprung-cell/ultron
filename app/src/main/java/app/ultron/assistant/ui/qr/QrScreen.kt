package app.ultron.assistant.ui.qr

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.ultron.assistant.R
import app.ultron.assistant.core.look.PictureReader
import app.ultron.assistant.core.phone.launch
import app.ultron.assistant.core.qr.QrCode
import app.ultron.assistant.core.qr.QrReader
import app.ultron.assistant.core.qr.QrSafety
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.lists.screenLanguage
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class QrViewModel @Inject constructor(@param:ApplicationContext private val context: Context, private val reader: QrReader, private val pictures: PictureReader) : ViewModel() {
    /** Null before the first picture. */
    val codes = MutableStateFlow<List<QrCode>?>(null)
    val failed = MutableStateFlow(false)
    private val file get() = File(File(context.cacheDir, "camera").apply { mkdirs() }, "qr.jpg")
    /** The camera app writes here, so Ultron needs no camera permission. */
    fun target(): Uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    fun taken() = read(target()) { file.delete() }
    fun read(uri: Uri, after: () -> Unit = {}) = viewModelScope.launch {
        val picture = pictures.load(uri); after()
        codes.value = picture?.let { reader.read(it) }.orEmpty()
    }
    /** Every one of these only opens a page or a form. Paying, signing in and joining stay with the user. */
    fun open(code: QrCode) {
        val intent = when (code) {
            is QrCode.Web -> Intent(Intent.ACTION_VIEW, code.address.toUri())
            is QrCode.Wifi -> Intent(Settings.ACTION_WIFI_SETTINGS)
            is QrCode.Person -> Intent(Intent.ACTION_INSERT).setType(ContactsContract.Contacts.CONTENT_TYPE).putExtra(ContactsContract.Intents.Insert.NAME, code.name).putExtra(ContactsContract.Intents.Insert.PHONE, code.number).putExtra(ContactsContract.Intents.Insert.EMAIL, code.email)
            is QrCode.Event -> Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI).putExtra(CalendarContract.Events.TITLE, code.title).putExtra(CalendarContract.Events.EVENT_LOCATION, code.place).also { event ->
                code.start?.let { runCatching { LocalDateTime.parse(it).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() }.getOrNull() }?.let { event.putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, it) }
            }
            is QrCode.Words -> return
        }
        failed.value = !context.launch(intent)
    }
    override fun onCleared() { file.delete() }
}

@Composable
fun QrScreen(onBack: () -> Unit, viewModel: QrViewModel = hiltViewModel()) {
    val codes by viewModel.codes.collectAsStateWithLifecycle()
    val failed by viewModel.failed.collectAsStateWithLifecycle()
    var noCamera by remember { mutableStateOf(false) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { if (it) viewModel.taken() }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let(viewModel::read) }
    val language = screenLanguage()
    Page(R.string.qr_title, onBack) {
        Hint(stringResource(R.string.qr_how))
        BigButton(R.string.qr_take) { noCamera = runCatching { camera.launch(viewModel.target()) }.isFailure }
        BigButton(R.string.qr_pick) { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        if (noCamera) Text(stringResource(R.string.look_no_camera), color = MaterialTheme.colorScheme.error)
        if (codes?.isEmpty() == true) Text(stringResource(R.string.qr_none), color = MaterialTheme.colorScheme.error)
        codes?.forEach { code ->
            Panel {
                Text(QrSafety.describe(code).inLanguage(language), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content))
                if (code is QrCode.Web) QrSafety.warnings(code.address).forEach { Text("⚠ ${it.inLanguage(language)}", color = MaterialTheme.colorScheme.error) }
                when (code) {
                    is QrCode.Web -> BigButton(R.string.qr_open) { viewModel.open(code) }
                    is QrCode.Wifi -> BigButton(R.string.qr_wifi) { viewModel.open(code) }
                    is QrCode.Person, is QrCode.Event -> BigButton(R.string.qr_form) { viewModel.open(code) }
                    is QrCode.Words -> Unit
                }
            }
        }
        if (failed) Text(stringResource(R.string.qr_no_app), color = MaterialTheme.colorScheme.error)
    }
}
