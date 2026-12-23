package app.ultron.assistant.core.control

import android.provider.Settings
import app.ultron.assistant.core.action.LocalizedText

/** A switch in the phone's own settings that Android does not let an app change directly. */
enum class PhoneSwitch(val key: String, val hebrew: String, val english: String, val pages: List<String>, val names: List<String>, val main: Boolean, private val asks: (Boolean) -> Boolean = { false }) {
    WIFI("wifi", "Wi-Fi", "Wi-Fi", listOf(Settings.ACTION_WIFI_SETTINGS), listOf("Wi-Fi", "WiFi", "WLAN"), true, { on -> !on }),
    BLUETOOTH("bluetooth", "Bluetooth", "Bluetooth", listOf(Settings.ACTION_BLUETOOTH_SETTINGS), listOf("Bluetooth"), true),
    MOBILE_DATA("mobile_data", "נתונים ניידים", "Mobile data", listOf("android.settings.DATA_USAGE_SETTINGS", Settings.ACTION_WIRELESS_SETTINGS), listOf("Mobile data", "נתונים ניידים", "נתונים סלולריים"), false, { on -> !on }),
    AIRPLANE("airplane", "מצב טיסה", "Airplane mode", listOf(Settings.ACTION_AIRPLANE_MODE_SETTINGS), listOf("Airplane mode", "Flight mode", "Aeroplane mode", "מצב טיסה"), false, { true }),
    HOTSPOT("hotspot", "נקודה חמה", "Mobile hotspot", listOf("android.settings.TETHER_SETTINGS", Settings.ACTION_WIRELESS_SETTINGS), listOf("Mobile Hotspot", "Wi-Fi hotspot", "Hotspot", "נקודה חמה ניידת", "נקודה חמה", "נקודת גישה ניידת"), false, { true }),
    NFC("nfc", "NFC", "NFC", listOf(Settings.ACTION_NFC_SETTINGS), listOf("NFC and contactless payments", "NFC"), true),
    DARK("dark_mode", "מצב כהה", "Dark mode", listOf(Settings.ACTION_DISPLAY_SETTINGS), listOf("Dark mode", "Dark theme", "Dark", "מצב כהה", "כהה"), false),
    POWER_SAVING("power_saving", "חיסכון בסוללה", "Power saving", listOf(Settings.ACTION_BATTERY_SAVER_SETTINGS), listOf("Power saving", "Battery Saver", "חיסכון בסוללה", "חיסכון בצריכת חשמל"), true),
    LOCATION("location", "מיקום", "Location", listOf(Settings.ACTION_LOCATION_SOURCE_SETTINGS), listOf("Location", "Use location", "מיקום"), true),
    ;

    val said get() = LocalizedText(hebrew, english)
    /** It can cut the user off from calls or the internet, or open the phone to others. */
    fun asks(on: Boolean) = asks.invoke(on)

    /** The switch on this screen: its own label, else the one in the same row, else the big one at the top of its own page. */
    fun find(view: ScreenView): ScreenItem? {
        val switches = view.items.filter { it.checked != null }
        fun named(item: ScreenItem) = names.any { name -> item.label.equals(name, true) || item.label.startsWith("$name,", true) || item.label.startsWith("$name ", true) && main }
        switches.firstOrNull(::named)?.let { return it }
        view.items.filter(::named).forEach { row -> switches.firstOrNull { (it.top + it.bottom) / 2 in row.top..row.bottom }?.let { return it } }
        return if (main) switches.minByOrNull { it.top }?.takeIf { it.label.isBlank() || it.label.lowercase() in ONLY_STATE } else null
    }

    companion object {
        private val ONLY_STATE = setOf("on", "off", "פועל", "מופעל", "כבוי", "מושבת")
        fun of(key: String) = entries.find { it.key == key }
    }
}
