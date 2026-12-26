package app.ultron.watch

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButton
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import app.ultron.watchlink.Phase
import app.ultron.watchlink.ToWatch

/** Everything the user can do on the watch. */
class Buttons(val talk: () -> Unit, val type: () -> Unit, val language: () -> Unit, val answer: (Int?) -> Unit, val stop: () -> Unit)

@Composable
fun WatchTheme(content: @Composable () -> Unit) = MaterialTheme(
    ColorScheme(
        primary = Color(0xFFA81E22), primaryDim = DeepRed, primaryContainer = DeepRed, onPrimary = Color.White, onPrimaryContainer = Color.White,
        surfaceContainer = Color(0xFF241A1D), onSurface = Color(0xFFF3F1F1), onSurfaceVariant = Silver, background = Color.Black, onBackground = Color(0xFFF3F1F1),
    ),
    content = content,
)

@Composable
fun WatchScreen(screen: Screen, speaking: Boolean, noVoice: Boolean, buttons: Buttons) = AppScaffold {
    if (screen == Screen.Idle) Idle(buttons) else Talk(screen, speaking, noVoice, buttons)
}

@Composable
private fun Idle(buttons: Buttons) = ScreenScaffold {
    Column(Modifier.fillMaxSize().padding(top = 22.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        TalkCore(CoreMood.IDLE, stringResource(R.string.speak_now), Modifier.size(100.dp), buttons.talk)
        Text(stringResource(R.string.talk), Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(buttons.type, Modifier.size(48.dp)) { Icon(painterResource(R.drawable.ic_keyboard), stringResource(R.string.type), tint = Silver) }
            val label = stringResource(R.string.other_language_label)
            Box(Modifier.height(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = buttons.language).semantics { contentDescription = label }.padding(horizontal = 10.dp), Alignment.Center) {
                Text(stringResource(R.string.other_language), style = MaterialTheme.typography.labelMedium, color = Silver)
            }
        }
    }
}

@Composable
private fun TalkCore(mood: CoreMood, label: String, modifier: Modifier, onClick: () -> Unit) =
    Core(mood, modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label })

@Composable
private fun Talk(screen: Screen, speaking: Boolean, noVoice: Boolean, buttons: Buttons) {
    val phone = (screen as? Screen.From)?.phone
    val busy = screen == Screen.Finding || phone?.phase == Phase.THINKING
    val mood = when {
        busy -> CoreMood.THINKING
        speaking -> CoreMood.SPEAKING
        phone == null || phone.phase == Phase.OFF || phone.phase == Phase.KIDS -> CoreMood.PROBLEM
        else -> CoreMood.IDLE
    }
    // A question needs the room for its buttons.
    val coreSize = if (phone?.phase == Phase.ASKING && !phone.hidden) 44.dp else 64.dp
    val list = rememberTransformingLazyColumnState()
    LaunchedEffect(phone?.phase, phone?.question) { list.scrollToItem(0) }
    ScreenScaffold(list) { space ->
        TransformingLazyColumn(Modifier.fillMaxSize(), list, contentPadding = space, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                if (busy || speaking) TalkCore(mood, stringResource(R.string.stop), Modifier.size(coreSize), buttons.stop)
                else TalkCore(mood, stringResource(R.string.speak_now), Modifier.size(coreSize), buttons.talk)
            }
            item { Text(words(screen), Modifier.fillMaxWidth().padding(horizontal = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge) }
            val more = when {
                phone?.hidden == true -> R.string.why_phone
                phone?.phase == Phase.THINKING && phone.phoneLocked -> R.string.unlock_phone
                noVoice && phone?.phase == Phase.DONE -> R.string.no_voice
                else -> null
            }
            if (more != null) item { Text(stringResource(more), Modifier.fillMaxWidth().padding(horizontal = 16.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall, color = Silver) }
            if (phone?.phase == Phase.ASKING && !phone.hidden) {
                if (phone.options.isEmpty()) item { Button({ buttons.answer(0) }, Modifier.fillMaxWidth()) { Choice(stringResource(R.string.yes)) } }
                phone.options.forEachIndexed { i, option -> item { Button({ buttons.answer(i) }, Modifier.fillMaxWidth()) { Choice(option) } } }
                item { FilledTonalButton({ buttons.answer(null) }, Modifier.fillMaxWidth()) { Choice(stringResource(R.string.no)) } }
            } else if (busy || speaking) {
                item { CompactButton(buttons.stop) { Text(stringResource(R.string.stop)) } }
            } else if (screen == Screen.NoSpeech) {
                item { CompactButton(buttons.type) { Text(stringResource(R.string.type_short)) } }
            } else {
                item { CompactButton(buttons.talk) { Text(stringResource(R.string.talk_short)) } }
            }
        }
    }
}

@Composable
private fun Choice(text: String) = Text(text, Modifier.fillMaxWidth(), textAlign = TextAlign.Center)

@Composable
private fun words(screen: Screen): String = when (screen) {
    Screen.Idle -> ""
    Screen.Finding -> stringResource(R.string.finding)
    Screen.NoPhone -> stringResource(R.string.no_phone)
    Screen.TooLate -> stringResource(R.string.too_late)
    Screen.NoSpeech -> stringResource(R.string.no_speech)
    is Screen.From -> fromPhone(screen.phone)
}

@Composable
private fun fromPhone(phone: ToWatch): String = when (phone.phase) {
    Phase.OFF -> stringResource(R.string.turn_on)
    Phase.KIDS -> stringResource(R.string.kids)
    Phase.READY -> ""
    Phase.THINKING -> phone.text.ifBlank { stringResource(R.string.thinking) }
    Phase.ASKING -> if (phone.hidden) stringResource(R.string.answer_on_phone) else phone.text
    Phase.DONE -> if (phone.hidden) stringResource(R.string.see_on_phone) else phone.text.ifBlank { stringResource(R.string.stopped) }
}
