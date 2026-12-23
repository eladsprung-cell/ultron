package app.ultron.assistant.ui.hub

import app.ultron.assistant.ui.components.ChoiceRow
import androidx.compose.foundation.selection.selectableGroup
import app.ultron.assistant.core.hub.TvWait
import app.ultron.assistant.core.hub.TvBrand
import app.ultron.assistant.core.hub.TvApp
import app.ultron.assistant.core.hub.Tv
import androidx.activity.compose.BackHandler
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultron.assistant.R
import app.ultron.assistant.actions.HomeActions
import app.ultron.assistant.core.hub.DeviceKind
import app.ultron.assistant.core.hub.Feature
import app.ultron.assistant.core.hub.HomeAssistant
import app.ultron.assistant.core.hub.HubDevice
import app.ultron.assistant.core.hub.HubScene
import app.ultron.assistant.core.hub.HubSource
import app.ultron.assistant.core.hub.Order
import app.ultron.assistant.core.hub.Outcome
import app.ultron.assistant.core.hub.SceneStep
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.ConfirmDialog
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.components.SectionTitle
import app.ultron.assistant.ui.components.SwitchRow
import app.ultron.assistant.ui.lists.screenLanguage
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

private val WIDE = Modifier.fillMaxWidth().heightIn(min = 52.dp)

@Composable
fun HubScreen(openDevice: (String) -> Unit, openConnect: () -> Unit, openScenes: () -> Unit, viewModel: HubViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val config by viewModel.config.collectAsStateWithLifecycle()
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val language = screenLanguage()
    var all by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { viewModel.refresh() }
    Page(R.string.tab_smart_hub) {
        if (config.demo) Panel { Text(stringResource(R.string.hub_demo_banner), color = MaterialTheme.colorScheme.primary) }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(openConnect, Modifier.weight(1f).heightIn(min = 52.dp)) { Text(stringResource(R.string.hub_add)) }
            OutlinedButton(openScenes, Modifier.weight(1f).heightIn(min = 52.dp)) { Text(stringResource(R.string.hub_scenes)) }
        }
        state.problems.forEach { (source, problem) -> Panel { Text("${source.label.inLanguage(language)}: ${problem.text.inLanguage(language)}", color = MaterialTheme.colorScheme.error) } }
        val shown = state.all.filter { all || !it.minor }
        if (shown.isEmpty() && !state.loading) Panel { Text(stringResource(R.string.hub_empty)) }
        val (loved, others) = shown.partition { it.key in config.favourites }
        val rooms = others.groupBy { it.room }.toSortedMap(nullsLast(naturalOrder()))
        if (loved.isNotEmpty()) Panel { SectionTitle(R.string.hub_favourites); loved.forEach { DeviceRow(it, ui, viewModel, openDevice) } }
        rooms.forEach { (room, devices) ->
            Panel {
                if (room == null) SectionTitle(R.string.hub_no_room) else Text(room, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
                devices.sortedWith(compareBy({ it.kind }, { viewModel.name(it) })).forEach { DeviceRow(it, ui, viewModel, openDevice) }
            }
        }
        if (state.loading) CircularProgressIndicator()
        if (state.time > 0) Hint(stringResource(R.string.hub_updated, DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(state.time))))
        if (state.all.isNotEmpty()) {
            OutlinedButton(viewModel::refresh, WIDE) { Text(stringResource(R.string.hub_refresh)) }
            SwitchRow(R.string.hub_show_all, null, all) { all = it }
        }
    }
}

@Composable
private fun DeviceRow(device: HubDevice, ui: HubUi, viewModel: HubViewModel, open: (String) -> Unit) {
    val language = screenLanguage()
    val name = viewModel.name(device)
    val problem = ui.problems[device.key]?.inLanguage(language)
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { open(device.key) }, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(name)
            Hint(problem ?: (listOf(device.status) + device.facts.take(1)).joinToString(" · ") { it.inLanguage(language) } + " · " + device.source.label.inLanguage(language))
        }
        when {
            device.key in ui.busy -> CircularProgressIndicator(Modifier.size(28.dp))
            // The switch shows only what the device itself reported. Without a report there is no switch to look at.
            Feature.POWER in device.features && device.on != null && !device.isSensitive(Order(Feature.POWER, "on")) ->
                Switch(device.on, { viewModel.run(device, Order(Feature.POWER, if (it) "on" else "off")) }, Modifier.semantics { contentDescription = name })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HubDeviceScreen(key: String, onBack: () -> Unit, viewModel: HubViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val config by viewModel.config.collectAsStateWithLifecycle()
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val language = screenLanguage()
    var asked by remember { mutableStateOf<Order?>(null) }
    val device = state.all.find { it.key == key }
    Page(R.string.tab_smart_hub, onBack) {
        if (device == null) return@Page Panel { Text(stringResource(R.string.hub_gone)) }
        val name = viewModel.name(device)
        fun run(feature: Feature, value: String) = Order(feature, value).let { if (device.isSensitive(it)) asked = it else viewModel.run(device, it) }
        asked?.let { order ->
            ConfirmDialog(name, stringResource(R.string.hub_confirm, name), R.string.yes, onConfirm = { asked = null; viewModel.run(device, order) }, onDismiss = { asked = null })
        }
        Panel {
            Text(name, style = MaterialTheme.typography.titleLarge)
            Text(device.status.inLanguage(language), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
            device.facts.forEach { Text(it.inLanguage(language)) }
            Hint("${device.kind.label.inLanguage(language)} · ${device.source.label.inLanguage(language)}")
            device.limit?.let { Text(it.inLanguage(language)) }
            if (device.key in ui.busy) CircularProgressIndicator()
            ui.problems[key]?.let { Text(it.inLanguage(language), color = MaterialTheme.colorScheme.error) }
            ui.outcome[key]?.let { Text(stringResource(if (it == Outcome.CONFIRMED) R.string.hub_confirmed else R.string.hub_sent)) }
        }
        if (device.features.isNotEmpty()) Panel {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                @Composable fun press(label: Int, feature: Feature, value: String) = OutlinedButton({ run(feature, value) }, Modifier.heightIn(min = 52.dp), enabled = key !in ui.busy) { Text(stringResource(label)) }
                device.features.sorted().forEach { feature ->
                    when (feature) {
                        Feature.POWER -> { press(R.string.hub_on, feature, "on"); press(R.string.hub_off, feature, "off") }
                        Feature.OPEN -> { press(R.string.hub_open, feature, "open"); press(R.string.hub_stop, feature, "stop"); press(R.string.hub_close, feature, "close") }
                        Feature.LOCK -> { press(R.string.hub_lock, feature, "lock"); press(R.string.hub_unlock, feature, "unlock") }
                        Feature.ARM -> { press(R.string.hub_arm, feature, "arm"); press(R.string.hub_disarm, feature, "disarm") }
                        Feature.PRESS -> press(R.string.hub_run, feature, "on")
                        Feature.STEP -> { press(R.string.hub_quieter, feature, "down"); press(R.string.hub_louder, feature, "up") }
                        Feature.MUTE -> if (device.values[Feature.MUTE] == "on") press(R.string.hub_unmute, feature, "off") else press(R.string.hub_mute, feature, "on")
                        Feature.CHANNEL -> { press(R.string.hub_channel_down, feature, "down"); press(R.string.hub_channel_up, feature, "up") }
                        Feature.APP -> TvApp.entries.forEach { app -> OutlinedButton({ run(feature, app.name) }, Modifier.heightIn(min = 52.dp), enabled = key !in ui.busy) { Text(app.names.first().replaceFirstChar(Char::titlecase)) } }
                        Feature.PLAY -> { press(R.string.hub_play, feature, "play"); press(R.string.hub_pause, feature, "pause"); press(R.string.hub_next, feature, "next") }
                        Feature.CLEAN -> { press(R.string.hub_clean, feature, "start"); press(R.string.hub_pause, feature, "pause"); press(R.string.hub_dock, feature, "dock") }
                        else -> Unit
                    }
                }
            }
            if (Feature.BRIGHTNESS in device.features) Level(R.string.hub_brightness, device.values[Feature.BRIGHTNESS], 1f..100f) { run(Feature.BRIGHTNESS, it) }
            if (Feature.POSITION in device.features) Level(R.string.hub_position, device.values[Feature.POSITION], 0f..100f) { run(Feature.POSITION, it) }
            if (Feature.VOLUME in device.features) Level(R.string.hub_volume, device.values[Feature.VOLUME], 0f..100f) { run(Feature.VOLUME, it) }
            if (Feature.TEMPERATURE in device.features) Level(R.string.hub_temperature, device.values[Feature.TEMPERATURE], if (device.kind == DeviceKind.BOILER) 30f..75f else 16f..30f) { run(Feature.TEMPERATURE, it) }
            if (Feature.COLOR in device.features) {
                SectionTitle(R.string.hub_color)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HomeActions.COLORS.forEach { (names, value) ->
                        val label = names.first { (it[0] in 'א'..'ת') == (language == app.ultron.assistant.core.speech.Language.HEBREW) }
                        Box(Modifier.size(48.dp).background(Color(android.graphics.Color.parseColor(value)), CircleShape).clickable { run(Feature.COLOR, value) }.semantics { contentDescription = label })
                    }
                }
            }
            if (device.options.isNotEmpty()) {
                val feature = if (Feature.MODE in device.features) Feature.MODE else Feature.OPTION
                SectionTitle(R.string.hub_choices)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    device.options.forEach { option -> FilterChip(device.values[feature] == option, { run(feature, option) }, { Text(HomeAssistant.word(option).inLanguage(language)) }) }
                }
            }
            if (Feature.PICTURE in device.features) {
                BigButton(R.string.hub_picture) { viewModel.picture(device) }
                val picture = remember(ui.picture) { ui.picture?.let { BitmapFactory.decodeByteArray(it, 0, it.size) } }
                picture?.let { Image(it.asImageBitmap(), name, Modifier.fillMaxWidth()) }
                if (ui.pictureFailed) Text(stringResource(R.string.hub_picture_failed), color = MaterialTheme.colorScheme.error)
            }
        }
        Panel {
            SwitchRow(R.string.hub_favourite, null, key in config.favourites) { on -> viewModel.change { it.copy(favourites = if (on) it.favourites + key else it.favourites - key) } }
            OutlinedTextField(
                config.nicknames[key].orEmpty(), { text -> viewModel.change { it.copy(nicknames = if (text.isBlank()) it.nicknames - key else it.nicknames + (key to text.take(40))) } },
                Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.hub_nickname)) }, singleLine = true,
            )
            Hint(stringResource(R.string.hub_nickname_note))
        }
    }
}

/** Sends the value only when the finger is lifted. */
@Composable
private fun Level(label: Int, value: String?, range: ClosedFloatingPointRange<Float>, send: (String) -> Unit) {
    var now by remember(value) { mutableFloatStateOf(value?.toFloatOrNull()?.coerceIn(range) ?: range.start) }
    val text = stringResource(label, if (value == null && now == range.start) "?" else now.roundToInt().toString())
    Text(text)
    Slider(now, { now = it }, Modifier.semantics { contentDescription = text }, valueRange = range, onValueChangeFinished = { send(now.roundToInt().toString()) })
}

/** The brands' own apps. The names are checked only by whether the app is installed. */
private val BRANDS = listOf(
    "Google Home" to "com.google.android.apps.chromecast.app", "SmartThings" to "com.samsung.android.oneconnect", "Tuya" to "com.tuya.smart", "Smart Life" to "com.tuya.smartlife",
    "Amazon Alexa" to "com.amazon.dee.app", "Philips Hue" to "com.philips.lighting.hue2", "Xiaomi Home" to "com.xiaomi.smarthome", "Sensibo" to "com.sensibo.app",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HubConnectScreen(onBack: () -> Unit, viewModel: HubViewModel = hiltViewModel()) {
    val config by viewModel.config.collectAsStateWithLifecycle()
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val language = screenLanguage()
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { if (viewModel.allowed()) viewModel.search() }
    Page(R.string.hub_add, onBack) {
        Panel {
            BigButton(if (ui.searching) R.string.hub_searching else R.string.hub_search, enabled = !ui.searching) {
                if (viewModel.allowed()) viewModel.search() else ask.launch(AppPermission.LOCAL_NETWORK.runtime.toTypedArray())
            }
            if (!viewModel.allowed()) Hint(stringResource(AppPermission.LOCAL_NETWORK.reason))
            ui.found?.let { found ->
                if (found.isEmpty()) Text(stringResource(R.string.hub_found_none))
                found.forEach { one -> OutlinedButton({ if (one.source == HubSource.TV) one.address.split('|').let { (brand, host) -> viewModel.connectTv(TvBrand.valueOf(brand), host, one.name) } else viewModel.connect(one.source, one.address) }, WIDE) { Text("${one.source.label.inLanguage(language)}: ${one.name}") } }
            }
        }
        Panel {
            Text(stringResource(R.string.hub_ha), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
            Hint(stringResource(R.string.hub_ha_note))
            Connect(HubSource.HOME_ASSISTANT, config.homeAssistant, ui, viewModel)
            if (ui.connecting == HubSource.HOME_ASSISTANT) Text(stringResource(R.string.hub_ha_wait))
        }
        Panel { Tvs(config.tvs, ui, viewModel) }
        Panel { SwitchRow(R.string.hub_switcher, R.string.hub_switcher_note, config.switcher) { viewModel.switch(HubSource.SWITCHER, it) } }
        listOf(HubSource.SHELLY to R.string.hub_shelly_note, HubSource.WLED to R.string.hub_wled_note).forEach { (source, note) ->
            Panel {
                Text(source.label.inLanguage(language), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
                Hint(stringResource(note))
                config.local.filter { it.source == source }.forEach { Text("${stringResource(R.string.hub_connected)}: ${it.address.substringAfter("://")}") }
                Connect(source, null, ui, viewModel)
                if (config.local.any { it.source == source }) TextButton({ viewModel.disconnect(source) }) { Text(stringResource(R.string.hub_disconnect)) }
            }
        }
        Panel {
            SectionTitle(R.string.hub_other)
            Text(stringResource(R.string.hub_other_note))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { BRANDS.forEach { (name, app) -> OutlinedButton({ viewModel.openApp(app) }) { Text(name) } } }
            if (ui.missingApp) Text(stringResource(R.string.hub_other_missing), color = MaterialTheme.colorScheme.error)
        }
        Panel { SwitchRow(R.string.hub_demo, R.string.hub_demo_note, config.demo) { viewModel.switch(HubSource.DEMO, it) } }
    }
}

/** A TV is connected once: with a yes on its own remote, or with the code it shows. */
@Composable
private fun Tvs(tvs: List<Tv>, ui: HubUi, viewModel: HubViewModel) {
    val language = screenLanguage()
    Text(stringResource(R.string.hub_tv), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
    Hint(stringResource(R.string.hub_tv_note))
    tvs.forEach { tv ->
        Text("${stringResource(R.string.hub_connected)}: ${tv.name} (${tv.host})")
        TextButton({ viewModel.forget(tv) }) { Text(stringResource(R.string.hub_disconnect)) }
    }
    when (ui.tvWait) {
        TvWait.YES_ON_TV -> Text(stringResource(R.string.hub_tv_yes))
        TvWait.CODE -> {
            var code by remember { mutableStateOf("") }
            OutlinedTextField(code, { code = it.take(6) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.hub_tv_code)) }, singleLine = true)
            BigButton(R.string.hub_connect, enabled = code.length == 6) { viewModel.typed(code) }
        }
        null -> {
            var brand by rememberSaveable { mutableStateOf(TvBrand.SAMSUNG) }
            var host by rememberSaveable { mutableStateOf("") }
            Column(Modifier.selectableGroup()) { TvBrand.entries.forEach { one -> ChoiceRow(one.label.inLanguage(language), brand == one) { brand = one } } }
            OutlinedTextField(host, { host = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.hub_address)) }, singleLine = true)
            OutlinedButton({ viewModel.connectTv(brand, host) }, WIDE, enabled = host.isNotBlank() && ui.connecting == null) { Text(stringResource(R.string.hub_connect)) }
        }
    }
    ui.connectProblem?.takeIf { it.first == HubSource.TV }?.second?.let { Text(it.inLanguage(language), color = MaterialTheme.colorScheme.error) }
}

@Composable
private fun Connect(source: HubSource, connected: String?, ui: HubUi, viewModel: HubViewModel) {
    val language = screenLanguage()
    if (connected != null) {
        Text("${stringResource(R.string.hub_connected)}: ${connected.substringAfter("://")}")
        OutlinedButton({ viewModel.disconnect(source) }, WIDE) { Text(stringResource(R.string.hub_disconnect)) }
        return
    }
    var address by rememberSaveable(source) { mutableStateOf("") }
    OutlinedTextField(address, { address = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.hub_address)) }, singleLine = true)
    OutlinedButton({ viewModel.connect(source, address) }, WIDE, enabled = address.isNotBlank() && ui.connecting != source) { Text(stringResource(R.string.hub_connect)) }
    ui.connectProblem?.takeIf { it.first == source }?.let { Text(it.second?.inLanguage(language) ?: stringResource(R.string.hub_bad), color = MaterialTheme.colorScheme.error) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HubScenesScreen(onBack: () -> Unit, viewModel: HubViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val config by viewModel.config.collectAsStateWithLifecycle()
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<HubScene?>(null) }
    val usable = state.all.filter { device -> !device.minor && choices(device).isNotEmpty() }
    editing?.let { scene ->
        return SceneEditor(scene, usable, viewModel, onDone = { new ->
            if (new != null) viewModel.change { now -> now.copy(scenes = now.scenes.filter { it.name != scene.name && it.name != new.name } + new) }
            editing = null
        })
    }
    val movie = stringResource(R.string.hub_scene_movie)
    val night = stringResource(R.string.hub_scene_night)
    Page(R.string.hub_scenes, onBack) {
        Panel { Text(stringResource(R.string.hub_scene_how)) }
        ui.scene?.let { report ->
            Panel {
                Text(
                    if (report.failed.isEmpty()) stringResource(R.string.hub_scene_ok) else stringResource(R.string.hub_scene_result, report.done.size, report.failed.joinToString(", ") { it.first }),
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
        config.scenes.forEach { scene ->
            Panel {
                Text(scene.name, style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({ viewModel.runScene(scene) }) { Text(stringResource(R.string.hub_run)) }
                    TextButton({ editing = scene }) { Text(stringResource(R.string.edit)) }
                    TextButton({ viewModel.change { it.copy(scenes = it.scenes - scene) } }) { Text(stringResource(R.string.delete)) }
                }
            }
        }
        // Ready suggestions. They are only saved after the user looked at them.
        if (config.scenes.none { it.name == movie }) OutlinedButton({
            editing = HubScene(movie, usable.mapNotNull { one -> when (one.kind) { DeviceKind.TV -> SceneStep(one.key, Order(Feature.POWER, "on")).takeIf { Feature.POWER in one.features }; DeviceKind.LIGHT -> SceneStep(one.key, Order(Feature.POWER, "off")); else -> null } })
        }, WIDE) { Text(movie) }
        if (config.scenes.none { it.name == night }) OutlinedButton({
            editing = HubScene(night, usable.filter { it.kind in setOf(DeviceKind.LIGHT, DeviceKind.TV) && Feature.POWER in it.features }.map { SceneStep(it.key, Order(Feature.POWER, "off")) })
        }, WIDE) { Text(night) }
        BigButton(R.string.hub_scene_new) { editing = HubScene("", emptyList()) }
    }
}

/** What a scene may do with a device, without anything that opens the house. */
private fun choices(device: HubDevice): List<Pair<Int, Order>> = buildList {
    if (Feature.POWER in device.features) { add(R.string.hub_on to Order(Feature.POWER, "on")); add(R.string.hub_off to Order(Feature.POWER, "off")) }
    if (Feature.OPEN in device.features) { add(R.string.hub_open to Order(Feature.OPEN, "open")); add(R.string.hub_close to Order(Feature.OPEN, "close")) }
    if (Feature.LOCK in device.features) add(R.string.hub_lock to Order(Feature.LOCK, "lock"))
    if (Feature.ARM in device.features) add(R.string.hub_arm to Order(Feature.ARM, "arm"))
    if (Feature.PRESS in device.features) add(R.string.hub_run to Order(Feature.PRESS, "on"))
    if (Feature.CLEAN in device.features) add(R.string.hub_clean to Order(Feature.CLEAN, "start"))
}.filterNot { device.isSensitive(it.second) }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SceneEditor(scene: HubScene, devices: List<HubDevice>, viewModel: HubViewModel, onDone: (HubScene?) -> Unit) = Page(R.string.hub_scenes, { onDone(null) }) {
    BackHandler { onDone(null) }
    var name by rememberSaveable { mutableStateOf(scene.name) }
    var steps by remember { mutableStateOf(scene.steps.associate { it.device to it.order }) }
    OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.hub_scene_name)) }, singleLine = true)
    devices.forEach { device ->
        Column(Modifier.padding(vertical = 4.dp)) {
            Text(viewModel.name(device) + (device.room?.let { " · $it" } ?: ""))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(device.key !in steps, { steps = steps - device.key }, { Text(stringResource(R.string.hub_scene_skip)) })
                choices(device).forEach { (label, order) -> FilterChip(steps[device.key] == order, { steps = steps + (device.key to order) }, { Text(stringResource(label)) }) }
            }
        }
    }
    BigButton(R.string.save, enabled = name.isNotBlank() && steps.isNotEmpty()) { onDone(HubScene(name.trim(), steps.map { SceneStep(it.key, it.value) })) }
}
