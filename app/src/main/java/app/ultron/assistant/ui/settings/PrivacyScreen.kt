package app.ultron.assistant.ui.settings

import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultron.assistant.R
import app.ultron.assistant.core.phone.launch
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.components.SectionTitle
import app.ultron.assistant.ui.components.SwitchRow

@Composable
fun PrivacyScreen(onBack: () -> Unit, viewModel: AssistantViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    Page(R.string.settings_privacy, onBack) {
        Section(R.string.privacy_phone_title, R.string.privacy_phone)
        Section(R.string.privacy_cloud_title, R.string.privacy_cloud)
        Section(R.string.privacy_free_title, R.string.privacy_free) {
            OutlinedButton(
                { context.launch(Intent(Intent.ACTION_VIEW, "https://ai.google.dev/gemini-api/terms".toUri())) },
                Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.privacy_terms)) }
        }
        Section(R.string.privacy_speech_title, R.string.privacy_speech)
        Section(R.string.taught_title, R.string.privacy_taught)
        Section(R.string.settings_voice_title, R.string.privacy_settings_voice)
        Section(R.string.caller_title, R.string.privacy_caller)
        Section(R.string.driving_title, R.string.privacy_driving)
        Section(R.string.tab_mind, R.string.privacy_mind)
        Section(R.string.habits_title, R.string.privacy_habits)
        Section(R.string.rules_title, R.string.privacy_rules)
        Section(R.string.style_title, R.string.privacy_style) { SwitchRow(R.string.style_cloud, R.string.style_cloud_note, settings.styleToCloud) { on -> viewModel.change { it.copy(styleToCloud = on) } } }
        Section(R.string.files_title, R.string.privacy_files)
        Section(R.string.quiet_title, R.string.privacy_quiet)
        Section(R.string.replies_title, R.string.privacy_replies)
        Section(R.string.notes_title, R.string.privacy_notes) { SwitchRow(R.string.cloud_notes, R.string.cloud_notes_note, settings.notesToCloud) { on -> viewModel.change { it.copy(notesToCloud = on) } } }
        Section(R.string.people_title, R.string.privacy_people)
        Section(R.string.who_title, R.string.privacy_who)
        Section(R.string.diary_title, R.string.privacy_diary) { SwitchRow(R.string.cloud_diary, R.string.cloud_diary_note, settings.diaryToCloud) { on -> viewModel.change { it.copy(diaryToCloud = on) } } }
        Section(R.string.follow_title, R.string.privacy_follow)
        Section(R.string.dance_title, R.string.privacy_dance)
        Section(R.string.record_title, R.string.privacy_record)
        Section(R.string.levels_title, R.string.privacy_levels)
        Section(R.string.practice_title, R.string.privacy_practice)
        Section(R.string.glow_title, R.string.privacy_glow)
        Section(R.string.ownwake_title, R.string.privacy_ownwake)
        Section(R.string.slow_title, R.string.privacy_slow)
        Section(R.string.voice_interrupt, R.string.privacy_interrupt)
        Section(R.string.hush_title, R.string.privacy_hush)
        Section(R.string.fix_title, R.string.privacy_fix)
        Section(R.string.callnote_title, R.string.privacy_callnote)
        Section(R.string.ownvoice_title, R.string.privacy_ownvoice)
        Section(R.string.dates_title, R.string.privacy_dates)
        Section(R.string.callname_title, R.string.privacy_callname)
        Section(R.string.guesses_title, R.string.privacy_guesses)
        Section(R.string.shake_title, R.string.privacy_shake)
        Section(R.string.gifts_title, R.string.privacy_gifts) { SwitchRow(R.string.gifts_cloud, R.string.gifts_cloud_note, settings.giftsToCloud) { on -> viewModel.change { it.copy(giftsToCloud = on) } } }
        Section(R.string.bored_title, R.string.privacy_bored)
        Section(R.string.later_title, R.string.privacy_later)
        Section(R.string.trail_title, R.string.privacy_trail)
        Section(R.string.usual_title, R.string.privacy_usual)
        Section(R.string.promises_title, R.string.privacy_promises)
        Section(R.string.snippets_title, R.string.privacy_snippets)
        Section(R.string.stickers_title, R.string.privacy_stickers)
        Section(R.string.pagefind_title, R.string.privacy_pagefind)
        Section(R.string.mirror_title, R.string.privacy_mirror)
        Section(R.string.outnotes_title, R.string.privacy_outnotes)
        Section(R.string.podcasts_title, R.string.privacy_podcasts)
        Section(R.string.sleeplearn_title, R.string.privacy_sleeplearn)
        Section(R.string.hum_title, R.string.privacy_hum)
        Section(R.string.datause_title, R.string.privacy_datause)
        Section(R.string.translatein_title, R.string.privacy_translatein)
        Section(R.string.screencall_title, R.string.privacy_screencall)
        Section(R.string.mutes_title, R.string.privacy_mutes)
        Section(R.string.meetalarm_title, R.string.privacy_meetalarm)
        Section(R.string.keptanswers_title, R.string.privacy_keptanswers)
        Section(R.string.kidstories_title, R.string.privacy_kidstories)
        Section(R.string.clash_title, R.string.privacy_clash)
        Section(R.string.sendlater_title, R.string.privacy_sendlater)
        Section(R.string.lastdownload_title, R.string.privacy_lastdownload)
        Section(R.string.whosenumber_title, R.string.privacy_whosenumber)
        Section(R.string.watch_title, R.string.privacy_watch)
        Section(R.string.sleep_title, R.string.privacy_sleep)
        Section(R.string.myplace_title, R.string.privacy_myplace)
        Section(R.string.events_title, R.string.privacy_events)
        Section(R.string.whisper_title, R.string.privacy_whisper)
        Section(R.string.count_title, R.string.privacy_count)
        Section(R.string.sources_title, R.string.privacy_sources)
        Section(R.string.qr_title, R.string.privacy_qr)
        Section(R.string.contacts_title, R.string.privacy_contacts)
        Section(R.string.close_title, R.string.privacy_close)
        Section(R.string.dayplan_title, R.string.privacy_dayplan)
        Section(R.string.history_title, R.string.privacy_history)
        Section(R.string.incall_title, R.string.privacy_incall)
        Section(R.string.appsearch_title, R.string.privacy_appsearch)
        Section(R.string.names_title, R.string.privacy_names)
        Section(R.string.persona_title, R.string.privacy_persona)
        Section(R.string.talks_title, R.string.privacy_talks)
        Section(R.string.standby_title, R.string.privacy_standby)
        Section(R.string.looks_title, R.string.privacy_looks)
        Section(R.string.party_title, R.string.privacy_party)
        Section(R.string.grow_title, R.string.privacy_grow)
        Section(R.string.how_title, R.string.privacy_how)
        Section(R.string.float_title, R.string.privacy_float)
        Section(R.string.phrases_title, R.string.privacy_phrases)
        Section(R.string.shabbat_title, R.string.privacy_shabbat)
        Section(R.string.abilities_title, R.string.privacy_general)
        Section(R.string.transit_title, R.string.privacy_transit)
        Section(R.string.friends_title, R.string.privacy_friends)
        Section(R.string.extras_own, R.string.privacy_own)
        Section(R.string.games_title, R.string.privacy_games)
        Section(R.string.privacy_helper_title, R.string.privacy_helper)
        Section(R.string.privacy_extras_title, R.string.privacy_extras)
        Section(R.string.extras_modes, R.string.privacy_modes)
        Section(R.string.extras_learn, R.string.privacy_learn)
        Section(R.string.privacy_talk_title, R.string.privacy_talk)
        Panel {
            SwitchRow(R.string.privacy_share_memories, R.string.privacy_share_memories_note, settings.shareMemories) { on ->
                viewModel.change { it.copy(shareMemories = on) }
            }
        }
    }
}

@Composable
private fun Section(@StringRes title: Int, @StringRes text: Int, extra: @Composable () -> Unit = {}) = Panel {
    SectionTitle(title)
    Text(stringResource(text))
    extra()
}
