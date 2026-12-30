package app.ultron.assistant.ui.people

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.ultron.assistant.R
import app.ultron.assistant.core.names.KnownPeople
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import dagger.hilt.android.lifecycle.HiltViewModel
import java.text.DateFormat
import java.util.Date
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class LearnPeopleViewModel @Inject constructor(private val people: KnownPeople, private val device: DeviceState) : ViewModel() {
    val known = people.known
    val busy = MutableStateFlow(false)
    val failed = MutableStateFlow(false)
    fun allowed(which: AppPermission) = device.isGranted(which)
    fun learn() { if (!busy.value) { busy.value = true; viewModelScope.launch { try { failed.value = !runCatching { people.learn() }.getOrDefault(false) } finally { busy.value = false } } } }
    fun forget() { viewModelScope.launch { people.forget() } }
}

/** One button that teaches Ultron the names in the phone. */
@Composable
fun LearnPeopleScreen(onBack: () -> Unit, open: (String) -> Unit, viewModel: LearnPeopleViewModel = hiltViewModel()) {
    val known by viewModel.known.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val failed by viewModel.failed.collectAsStateWithLifecycle()
    Page(R.string.people_title, onBack) {
        Panel {
            Text(stringResource(R.string.people_what))
            Hint(stringResource(R.string.people_calls))
            if (viewModel.allowed(AppPermission.CONTACTS)) BigButton(if (known == null) R.string.people_learn else R.string.people_again, enabled = !busy) { viewModel.learn() }
            else { Text(stringResource(R.string.people_needs)); BigButton(R.string.permissions) { open(app.ultron.assistant.ui.nav.SettingsRoute.PERMISSIONS) } }
            if (busy) Text(stringResource(R.string.people_busy))
            if (failed && !busy) Text(stringResource(R.string.people_failed))
        }
        known?.let { now ->
            Panel {
                Text(stringResource(R.string.people_knows, now.people.size, now.apps.size, DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(now.at))))
                BigButton(R.string.people_forget) { viewModel.forget() }
            }
        }
        Panel { Hint(stringResource(R.string.privacy_people)) }
    }
}
