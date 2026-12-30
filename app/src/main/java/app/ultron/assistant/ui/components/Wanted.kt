package app.ultron.assistant.ui.components

import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** The setting that was chosen in the search. The page scrolls to it and lights it up for a moment. */
object Wanted {
    private var since = 0L
    private var name by mutableStateOf<Int?>(null)
    /** Forgotten after a few seconds, so that a page without this row does not leave it for the next page. */
    var setting: Int?
        get() = name?.takeIf { android.os.SystemClock.elapsedRealtime() - since < 6_000 }
        set(value) { since = android.os.SystemClock.elapsedRealtime(); name = value }
}

fun Modifier.wanted(@StringRes name: Int): Modifier = composed {
    val here = Wanted.setting == name
    val place = remember { BringIntoViewRequester() }
    val light by animateColorAsState(if (here) MaterialTheme.colorScheme.primaryContainer else Color.Transparent, label = "wanted")
    if (here) LaunchedEffect(Unit) {
        // After the page slid in, because only then its places are known.
        delay(450)
        place.bringIntoView()
        delay(2_200)
        if (Wanted.setting == name) Wanted.setting = null
    }
    bringIntoViewRequester(place).background(light, RoundedCornerShape(12.dp))
}
