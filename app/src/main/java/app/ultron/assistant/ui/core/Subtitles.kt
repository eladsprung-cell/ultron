package app.ultron.assistant.ui.core

import android.app.KeyguardManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultron.assistant.ui.theme.LocalLook
import kotlinx.coroutines.flow.StateFlow
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.times
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.speech.Spoken

/**
 * The words that are being said, a short line at a time. One piece of text, so that a sentence in two languages keeps its order. TalkBack skips it, because it
 * would read what is already being said.
 */
@Composable
fun Subtitles(spoken: Spoken, size: Float, modifier: Modifier = Modifier) {
    val all = spoken.text.split(' ', '\n').filter(String::isNotEmpty)
    if (all.isEmpty()) return
    val word = spoken.word.coerceIn(0, all.lastIndex)
    val line = word / WORDS
    val style = MaterialTheme.typography.titleLarge
    val direction = if (Language.dominant(spoken.text) == Language.HEBREW) TextDirection.Rtl else TextDirection.Ltr
    AnimatedContent(spoken.text to line, modifier.fillMaxWidth().clearAndSetSemantics { }, transitionSpec = { (fadeIn() + slideInVertically { it / 2 }) togetherWith (fadeOut() + slideOutVertically { -it / 2 }) }, label = "subtitles") { (text, shown) ->
        val words = if (text == spoken.text) all else text.split(' ', '\n').filter(String::isNotEmpty)
        val from = shown * WORDS
        val said = MaterialTheme.colorScheme.onBackground
        val now = MaterialTheme.colorScheme.primary
        val later = MaterialTheme.colorScheme.onSurfaceVariant
        Text(
            buildAnnotatedString {
                words.drop(from).take(WORDS).forEachIndexed { i, one ->
                    val at = if (text == spoken.text && shown == line) from + i - word else -1
                    withStyle(SpanStyle(color = if (at == 0) now else if (at < 0) said else later, fontWeight = if (at == 0) FontWeight.Bold else FontWeight.Normal)) { append(one) }
                    append(' ')
                }
            },
            Modifier.fillMaxWidth(), textAlign = TextAlign.Center, style = style.copy(fontSize = big(size, style.fontSize), lineHeight = big(size, style.lineHeight), textDirection = direction),
        )
    }
}

/** The subtitles of what Ultron says now, when they are on. A private answer is not shown on a locked phone. */
@Composable
fun Subtitles(words: StateFlow<Spoken?>, isPrivate: Boolean, modifier: Modifier = Modifier) {
    val size = LocalLook.current.subtitles ?: return
    val spoken by words.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val now = spoken ?: return
    if (isPrivate && context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true) return
    Subtitles(now, size, modifier)
}

private fun big(size: Float, unit: TextUnit) = size * unit
private const val WORDS = 7
