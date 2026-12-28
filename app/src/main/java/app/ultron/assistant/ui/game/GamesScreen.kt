package app.ultron.assistant.ui.game

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.ultron.assistant.R
import app.ultron.assistant.core.action.ActionRegistry
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.chat.ChatEngine
import app.ultron.assistant.core.game.GameHost
import app.ultron.assistant.core.game.GameKind
import app.ultron.assistant.core.game.Level
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.settings.UltronSettings
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.components.SectionTitle
import app.ultron.assistant.ui.components.SwitchRow
import app.ultron.assistant.ui.lists.screenLanguage
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class GamesViewModel @Inject constructor(private val registry: ActionRegistry, private val host: GameHost, private val chat: ChatEngine, private val settings: SettingsStore) : ViewModel() {
    val game = host.state
    val saved = settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UltronSettings())
    /** What a game said last, also after it ended. */
    val said = MutableStateFlow<LocalizedText?>(null)
    val busy = MutableStateFlow(false)
    val kids get() = registry.kids

    fun start(kind: GameKind, level: Level, players: String) = viewModelScope.launch {
        busy.value = true
        said.value = when (val result = registry.run("game_start", mapOf("game" to kind.name.lowercase(), "level" to level.name.lowercase(), "players" to players), byUser = true)) {
            is ActionResult.Done -> result.message
            is ActionResult.Failed -> result.reason
            is ActionResult.NotUnderstood -> result.reason
            else -> null
        }
        busy.value = false
    }
    /** A game that was forgotten for a long time is over. */
    fun answer(text: String) { said.value = host.hear(text, kids = registry.kids) ?: if (host.active) host.state.value?.last else null }
    fun speak() = chat.listen()
    fun change(edit: (UltronSettings) -> UltronSettings) = viewModelScope.launch { settings.update(edit) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GamesScreen(onBack: () -> Unit, viewModel: GamesViewModel = hiltViewModel()) {
    val game by viewModel.game.collectAsStateWithLifecycle()
    val said by viewModel.said.collectAsStateWithLifecycle()
    val saved by viewModel.saved.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val language = screenLanguage()
    var players by rememberSaveable { mutableStateOf("") }
    var level by rememberSaveable { mutableStateOf(Level.FAMILY) }
    var text by rememberSaveable { mutableStateOf("") }

    Page(R.string.games_title, onBack) {
        val now = game
        val words = now?.last ?: said
        if (now != null || words != null || busy) Panel {
            if (now != null) SectionTitle(when (now.kind) { GameKind.TRIVIA -> R.string.game_trivia; GameKind.MATH -> R.string.game_math; GameKind.CAPITALS -> R.string.game_capitals; GameKind.ENGLISH -> R.string.game_english; GameKind.OPPOSITES -> R.string.game_opposites; GameKind.SERIES -> R.string.game_series; GameKind.CONTINENTS -> R.string.game_continents; GameKind.NUMBER -> R.string.game_number; GameKind.MY_NUMBER -> R.string.game_my_number; GameKind.CODE -> R.string.game_code; GameKind.TIC -> R.string.game_tic; GameKind.PEOPLE -> R.string.game_people; GameKind.WORD -> R.string.game_word; GameKind.TRUTH_OR_DARE -> R.string.game_dare; else -> R.string.game_twenty })
            Text(if (busy) stringResource(R.string.game_busy) else words?.inLanguage(language).orEmpty(), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleMedium)
            if (now != null) {
                if (now.kind.quiz) Hint(now.players.joinToString(" · ") { "${it.name.ifEmpty { "★" }} ${it.score}" })
                if (now.kind == GameKind.TRUTH_OR_DARE) {
                    BigButton(R.string.game_truth) { viewModel.answer("truth") }
                    BigButton(R.string.game_dare_one) { viewModel.answer("dare") }
                    BigButton(R.string.game_next) { viewModel.answer("next") }
                } else if (now.kind == GameKind.YOU_THINK) {
                    BigButton(R.string.game_yes) { viewModel.answer("yes") }
                    BigButton(R.string.game_no) { viewModel.answer("no") }
                    BigButton(R.string.game_unsure) { viewModel.answer("not sure") }
                } else if (now.kind == GameKind.MY_NUMBER) {
                    BigButton(R.string.game_higher) { viewModel.answer("higher") }
                    BigButton(R.string.game_lower) { viewModel.answer("lower") }
                    BigButton(R.string.game_correct) { viewModel.answer("correct") }
                } else if (now.board != null) {
                    // The numbers go the same way in both languages, because they are also said aloud.
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        now.board.chunked(3).forEachIndexed { row, squares ->
                            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                                squares.forEachIndexed { column, one ->
                                    val number = row * 3 + column + 1
                                    val label = stringResource(R.string.game_square, number, if (one == ' ') stringResource(R.string.game_square_free) else if (one == 'X') "X" else "O")
                                    OutlinedButton({ viewModel.answer("$number") }, Modifier.weight(1f).heightIn(min = 72.dp).semantics { contentDescription = label }, enabled = one == ' ') {
                                        Text(if (one == ' ') "$number" else if (one == 'X') "✕" else "◯", style = if (one == ' ') MaterialTheme.typography.bodyMedium else MaterialTheme.typography.headlineMedium, color = when (one) { 'X' -> MaterialTheme.colorScheme.onSurface; 'O' -> MaterialTheme.colorScheme.primary; else -> MaterialTheme.colorScheme.onSurfaceVariant })
                                    }
                                }
                            }
                        }
                    }
                    BigButton(R.string.game_give_up) { viewModel.answer("I give up") }
                } else {
                    OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(if (now.kind.quiz) R.string.game_answer else if (now.kind == GameKind.NUMBER || now.kind == GameKind.CODE || now.kind == GameKind.WORD) R.string.game_guess else R.string.game_question)) }, singleLine = true)
                    BigButton(R.string.game_send, enabled = text.isNotBlank()) { viewModel.answer(text); text = "" }
                    BigButton(if (now.kind.quiz) R.string.game_skip else R.string.game_give_up) { viewModel.answer(if (now.kind.quiz) "skip" else "I give up"); text = "" }
                }
                BigButton(R.string.game_speak) { viewModel.speak() }
                BigButton(R.string.game_end) { viewModel.answer("end the game") }
            }
        }
        if (game == null) Panel {
            Text(stringResource(R.string.games_what))
            if (!saved.games) Hint(stringResource(R.string.games_off))
            val ready = saved.games && !busy
            OutlinedTextField(players, { players = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.games_players)) }, singleLine = true)
            Hint(stringResource(R.string.games_players_note))
            BigButton(R.string.game_trivia, enabled = ready) { viewModel.start(GameKind.TRIVIA, Level.FAMILY, players) }
            BigButton(R.string.game_math, enabled = ready) { viewModel.start(GameKind.MATH, Level.FAMILY, players) }
            BigButton(R.string.game_capitals, enabled = ready) { viewModel.start(GameKind.CAPITALS, Level.FAMILY, players) }
            BigButton(R.string.game_english, enabled = ready) { viewModel.start(GameKind.ENGLISH, Level.FAMILY, players) }
            BigButton(R.string.game_opposites, enabled = ready) { viewModel.start(GameKind.OPPOSITES, Level.FAMILY, players) }
            BigButton(R.string.game_series, enabled = ready) { viewModel.start(GameKind.SERIES, Level.FAMILY, players) }
            BigButton(R.string.game_continents, enabled = ready) { viewModel.start(GameKind.CONTINENTS, Level.FAMILY, players) }
            BigButton(R.string.game_number, enabled = ready) { viewModel.start(GameKind.NUMBER, Level.FAMILY, players) }
            BigButton(R.string.game_my_number, enabled = ready) { viewModel.start(GameKind.MY_NUMBER, Level.FAMILY, players) }
            BigButton(R.string.game_code, enabled = ready) { viewModel.start(GameKind.CODE, Level.FAMILY, players) }
            BigButton(R.string.game_tic, enabled = ready) { viewModel.start(GameKind.TIC, Level.FAMILY, players) }
            BigButton(R.string.game_people, enabled = ready) { viewModel.start(GameKind.PEOPLE, Level.FAMILY, players) }
            BigButton(R.string.game_word, enabled = ready) { viewModel.start(GameKind.WORD, Level.FAMILY, players) }
            BigButton(R.string.game_i_think, enabled = ready) { viewModel.start(GameKind.I_THINK, Level.FAMILY, players) }
            BigButton(R.string.game_you_think, enabled = ready) { viewModel.start(GameKind.YOU_THINK, Level.FAMILY, players) }
            SectionTitle(R.string.game_dare)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (if (viewModel.kids) listOf(Level.FAMILY) else Level.entries).forEach { one -> FilterChip(level == one, { level = one }, { Text(one.title.inLanguage(language)) }, Modifier.heightIn(min = 48.dp)) }
            }
            BigButton(R.string.game_dare_start, enabled = ready) { viewModel.start(GameKind.TRUTH_OR_DARE, if (viewModel.kids) Level.FAMILY else level, players) }
        }
        if (!viewModel.kids) Panel { SwitchRow(R.string.game_ai, R.string.game_ai_note, saved.gameAi) { on -> viewModel.change { it.copy(gameAi = on) } } }
    }
}
