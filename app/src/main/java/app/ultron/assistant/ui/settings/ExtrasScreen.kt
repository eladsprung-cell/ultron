package app.ultron.assistant.ui.settings

import app.ultron.assistant.ui.components.ChoiceRow
import app.ultron.assistant.core.watch.WatchVoice
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import app.ultron.assistant.ui.quick.Sounds
import app.ultron.assistant.ui.quick.UltronSound
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultron.assistant.R
import app.ultron.assistant.core.chat.Learned
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.components.SwitchRow

@HiltViewModel
class SoundsViewModel @Inject constructor(private val sounds: Sounds) : ViewModel() { fun play(sound: UltronSound) = sounds.sample(sound) }

@Composable
private fun SoundRow(name: Int, sound: UltronSound, on: Boolean, sounds: SoundsViewModel = hiltViewModel(), change: (Boolean) -> Unit) = Column {
    SwitchRow(name, null, on, change)
    val hear = stringResource(R.string.sound_hear) + ": " + stringResource(name)
    TextButton({ sounds.play(sound) }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = hear }) { Text(stringResource(R.string.sound_hear)) }
}

/** The switches of the version 2 features. */
@Composable
fun ExtrasScreen(onBack: () -> Unit, open: (String) -> Unit, viewModel: AssistantViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    Page(R.string.extras, onBack) {
        Panel {
            SwitchRow(R.string.extras_modes, R.string.extras_modes_note, settings.autoModes) { on -> viewModel.change { it.copy(autoModes = on) } }
            if (settings.autoModes) app.ultron.assistant.core.situation.Situation.entries.forEach { mode ->
                SwitchRow(
                    when (mode) { app.ultron.assistant.core.situation.Situation.MEETING -> R.string.mode_meeting; app.ultron.assistant.core.situation.Situation.NOISE -> R.string.mode_noise; app.ultron.assistant.core.situation.Situation.NIGHT -> R.string.mode_night; app.ultron.assistant.core.situation.Situation.HURRY -> R.string.mode_hurry; app.ultron.assistant.core.situation.Situation.MUSIC -> R.string.mode_music },
                    null, mode.name !in settings.modesOff,
                ) { on -> viewModel.change { it.copy(modesOff = it.modesOff - "${mode.name}?" - mode.name + if (on) emptySet() else setOf(mode.name)) } }
            }
        }
        Panel {
            SwitchRow(R.string.extras_learn, R.string.extras_learn_note, settings.learnWords) { on -> viewModel.change { it.copy(learnWords = on) } }
            val words = remember(settings.learned) { Learned.read(settings.learned).filter { it.known } }
            words.takeLast(30).asReversed().forEach { one ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(one.text, Modifier.weight(1f))
                    TextButton({ viewModel.change { it.copy(learned = Learned.write(Learned.forget(Learned.read(it.learned), one.text))) } }) { Text(stringResource(R.string.extras_learn_forget)) }
                }
            }
            if (settings.learned.length > 2) BigButton(R.string.extras_learn_forget_all) { viewModel.change { it.copy(learned = "") } }
        }
        Panel {
            SwitchRow(R.string.extras_save, R.string.extras_save_note, settings.saveScreens) { on -> viewModel.change { it.copy(saveScreens = on) } }
            BigButton(R.string.saved_title) { open("saved") }
        }
        Panel {
            SwitchRow(R.string.extras_groups, R.string.extras_groups_note, settings.groupCatchUp) { on -> viewModel.change { it.copy(groupCatchUp = on) } }
            var name by rememberSaveable(settings.myName) { mutableStateOf(settings.myName) }
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.extras_name)) }, singleLine = true)
            Hint(stringResource(R.string.extras_name_note))
            if (name != settings.myName) BigButton(R.string.save) { viewModel.change { it.copy(myName = name.trim()) } }
        }
        Panel {
            SwitchRow(R.string.extras_look, R.string.extras_look_note, settings.askPictures) { on -> viewModel.change { it.copy(askPictures = on) } }
            BigButton(R.string.look_title, enabled = settings.askPictures) { open("look") }
        }
        Panel {
            SwitchRow(R.string.extras_teach, R.string.extras_teach_note, settings.teachTasks) { on -> viewModel.change { it.copy(teachTasks = on) } }
            BigButton(R.string.taught_title, enabled = settings.teachTasks) { open("taught") }
        }
        Panel {
            SwitchRow(R.string.extras_general, R.string.extras_general_note, settings.general) { on -> viewModel.change { it.copy(general = on) } }
            BigButton(R.string.abilities_title, enabled = settings.general) { open("abilities") }
        }
        Panel {
            SwitchRow(R.string.phrases_title, R.string.phrases_note, settings.phrases) { on -> viewModel.change { it.copy(phrases = on) } }
            BigButton(R.string.phrases_title, enabled = settings.phrases) { open("phrases") }
        }
        Panel {
            SwitchRow(R.string.habits_title, R.string.habits_note, settings.habits) { on -> viewModel.change { it.copy(habits = on) } }
            SwitchRow(R.string.rules_title, R.string.rules_note, settings.ifThen) { on -> viewModel.change { it.copy(ifThen = on) } }
            SwitchRow(R.string.style_title, R.string.style_note, settings.writeLikeMe) { on -> viewModel.change { it.copy(writeLikeMe = on) } }
            SwitchRow(R.string.grow_title, R.string.grow_note, settings.growing) { on -> viewModel.change { it.copy(growing = on) } }
            SwitchRow(R.string.how_title, R.string.how_note, settings.askHow) { on -> viewModel.change { it.copy(askHow = on) } }
            BigButton(R.string.tab_mind) { open("mind") }
        }
        Panel {
            SwitchRow(R.string.watch_title, R.string.watch_note, settings.watchOn) { on -> viewModel.change { it.copy(watchOn = on) } }
            if (settings.watchOn) {
                Hint(stringResource(R.string.watch_voice))
                listOf(WatchVoice.WATCH to R.string.watch_voice_watch, WatchVoice.PHONE to R.string.watch_voice_phone, WatchVoice.OFF to R.string.watch_voice_off).forEach { (voice, name) ->
                    ChoiceRow(stringResource(name), settings.watchVoice == voice) { viewModel.change { it.copy(watchVoice = voice) } }
                }
            }
        }
        Panel {
            SwitchRow(R.string.camera_title, R.string.camera_note, settings.cameraVoice) { on -> viewModel.change { it.copy(cameraVoice = on) } }
            SwitchRow(R.string.files_voice, R.string.files_voice_note, settings.filesVoice) { on -> viewModel.change { it.copy(filesVoice = on) } }
            BigButton(R.string.files_folders, enabled = settings.filesVoice) { open("files") }
        }
        Panel {
            SwitchRow(R.string.quiet_title, R.string.quiet_note, settings.smartQuiet) { on -> viewModel.change { it.copy(smartQuiet = on) } }
            BigButton(R.string.quiet_choose, enabled = settings.smartQuiet) { open("quiet") }
            SwitchRow(R.string.replies_title, R.string.replies_note, settings.replyIdeas) { on -> viewModel.change { it.copy(replyIdeas = on) } }
            BigButton(R.string.replies_choose, enabled = settings.replyIdeas) { open("replies") }
            SwitchRow(R.string.dayplan_title, R.string.dayplan_note, settings.dayPlans) { on -> viewModel.change { it.copy(extras = it.extras.copy(dayPlans = on)) } }
            SwitchRow(R.string.history_title, R.string.history_note, settings.phoneHistory) { on -> viewModel.change { it.copy(phoneHistory = on) } }
            SwitchRow(R.string.incall_title, R.string.incall_note, settings.callControls) { on -> viewModel.change { it.copy(extras = it.extras.copy(callControls = on)) } }
            SwitchRow(R.string.callwake_title, R.string.callwake_note, settings.callWake) { on -> viewModel.change { it.copy(extras = it.extras.copy(callWake = on)) } }
            SwitchRow(R.string.appsearch_title, R.string.appsearch_note, settings.appSearch) { on -> viewModel.change { it.copy(extras = it.extras.copy(appSearch = on)) } }
        }
        Panel {
            SwitchRow(R.string.names_title, R.string.names_hint, settings.sayNames) { on -> viewModel.change { it.copy(extras = it.extras.copy(sayNames = on)) } }
            BigButton(R.string.names_open, enabled = settings.sayNames) { open("saidnames") }
            BigButton(R.string.persona_title) { open("persona") }
            SwitchRow(R.string.play_title, R.string.play_note, settings.corePlay) { on -> viewModel.change { it.copy(extras = it.extras.copy(corePlay = on)) } }
            SwitchRow(R.string.dance_title, R.string.dance_note, settings.coreDance) { on -> viewModel.change { it.copy(extras = it.extras.copy(coreDance = on)) } }
            SwitchRow(R.string.subtitles_title, R.string.subtitles_note, settings.subtitles) { on -> viewModel.change { it.copy(extras = it.extras.copy(subtitles = on)) } }
            if (settings.subtitles) androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                listOf(0.8f to R.string.subtitles_small, 1f to R.string.subtitles_middle, 1.4f to R.string.subtitles_big).forEach { (size, name) ->
                    androidx.compose.material3.FilterChip(settings.subtitleSize == size, { viewModel.change { it.copy(subtitleSize = size) } }, { androidx.compose.material3.Text(stringResource(name)) }, Modifier.heightIn(min = 48.dp))
                }
            }
        }
        Panel {
            SwitchRow(R.string.notes_title, R.string.notes_note, settings.notebook) { on -> viewModel.change { it.copy(extras = it.extras.copy(notebook = on)) } }
            BigButton(R.string.notes_open, enabled = settings.notebook) { open("notes") }
            SwitchRow(R.string.who_title, R.string.who_note, settings.whosWho) { on -> viewModel.change { it.copy(whosWho = on) } }
            BigButton(R.string.people_title) { open("learn_people") }
            BigButton(R.string.who_open, enabled = settings.whosWho) { open("relatives") }
            SwitchRow(R.string.diary_title, R.string.diary_note, settings.diary) { on -> viewModel.change { it.copy(diary = on) } }
            BigButton(R.string.diary_open, enabled = settings.diary) { open("diary") }
        }
        Panel {
            SwitchRow(R.string.follow_title, R.string.follow_note, settings.followReminders) { on -> viewModel.change { it.copy(extras = it.extras.copy(followReminders = on)) } }
            if (settings.followReminders) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                listOf(15 to R.string.follow_15, 60 to R.string.follow_60, 180 to R.string.follow_180).forEach { (minutes, name) ->
                    androidx.compose.material3.FilterChip(settings.followMinutes == minutes, { viewModel.change { it.copy(followMinutes = minutes) } }, { androidx.compose.material3.Text(stringResource(name)) }, Modifier.heightIn(min = 48.dp))
                }
            }
            SwitchRow(R.string.tip_title, R.string.tip_note, settings.dailyTip) { on -> viewModel.change { it.copy(dailyTip = on) } }
            SwitchRow(R.string.levels_title, R.string.levels_note, settings.levels) { on -> viewModel.change { it.copy(levels = on) } }
            SwitchRow(R.string.night_title, R.string.night_note, settings.nightLook) { on -> viewModel.change { it.copy(extras = it.extras.copy(nightLook = on)) } }
            if (settings.nightLook) SwitchRow(R.string.night_sun, R.string.night_sun_note, settings.nightBySun) { on -> viewModel.change { it.copy(extras = it.extras.copy(nightBySun = on)) } }
            SwitchRow(R.string.charge_title, R.string.charge_note, settings.chargeShow) { on -> viewModel.change { it.copy(extras = it.extras.copy(chargeShow = on)) } }
            SwitchRow(R.string.practice_title, R.string.practice_note, settings.practicesOn) { on -> viewModel.change { it.copy(practicesOn = on) } }
            BigButton(R.string.practice_title, enabled = settings.practicesOn) { open("habits") }
            BigButton(R.string.ownwake_title) { open("own_wake") }
            BigButton(R.string.ownvoice_title) { open("own_voice") }
            SwitchRow(R.string.blue_title, R.string.blue_note, settings.bluetoothVoice) { on -> viewModel.change { it.copy(extras = it.extras.copy(bluetoothVoice = on)) } }
            SwitchRow(R.string.glow_title, R.string.glow_note, settings.edgeGlow) { on -> viewModel.change { it.copy(extras = it.extras.copy(edgeGlow = on)) } }
            SwitchRow(R.string.slow_title, R.string.slow_note, settings.autoScroll) { on -> viewModel.change { it.copy(extras = it.extras.copy(autoScroll = on)) } }
            SwitchRow(R.string.findapps_title, R.string.findapps_note, settings.findApps) { on -> viewModel.change { it.copy(extras = it.extras.copy(findApps = on)) } }
            SwitchRow(R.string.hush_title, R.string.hush_note, settings.silenceMeeting) { on -> viewModel.change { it.copy(extras = it.extras.copy(silenceMeeting = on)) } }
            if (settings.silenceMeeting) SwitchRow(R.string.hush_vibrate, R.string.hush_vibrate_note, settings.silenceVibrate) { on -> viewModel.change { it.copy(extras = it.extras.copy(silenceVibrate = on)) } }
            SwitchRow(R.string.awake_title, R.string.awake_note, settings.stayAwake) { on -> viewModel.change { it.copy(extras = it.extras.copy(stayAwake = on)) } }
            if (settings.stayAwake) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                listOf(15, 30, 60, 120).forEach { minutes -> androidx.compose.material3.FilterChip(settings.awakeMinutes == minutes, { viewModel.change { it.copy(awakeMinutes = minutes) } }, { androidx.compose.material3.Text(androidx.compose.ui.res.stringResource(R.string.awake_minutes, minutes)) }) }
            }
            SwitchRow(R.string.back_title, R.string.back_note, settings.topicBack) { on -> viewModel.change { it.copy(extras = it.extras.copy(topicBack = on)) } }
            SwitchRow(R.string.fix_title, R.string.fix_note, settings.fixWriting) { on -> viewModel.change { it.copy(extras = it.extras.copy(fixWriting = on)) } }
            if (settings.fixWriting) SwitchRow(R.string.fix_cloud, R.string.fix_cloud_note, settings.fixToCloud) { on -> viewModel.change { it.copy(fixToCloud = on) } }
            SwitchRow(R.string.callnote_title, R.string.callnote_note, settings.declineText) { on -> viewModel.change { it.copy(extras = it.extras.copy(declineText = on)) } }
            if (settings.declineText) {
                var words by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(settings.declineWords) }
                androidx.compose.material3.OutlinedTextField(words, { new -> words = new.take(200); viewModel.change { it.copy(declineWords = new.take(200)) } }, androidx.compose.ui.Modifier.fillMaxWidth(), label = { androidx.compose.material3.Text(androidx.compose.ui.res.stringResource(R.string.callnote_words)) })
            }
            SwitchRow(R.string.icon_title, R.string.icon_note, settings.iconFollows) { on -> viewModel.change { it.copy(iconFollows = on) } }
            SwitchRow(R.string.feel_title, R.string.feel_note, settings.coreFeelings) { on -> viewModel.change { it.copy(extras = it.extras.copy(coreFeelings = on)) } }
            SwitchRow(R.string.guesses_title, R.string.guesses_note, settings.twoGuesses) { on -> viewModel.change { it.copy(extras = it.extras.copy(twoGuesses = on)) } }
            SwitchRow(R.string.askhelp_title, R.string.askhelp_note, settings.askHelp) { on -> viewModel.change { it.copy(extras = it.extras.copy(askHelp = on)) } }
            SwitchRow(R.string.dates_title, R.string.dates_note, settings.datesOn) { on -> viewModel.change { it.copy(datesOn = on) } }
            BigButton(R.string.dates_title, enabled = settings.datesOn) { open("dates") }
            SwitchRow(R.string.rings_title, R.string.rings_note, settings.timerRings) { on -> viewModel.change { it.copy(extras = it.extras.copy(timerRings = on)) } }
            SwitchRow(R.string.haptics_title, R.string.haptics_note, settings.hapticsOn) { on -> viewModel.change { it.copy(extras = it.extras.copy(hapticsOn = on)) } }
            if (settings.hapticsOn) FeelButtons()
            SwitchRow(R.string.shake_title, R.string.shake_note, settings.shakeTalk) { on -> viewModel.change { it.copy(extras = it.extras.copy(shakeTalk = on)) } }
            if (settings.shakeTalk) SwitchRow(R.string.shake_dark, R.string.shake_dark_note, settings.gesturesDark) { on -> viewModel.change { it.copy(extras = it.extras.copy(gesturesDark = on)) } }
            SwitchRow(R.string.flip_title, R.string.flip_note, settings.flipQuiet) { on -> viewModel.change { it.copy(extras = it.extras.copy(flipQuiet = on)) } }
            SwitchRow(R.string.callname_title, R.string.callname_note, settings.callNames) { on -> viewModel.change { it.copy(callNames = on) } }
            if (settings.callNames) CallNameFields()
            SwitchRow(R.string.later_title, R.string.later_note, settings.laterOn) { on -> viewModel.change { it.copy(laterOn = on) } }
            SwitchRow(R.string.hud_title, R.string.hud_note, settings.hudOn) { on -> viewModel.change { it.copy(extras = it.extras.copy(hudOn = on)) } }
            SwitchRow(R.string.bored_title, R.string.bored_note, settings.boredOn) { on -> viewModel.change { it.copy(extras = it.extras.copy(boredOn = on)) } }
            SwitchRow(R.string.gifts_title, R.string.gifts_note, settings.giftsOn) { on -> viewModel.change { it.copy(extras = it.extras.copy(giftsOn = on)) } }
            SwitchRow(R.string.tones_title, R.string.tones_note, settings.tonesOn) { on -> viewModel.change { it.copy(extras = it.extras.copy(tonesOn = on)) } }
            SwitchRow(R.string.trail_title, R.string.trail_note, settings.trailOn) { on -> viewModel.change { it.copy(extras = it.extras.copy(trailOn = on)) } }
            SwitchRow(R.string.usual_title, R.string.usual_note, settings.usualAppOn) { on -> viewModel.change { it.copy(extras = it.extras.copy(usualAppOn = on)) } }
            BigButton(R.string.usual_open, enabled = settings.usualAppOn) { open("usual_apps") }
            SwitchRow(R.string.promises_title, R.string.promises_note, settings.promisesOn) { on -> viewModel.change { it.copy(extras = it.extras.copy(promisesOn = on)) } }
            SwitchRow(R.string.snippets_title, R.string.snippets_note, settings.snippetsOn) { on -> viewModel.change { it.copy(snippetsOn = on) } }
            BigButton(R.string.snippets_open, enabled = settings.snippetsOn) { open("snippets") }
            SwitchRow(R.string.stickers_title, R.string.stickers_note, settings.stickersOn) { on -> viewModel.change { it.copy(extras = it.extras.copy(stickersOn = on)) } }
            BigButton(R.string.stickers_open, enabled = settings.stickersOn) { open("stickers") }
            SwitchRow(R.string.pagefind_title, R.string.pagefind_note, settings.findOnPage) { on -> viewModel.change { it.copy(extras = it.extras.copy(findOnPage = on)) } }
            SwitchRow(R.string.mirror_title, R.string.mirror_note, settings.mirrorOn) { on -> viewModel.change { it.copy(extras = it.extras.copy(mirrorOn = on)) } }
            SwitchRow(R.string.outnotes_title, R.string.outnotes_note, settings.outsideNotes) { on -> viewModel.change { it.copy(extras = it.extras.copy(outsideNotes = on)) } }
            SwitchRow(R.string.podcasts_title, R.string.podcasts_note, settings.podcastsOn) { on -> viewModel.change { it.copy(extras = it.extras.copy(podcastsOn = on)) } }
            SwitchRow(R.string.sleeplearn_title, R.string.sleeplearn_note, settings.sleepLearn) { on -> viewModel.change { it.copy(sleepLearn = on) } }
            BigButton(R.string.sleeplearn_open, enabled = settings.sleepLearn) { open("sleep_times") }
            SwitchRow(R.string.hum_title, R.string.hum_note, settings.humOn) { on -> viewModel.change { it.copy(extras = it.extras.copy(humOn = on)) } }
            SwitchRow(R.string.scifont_title, R.string.scifont_note, settings.sciFont) { on -> viewModel.change { it.copy(sciFont = on) } }
            SwitchRow(R.string.sparks_title, R.string.sparks_note, settings.touchSparks) { on -> viewModel.change { it.copy(extras = it.extras.copy(touchSparks = on)) } }
            SwitchRow(R.string.datause_title, R.string.datause_note, settings.dataOn) { on -> viewModel.change { it.copy(extras = it.extras.copy(dataOn = on)) } }
            BigButton(R.string.datause_open, enabled = settings.dataOn) { open("data_use") }
            SwitchRow(R.string.translatein_title, R.string.translatein_note, settings.translateIn) { on -> viewModel.change { it.copy(translateIn = on) } }
            BigButton(R.string.translatein_open, enabled = settings.translateIn) { open("translate_from") }
            SwitchRow(R.string.popups_title, R.string.popups_note, settings.popupLook) { on -> viewModel.change { it.copy(popupLook = on) } }
            SwitchRow(R.string.screencall_title, R.string.screencall_note, settings.screenCall) { on -> viewModel.change { it.copy(extras = it.extras.copy(screenCall = on)) } }
            SwitchRow(R.string.mutes_title, R.string.mutes_note, settings.mutesOn) { on -> viewModel.change { it.copy(mutesOn = on) } }
            SwitchRow(R.string.meetalarm_title, R.string.meetalarm_note, settings.meetingAlarm) { on -> viewModel.change { it.copy(meetingAlarm = on) } }
            SwitchRow(R.string.keptanswers_title, R.string.keptanswers_note, settings.keepAnswers) { on -> viewModel.change { it.copy(keepAnswers = on) } }
            BigButton(R.string.keptanswers_clear, enabled = settings.keepAnswers) { viewModel.clearAnswers() }
            SwitchRow(R.string.kidstories_title, R.string.kidstories_note, settings.kidStories) { on -> viewModel.change { it.copy(kidStories = on) } }
            SwitchRow(R.string.clash_title, R.string.clash_note, settings.clashWarn) { on -> viewModel.change { it.copy(clashWarn = on) } }
            SwitchRow(R.string.cards_title, R.string.cards_note, settings.answerCards) { on -> viewModel.change { it.copy(answerCards = on) } }
            SwitchRow(R.string.sendlater_title, R.string.sendlater_note, settings.sendLater) { on -> viewModel.change { it.copy(sendLater = on) } }
            BigButton(R.string.sendlater_open, enabled = settings.sendLater) { open("scheduled") }
            SwitchRow(R.string.lastdownload_title, R.string.lastdownload_note, settings.lastDownload) { on -> viewModel.change { it.copy(extras = it.extras.copy(lastDownload = on)) } }
            SwitchRow(R.string.whosenumber_title, R.string.whosenumber_note, settings.whoseNumber) { on -> viewModel.change { it.copy(extras = it.extras.copy(whoseNumber = on)) } }
            SwitchRow(R.string.bigtext_title, R.string.bigtext_note, settings.bigText) { on -> viewModel.change { it.copy(bigText = on) } }
            SwitchRow(R.string.bigdrive_title, R.string.bigdrive_note, settings.bigTextDriving) { on -> viewModel.change { it.copy(extras = it.extras.copy(bigTextDriving = on)) } }
            SwitchRow(R.string.sleep_title, R.string.sleep_note, settings.sleepTimer) { on -> viewModel.change { it.copy(extras = it.extras.copy(sleepTimer = on)) } }
            SwitchRow(R.string.myplace_title, R.string.myplace_note, settings.sendPlace) { on -> viewModel.change { it.copy(extras = it.extras.copy(sendPlace = on)) } }
            SwitchRow(R.string.pair_title, R.string.pair_note, settings.sideBySide) { on -> viewModel.change { it.copy(extras = it.extras.copy(sideBySide = on)) } }
            SwitchRow(R.string.events_title, R.string.events_note, settings.pictureEvents) { on -> viewModel.change { it.copy(pictureEvents = on) } }
            BigButton(R.string.events_title, enabled = settings.pictureEvents) { open("events") }
            SwitchRow(R.string.whisper_title, R.string.whisper_note, settings.whisperMode) { on -> viewModel.change { it.copy(extras = it.extras.copy(whisperMode = on)) } }
            if (settings.whisperMode) SwitchRow(R.string.whisper_night, R.string.whisper_night_note, settings.whisperNights) { on -> viewModel.change { it.copy(extras = it.extras.copy(whisperNights = on)) } }
            SwitchRow(R.string.tilt_title, R.string.tilt_note, settings.coreTilt) { on -> viewModel.change { it.copy(extras = it.extras.copy(coreTilt = on)) } }
            SwitchRow(R.string.cinema_title, R.string.cinema_note, settings.cinema) { on -> viewModel.change { it.copy(cinema = on) } }
            SwitchRow(R.string.count_title, R.string.count_note, settings.countdownsOn) { on -> viewModel.change { it.copy(countdownsOn = on) } }
            SwitchRow(R.string.sources_title, R.string.sources_note, settings.sources) { on -> viewModel.change { it.copy(sources = on) } }
            SwitchRow(R.string.qr_title, R.string.qr_note, settings.qrCodes) { on -> viewModel.change { it.copy(extras = it.extras.copy(qrCodes = on)) } }
            SwitchRow(R.string.contacts_title, R.string.contacts_note, settings.saveContacts) { on -> viewModel.change { it.copy(extras = it.extras.copy(saveContacts = on)) } }
            SwitchRow(R.string.record_title, R.string.record_note, settings.screenRecord) { on -> viewModel.change { it.copy(extras = it.extras.copy(screenRecord = on)) } }
            SwitchRow(R.string.close_title, R.string.close_note, settings.closeApps) { on -> viewModel.change { it.copy(extras = it.extras.copy(closeApps = on)) } }
        }
        Panel {
            SwitchRow(R.string.talks_title, R.string.talks_note, settings.pastTalks) { on -> viewModel.change { it.copy(pastTalks = on) } }
        }
        Panel {
            val context = androidx.compose.ui.platform.LocalContext.current
            androidx.compose.runtime.LaunchedEffect(settings.standby) { app.ultron.assistant.ui.standby.StandbyDream.allow(context, settings.standby) }
            SwitchRow(R.string.standby_title, R.string.standby_note, settings.standby) { on -> viewModel.change { it.copy(extras = it.extras.copy(standby = on)) } }
            if (settings.standby) {
                SwitchRow(R.string.standby_side, R.string.standby_side_note, settings.standbySide) { on -> viewModel.change { it.copy(extras = it.extras.copy(standbySide = on)) } }
                Hint(stringResource(R.string.standby_how))
                BigButton(R.string.standby_open) {
                    listOf(android.provider.Settings.ACTION_DREAM_SETTINGS, android.provider.Settings.ACTION_DISPLAY_SETTINGS).any { page -> runCatching { context.startActivity(android.content.Intent(page)) }.isSuccess }
                }
            }
        }
        Panel {
            BigButton(R.string.looks_title) { open("looks") }
            Hint(stringResource(R.string.looks_hint))
            SwitchRow(R.string.festive_title, R.string.festive_note, settings.holidayLooks) { on -> viewModel.change { it.copy(holidayLooks = on) } }
        }
        Panel {
            SwitchRow(R.string.party_title, R.string.party_note, settings.celebrations) { on -> viewModel.change { it.copy(celebrations = on) } }
        }
        Panel {
            SwitchRow(R.string.sounds_title, R.string.sounds_note, settings.sounds) { on -> viewModel.change { it.copy(sounds = on) } }
            if (settings.sounds) {
                SoundRow(R.string.sound_wake, UltronSound.WAKE, settings.wakeSound) { on -> viewModel.change { it.copy(wakeSound = on) } }
                SoundRow(R.string.sound_listen, UltronSound.LISTEN, settings.soundListen) { on -> viewModel.change { it.copy(soundListen = on) } }
                SoundRow(R.string.sound_think, UltronSound.THINK, settings.soundThink) { on -> viewModel.change { it.copy(soundThink = on) } }
                SoundRow(R.string.sound_done, UltronSound.DONE, settings.soundDone) { on -> viewModel.change { it.copy(soundDone = on) } }
                SoundRow(R.string.sound_error, UltronSound.ERROR, settings.soundError) { on -> viewModel.change { it.copy(soundError = on) } }
            }
        }
        Panel {
            SwitchRow(R.string.float_title, R.string.float_note, settings.floatingCore) { on -> viewModel.change { it.copy(floatingCore = on) } }
            SwitchRow(R.string.boot_title, R.string.boot_note, settings.bootShow) { on -> viewModel.change { it.copy(extras = it.extras.copy(bootShow = on)) } }
        }
        Panel { SwitchRow(R.string.settings_voice_title, R.string.settings_voice_note, settings.settingsByVoice) { on -> viewModel.change { it.copy(settingsByVoice = on) } } }
        Panel {
            BigButton(R.string.driving_title) { open("drive_settings") }
            BigButton(R.string.caller_title) { open("caller") }
            BigButton(R.string.side_title) { open("side_key") }
        }
        Panel {
            SwitchRow(R.string.shabbat_mode, R.string.shabbat_mode_note, settings.shabbatMode) { on -> viewModel.change { it.copy(shabbatMode = on) } }
        }
        Panel {
            SwitchRow(R.string.extras_transit, R.string.extras_transit_note, settings.transit) { on -> viewModel.change { it.copy(transit = on) } }
            BigButton(R.string.transit_title, enabled = settings.transit) { open("transit") }
        }
        Panel {
            SwitchRow(R.string.friends_title, R.string.friends_on_note, settings.friends) { on -> viewModel.change { it.copy(friends = on) } }
            BigButton(R.string.friends_title, enabled = settings.friends) { open("friends") }
        }
        Panel { SwitchRow(R.string.extras_own, R.string.extras_own_note, settings.ownApps) { on -> viewModel.change { it.copy(ownApps = on) } } }
        Panel {
            SwitchRow(R.string.extras_games, R.string.extras_games_note, settings.games) { on -> viewModel.change { it.copy(games = on) } }
            BigButton(R.string.games_title, enabled = settings.games) { open("games") }
        }
    }
}
