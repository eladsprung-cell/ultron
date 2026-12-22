package app.ultron.assistant.ui.saved

import android.content.Context
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.ultron.assistant.R
import app.ultron.assistant.actions.openUltron
import app.ultron.assistant.core.Navigator
import app.ultron.assistant.core.phone.UltronAccessibilityService
import app.ultron.assistant.core.saved.SavedItem
import app.ultron.assistant.core.saved.SavedItems
import app.ultron.assistant.di.MainScope
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Overlay
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** The small card that shows what was saved, above the app it came from. */
@Singleton
class SavedWindow @Inject constructor(private val saved: SavedItems, private val navigator: Navigator, @param:MainScope private val scope: CoroutineScope) {
    private var job: Job? = null
    private var card: Overlay? = null

    fun attach(service: UltronAccessibilityService) {
        job = scope.launch {
            saved.card.collectLatest { item ->
                close()
                if (item == null) return@collectLatest
                card = Overlay(service, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL) {
                    SavedCard(
                        item, ok = { saved.card.value = null }, undo = { scope.launch { saved.delete(item) } },
                        edit = { saved.card.value = null; saved.editing.value = item.id; saved.searched.value = ""; navigator.open("saved"); (service as Context).openUltron() },
                    )
                }.also { it.move(96) }
                delay(20_000)
                saved.card.value = null
            }
        }
    }

    fun detach() { job?.cancel(); close() }
    private fun close() { card?.close(); card = null }
}

@Composable
internal fun SavedCard(item: SavedItem, ok: () -> Unit, edit: () -> Unit, undo: () -> Unit) = Surface(
    Modifier.padding(8.dp).width(344.dp), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface, shadowElevation = 6.dp,
) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.saved_done), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
        Text(item.title, style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content), maxLines = 2, overflow = TextOverflow.Ellipsis)
        listOfNotNull(item.address, item.phone?.let { "\u2066$it\u2069" }, item.date, item.price, item.link?.let { "\u2066${it.removePrefix("https://").take(60)}\u2069" }).forEach { Hint(it) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(ok, Modifier.weight(1f).heightIn(min = 52.dp)) { Text(stringResource(R.string.saved_ok)) }
            OutlinedButton(edit, Modifier.weight(1f).heightIn(min = 52.dp)) { Text(stringResource(R.string.saved_edit)) }
            OutlinedButton(undo, Modifier.weight(1f).heightIn(min = 52.dp)) { Text(stringResource(R.string.saved_undo)) }
        }
    }
}
