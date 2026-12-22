package app.ultron.assistant.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.ultron.assistant.R
import app.ultron.assistant.core.info.News
import app.ultron.assistant.core.info.Weather
import app.ultron.assistant.core.settings.BriefingPart
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.ui.components.ChoiceRow
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.components.SectionTitle
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

enum class InfoCheck { CITY_BUSY, CITY_UNKNOWN, FEED_BUSY, FEED_BAD }

/** A city and a feed are saved only after they really answered. */
@HiltViewModel
class InfoViewModel @Inject constructor(private val weather: Weather, private val news: News, private val settings: SettingsStore) : ViewModel() {
    val check = MutableStateFlow<InfoCheck?>(null)

    fun city(name: String) {
        viewModelScope.launch {
            if (name.isBlank()) return@launch settings.update { it.copy(city = null) }
            check.value = InfoCheck.CITY_BUSY
            val place = weather.find(name.trim(), Language.dominant(name) ?: Language.ENGLISH)
            check.value = if (place == null) InfoCheck.CITY_UNKNOWN else null
            if (place != null) settings.update { it.copy(city = place.name) }
        }
    }

    fun feed(address: String, added: () -> Unit) {
        viewModelScope.launch {
            check.value = InfoCheck.FEED_BUSY
            val works = news.works(address.trim())
            check.value = if (works) null else InfoCheck.FEED_BAD
            if (works) { settings.update { it.copy(ownFeeds = it.ownFeeds + address.trim()) }; added() }
        }
    }
}

@Composable
fun InfoScreen(onBack: () -> Unit, viewModel: AssistantViewModel = hiltViewModel(), info: InfoViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val check by info.check.collectAsStateWithLifecycle()
    Page(R.string.settings_info, onBack) {
        Panel {
            SectionTitle(R.string.info_city)
            var city by remember(settings.city) { mutableStateOf(settings.city.orEmpty()) }
            OutlinedTextField(city, { city = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.info_city)) })
            Hint(stringResource(when (check) { InfoCheck.CITY_BUSY -> R.string.info_checking; InfoCheck.CITY_UNKNOWN -> R.string.info_city_unknown; else -> R.string.info_city_note }))
            OutlinedButton({ info.city(city) }, enabled = city.trim() != settings.city.orEmpty() && check != InfoCheck.CITY_BUSY) { Text(stringResource(R.string.save)) }
        }
        Panel {
            SectionTitle(R.string.info_briefing)
            Hint(stringResource(R.string.info_briefing_note))
            val on = settings.briefing.map(BriefingPart::valueOf)
            (on + (BriefingPart.entries - on.toSet())).forEach { part ->
                val name = stringResource(when (part) {
                    BriefingPart.WEATHER -> R.string.info_part_weather
                    BriefingPart.CALENDAR -> R.string.info_part_calendar
                    BriefingPart.REMINDERS -> R.string.info_part_reminders
                    BriefingPart.NEWS -> R.string.info_part_news
                })
                val place = on.indexOf(part)
                val up = stringResource(R.string.info_up, name)
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(place >= 0, { add -> viewModel.change { it.copy(briefing = if (add) it.briefing + part.name else it.briefing - part.name) } }, Modifier.semantics { contentDescription = name })
                    Text(name, Modifier.weight(1f))
                    if (place > 0) TextButton({ viewModel.change { it.copy(briefing = it.briefing.toMutableList().apply { add(place - 1, removeAt(place)) }) } }, Modifier.semantics { contentDescription = up }) { Text("↑") }
                }
            }
        }
        Panel {
            SectionTitle(R.string.info_news)
            News.FEEDS.forEach { feed ->
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(feed.id in settings.newsFeeds, { add -> viewModel.change { it.copy(newsFeeds = if (add) it.newsFeeds + feed.id else it.newsFeeds - feed.id) } }, Modifier.semantics { contentDescription = feed.name })
                    Text(feed.name)
                }
            }
            settings.ownFeeds.forEach { address ->
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Text(address, Modifier.weight(1f), maxLines = 2)
                    TextButton({ viewModel.change { it.copy(ownFeeds = it.ownFeeds - address) } }) { Text(stringResource(R.string.delete)) }
                }
            }
            var address by rememberSaveable { mutableStateOf("") }
            OutlinedTextField(address, { address = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.info_feed_add)) })
            if (check == InfoCheck.FEED_BUSY || check == InfoCheck.FEED_BAD) Hint(stringResource(if (check == InfoCheck.FEED_BUSY) R.string.info_checking else R.string.info_feed_bad))
            OutlinedButton({ info.feed(address) { address = "" } }, enabled = address.isNotBlank() && check != InfoCheck.FEED_BUSY) { Text(stringResource(R.string.add)) }
        }
        Panel {
            SectionTitle(R.string.info_navigation)
            ChoiceRow("Waze", settings.navigateWithWaze) { viewModel.change { it.copy(navigateWithWaze = true) } }
            ChoiceRow("Google Maps", !settings.navigateWithWaze) { viewModel.change { it.copy(navigateWithWaze = false) } }
        }
        Panel { Hint(stringResource(R.string.info_sources)) }
    }
}
