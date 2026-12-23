package app.ultron.assistant.core.permission

import android.Manifest
import androidx.annotation.StringRes
import app.ultron.assistant.R

/** The stage this build contains. Permissions of later stages are listed, but never requested. */
const val CURRENT_STAGE = 12

/** Every permission Ultron will ever ask for, and the stage whose features first need it. */
enum class AppPermission(
    val stage: Int,
    @param:StringRes val title: Int,
    @param:StringRes val reason: Int,
    /** Asked for with Android's own dialog. The others are switched on in a settings screen. */
    val runtime: List<String> = emptyList(),
) {
    INSTALL_UPDATES(0, R.string.perm_install_title, R.string.perm_install_reason),
    MICROPHONE(1, R.string.perm_microphone_title, R.string.perm_microphone_reason, listOf(Manifest.permission.RECORD_AUDIO)),
    NOTIFICATIONS(2, R.string.perm_notifications_title, R.string.perm_notifications_reason),
    EXACT_ALARMS(2, R.string.perm_alarms_title, R.string.perm_alarms_reason),
    BATTERY(2, R.string.perm_battery_title, R.string.perm_battery_reason),
    ACCESSIBILITY(2, R.string.perm_accessibility_title, R.string.perm_accessibility_reason),
    CONTACTS(2, R.string.perm_contacts_title, R.string.perm_contacts_reason, listOf(Manifest.permission.READ_CONTACTS)),
    CONTACTS_WRITE(12, R.string.perm_contacts_write_title, R.string.perm_contacts_write_reason, listOf(Manifest.permission.WRITE_CONTACTS)),
    PHONE(2, R.string.perm_phone_title, R.string.perm_phone_reason, listOf(Manifest.permission.CALL_PHONE)),
    CALLS(2, R.string.perm_calls_title, R.string.perm_calls_reason, listOf(Manifest.permission.ANSWER_PHONE_CALLS)),
    CALL_LOG(12, R.string.perm_calllog_title, R.string.perm_calllog_reason, listOf(Manifest.permission.READ_CALL_LOG)),
    DO_NOT_DISTURB(2, R.string.perm_dnd_title, R.string.perm_dnd_reason),
    SYSTEM_SETTINGS(2, R.string.perm_system_title, R.string.perm_system_reason),
    OVERLAY(3, R.string.perm_overlay_title, R.string.perm_overlay_reason),
    FULL_SCREEN(2, R.string.perm_fullscreen_title, R.string.perm_fullscreen_reason),
    BLUETOOTH(11, R.string.perm_bluetooth_title, R.string.perm_bluetooth_reason, listOf(Manifest.permission.BLUETOOTH_CONNECT)),
    NOTIFICATION_ACCESS(5, R.string.perm_notif_access_title, R.string.perm_notif_access_reason),
    SMS(5, R.string.perm_sms_title, R.string.perm_sms_reason, listOf(Manifest.permission.SEND_SMS, Manifest.permission.READ_SMS)),
    LOCATION(7, R.string.perm_location_title, R.string.perm_location_reason, listOf(Manifest.permission.ACCESS_COARSE_LOCATION)),
    LOCATION_ALWAYS(11, R.string.perm_place_title, R.string.perm_place_reason),
    CALENDAR(7, R.string.perm_calendar_title, R.string.perm_calendar_reason, listOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)),
    PHOTOS(
        12, R.string.perm_photos_title, R.string.perm_photos_reason,
        if (android.os.Build.VERSION.SDK_INT >= 34) listOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        else if (android.os.Build.VERSION.SDK_INT >= 33) listOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO) else listOf(Manifest.permission.READ_EXTERNAL_STORAGE),
    ),
    MUSIC(12, R.string.perm_music_title, R.string.perm_music_reason, listOf(if (android.os.Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE)),
    USAGE(12, R.string.perm_usage_title, R.string.perm_usage_reason),
    LOCAL_NETWORK(9, R.string.perm_network_title, R.string.perm_network_reason, listOf("android.permission.ACCESS_LOCAL_NETWORK")),
}

enum class PermissionStatus { ON, OFF, NOT_NEEDED_YET }
