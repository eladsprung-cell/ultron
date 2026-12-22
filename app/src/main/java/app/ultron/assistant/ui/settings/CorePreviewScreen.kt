package app.ultron.assistant.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.SectionTitle
import app.ultron.assistant.ui.components.Panel
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import app.ultron.assistant.core.Speed
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import android.os.BatteryManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.ultron.assistant.R
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.core.CoreState
import app.ultron.assistant.ui.core.UltronCore

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CorePreviewScreen(onBack: () -> Unit) {
    var state by rememberSaveable { mutableStateOf(CoreState.IDLE) }
    var still by remember { mutableStateOf(false) }
    Page(R.string.settings_core, onBack) {
        Hint(stringResource(R.string.core_preview_note))
        UltronCore(state, Modifier.align(Alignment.CenterHorizontally), size = 260.dp, moving = !still)
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        ) {
            CoreState.entries.forEach {
                FilterChip(
                    selected = it == state,
                    onClick = { state = it },
                    label = { Text(stringResource(it.label)) },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
        }
        CoreBattery { still = it }
    }
}

/** The phone's own meter, twice: with a still core and with a moving one. */
@Composable
private fun CoreBattery(still: (Boolean) -> Unit) = Panel {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf<String?>(null) }
    var running by remember { mutableStateOf(false) }
    SectionTitle(R.string.core_battery)
    Hint(stringResource(R.string.core_battery_note))
    val unplug = stringResource(R.string.core_battery_unplug)
    val none = stringResource(R.string.core_battery_none)
    val busy = stringResource(R.string.core_battery_running)
    val result = stringResource(R.string.core_battery_result)
    text?.let { Text(it) }
    if (!running) BigButton(R.string.core_battery_start) {
        scope.launch {
            val meter = context.getSystemService(BatteryManager::class.java)
            if (meter.isCharging) { text = unplug; return@launch }
            running = true
            text = busy
            try {
                suspend fun measure(moving: Boolean): Double? {
                    still(!moving)
                    delay(3_000)
                    val all = (1..20).mapNotNull { delay(1_000); meter.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW).takeIf { it != Int.MIN_VALUE && it != 0 }?.let { kotlin.math.abs(it.toDouble()) } }
                    return all.sorted().takeIf { it.size >= 10 }?.let { it[it.size / 2] }
                }
                val quiet = measure(false)
                val busyCore = measure(true)
                if (quiet == null || busyCore == null) text = none else { Speed.core(quiet, busyCore); text = String.format(result, Speed.core().orEmpty()) }
            } finally {
                still(false)
                running = false
            }
        }
    }
}
