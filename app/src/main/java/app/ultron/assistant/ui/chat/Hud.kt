package app.ultron.assistant.ui.chat

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import android.provider.CalendarContract
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.ultron.assistant.R
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.calendar.CalendarBox
import app.ultron.assistant.core.calendar.CalendarEvent
import app.ultron.assistant.core.data.ChatDao
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.phone.launch
import app.ultron.assistant.core.profile.CurrentProfile
import app.ultron.assistant.core.schedule.Kind
import app.ultron.assistant.core.schedule.Scheduled
import app.ultron.assistant.core.schedule.Scheduler
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.ui.core.RingTimer
import app.ultron.assistant.ui.lists.screenLanguage
import app.ultron.assistant.ui.standby.StandbyDesk
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow

data class HudFacts(val weather: String? = null, val reminder: String? = null, val event: CalendarEvent? = null, val calendar: Boolean = false, val battery: Int = 0, val charging: Boolean = false, val last: String? = null)

/** What the dashboard shows. Everything is read on the phone, and only the weather comes from the internet. */
class HudDesk @Inject constructor(
    @param:ApplicationContext private val context: Context, private val desk: StandbyDesk, private val calendar: CalendarBox, private val device: DeviceState, private val chats: ChatDao, private val profile: CurrentProfile, private val scheduler: Scheduler,
) {
    val items: Flow<List<Scheduled>> get() = scheduler.items

    suspend fun look(language: Language): HudFacts {
        val facts = desk.look(language)
        val now = scheduler.localNow()
        val may = device.isGranted(AppPermission.CALENDAR)
        val event = if (may) calendar.between(now, now.plusDays(7)).filter { !it.allDay && it.start > now }.minByOrNull { it.start } else null
        val battery = context.getSystemService(BatteryManager::class.java)
        return HudFacts(facts.weather, facts.reminder, event, may, battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY), battery.isCharging, chats.lastSaid(profile.id.value))
    }
}

/** A rectangle with two corners cut off. The cut sides follow the direction of the language. */
private class CutCorners(private val cut: Dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) = Outline.Generic(path(size, with(density) { cut.toPx() }, layoutDirection == LayoutDirection.Rtl))
    companion object {
        fun path(size: Size, cut: Float, mirrored: Boolean) = Path().apply {
            fun x(value: Float) = if (mirrored) size.width - value else value
            moveTo(x(cut), 0f); lineTo(x(size.width), 0f); lineTo(x(size.width), size.height - cut); lineTo(x(size.width - cut), size.height); lineTo(x(0f), size.height); lineTo(x(0f), cut); close()
        }
    }
}

/** The optional main screen: small panels around the core. It is made only of lines, so it stays light for the phone. */
@Composable
internal fun ColumnScope.Hud(desk: HudDesk, ask: (String) -> Unit, open: (String) -> Unit, core: @Composable () -> Unit) {
    val context = LocalContext.current
    val language = screenLanguage()
    val now by produceState(LocalDateTime.now()) { while (true) { value = LocalDateTime.now(); delay(60_000L - value.second * 1_000L) } }
    var visit by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { visit++; onPauseOrDispose { } }
    val facts by produceState(HudFacts(), now.minute, language, visit) { value = desk.look(language) }
    val items by desk.items.collectAsState(emptyList())
    val timers = items.filter { it.kind == Kind.TIMER }
    var tick by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(timers) { while (timers.any { it.pausedMillis == null }) { tick = System.currentTimeMillis(); delay(1_000) } }
    val none = stringResource(R.string.hud_none)

    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
        // With large text two panels do not fit next to each other.
        val narrow = LocalDensity.current.fontScale > 1.4f
        val pair: @Composable (@Composable (Modifier) -> Unit, @Composable (Modifier) -> Unit) -> Unit = { one, two ->
            if (narrow) { one(Modifier.fillMaxWidth()); two(Modifier.fillMaxWidth()) }
            else Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), Arrangement.spacedBy(10.dp)) { one(Modifier.weight(1f).fillMaxHeight()); two(Modifier.weight(1f).fillMaxHeight()) }
        }
        val weatherWords = stringResource(R.string.hud_ask_weather)
        pair(
            { Tile(it, R.string.hud_time, "%d:%02d".format(Locale.ROOT, now.hour, now.minute), now.format(DateTimeFormatter.ofPattern("EEEE d.M", language.locale)), big = true) { open("lists") } },
            { Tile(it, R.string.hud_battery, "${facts.battery}%", stringResource(if (facts.charging) R.string.hud_charging else R.string.hud_not_charging), big = true) { context.launch(Intent(Intent.ACTION_POWER_USAGE_SUMMARY)) } },
        )
        Tile(Modifier.fillMaxWidth(), R.string.hud_weather, facts.weather ?: none, null) { ask(weatherWords) }
        Frame(core)
        pair(
            { Tile(it, R.string.hud_event, facts.event?.title ?: if (facts.calendar) none else stringResource(R.string.hud_no_calendar), facts.event?.start?.format(DateTimeFormatter.ofPattern(if (facts.event?.start?.toLocalDate() == now.toLocalDate()) "H:mm" else "d.M H:mm", Locale.ROOT))) {
                val event = facts.event
                if (!facts.calendar) open("settings/permissions")
                else context.launch(Intent(Intent.ACTION_VIEW, if (event != null) ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, event.id) else CalendarContract.CONTENT_URI.buildUpon().appendPath("time").appendPath("${now.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()}").build()))
            } },
            { Tile(it, R.string.hud_reminder, facts.reminder ?: none, null) { open("lists") } },
        )
        if (timers.isNotEmpty()) Tile(Modifier.fillMaxWidth(), R.string.hud_timers, timers.take(3).joinToString("   ") { one -> listOf(one.label, RingTimer(one.label, one.at, one.seconds * 1_000, one.pausedMillis).clock(tick)).filter(String::isNotBlank).joinToString(" ") }, null) { open("lists") }
        Tile(Modifier.fillMaxWidth(), R.string.hud_last, facts.last ?: none, null) { open("chat/history") }
    }
}

/** Marks around the core, like a measuring instrument. */
@Composable
private fun Frame(core: @Composable () -> Unit) {
    val red = MaterialTheme.colorScheme.primary; val silver = MaterialTheme.colorScheme.outline
    Box(Modifier.fillMaxWidth().drawBehind {
        val middle = Offset(size.width / 2, size.height / 2)
        val reach = minOf(size.width, size.height) / 2
        for (i in 0 until 60) {
            val angle = Math.toRadians(i * 6.0); val long = i % 15 == 0
            val x = kotlin.math.cos(angle).toFloat(); val y = kotlin.math.sin(angle).toFloat(); val from = reach - (if (long) 10.dp else 5.dp).toPx()
            drawLine(if (long) red else silver.copy(alpha = .6f), middle + Offset(x * from, y * from), middle + Offset(x * reach, y * reach), (if (long) 2.dp else 1.dp).toPx())
        }
        val gap = reach + 8.dp.toPx()
        if (size.width / 2 > gap) { drawLine(silver.copy(alpha = .5f), Offset(0f, middle.y), Offset(middle.x - gap, middle.y), 1.dp.toPx()); drawLine(silver.copy(alpha = .5f), Offset(middle.x + gap, middle.y), Offset(size.width, middle.y), 1.dp.toPx()) }
    }.padding(16.dp), Alignment.Center) { core() }
}

@Composable
private fun Tile(modifier: Modifier, title: Int, value: String, more: String?, big: Boolean = false, onClick: () -> Unit) {
    val shape = remember { CutCorners(12.dp) }
    val line = MaterialTheme.colorScheme.primary; val soft = MaterialTheme.colorScheme.outline
    Column(
        modifier.heightIn(min = 64.dp).clip(shape).background(MaterialTheme.colorScheme.surfaceContainer).drawBehind {
            val mirrored = layoutDirection == LayoutDirection.Rtl
            drawPath(CutCorners.path(size, 12.dp.toPx(), mirrored), soft.copy(alpha = .7f), style = Stroke(1.dp.toPx()))
            val start = if (mirrored) size.width - 12.dp.toPx() else 12.dp.toPx()
            drawLine(line, Offset(start, 1.dp.toPx()), Offset(start + (if (mirrored) -1 else 1) * size.width * .3f, 1.dp.toPx()), 3.dp.toPx())
        }.clickable(role = Role.Button, onClick = onClick).semantics(mergeDescendants = true) { }.padding(horizontal = 14.dp, vertical = 10.dp),
        Arrangement.spacedBy(2.dp),
    ) {
        Text(stringResource(title), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
        Text(value, style = if (big) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        more?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}
