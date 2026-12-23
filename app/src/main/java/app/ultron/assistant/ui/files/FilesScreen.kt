package app.ultron.assistant.ui.files

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.text.format.DateUtils
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultron.assistant.R
import app.ultron.assistant.core.files.FileFinder
import app.ultron.assistant.core.files.FileShelf
import app.ultron.assistant.core.files.FoundFile
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

@HiltViewModel
class FilesViewModel @Inject constructor(shelf: FileShelf, private val finder: FileFinder) : ViewModel() {
    val found = shelf.found
    val folders = MutableStateFlow(finder.folders())
    fun add(uri: Uri) { finder.addFolder(uri); folders.value = finder.folders() }
    fun remove(uri: String) { finder.removeFolder(uri); folders.value = finder.folders() }
}

/** The folders where Ultron may look for documents, and what the last search found. */
@Composable
fun FilesScreen(onBack: () -> Unit, viewModel: FilesViewModel = hiltViewModel()) {
    val found by viewModel.found.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { it?.let(viewModel::add) }
    Page(R.string.files_title, onBack) {
        found?.second?.let { all ->
            if (all.isEmpty()) Hint(stringResource(R.string.files_nothing))
            all.forEach { file -> FileRow(file) { context.show(file) } }
        }
        Panel {
            Text(stringResource(R.string.files_folders), style = MaterialTheme.typography.titleMedium)
            Hint(stringResource(R.string.files_folders_note))
            folders.forEach { (uri, name) ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    OutlinedButton({ viewModel.remove(uri) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.files_remove)) }
                }
            }
            BigButton(R.string.files_add) { try { pick.launch(null) } catch (_: ActivityNotFoundException) { } }
        }
    }
}

private fun Context.show(file: FoundFile) {
    try { startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(file.uri), file.type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) } catch (_: ActivityNotFoundException) { }
}

@Composable
private fun FileRow(file: FoundFile, open: () -> Unit) {
    val context = LocalContext.current
    val small by produceState<Bitmap?>(null, file.uri) { value = withContext(Dispatchers.IO) { runCatching { context.contentResolver.loadThumbnail(Uri.parse(file.uri), Size(240, 240), null) }.getOrNull() } }
    Panel(Modifier.clickable(onClick = open)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            small?.let { Image(it.asImageBitmap(), null, Modifier.size(72.dp), contentScale = ContentScale.Crop) }
            Column(Modifier.weight(1f)) {
                Text(file.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (file.time > 0) Hint(DateUtils.formatDateTime(context, file.time, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL))
            }
        }
    }
}
