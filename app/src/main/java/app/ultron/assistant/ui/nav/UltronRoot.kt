package app.ultron.assistant.ui.nav

import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import app.ultron.assistant.ui.routine.RoutinesScreen
import app.ultron.assistant.ui.routine.ProactiveScreen
import app.ultron.assistant.ui.profile.ProfilesScreen
import app.ultron.assistant.ui.phonetest.PhoneTestScreen
import app.ultron.assistant.ui.profile.FeedbackScreen
import app.ultron.assistant.ui.profile.BackupScreen
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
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
import app.ultron.assistant.ui.hub.HubConnectScreen
import app.ultron.assistant.ui.hub.HubDeviceScreen
import app.ultron.assistant.ui.hub.HubScenesScreen
import app.ultron.assistant.ui.hub.HubScreen
import app.ultron.assistant.ui.lists.ListsScreen
import app.ultron.assistant.ui.messages.MessagesScreen
import app.ultron.assistant.ui.offline.HearingTestScreen
import app.ultron.assistant.ui.offline.OfflineScreen
import app.ultron.assistant.ui.settings.AlertsScreen
import app.ultron.assistant.ui.settings.BrainScreen
import app.ultron.assistant.ui.settings.ControlScreen
import app.ultron.assistant.ui.settings.ControlTestScreen
import app.ultron.assistant.ui.settings.CorePreviewScreen
import app.ultron.assistant.ui.settings.DictationScreen
import app.ultron.assistant.ui.settings.GuideScreen
import app.ultron.assistant.ui.settings.InfoScreen
import app.ultron.assistant.ui.settings.LockScreen
import app.ultron.assistant.ui.settings.MemoryScreen
import app.ultron.assistant.ui.translate.TranslateScreen
import app.ultron.assistant.ui.settings.PermissionsScreen
import app.ultron.assistant.ui.settings.PrivacyScreen
import app.ultron.assistant.ui.settings.SettingsScreen
import app.ultron.assistant.ui.settings.UpdatesScreen
import app.ultron.assistant.ui.settings.VoiceScreen
import app.ultron.assistant.ui.settings.WakeScreen
import kotlinx.coroutines.flow.StateFlow

private enum class Tab(val route: String, @param:StringRes val label: Int, @param:DrawableRes val icon: Int) {
    CHAT("chat", R.string.tab_chat, R.drawable.ic_chat),
    MESSAGES("messages", R.string.tab_messages, R.drawable.ic_messages),
    SMART_HUB("smart_hub", R.string.tab_smart_hub, R.drawable.ic_home),
    LISTS("lists", R.string.tab_lists, R.drawable.ic_lists),
    MIND("mind", R.string.tab_mind, R.drawable.ic_mind),
    SETTINGS("settings", R.string.tab_settings, R.drawable.ic_settings),
}

private const val HUB_MAIN = "smart_hub/main"
private const val HUB_CONNECT = "smart_hub/connect"
private const val HUB_SCENES = "smart_hub/scenes"
private const val HUB_DEVICE = "smart_hub/device"
private fun hubDevice(key: String) = "$HUB_DEVICE/${android.net.Uri.encode(key)}"

private const val CHAT_MAIN = "chat/main"
private const val CHAT_HISTORY = "chat/history"
private const val CHAT_CAPABILITIES = "chat/capabilities"

/** Screens that a command can open, by the names used in the phrase files. */
private val SCREENS = mapOf(
    "lists" to Tab.LISTS.route, "ultron_settings" to Tab.SETTINGS.route, "messages" to Tab.MESSAGES.route, "mind" to Tab.MIND.route, "chat" to CHAT_MAIN,
    "history" to CHAT_HISTORY, "translate" to SettingsRoute.TRANSLATE, "offline" to SettingsRoute.OFFLINE, "updates" to SettingsRoute.UPDATES, "routines" to SettingsRoute.ROUTINES, "profiles" to SettingsRoute.PROFILES,
    "backup" to SettingsRoute.BACKUP, "feedback" to SettingsRoute.FEEDBACK, "capabilities" to CHAT_CAPABILITIES,
)

/** Their own routes, below the tabs, so that Back returns to where the user came from. */
private const val SAVED = "saved"
private const val LOOK = "look"
private const val CATCH_UP = "catch_up"

object SettingsRoute {
    const val BRAIN = "settings/brain"
    const val OFFLINE = "settings/offline"
    const val HEARING_TEST = "settings/hearing_test"
    const val VOICE = "settings/voice"
    const val ROUTINES = "settings/routines"
    const val PROACTIVE = "settings/proactive"
    const val PROFILES = "settings/profiles"
    const val BACKUP = "settings/backup"
    const val FEEDBACK = "settings/feedback"
    const val PERSONALITY = "settings/personality"
    const val PHONE_TEST = "settings/phone_test"
    const val WAKE = "settings/wake"
    const val DICTATION = "settings/dictation"
    const val LOCK = "settings/lock"
    const val INFO = "settings/info"
    const val TRANSLATE = "settings/translate"
    const val CONTROL = "settings/control"
    const val CONTROL_TESTS = "settings/control_tests"
    const val ALERTS = "settings/alerts"
    const val MEMORY = "settings/memory"
    const val PRIVACY = "settings/privacy"
    const val MAIN = "settings/main"
    const val PERMISSIONS = "settings/permissions"
    const val GUIDE = "settings/guide"
    const val UPDATES = "settings/updates"
    const val CORE = "settings/core"
    const val EXTRAS = "settings/extras"
    const val HELPER = "settings/helper"
}

/** Every screen, for the test that opens all of them inside Android. */
internal val ALL_SCREENS = listOf(
    CHAT_MAIN, CHAT_HISTORY, CHAT_CAPABILITIES, Tab.MESSAGES.route, HUB_MAIN, HUB_CONNECT, HUB_SCENES, Tab.LISTS.route, Tab.MIND.route, SettingsRoute.MAIN, SettingsRoute.BRAIN, SettingsRoute.OFFLINE,
    SettingsRoute.HEARING_TEST, SettingsRoute.VOICE, SettingsRoute.PERSONALITY, SettingsRoute.ROUTINES, SettingsRoute.PROACTIVE, SettingsRoute.PROFILES, SettingsRoute.BACKUP, SettingsRoute.FEEDBACK, SettingsRoute.PHONE_TEST, SettingsRoute.WAKE,
    SettingsRoute.DICTATION, SettingsRoute.LOCK, SettingsRoute.INFO, SettingsRoute.TRANSLATE, SettingsRoute.CONTROL, SettingsRoute.CONTROL_TESTS, SettingsRoute.ALERTS, SettingsRoute.MEMORY,
    SettingsRoute.PRIVACY, SettingsRoute.PERMISSIONS, SettingsRoute.GUIDE, SettingsRoute.UPDATES, SettingsRoute.CORE, SettingsRoute.EXTRAS, SettingsRoute.HELPER, "taught", "abilities", "unable", "phrases", "driving", "drive_settings", "caller", "side_key", "transit", "games", "friends", "snippets", "scheduled", "sleep_times", "data_use", "translate_from", "usual_apps", "stickers", "files", "held", "quiet", "replies", "looks", "persona", "saidnames", "notes", "qr", "events", "own_wake", "own_voice", "dates", "habits", "levels", "diary", "relatives", SAVED, LOOK, CATCH_UP,
)

@Composable
fun UltronRoot(wanted: StateFlow<String?>, onShown: () -> Unit) {
    val nav = rememberNavController()
    val screen by wanted.collectAsStateWithLifecycle()
    LaunchedEffect(screen) {
        screen?.let { name -> SCREENS[name] ?: name.takeIf { it.startsWith("device:") }?.let { hubDevice(it.removePrefix("device:")) } ?: name.takeIf { it in ALL_SCREENS } }?.let { nav.navigate(it) { launchSingleTop = true } }
        onShown()
    }
    val entry by nav.currentBackStackEntryAsState()
    val currentTab = entry?.destination?.route?.substringBefore('/')

    Scaffold(
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                val big = app.ultron.assistant.ui.theme.LocalLook.current.big
                // The other two stand on the first screen then.
                Tab.entries.filter { !big || it != Tab.SMART_HUB && it != Tab.MIND }.forEach { tab ->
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
                        label = {
                            // Six labels share one line, so large text shrinks here instead of being cut off.
                            Text(stringResource(tab.label), textAlign = TextAlign.Center, maxLines = 1, softWrap = false, autoSize = TextAutoSize.StepBased(6.sp, MaterialTheme.typography.labelMedium.fontSize, 0.5.sp))
                        },
                    )
                }
            }
        },
    ) { padding ->
        val context = androidx.compose.ui.platform.LocalContext.current
        val cinema = app.ultron.assistant.ui.theme.LocalLook.current.cinema && Cinema.allowed(context)
        val usual = 700
        NavHost(
            nav, Tab.CHAT.route, Modifier.padding(padding).consumeWindowInsets(padding),
            enterTransition = { if (cinema) Cinema.enter(true) else fadeIn(tween(usual)) }, exitTransition = { if (cinema) Cinema.exit(true) else fadeOut(tween(usual)) },
            popEnterTransition = { if (cinema) Cinema.enter(false) else fadeIn(tween(usual)) }, popExitTransition = { if (cinema) Cinema.exit(false) else fadeOut(tween(usual)) },
        ) {
            navigation(startDestination = CHAT_MAIN, route = Tab.CHAT.route) {
                composable(CHAT_MAIN) {
                    ChatScreen(
                        openHistory = { nav.navigate(CHAT_HISTORY) { launchSingleTop = true } },
                        openPermissions = { nav.navigate(SettingsRoute.PERMISSIONS) { launchSingleTop = true } },
                        openCamera = { nav.navigate(LOOK) { launchSingleTop = true } },
                        open = { route -> nav.navigate(route) { launchSingleTop = true } },
                    )
                }
                composable(CHAT_CAPABILITIES) { CapabilitiesScreen(onBack = { nav.popBackStack() }) }
                composable(CHAT_HISTORY) { HistoryScreen(onBack = { nav.popBackStack() }) }
            }
            composable("held") { app.ultron.assistant.ui.messages.HeldScreen({ nav.popBackStack() }) }
            composable("notes") { app.ultron.assistant.ui.notes.NotesScreen({ nav.popBackStack() }) }
            composable("levels") { app.ultron.assistant.ui.levels.LevelsScreen({ nav.popBackStack() }) }
            composable("habits") { app.ultron.assistant.ui.habits.HabitsScreen({ nav.popBackStack() }) }
            composable("own_voice") { app.ultron.assistant.ui.settings.OwnVoiceScreen({ nav.popBackStack() }) }
            composable("sleep_times") { app.ultron.assistant.ui.settings.SleepTimesScreen({ nav.popBackStack() }) }
            composable("data_use") { app.ultron.assistant.ui.settings.DataUseScreen({ nav.popBackStack() }) }
            composable("translate_from") { app.ultron.assistant.ui.settings.TranslateFromScreen({ nav.popBackStack() }) }
            composable("scheduled") { app.ultron.assistant.ui.settings.ScheduledScreen({ nav.popBackStack() }) }
            composable("snippets") { app.ultron.assistant.ui.settings.SnippetsScreen({ nav.popBackStack() }) }
            composable("usual_apps") { app.ultron.assistant.ui.settings.UsualAppsScreen({ nav.popBackStack() }) }
            composable("stickers") { app.ultron.assistant.ui.stickers.StickersScreen({ nav.popBackStack() }) }
            composable("dates") { app.ultron.assistant.ui.settings.DatesScreen({ nav.popBackStack() }) }
            composable("own_wake") { app.ultron.assistant.ui.settings.OwnWakeScreen({ nav.popBackStack() }) }
            composable("events") { app.ultron.assistant.ui.events.EventsScreen({ nav.popBackStack() }) }
            composable("qr") { app.ultron.assistant.ui.qr.QrScreen({ nav.popBackStack() }) }
            composable("diary") { app.ultron.assistant.ui.notes.DiaryScreen({ nav.popBackStack() }) }
            composable("relatives") { app.ultron.assistant.ui.notes.RelativesScreen({ nav.popBackStack() }) }
            composable("persona") { app.ultron.assistant.ui.looks.OwnPersonaScreen({ nav.popBackStack() }) }
            composable("saidnames") { app.ultron.assistant.ui.people.SaidNamesScreen({ nav.popBackStack() }) }
            composable("looks") { app.ultron.assistant.ui.looks.ThemeStudioScreen({ nav.popBackStack() }) }
            composable("quiet") { app.ultron.assistant.ui.messages.QuietScreen({ nav.popBackStack() }) }
            composable("replies") { app.ultron.assistant.ui.messages.RepliesScreen({ nav.popBackStack() }) }
            composable("files") { app.ultron.assistant.ui.files.FilesScreen({ nav.popBackStack() }) }
            composable(SAVED) { app.ultron.assistant.ui.saved.SavedScreen({ nav.popBackStack() }) }
            composable(LOOK) { app.ultron.assistant.ui.look.LookScreen({ nav.popBackStack() }, { nav.navigate("events") { launchSingleTop = true } }) }
            composable(CATCH_UP) { app.ultron.assistant.ui.messages.CatchUpScreen({ nav.popBackStack() }) }
            composable(Tab.MESSAGES.route) { MessagesScreen(openPermissions = { nav.navigate(SettingsRoute.PERMISSIONS) { launchSingleTop = true } }) }
            navigation(startDestination = HUB_MAIN, route = Tab.SMART_HUB.route) {
                val back: () -> Unit = { nav.popBackStack() }
                composable(HUB_MAIN) { HubScreen(openDevice = { nav.navigate(hubDevice(it)) }, openConnect = { nav.navigate(HUB_CONNECT) }, openScenes = { nav.navigate(HUB_SCENES) }) }
                composable(HUB_CONNECT) { HubConnectScreen(back) }
                composable(HUB_SCENES) { HubScenesScreen(back) }
                composable("$HUB_DEVICE/{key}") { HubDeviceScreen(it.arguments?.getString("key").orEmpty(), back) }
            }
            composable(Tab.LISTS.route) {
                ListsScreen(openPermissions = { nav.navigate(SettingsRoute.PERMISSIONS) { launchSingleTop = true } })
            }
            composable(Tab.MIND.route) { app.ultron.assistant.ui.mind.MindScreen(open = { nav.navigate(it) { launchSingleTop = true } }) }
            navigation(startDestination = SettingsRoute.MAIN, route = Tab.SETTINGS.route) {
                val back: () -> Unit = { nav.popBackStack() }
                composable(SettingsRoute.MAIN) { SettingsScreen(open = { nav.navigate(it) { launchSingleTop = true } }) }
                composable(SettingsRoute.BRAIN) { BrainScreen(back) }
                composable(SettingsRoute.OFFLINE) { OfflineScreen(back, { nav.navigate(SettingsRoute.HEARING_TEST) }) }
                composable(SettingsRoute.HEARING_TEST) { HearingTestScreen(back) }
                composable(SettingsRoute.ROUTINES) { RoutinesScreen(back, openPermissions = { nav.navigate(SettingsRoute.PERMISSIONS) }) }
                composable(SettingsRoute.PROACTIVE) { ProactiveScreen(back) }
                composable(SettingsRoute.PROFILES) { ProfilesScreen(back, openOffline = { nav.navigate(SettingsRoute.OFFLINE) }) }
                composable(SettingsRoute.BACKUP) { BackupScreen(back) }
                composable(SettingsRoute.FEEDBACK) { FeedbackScreen(back) }
                composable(SettingsRoute.PHONE_TEST) { PhoneTestScreen(back, open = { nav.navigate(it) { launchSingleTop = true } }) }
                composable(SettingsRoute.VOICE) { VoiceScreen(back) }
                composable(SettingsRoute.PERSONALITY) { app.ultron.assistant.ui.settings.PersonalityScreen(back, nav::navigate) }
                composable(SettingsRoute.WAKE) { WakeScreen(back, openPermissions = { nav.navigate(SettingsRoute.PERMISSIONS) }, openOwn = { nav.navigate("own_wake") }) }
                composable(SettingsRoute.DICTATION) { DictationScreen(back, openPermissions = { nav.navigate(SettingsRoute.PERMISSIONS) }) }
                composable(SettingsRoute.LOCK) { LockScreen(back) }
                composable(SettingsRoute.INFO) { InfoScreen(back) }
                composable(SettingsRoute.TRANSLATE) { TranslateScreen(back) }
                composable(SettingsRoute.CONTROL) { ControlScreen(back, openTests = { nav.navigate(SettingsRoute.CONTROL_TESTS) { launchSingleTop = true } }) }
                composable(SettingsRoute.CONTROL_TESTS) { ControlTestScreen(back) }
                composable(SettingsRoute.ALERTS) { AlertsScreen(back) }
                composable(SettingsRoute.MEMORY) { MemoryScreen(back) }
                composable(SettingsRoute.PRIVACY) { PrivacyScreen(back) }
                composable(SettingsRoute.PERMISSIONS) { PermissionsScreen(back) }
                composable(SettingsRoute.GUIDE) { GuideScreen(back) }
                composable(SettingsRoute.UPDATES) { UpdatesScreen(back) }
                composable("friends") { app.ultron.assistant.ui.friends.FriendsScreen(back) }
                composable("games") { app.ultron.assistant.ui.game.GamesScreen(back) }
                composable("transit") { app.ultron.assistant.ui.transit.TransitScreen(back) }
                composable("abilities") { app.ultron.assistant.ui.general.AbilitiesScreen(back, openChat = { nav.navigate(CHAT_MAIN) { launchSingleTop = true } }) }
                composable("driving") { app.ultron.assistant.ui.drive.DrivingScreen(back) }
                composable("drive_settings") { app.ultron.assistant.ui.drive.DrivingSettingsScreen(back, open = { nav.navigate(it) { launchSingleTop = true } }) }
                composable("caller") { app.ultron.assistant.ui.drive.CallerScreen(back, open = { nav.navigate(it) { launchSingleTop = true } }) }
                composable("side_key") { app.ultron.assistant.ui.drive.SideKeyScreen(back) }
                composable("phrases") { app.ultron.assistant.ui.general.PhrasesScreen(back) }
                composable("unable") { app.ultron.assistant.ui.general.UnableScreen(back) }
                composable("taught") { app.ultron.assistant.ui.teach.TaughtScreen(back) }
                composable(SettingsRoute.HELPER) { app.ultron.assistant.ui.settings.HelperScreen(back, open = { nav.navigate(it) { launchSingleTop = true } }) }
                composable(SettingsRoute.EXTRAS) { app.ultron.assistant.ui.settings.ExtrasScreen(back, open = { nav.navigate(it) { launchSingleTop = true } }) }
                composable(SettingsRoute.CORE) { CorePreviewScreen(back) }
            }
        }
        LeadingGlow(entry?.destination?.route, cinema, Modifier.padding(padding).fillMaxSize())
    }
}
