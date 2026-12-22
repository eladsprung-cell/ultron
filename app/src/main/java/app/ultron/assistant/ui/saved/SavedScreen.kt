package app.ultron.assistant.ui.saved

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.ultron.assistant.R
import app.ultron.assistant.core.action.ActionRegistry
import app.ultron.assistant.core.memory.MemoryRepository
import app.ultron.assistant.core.phone.launch
import app.ultron.assistant.core.saved.SavedItem
import app.ultron.assistant.core.saved.SavedItems
import app.ultron.assistant.core.saved.SavedSearch
import app.ultron.assistant.core.saved.SavedSearch.of
import app.ultron.assistant.ui.components.ConfirmDialog
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class SavedViewModel @Inject constructor(@param:ApplicationContext private val context: Context, private val saved: SavedItems, private val registry: ActionRegistry) : ViewModel() {
    val items = saved.all.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val editing = saved.editing
    val searched = saved.searched

    fun save(item: SavedItem) { viewModelScope.launch { saved.edit(item) } }
    fun delete(item: SavedItem) { viewModelScope.launch { saved.delete(item) } }
    fun navigate(address: String) { viewModelScope.launch { registry.run("navigate", mapOf("place" to address), byUser = true) } }
    fun open(link: String) = context.launch(Intent(Intent.ACTION_VIEW, Uri.parse(link)))
    /** Opens the dialler with the number. The user presses the green button. */
    fun call(number: String) = context.launch(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)))
    fun share(item: SavedItem) = context.launch(
        Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, listOfNotNull(item.title, item.address, item.phone, item.date, item.price, item.link).joinToString("\n")), null),
    )
    suspend fun picture(item: SavedItem): ImageBitmap? = withContext(Dispatchers.IO) { saved.pictureOf(item)?.takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path)?.asImageBitmap() } }
}

private val FILTERS = listOf(null to R.string.saved_all, SavedSearch.Part.LINK to R.string.saved_links, SavedSearch.Part.ADDRESS to R.string.saved_places, SavedSearch.Part.PHONE to R.string.saved_phones, SavedSearch.Part.DATE to R.string.saved_dates, SavedSearch.Part.PRICE to R.string.saved_prices)

@Composable
fun SavedScreen(onBack: () -> Unit, viewModel: SavedViewModel = hiltViewModel()) {
    val items by viewModel.items.collectAsStateWithLifecycle()
    val searched by viewModel.searched.collectAsStateWithLifecycle()
    val editing by viewModel.editing.collectAsStateWithLifecycle()
    var query by rememberSaveable(searched) { mutableStateOf(searched) }
    var filter by rememberSaveable { mutableStateOf<SavedSearch.Part?>(null) }
    var deleting by remember { mutableStateOf<SavedItem?>(null) }
    val all = items

    Page(R.string.saved_title, onBack) {
        Hint(stringResource(R.string.saved_intro))
        OutlinedTextField(
            query, { query = it }, Modifier.fillMaxWidth(), placeholder = { Hint(stringResource(R.string.saved_search)) }, singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content), shape = RoundedCornerShape(28.dp),
        )
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FILTERS.forEach { (part, name) -> FilterChip(filter == part, { filter = part }, { Text(stringResource(name)) }) }
        }
        if (all != null) {
            val shown = (if (query.isBlank()) all else SavedSearch.find(query, all, LocalDate.now())).filter { filter?.of(it) != null || filter == null }
            if (shown.isEmpty()) Hint(stringResource(if (all.isEmpty()) R.string.saved_empty else R.string.saved_nothing))
            shown.take(200).forEach { item -> SavedPanel(item, viewModel, edit = { viewModel.editing.value = item.id }, delete = { deleting = item }) }
        }
    }
    all?.find { it.id == editing }?.let { item -> EditDialog(item, close = { viewModel.editing.value = null }) { viewModel.save(it) } }
    deleting?.let { item -> ConfirmDialog(stringResource(R.string.saved_delete_title), item.title, R.string.delete, onDismiss = { deleting = null }) { deleting = null; viewModel.delete(item) } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SavedPanel(item: SavedItem, viewModel: SavedViewModel, edit: () -> Unit, delete: () -> Unit) = Panel {
    val context = LocalContext.current
    var open by rememberSaveable(item.id) { mutableStateOf(false) }
    Text(item.title, style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content))
    Hint("${item.appName} · ${android.text.format.DateUtils.formatDateTime(context, item.savedAt, android.text.format.DateUtils.FORMAT_SHOW_DATE or android.text.format.DateUtils.FORMAT_SHOW_TIME or android.text.format.DateUtils.FORMAT_ABBREV_ALL)}")
    listOfNotNull(item.address, item.phone?.let { "\u2066$it\u2069" }, item.date, item.price).forEach { Text(it, style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content)) }
    item.link?.let { Text("\u2066$it\u2069", maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    if (open) {
        val picture by produceState<ImageBitmap?>(null, item.id) { value = viewModel.picture(item) }
        picture?.let { Image(it, stringResource(R.string.saved_picture), Modifier.fillMaxWidth().heightIn(max = 420.dp)) }
        if (item.text.isNotBlank()) Text(item.text, style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content))
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item.link?.let { Act(R.string.saved_open_link) { viewModel.open(it) } }
        item.address?.let { Act(R.string.saved_navigate) { viewModel.navigate(it) } }
        item.phone?.let { Act(R.string.saved_call) { viewModel.call(it) } }
        Act(R.string.saved_share) { viewModel.share(item) }
        if (item.text.isNotBlank() || item.picture != null) Act(if (open) R.string.saved_less else R.string.saved_more) { open = !open }
        Act(R.string.saved_edit, edit)
        Act(R.string.delete, delete)
    }
}

@Composable
private fun Act(@StringRes text: Int, onClick: () -> Unit) = OutlinedButton(onClick, Modifier.heightIn(min = 48.dp)) { Text(stringResource(text)) }

@Composable
private fun EditDialog(item: SavedItem, close: () -> Unit, save: (SavedItem) -> Unit) {
    var title by remember(item.id) { mutableStateOf(item.title) }
    var address by remember(item.id) { mutableStateOf(item.address.orEmpty()) }
    var phone by remember(item.id) { mutableStateOf(item.phone.orEmpty()) }
    var date by remember(item.id) { mutableStateOf(item.date.orEmpty()) }
    var price by remember(item.id) { mutableStateOf(item.price.orEmpty()) }
    var link by remember(item.id) { mutableStateOf(item.link.orEmpty()) }
    val secret = listOf(title, address, phone, date, price, link).any(MemoryRepository::looksSecret)
    AlertDialog(
        onDismissRequest = close, title = { Text(stringResource(R.string.saved_edit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(R.string.saved_name, title) { title = it }
                Field(R.string.saved_address, address) { address = it }
                Field(R.string.saved_phone, phone) { phone = it }
                Field(R.string.saved_date, date) { date = it }
                Field(R.string.saved_price, price) { price = it }
                Field(R.string.saved_link, link) { link = it }
                if (secret) Text(stringResource(R.string.memory_secret), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton({
                fun text(value: String) = value.trim().ifEmpty { null }
                save(item.copy(title = title.trim(), address = text(address), phone = text(phone), date = text(date), price = text(price), link = text(link)?.let { if (it.contains("://")) it else "https://$it" }))
                close()
            }, enabled = title.isNotBlank() && !secret) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(close) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun Field(@StringRes label: Int, value: String, change: (String) -> Unit) =
    OutlinedTextField(value, change, Modifier.fillMaxWidth(), label = { Text(stringResource(label)) }, singleLine = true, textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content))
