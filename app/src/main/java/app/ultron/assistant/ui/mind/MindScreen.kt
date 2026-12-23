package app.ultron.assistant.ui.mind

import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Row
import app.ultron.assistant.core.mind.title
import app.ultron.assistant.core.mind.TraitKind
import app.ultron.assistant.core.mind.Trait
import app.ultron.assistant.core.mind.Character
import android.animation.ValueAnimator
import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import app.ultron.assistant.R
import app.ultron.assistant.core.chat.ChatEngine
import app.ultron.assistant.core.command.Phrases
import app.ultron.assistant.core.general.Abilities
import app.ultron.assistant.core.lists.Lists
import app.ultron.assistant.core.memory.MemoryRepository
import app.ultron.assistant.core.mind.Deed
import app.ultron.assistant.core.mind.Dot
import app.ultron.assistant.core.mind.DotKind
import app.ultron.assistant.core.mind.Habit
import app.ultron.assistant.core.mind.HabitState
import app.ultron.assistant.core.mind.Habits
import app.ultron.assistant.core.mind.Happening
import app.ultron.assistant.core.mind.Happenings
import app.ultron.assistant.core.mind.Pattern
import app.ultron.assistant.core.action.ActionRegistry
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.PendingAction
import app.ultron.assistant.core.speech.Language
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import app.ultron.assistant.core.mind.Mind
import app.ultron.assistant.core.mind.MindMap
import app.ultron.assistant.core.mind.Thinking
import app.ultron.assistant.core.mind.ThoughtKind
import app.ultron.assistant.core.profile.Profiles
import app.ultron.assistant.core.routine.PlaceBook
import app.ultron.assistant.core.routine.Routines
import app.ultron.assistant.core.saved.SavedItems
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.teach.TaughtTasks
import app.ultron.assistant.ui.components.ConfirmDialog
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.components.SectionTitle
import app.ultron.assistant.ui.core.CoreState
import app.ultron.assistant.ui.core.UltronCore
import app.ultron.assistant.ui.lists.screenLanguage
import app.ultron.assistant.ui.nav.SettingsRoute
import app.ultron.assistant.ui.theme.UltronColors
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.sin
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What Ultron keeps about someone, each with the screen where it can be changed or deleted. */
data class Known(@param:StringRes val title: Int, val examples: List<String>, val count: Int, val route: String)

@HiltViewModel
class MindViewModel @Inject constructor(
    private val mind: Mind, private val map: MindMap, private val profiles: Profiles, private val memories: MemoryRepository, private val saved: SavedItems, private val taught: TaughtTasks,
    private val phrases: Phrases, private val places: PlaceBook, private val routines: Routines, private val abilities: Abilities, private val settings: SettingsStore, engine: ChatEngine,
    private val countdowns: app.ultron.assistant.core.handy.Countdowns,
    private val notes: app.ultron.assistant.core.notes.Notes, private val relatives: app.ultron.assistant.core.names.Relatives,
    private val habits: Habits, private val happenings: Happenings, private val character: Character, private val writing: app.ultron.assistant.core.mind.WritingStyle, private val rules: app.ultron.assistant.core.routine.IfThens, private val registry: ActionRegistry, private val texts: app.ultron.assistant.core.chat.SpokenTexts,
    private val kept: app.ultron.assistant.core.brain.KeptAnswers? = null,
) : ViewModel() {
    val now = mind.now
    val deeds = mind.deeds.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val chat = engine.state
    val speaking = engine.speaking
    val known = MutableStateFlow<List<Known>>(emptyList())
    val dots = MutableStateFlow<List<Dot>?>(null)
    val kids get() = profiles.kids

    /** Read again every time the part is opened, because the lists change elsewhere. */
    fun look() = viewModelScope.launch {
        abilities.begin(); taught.begin()
        val person = profiles.state.value.now
        val now = settings.current()
        known.value = if (person.kind == app.ultron.assistant.core.profile.ProfileKind.KID) listOf(known(R.string.settings_memory, memories.allNow().map { it.text }, "")) else listOf(
            known(R.string.profiles, listOf(person.name).filter { it.isNotEmpty() }, SettingsRoute.PROFILES),
            known(R.string.settings_memory, memories.allNow().map { it.text }, SettingsRoute.MEMORY),
            known(R.string.notes_title, notes.allNow().map { it.text }, "notes"),
            known(R.string.who_title, relatives.all.first().map { "${if (screenHebrew()) it.key.hebrew else it.key.english} = ${it.value}" }, "relatives"),
            known(R.string.usual_title, app.ultron.assistant.core.names.UsualApps.read(now.usualApps).takeIf { now.usualAppOn }.orEmpty().mapNotNull { one -> one.app?.let { "${one.name} = ${if (screenHebrew()) it.hebrew else it.english}" } }, "usual_apps"),
            known(R.string.sleeplearn_title, app.ultron.assistant.core.handy.SleepTimes.read(now.sleepNights).takeIf { now.sleepLearn }.orEmpty().let(app.ultron.assistant.core.handy.SleepTimes::usual)?.let { listOf("${it.first}:00 - ${it.second}:00") }.orEmpty(), "sleep_times"),
            known(R.string.keptanswers_title, kept?.questions().orEmpty(), "settings/extras"),
            known(R.string.snippets_title, app.ultron.assistant.core.dictation.Snippets.read(now.snippets).takeIf { now.snippetsOn }.orEmpty().map { it.name }, "snippets"),
            known(R.string.diary_title, notes.pages().map { it.text.lineSequence().first() }, "diary"),
            known(R.string.levels_title, app.ultron.assistant.core.handy.Levels.read(now.levelScore).let { if (now.levels) listOf("${it.level} · ${it.points}") else emptyList() }, "levels"),
            known(R.string.practice_title, app.ultron.assistant.core.handy.Practices.read(now.practices).map { it.name }, "habits"),
            known(R.string.length_title, listOf(if (screenHebrew()) now.answerLength.hebrew else now.answerLength.english), SettingsRoute.VOICE),
            known(R.string.dates_title, app.ultron.assistant.core.handy.KeptDates.read(now.keptDates).takeIf { now.datesOn }.orEmpty().map { "${it.name} · " + app.ultron.assistant.core.handy.KeptDates.shown(it, java.time.LocalDate.now()).inLanguage(texts.screenLanguage) }, "dates"),
            known(R.string.callname_title, listOf(now.callName).filter { now.callNames && it.isNotEmpty() }, SettingsRoute.EXTRAS),
            known(R.string.count_title, countdowns.allNow().takeIf { now.countdownsOn }.orEmpty().map { "${it.name} · " + app.ultron.assistant.core.handy.Countdowns.left(it.at, countdowns.moment()).inLanguage(texts.screenLanguage) }, ""),
            known(R.string.saved_title, saved.allNow().map { it.title }, "saved"),
            known(R.string.taught_title, taught.all.first { it != null }.orEmpty().map { it.name }, "taught"),
            known(R.string.abilities_title, abilities.all.value.map { it.name }, "abilities"),
            known(R.string.phrases_title, phrases.shortcuts.first().map { "${it.said} = ${it.means}" }, "phrases"),
            known(R.string.routines, routines.allNow().map { it.name }, SettingsRoute.ROUTINES),
            known(R.string.places, places.places.value.map { it.name }, SettingsRoute.ROUTINES),
        )
        dots.value = map.dots()
        answers.value = now
    }
    val answers = MutableStateFlow<app.ultron.assistant.core.settings.UltronSettings?>(null)
    val noticed = habits.noticed.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val events = happenings.all.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val question = MutableStateFlow<Pair<Habit, PendingAction>?>(null)
    val message = MutableStateFlow<String?>(null)

    /** The routine and the reminder are made by the usual actions, with their usual question. */
    fun make(habit: Habit, pattern: Pattern, reminder: Boolean) = viewModelScope.launch {
        val time = pattern.time
        val hebrew = Language.dominant(habit.command) == Language.HEBREW
        val asked = if (reminder && time != null) {
            val first = java.time.LocalDateTime.now().with(time).withSecond(0).withNano(0).let { if (it > java.time.LocalDateTime.now()) it else it.plusDays(1) }
            registry.run("reminder_set", mapOf("text" to habit.command, "time" to first.toString(), "days" to java.time.DayOfWeek.entries.joinToString(",")), byUser = true)
        } else registry.run("routine_create", mapOf("when" to if (time != null) (if (hebrew) "כל יום ב-$time" else "every day at $time") else if (hebrew) "כשאני מגיע ל${pattern.place}" else "when I arrive at ${pattern.place}", "commands" to habit.command), byUser = true)
        when (asked) {
            is ActionResult.ConfirmationRequired -> question.value = habit to asked.pending
            is ActionResult.Done -> { habits.accept(habit); message.value = texts.result(asked, texts.screenLanguage) }
            else -> message.value = texts.result(asked, texts.screenLanguage)
        }
    }
    fun answer(yes: Boolean) = viewModelScope.launch {
        val (habit, pending) = question.value ?: return@launch
        question.value = null
        if (!yes) return@launch
        val result = registry.confirm(pending)
        if (result is ActionResult.Done) habits.accept(habit)
        message.value = texts.result(result, texts.screenLanguage)
    }
    val ifThens = rules.all.map { all -> all.filter(rules::live) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val styles = writing.notes.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun forgetStyle() = viewModelScope.launch { writing.reset() }
    fun cancel(rule: app.ultron.assistant.core.routine.IfThen) = viewModelScope.launch { rules.cancel(rule) }
    val traits = character.known.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun forget(trait: Trait) = viewModelScope.launch { character.delete(trait) }
    fun resetCharacter() = viewModelScope.launch { character.reset() }
    fun never(habit: Habit) = viewModelScope.launch { habits.never(habit) }
    fun forget(habit: Habit) = viewModelScope.launch { habits.delete(habit) }
    fun forget(event: Happening) = viewModelScope.launch { happenings.delete(event) }

    private fun screenHebrew() = texts.screenLanguage == Language.HEBREW
    private fun known(@StringRes title: Int, all: List<String>, route: String) = Known(title, all.take(3), all.size, route)

    fun delete(deed: Deed) = viewModelScope.launch { mind.delete(deed.id) }
    fun deleteAll() = viewModelScope.launch { mind.deleteAll(); mind.forgetNow() }
}

private enum class Part(@param:StringRes val title: Int) { NOW(R.string.mind_now), KNOWS(R.string.mind_knows), MAP(R.string.mind_map), HISTORY(R.string.mind_history) }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MindScreen(onBack: (() -> Unit)? = null, open: (String) -> Unit, viewModel: MindViewModel = hiltViewModel()) {
    var part by rememberSaveable { mutableStateOf(Part.NOW) }
    val deeds by viewModel.deeds.collectAsStateWithLifecycle()
    var about by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(part) { viewModel.look() }
    Page(R.string.tab_mind, onBack) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Part.entries.forEach { one -> FilterChip(part == one, { part = one; about = null }, { Text(stringResource(one.title)) }, Modifier.heightIn(min = 48.dp)) }
        }
        when (part) {
            Part.NOW -> {
                val now by viewModel.now.collectAsStateWithLifecycle()
                val chat by viewModel.chat.collectAsStateWithLifecycle()
                val speaking by viewModel.speaking.collectAsStateWithLifecycle()
                Now(now, when { chat.listening -> CoreState.LISTENING; chat.thinking -> CoreState.THINKING; speaking -> CoreState.SPEAKING; else -> CoreState.IDLE })
            }
            Part.KNOWS -> Knows(viewModel, open)
            Part.MAP -> {
                val dots by viewModel.dots.collectAsStateWithLifecycle()
                dots?.let { Map(it, viewModel.kids, open) { name -> about = name; part = Part.HISTORY } }
            }
            Part.HISTORY -> History(deeds, about, { about = null }, viewModel::delete) { viewModel.deleteAll() }
        }
    }
}

@Composable
internal fun ColumnScope.Now(now: Thinking, state: CoreState) {
    UltronCore(state, Modifier.align(androidx.compose.ui.Alignment.CenterHorizontally), size = 120.dp)
    if (now.steps.isEmpty()) return Hint(stringResource(R.string.mind_now_none))
    val language = screenLanguage()
    androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(8.dp)) {
        now.steps.forEach { step ->
            Panel {
                Text(
                    step.text.inLanguage(language), style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
                    color = when (step.kind) { ThoughtKind.PROBLEM -> MaterialTheme.colorScheme.error; ThoughtKind.RESULT -> MaterialTheme.colorScheme.primary; else -> MaterialTheme.colorScheme.onSurface },
                )
            }
        }
    }
    Hint(stringResource(R.string.mind_now_safe))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Knows(viewModel: MindViewModel, open: (String) -> Unit) {
    val known by viewModel.known.collectAsStateWithLifecycle()
    val answers by viewModel.answers.collectAsStateWithLifecycle()
    known.forEach { one ->
        Panel {
            Text(stringResource(one.title), style = MaterialTheme.typography.titleMedium)
            if (one.count == 0) Hint(stringResource(if (one.title == R.string.profiles) R.string.profile_owner else R.string.mind_nothing))
            one.examples.forEach { Text("· $it", style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content), maxLines = 2, overflow = TextOverflow.Ellipsis) }
            if (one.count > one.examples.size) Hint(stringResource(R.string.mind_more, one.count - one.examples.size))
            if (one.route.isNotEmpty()) OutlinedButton({ open(one.route) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.mind_change)) }
        }
    }
    if (!viewModel.kids) answers?.let { now -> Rules(viewModel, now.ifThen || now.laterOn || now.sendLater, open); Writes(viewModel, now.writeLikeMe, open); PickedUp(viewModel, now.growing, open); Noticed(viewModel, now.habits, now.askHow, open) }
    if (!viewModel.kids) answers?.let { now ->
        Panel {
            Text(stringResource(R.string.mind_answers), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.mind_personality, now.personality.title.inLanguage(screenLanguage())))
            Text(stringResource(if (now.shareMemories) R.string.mind_shares else R.string.mind_shares_not))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ open(SettingsRoute.PERSONALITY) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.personality)) }
                OutlinedButton({ open(SettingsRoute.PRIVACY) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.settings_privacy)) }
            }
        }
    }
}

/** The if-then rules that are waiting, word for word. */
@Composable
private fun Rules(viewModel: MindViewModel, on: Boolean, open: (String) -> Unit) {
    val rules by viewModel.ifThens.collectAsStateWithLifecycle()
    val language = screenLanguage()
    Panel {
        Text(stringResource(R.string.rules_title), style = MaterialTheme.typography.titleMedium)
        if (!on || rules.isEmpty()) Hint(stringResource(if (on) R.string.rules_none else R.string.rules_off))
        if (!on) OutlinedButton({ open("settings/extras") }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.extras)) }
        rules.forEach { rule ->
            Text(rule.words().inLanguage(language), style = MaterialTheme.typography.bodyLarge)
            if (rule.scheduled) OutlinedButton({ open("scheduled") }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.sendlater_change)) }
            OutlinedButton({ viewModel.cancel(rule) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.rules_cancel)) }
        }
    }
}

/** How the user writes: short notes, never a message. */
@Composable
private fun Writes(viewModel: MindViewModel, on: Boolean, open: (String) -> Unit) {
    val notes by viewModel.styles.collectAsStateWithLifecycle()
    val language = screenLanguage()
    Panel {
        Text(stringResource(R.string.style_title), style = MaterialTheme.typography.titleMedium)
        if (!on || notes.isEmpty()) Hint(stringResource(if (on) R.string.style_none else R.string.style_off))
        if (!on) OutlinedButton({ open("settings/extras") }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.extras)) }
        notes.forEach { note ->
            Text(stringResource(if (note.language == app.ultron.assistant.core.speech.Language.HEBREW.name) R.string.style_hebrew else R.string.style_english, note.messages), style = MaterialTheme.typography.titleSmall)
            if (note.ready) Text(note.words().inLanguage(language), style = MaterialTheme.typography.bodyLarge) else Hint(stringResource(R.string.style_more, app.ultron.assistant.core.mind.WritingStyle.ENOUGH))
        }
        if (notes.isNotEmpty()) OutlinedButton({ viewModel.forgetStyle() }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.style_forget)) }
    }
}

/** What his character picked up. Everything can be deleted, one by one or all. */
@Composable
private fun PickedUp(viewModel: MindViewModel, on: Boolean, open: (String) -> Unit) {
    val traits by viewModel.traits.collectAsStateWithLifecycle()
    val language = screenLanguage()
    var asking by remember { mutableStateOf(false) }
    if (asking) ConfirmDialog(stringResource(R.string.grow_reset), stringResource(R.string.grow_reset_ask), R.string.delete, { asking = false }) { viewModel.resetCharacter(); asking = false }
    Panel {
        Text(stringResource(R.string.grow_title), style = MaterialTheme.typography.titleMedium)
        if (!on || traits.isEmpty()) Hint(stringResource(if (on) R.string.grow_none else R.string.grow_off))
        if (!on) OutlinedButton({ open("settings/extras") }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.extras)) }
        TraitKind.entries.forEach { kind ->
            val some = traits.filter { it.kind == kind.name }
            if (some.isNotEmpty()) Hint(kind.title().inLanguage(language))
            some.forEach { one ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(one.text, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content))
                    TextButton({ viewModel.forget(one) }) { Text(stringResource(R.string.delete)) }
                }
            }
        }
        if (traits.isNotEmpty()) OutlinedButton({ asking = true }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.grow_reset)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Noticed(viewModel: MindViewModel, habitsOn: Boolean, howOn: Boolean, open: (String) -> Unit) {
    val noticed by viewModel.noticed.collectAsStateWithLifecycle()
    val events by viewModel.events.collectAsStateWithLifecycle()
    val question by viewModel.question.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val language = screenLanguage()
    question?.let { (_, asked) ->
        AlertDialog(
            onDismissRequest = { viewModel.answer(false) }, text = { Text(asked.question.inLanguage(language)) },
            confirmButton = { TextButton({ viewModel.answer(true) }) { Text(stringResource(R.string.save)) } }, dismissButton = { TextButton({ viewModel.answer(false) }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    Panel {
        Text(stringResource(R.string.habits_title), style = MaterialTheme.typography.titleMedium)
        Hint(stringResource(if (!habitsOn) R.string.habits_off else if (noticed.isEmpty()) R.string.habits_none else R.string.habits_what))
        message?.let { Text(it) }
        if (!habitsOn) OutlinedButton({ open("settings/extras") }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.extras)) }
    }
    noticed.forEach { (habit, pattern) ->
        Panel {
            Text("\"${habit.command}\" ${pattern.words().inLanguage(language)}", style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content))
            if (habit.state == HabitState.ACCEPTED.name) Hint(stringResource(R.string.habits_done))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (habit.state != HabitState.ACCEPTED.name) {
                    OutlinedButton({ viewModel.make(habit, pattern, false) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.habits_routine)) }
                    if (pattern.time != null) OutlinedButton({ viewModel.make(habit, pattern, true) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.habits_reminder)) }
                    OutlinedButton({ viewModel.never(habit) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.habits_never)) }
                }
                OutlinedButton({ viewModel.forget(habit) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.delete)) }
            }
        }
    }
    if (howOn || events.isNotEmpty()) Panel {
        Text(stringResource(R.string.how_title), style = MaterialTheme.typography.titleMedium)
        if (events.isEmpty()) Hint(stringResource(R.string.how_none))
        events.forEach { one ->
            Text(one.question.inLanguage(language), style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content))
            Hint(DateUtils.formatDateTime(androidx.compose.ui.platform.LocalContext.current, one.at, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME))
            OutlinedButton({ viewModel.forget(one) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.delete)) }
        }
    }
}

private fun DotKind.color() = when (this) {
    DotKind.ME -> UltronColors.Red
    DotKind.PERSON -> UltronColors.Ember
    DotKind.PLACE -> UltronColors.Amber
    DotKind.APP -> UltronColors.Silver
    DotKind.LIST -> Color(0xFFD96C5F)
    DotKind.ROUTINE -> UltronColors.Red
    DotKind.TASK -> UltronColors.DimSilver
    DotKind.MEMORY -> UltronColors.White
}

@StringRes private fun DotKind.title() = when (this) {
    DotKind.ME -> R.string.mind_me
    DotKind.PERSON -> R.string.mind_person
    DotKind.PLACE -> R.string.mind_place
    DotKind.APP -> R.string.mind_app
    DotKind.LIST -> R.string.mind_list
    DotKind.ROUTINE -> R.string.mind_routine
    DotKind.TASK -> R.string.mind_task
    DotKind.MEMORY -> R.string.mind_memory
}

@Composable private fun Dot.title() = if (kind == DotKind.LIST && name == Lists.SHOPPING) stringResource(R.string.lists_shopping) else if (kind == DotKind.LIST && name == Lists.TASKS) stringResource(R.string.lists_tasks) else name

@Composable
internal fun ColumnScope.Map(dots: List<Dot>, kids: Boolean, open: (String) -> Unit, history: (String) -> Unit) {
    if (dots.size == 1) return Hint(stringResource(R.string.mind_map_none))
    var chosen by remember { mutableStateOf<Int?>(null) }
    val time by rememberTime()
    val measurer = rememberTextMeasurer()
    val names = dots.map { it.title() }
    val me = stringResource(R.string.mind_me)
    val described = stringResource(R.string.mind_map_described, dots.size - 1)
    Canvas(
        Modifier.fillMaxWidth().aspectRatio(0.85f).semantics { contentDescription = described }.pointerInput(dots) {
            detectTapGestures { at ->
                val size = Offset(size.width.toFloat(), size.height.toFloat())
                chosen = dots.indices.drop(1).minByOrNull { (place(dots[it], it, time, size) - at).getDistance() }?.takeIf { (place(dots[it], it, time, size) - at).getDistance() < 40.dp.toPx() }
            }
        },
    ) {
        val space = Offset(size.width, size.height)
        val at = dots.mapIndexed { i, dot -> place(dot, i, time, space) }
        val beat = (sin(time / 1_400.0 * PI) * 0.5 + 0.5).toFloat()
        dots.forEachIndexed { i, dot ->
            if (i == 0) return@forEachIndexed
            drawLine(dot.kind.color().copy(alpha = if (chosen == i) 0.9f else 0.28f), at[0], at[i], 1.2.dp.toPx())
            dot.links.forEach { drawLine(UltronColors.Silver.copy(alpha = 0.45f), at[i], at[it], 1.dp.toPx()) }
            // A spark that runs from the middle to the dot.
            val run = ((time / 3_600f) + i * 0.37f).mod(1f)
            drawCircle(dot.kind.color().copy(alpha = 0.8f * (1 - run)), 1.8.dp.toPx(), at[0] + (at[i] - at[0]) * run)
        }
        glow(at[0], 44.dp.toPx() + 6.dp.toPx() * beat, UltronColors.Red)
        drawCircle(UltronColors.Red, 13.dp.toPx(), at[0])
        dots.forEachIndexed { i, dot ->
            val radius = (if (i == 0) 0f else 5f + dot.weight.coerceAtMost(6)).dp.toPx()
            if (i > 0) { glow(at[i], radius * (2.4f + 0.4f * beat), dot.kind.color()); drawCircle(dot.kind.color(), radius, at[i]) }
            name(measurer, if (i == 0) me else names[i], at[i], if (i == 0) 15.dp.toPx() else radius)
        }
    }
    chosen?.let(dots::getOrNull)?.let { dot ->
        Panel(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
            SectionTitle(dot.kind.title())
            Text(dot.title(), style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content))
            val route = when (dot.kind) { DotKind.LIST -> "lists"; DotKind.PLACE, DotKind.ROUTINE -> SettingsRoute.ROUTINES; DotKind.TASK -> "abilities"; DotKind.MEMORY -> SettingsRoute.MEMORY; else -> null }
            if (route == null || !kids) OutlinedButton({ if (route == null) history(dot.name) else open(route) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(if (route == null) R.string.mind_see_history else R.string.mind_open)) }
        }
    } ?: Hint(stringResource(R.string.mind_map_how))
}

private fun place(dot: Dot, index: Int, time: Long, size: Offset): Offset {
    if (dot.kind == DotKind.ME) return size / 2f
    // Every dot swims a little, in its own rhythm.
    val sway = 0.018f
    val x = dot.x * 0.84f + sway * sin(time / 2_300.0 + index * 1.7).toFloat()
    val y = dot.y * 0.9f + sway * sin(time / 2_900.0 + index * 2.3).toFloat()
    return Offset(size.x * (0.5f + x / 2), size.y * (0.48f + y / 2))
}

private fun DrawScope.glow(at: Offset, radius: Float, color: Color) = drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.55f), Color.Transparent), at, radius), radius, at)

private fun DrawScope.name(measurer: TextMeasurer, text: String, at: Offset, below: Float) {
    val most = 84.dp.toPx().toInt()
    val laid = measurer.measure(text, TextStyle(UltronColors.White, 11.sp, textDirection = TextDirection.Content), overflow = TextOverflow.Ellipsis, maxLines = 1, constraints = Constraints(maxWidth = most))
    val x = (at.x - laid.size.width / 2f).coerceIn(0f, (size.width - laid.size.width).coerceAtLeast(0f))
    val y = (at.y + below + 2.dp.toPx()).coerceAtMost(size.height - laid.size.height)
    drawText(laid, topLeft = Offset(x, y))
}

/** Runs only while the map is on the screen, about 30 pictures a second. Stands still when Android's animations are off. */
@Composable
private fun rememberTime(): androidx.compose.runtime.State<Long> {
    val time = remember { mutableLongStateOf(0L) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            if (!ValueAnimator.areAnimatorsEnabled()) return@repeatOnLifecycle
            var last = 0L
            while (true) {
                androidx.compose.runtime.withFrameMillis { now -> time.longValue += if (last == 0L) 0 else (now - last).coerceAtMost(100); last = now }
                delay(20)
            }
        }
    }
    return time
}

@Composable
internal fun History(all: List<Deed>, about: String?, clear: () -> Unit, delete: (Deed) -> Unit, deleteAll: () -> Unit) {
    var asking by remember { mutableStateOf(false) }
    val language = screenLanguage()
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val shown = all.filter { about == null || it.about.substringAfter('=') == about }
    Hint(stringResource(R.string.mind_history_what))
    if (about != null) OutlinedButton(clear, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.mind_history_only, about)) }
    if (shown.isEmpty()) return Hint(stringResource(R.string.mind_history_none))
    if (about == null) OutlinedButton({ asking = true }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.unable_clear)) }
    fun group(deed: Deed) = Instant.ofEpochMilli(deed.at).atZone(zone).toLocalDate().let { day -> when { day == today -> R.string.mind_today; day > today.minusDays(7) -> R.string.mind_week; else -> R.string.mind_earlier } }
    var most by rememberSaveable { mutableStateOf(40) }
    shown.take(most).groupBy(::group).forEach { (title, some) ->
        SectionTitle(title)
        some.forEach { deed ->
            Panel {
                Text(deed.what.inLanguage(language), style = MaterialTheme.typography.titleMedium)
                if (deed.details.isNotEmpty()) Text(deed.details, style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content))
                Text(deed.result.inLanguage(language), color = if (deed.ok) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content))
                if (deed.asked) Hint(stringResource(R.string.mind_asked))
                if (deed.byItself) Hint(deed.why?.inLanguage(language) ?: stringResource(R.string.mind_by_routine))
                Hint(DateUtils.getRelativeDateTimeString(androidx.compose.ui.platform.LocalContext.current, deed.at, DateUtils.MINUTE_IN_MILLIS, DateUtils.WEEK_IN_MILLIS, 0).toString())
                OutlinedButton({ delete(deed) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.delete)) }
            }
        }
    }
    if (shown.size > most) OutlinedButton({ most += 40 }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.mind_show_more)) }
    if (asking) ConfirmDialog(stringResource(R.string.mind_delete_title), stringResource(R.string.mind_delete_body), R.string.delete, onDismiss = { asking = false }, onConfirm = deleteAll)
}
