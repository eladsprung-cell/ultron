package app.ultron.assistant.core.looks

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.action.Gate
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.chat.SpokenTexts
import app.ultron.assistant.core.handy.Levels
import app.ultron.assistant.core.routine.AlertBox
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.settings.UltronSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** [alias] is the name in the manifest. The names never change, because the home screen remembers them. */
enum class Icon(val alias: String) {
    NORMAL("MainActivity"), HANUKKAH("icon.Hanukkah"), PURIM("icon.Purim"), PASSOVER("icon.Passover"), INDEPENDENCE("icon.Independence"), NEW_YEAR("icon.NewYear"), BIRTHDAY("icon.Birthday"),
    LEVEL_FIVE("icon.LevelFive"), LEVEL_TEN("icon.LevelTen"),
}

/** Changes the app's icon on holidays and at two levels. Android may close the app or move the icon then, so it waits until Ultron is not in use. */
@Singleton
class AppIcon @Inject constructor(@param:ApplicationContext private val context: Context, private val settings: SettingsStore, private val gate: Gate, private val device: DeviceState, private val box: AlertBox, private val texts: SpokenTexts) {
    private val file = context.getSharedPreferences("app_icon", Context.MODE_PRIVATE)

    suspend fun look() {
        val set = settings.current()
        val wanted = if (gate.kids) Icon.NORMAL else wanted(set, LocalDate.now())
        val now = Icon.entries.find { it.name == file.getString("icon", null) } ?: Icon.NORMAL
        if (wanted == now || inUse()) return
        val packages = context.packageManager
        fun turn(icon: Icon, on: Boolean) = packages.setComponentEnabledSetting(
            ComponentName(context.packageName, "$NAMES.${icon.alias}"), if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP,
        )
        // The new one first. There must never be a moment without any icon.
        turn(wanted, true)
        Icon.entries.filter { it != wanted }.forEach { turn(it, false) }
        file.edit().putString("icon", wanted.name).apply()
        if (!file.getBoolean("told", false)) {
            file.edit().putBoolean("told", true).apply()
            box.show("icon", LocalizedText(
                "החלפתי את סמל האפליקציה. אם הוא זז או נעלם ממסך הבית, הוא נמצא ברשימת האפליקציות. אפשר לכבות בהגדרות > תוספות חכמות.",
                "I changed the app's icon. If it moved or left the home screen, it is in the list of apps. You can turn this off in Settings > Smart extras.",
            ).inLanguage(texts.screenLanguage), sound = false)
        }
    }

    /** On the screen, or in the middle of talking. */
    private fun inUse(): Boolean {
        val me = ActivityManager.RunningAppProcessInfo().also(ActivityManager::getMyMemoryState)
        return !device.isLocked() && me.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }

    companion object {
        /** The names of the app's parts, which stay the same also when a build has another package name. */
        private const val NAMES = "app.ultron.assistant"
        fun wanted(settings: UltronSettings, day: LocalDate): Icon {
            if (!settings.iconFollows) return Icon.NORMAL
            Festivals.today(settings.copy(holidayLooks = true), day)?.let { return Icon.valueOf(it.holiday.name) }
            val level = if (settings.levels) Levels.read(settings.levelScore).level else 0
            return if (level >= 10) Icon.LEVEL_TEN else if (level >= 5) Icon.LEVEL_FIVE else Icon.NORMAL
        }
    }
}
