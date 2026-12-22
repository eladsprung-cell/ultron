package app.ultron.assistant.ui.nav

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import app.ultron.assistant.R
import app.ultron.assistant.ui.chat.CapabilitiesScreen
import app.ultron.assistant.ui.chat.ChatScreen
import app.ultron.assistant.ui.chat.HistoryScreen
import app.ultron.assistant.ui.lists.ListsScreen
import app.ultron.assistant.ui.settings.BrainScreen
import app.ultron.assistant.ui.settings.CorePreviewScreen
import app.ultron.assistant.ui.settings.GuideScreen
import app.ultron.assistant.ui.settings.MemoryScreen
import app.ultron.assistant.ui.settings.PermissionsScreen
import app.ultron.assistant.ui.settings.PrivacyScreen
import app.ultron.assistant.ui.settings.SettingsScreen
import app.ultron.assistant.ui.settings.UpdatesScreen
import app.ultron.assistant.ui.settings.VoiceScreen
import kotlinx.coroutines.flow.StateFlow

private enum class Tab(val route: String, @param:StringRes val label: Int, @param:DrawableRes val icon: Int) {
    CHAT("chat", R.string.tab_chat, R.drawable.ic_chat),
    MESSAGES("messages", R.string.tab_messages, R.drawable.ic_messages),
    SMART_HUB("smart_hub", R.string.tab_smart_hub, R.drawable.ic_home),
    LISTS("lists", R.string.tab_lists, R.drawable.ic_lists),
    SETTINGS("settings", R.string.tab_settings, R.drawable.ic_settings),
}

private const val CHAT_MAIN = "chat/main"
private const val CHAT_HISTORY = "chat/history"
private const val CHAT_CAPABILITIES = "chat/capabilities"

/** Screens that a command can open, by the names used in the phrase files. */
private val SCREENS = mapOf(
    "lists" to Tab.LISTS.route, "ultron_settings" to Tab.SETTINGS.route, "chat" to CHAT_MAIN,
    "history" to CHAT_HISTORY, "capabilities" to CHAT_CAPABILITIES,
)

object SettingsRoute {
    const val BRAIN = "settings/brain"
    const val VOICE = "settings/voice"
    const val MEMORY = "settings/memory"
    const val PRIVACY = "settings/privacy"
    const val MAIN = "settings/main"
    const val PERMISSIONS = "settings/permissions"
    const val GUIDE = "settings/guide"
    const val UPDATES = "settings/updates"
    const val CORE = "settings/core"
}

@Composable
fun UltronRoot(wanted: StateFlow<String?>, onShown: () -> Unit) {
    val nav = rememberNavController()
    val screen by wanted.collectAsStateWithLifecycle()
    LaunchedEffect(screen) {
        screen?.let(SCREENS::get)?.let { nav.navigate(it) { launchSingleTop = true } }
        onShown()
    }
    val entry by nav.currentBackStackEntryAsState()
    val currentTab = entry?.destination?.route?.substringBefore('/')

    Scaffold(
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                Tab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = currentTab == tab.route,
                        onClick = {
                            nav.navigate(tab.route) {
                                popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                        label = { Text(stringResource(tab.label), textAlign = TextAlign.Center, maxLines = 1) },
                    )
                }
            }
        },
    ) { padding ->
        NavHost(nav, Tab.CHAT.route, Modifier.padding(padding).consumeWindowInsets(padding)) {
            navigation(startDestination = CHAT_MAIN, route = Tab.CHAT.route) {
                composable(CHAT_MAIN) {
                    ChatScreen(
                        openHistory = { nav.navigate(CHAT_HISTORY) { launchSingleTop = true } },
                        openPermissions = { nav.navigate(SettingsRoute.PERMISSIONS) { launchSingleTop = true } },
                    )
                }
                composable(CHAT_CAPABILITIES) { CapabilitiesScreen(onBack = { nav.popBackStack() }) }
                composable(CHAT_HISTORY) { HistoryScreen(onBack = { nav.popBackStack() }) }
            }
            composable(Tab.MESSAGES.route) { ComingSoon(R.string.tab_messages, R.string.soon_messages, stage = 5) }
            composable(Tab.SMART_HUB.route) { ComingSoon(R.string.tab_smart_hub, R.string.soon_smart_hub, stage = 9) }
            composable(Tab.LISTS.route) {
                ListsScreen(openPermissions = { nav.navigate(SettingsRoute.PERMISSIONS) { launchSingleTop = true } })
            }
            navigation(startDestination = SettingsRoute.MAIN, route = Tab.SETTINGS.route) {
                val back: () -> Unit = { nav.popBackStack() }
                composable(SettingsRoute.MAIN) { SettingsScreen(open = { nav.navigate(it) { launchSingleTop = true } }) }
                composable(SettingsRoute.BRAIN) { BrainScreen(back) }
                composable(SettingsRoute.VOICE) { VoiceScreen(back) }
                composable(SettingsRoute.MEMORY) { MemoryScreen(back) }
                composable(SettingsRoute.PRIVACY) { PrivacyScreen(back) }
                composable(SettingsRoute.PERMISSIONS) { PermissionsScreen(back) }
                composable(SettingsRoute.GUIDE) { GuideScreen(back) }
                composable(SettingsRoute.UPDATES) { UpdatesScreen(back) }
                composable(SettingsRoute.CORE) { CorePreviewScreen(back) }
            }
        }
    }
}

@Composable
private fun ComingSoon(@StringRes title: Int, @StringRes body: Int, stage: Int) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    Text(
        stringResource(title),
        Modifier.semantics { heading() },
        style = MaterialTheme.typography.headlineMedium,
    )
    Text(
        stringResource(R.string.coming_stage, stage),
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.titleMedium,
    )
    Text(
        stringResource(body),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyLarge,
        textAlign = TextAlign.Center,
    )
}
