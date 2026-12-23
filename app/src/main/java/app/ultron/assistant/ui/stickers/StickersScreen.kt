package app.ultron.assistant.ui.stickers

import android.content.ActivityNotFoundException
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.ultron.assistant.R
import app.ultron.assistant.core.looks.StickerFiles
import app.ultron.assistant.core.looks.StickerPack
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.components.SectionTitle
import app.ultron.assistant.ui.lists.screenLanguage
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class StickersViewModel @Inject constructor(@param:ApplicationContext private val context: Context) : ViewModel() {
    internal val ready = MutableStateFlow(emptySet<StickerPack>())
    /** From 0 to 1 while the packs are drawn. */
    internal val progress = MutableStateFlow<Float?>(null)
    internal val full = MutableStateFlow(false)
    init { viewModelScope.launch { look() } }

    private suspend fun look() { ready.value = withContext(Dispatchers.IO) { StickerPack.entries.filter { StickerFiles.all(context, it).isNotEmpty() }.toSet() } }
    fun make() {
        if (progress.value != null) return
        progress.value = 0f; full.value = false
        viewModelScope.launch {
            try {
                // The moving pack is nearly all of the work.
                val works = StickerArt.make(context, StickerPack.STILL) { progress.value = it * 0.08f } && StickerArt.make(context, StickerPack.MOVING) { progress.value = 0.08f + it * 0.92f }
                full.value = !works
                look()
            } finally { progress.value = null }
        }
    }
}

/** Draws the packs once on the phone, and hands them to WhatsApp. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StickersScreen(onBack: () -> Unit, viewModel: StickersViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val ready by viewModel.ready.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val full by viewModel.full.collectAsStateWithLifecycle()
    var answer by remember { mutableStateOf<Int?>(null) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        answer = if (result.data?.hasExtra("validation_error") == true) R.string.stickers_refused else if (result.resultCode == android.app.Activity.RESULT_OK) R.string.stickers_added else R.string.stickers_not_added
    }
    Page(R.string.stickers_title, onBack) {
        Hint(stringResource(R.string.stickers_how))
        Panel {
            val hebrew = screenLanguage() == Language.HEBREW
            var pictures by remember { mutableStateOf<List<ImageBitmap>>(emptyList()) }
            LaunchedEffect(hebrew) { pictures = withContext(Dispatchers.Default) { Sticker.entries.map { StickerArt.picture(it, hebrew, 0.3f, 192).asImageBitmap() } } }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                pictures.forEachIndexed { i, picture -> Image(picture, Sticker.entries[i].let { if (hebrew) it.hebrew else it.english }, Modifier.size(96.dp)) }
            }
        }
        Panel {
            val now = progress
            if (now != null) { Text(stringResource(R.string.stickers_drawing)); LinearProgressIndicator({ now }, Modifier.fillMaxWidth()) }
            else if (ready.size < StickerPack.entries.size) BigButton(R.string.stickers_make) { viewModel.make() }
            else StickerPack.entries.forEach { pack ->
                BigButton(if (pack.moving) R.string.stickers_add_moving else R.string.stickers_add_still) {
                    answer = null
                    try { ask.launch(StickerFiles.add(pack, StickerFiles.authority(context))) } catch (_: ActivityNotFoundException) { answer = R.string.stickers_no_whatsapp }
                }
            }
            if (full) Text(stringResource(R.string.stickers_no_room))
            answer?.let { Text(stringResource(it)) }
        }
    }
}
