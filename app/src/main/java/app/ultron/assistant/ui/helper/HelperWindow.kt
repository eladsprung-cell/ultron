package app.ultron.assistant.ui.helper

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultron.assistant.UltronActivity
import app.ultron.assistant.R
import app.ultron.assistant.core.helper.HelperMemory
import app.ultron.assistant.core.helper.HelperPanel
import app.ultron.assistant.core.helper.Offer
import app.ultron.assistant.core.helper.OfferKind
import app.ultron.assistant.core.helper.ScreenHelper
import app.ultron.assistant.core.phone.ScreenControl
import app.ultron.assistant.core.phone.UltronAccessibilityService
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.ui.lists.screenLanguage
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.schedule.inAppLanguage
import app.ultron.assistant.di.MainScope
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Overlay
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The bubble at the edge, and what came of a tap on it. */
@Singleton
class HelperWindow @Inject constructor(
    private val helper: ScreenHelper, private val screen: ScreenControl, private val settings: SettingsStore,
    private val memory: HelperMemory, private val sign: HelperSign, @param:MainScope private val scope: CoroutineScope,
) {
    private var job: Job? = null
    private var bubble: Overlay? = null
    private var panel: Overlay? = null

    fun attach(service: UltronAccessibilityService) {
        val type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        job = scope.launch {
            launch {
                combine(settings.settings.map { it.helperOn }.distinctUntilChanged(), memory.pausedUntil) { on, until -> on to until }.collectLatest { (on, until) ->
                    sign.show(on, until)
                    val wait = until - System.currentTimeMillis()
                    watch(service, on && wait <= 0)
                    if (!on || wait > 0) helper.close()
                    if (on && wait > 0) { delay(wait); sign.show(true, 0); watch(service, true) }
                }
            }
            launch {
                screen.content.conflate().collect {
                    // Only until the screen stands still. The rest comes after the look, so a new message is seen at once.
                    delay(SETTLE_MILLIS)
                    if (settings.current().helperOn) withContext(Dispatchers.Default) { helper.look() }
                    delay(helper.pause())
                }
            }
            launch {
                helper.offer.collectLatest { offer ->
                    bubble?.close(); bubble = null
                    if (offer == null || !fits(service)) { if (offer != null) helper.close(); return@collectLatest }
                    val height = service.getSystemService(WindowManager::class.java).currentWindowMetrics.bounds.height()
                    bubble = Overlay(service, type, Gravity.TOP or Gravity.END) {
                        Bubble(offer, { scope.launch { helper.accept(offer) } }, { helper.saveNumber(offer) }, { helper.never(offer) }, helper::close)
                    }.also { it.move(height / 6) }
                    delay(SECONDS * 1_000L)
                    helper.ignored(offer)
                }
            }
            helper.panel.map { it != null }.distinctUntilChanged().collect { open ->
                panel?.close()
                panel = if (!open) null else Overlay(service, type, Gravity.TOP or Gravity.CENTER_HORIZONTAL) {
                    val now = helper.panel.collectAsStateWithLifecycle().value
                    if (now != null) ResultPanel(now, { reply -> scope.launch { helper.put(reply) } }, helper::close)
                }.also { it.move(48) }
            }
        }
    }

    fun detach() {
        job?.cancel()
        helper.close()
        bubble?.close(); bubble = null
        panel?.close(); panel = null
        sign.show(false, 0)
    }

    /** Sideways, an open keyboard leaves no room. */
    private fun fits(service: UltronAccessibilityService) =
        service.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT || service.windows.none { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }

    /** Android reports changes inside apps only while the helper needs them. */
    private fun watch(service: UltronAccessibilityService, on: Boolean) {
        val info: AccessibilityServiceInfo = service.serviceInfo ?: return
        val wanted = if (on) info.eventTypes or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED else info.eventTypes and AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED.inv()
        if (wanted == info.eventTypes) return
        info.eventTypes = wanted
        service.serviceInfo = info
    }

    private companion object { const val SECONDS = 15; const val SETTLE_MILLIS = 400L }
}

/** The notification that shows that the helper is on. */
@Singleton
class HelperSign @Inject constructor(@param:ApplicationContext private val context: Context) {
    fun show(on: Boolean, pausedUntil: Long) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (!on) return manager.cancel(ID)
        val words = context.inAppLanguage()
        val paused = pausedUntil > System.currentTimeMillis()
        manager.createNotificationChannel(NotificationChannel("helper", words.getString(R.string.helper_title), NotificationManager.IMPORTANCE_LOW))
        fun button(what: String) = PendingIntent.getBroadcast(context, what.hashCode(), Intent(context, HelperReceiver::class.java).setAction(what), PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(context, ID, Intent(context, UltronActivity::class.java).putExtra(UltronActivity.EXTRA_OPEN, "settings/helper").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        val text = if (paused) words.getString(R.string.helper_paused, Instant.ofEpochMilli(pausedUntil).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))) else words.getString(R.string.helper_on_now)
        manager.notify(
            ID,
            NotificationCompat.Builder(words, "helper").setSmallIcon(R.drawable.ic_check).setContentTitle(words.getString(R.string.helper_title)).setContentText(text)
                .setOngoing(true).setSilent(true).setShowWhen(false).setContentIntent(open).apply {
                    if (paused) addAction(0, words.getString(R.string.timer_resume), button(RESUME))
                    else addAction(0, words.getString(R.string.helper_hour), button(HOUR)).addAction(0, words.getString(R.string.helper_tomorrow), button(TOMORROW))
                }.build(),
        )
    }

    companion object {
        private const val ID = 41
        const val HOUR = "helper_hour"
        const val TOMORROW = "helper_tomorrow"
        const val RESUME = "helper_resume"
        fun tomorrow() = LocalDate.now().plusDays(1).atTime(6, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }
}

@AndroidEntryPoint
class HelperReceiver : BroadcastReceiver() {
    @Inject lateinit var memory: HelperMemory
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            HelperSign.HOUR -> memory.pause(System.currentTimeMillis() + 3_600_000)
            HelperSign.TOMORROW -> memory.pause(HelperSign.tomorrow())
            HelperSign.RESUME -> memory.pause(0)
        }
    }
}

@Composable
internal fun Bubble(offer: Offer, accept: () -> Unit, save: () -> Unit, never: () -> Unit, close: () -> Unit) = Surface(
    Modifier.padding(8.dp).width(288.dp), shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface, shadowElevation = 6.dp,
) {
    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val language = screenLanguage()
        Text(offer.kind.question.inLanguage(language), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
        val time = offer.time?.time?.format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT))
        Text(offer.value.let { if (offer.kind == OfferKind.CALL || offer.kind == OfferKind.TRACK) "\u2066$it\u2069" else "\u201C$it\u201D" }, maxLines = 4, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content))
        if (time != null) Hint(time)
        Button(accept, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(offer.kind.button.inLanguage(language)) }
        if (offer.kind == OfferKind.CALL) OutlinedButton(save, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.helper_save_number)) }
        TextButton(close, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.helper_no)) }
        TextButton(never, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.helper_never)) }
    }
}

@Composable
internal fun ResultPanel(panel: HelperPanel, put: (String) -> Unit, close: () -> Unit) = Surface(
    Modifier.padding(8.dp).width(344.dp), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface, shadowElevation = 6.dp,
) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (panel.working) Text(stringResource(R.string.helper_working))
        if (panel.text.isNotEmpty()) Text(panel.text, Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState()).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content))
        if (panel.replies.isNotEmpty()) Hint(stringResource(R.string.helper_not_sent))
        panel.replies.forEach { reply -> OutlinedButton({ put(reply) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(reply, style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content)) } }
        TextButton(close, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.helper_close)) }
    }
}
