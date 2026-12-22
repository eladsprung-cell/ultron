package app.ultron.assistant.core.hub

import app.ultron.assistant.core.action.LocalizedText

/** The ways to reach devices. Every way gives the same [HubDevice], so the rest of the app does not care which one it is. */
enum class HubSource(val label: LocalizedText) {
    HOME_ASSISTANT(LocalizedText("Home Assistant", "Home Assistant")),
    SWITCHER(LocalizedText("סוויצ'ר", "Switcher")),
    SHELLY(LocalizedText("Shelly", "Shelly")),
    WLED(LocalizedText("WLED", "WLED")),
    DEMO(LocalizedText("הדגמה", "Demo")),
}

/** [words] are what people call this kind, one device or many. */
enum class DeviceKind(val label: LocalizedText, val one: List<String>, val many: List<String> = emptyList()) {
    LIGHT(LocalizedText("אור", "Light"), listOf("light", "lamp", "אור", "מנורה", "תאורה", "נורה"), listOf("lights", "lamps", "lighting", "אורות", "מנורות", "נורות")),
    PLUG(LocalizedText("שקע או מתג", "Plug or switch"), listOf("plug", "socket", "outlet", "switch", "שקע", "מתג", "תקע"), listOf("plugs", "sockets", "switches", "שקעים", "מתגים")),
    BOILER(LocalizedText("דוד", "Water heater"), listOf("boiler", "water heater", "דוד", "בוילר", "דוד המים")),
    CLIMATE(LocalizedText("מזגן", "Air conditioner"), listOf("ac", "air conditioner", "air conditioning", "aircon", "thermostat", "heating", "מזגן", "תרמוסטט", "חימום"), listOf("air conditioners", "מזגנים")),
    FAN(LocalizedText("מאוורר", "Fan"), listOf("fan", "מאוורר"), listOf("fans", "מאווררים")),
    COVER(LocalizedText("תריס או וילון", "Blind"), listOf("blind", "shutter", "curtain", "shade", "תריס", "וילון"), listOf("blinds", "shutters", "curtains", "shades", "תריסים", "וילונות")),
    GATE(LocalizedText("שער או דלת", "Gate or door"), listOf("gate", "garage", "garage door", "שער", "חניה", "מוסך"), listOf("gates", "שערים")),
    LOCK(LocalizedText("מנעול", "Lock"), listOf("lock", "door", "front door", "מנעול", "דלת", "דלת הכניסה"), listOf("locks", "doors", "מנעולים", "דלתות")),
    ALARM(LocalizedText("אזעקה", "Alarm"), listOf("alarm system", "security system", "house alarm", "אזעקה", "מערכת האזעקה", "אזעקת הבית")),
    TV(LocalizedText("טלוויזיה או רמקול", "TV or speaker"), listOf("tv", "television", "speaker", "טלוויזיה", "טלויזיה", "רמקול"), listOf("tvs", "speakers", "טלוויזיות", "רמקולים")),
    VACUUM(LocalizedText("שואב אבק", "Vacuum"), listOf("vacuum", "robot", "robot vacuum", "שואב", "שואב אבק", "רובוט", "שואב רובוטי")),
    CAMERA(LocalizedText("מצלמה", "Camera"), listOf("camera", "מצלמה"), listOf("cameras", "מצלמות")),
    SENSOR(LocalizedText("חיישן", "Sensor"), listOf("sensor", "חיישן"), listOf("sensors", "חיישנים")),
    SCENE(LocalizedText("סצנה או תסריט", "Scene or script"), listOf("scene", "script", "סצנה", "תסריט")),
    OTHER(LocalizedText("מכשיר", "Device"), listOf("device", "מכשיר"), listOf("devices", "מכשירים")),
}

/** What can be done with a device. The value of an [Order] depends on the feature. */
enum class Feature { POWER, BRIGHTNESS, COLOR, TEMPERATURE, MODE, OPEN, POSITION, LOCK, ARM, PRESS, VOLUME, PLAY, CLEAN, OPTION, PICTURE }

data class Order(val feature: Feature, val value: String)

/** [on] is null when the device did not say. It is never guessed. */
data class HubDevice(
    val source: HubSource,
    /** The name the source uses, such as "light.kitchen". */
    val address: String,
    val name: String,
    val kind: DeviceKind,
    val room: String? = null,
    val on: Boolean? = null,
    val status: LocalizedText,
    val features: Set<Feature> = emptySet(),
    /** Now-values of the features: brightness, temperature and so on. */
    val values: Map<Feature, String> = emptyMap(),
    /** For MODE and OPTION. */
    val options: List<String> = emptyList(),
    val facts: List<LocalizedText> = emptyList(),
    val reachable: Boolean = true,
    /** Technical parts of a device. Shown under "show everything". */
    val minor: Boolean = false,
    /** Why there are no controls, when there is a reason. */
    val limit: LocalizedText? = null,
) {
    val key get() = "${source.name}:$address"

    /** Opens a way into the home. Always needs an unlocked phone and a yes. */
    fun isSensitive(order: Order): Boolean {
        val entry = kind == DeviceKind.GATE || kind == DeviceKind.LOCK || kind == DeviceKind.ALARM || ENTRY.containsMatchIn(name)
        return when (order.feature) {
            Feature.LOCK -> order.value == "unlock"
            Feature.ARM -> order.value == "disarm"
            Feature.OPEN -> order.value == "open" && entry
            Feature.POSITION -> entry
            // A relay called "gate" or a script called "open the door" does the same thing as a lock.
            Feature.POWER, Feature.PRESS, Feature.OPTION -> entry
            else -> false
        }
    }

    private companion object {
        val ENTRY = Regex("""\b(gate|door|garage|lock|unlock|alarm|disarm|entrance|buzzer|intercom)\b|שער|דלת|מנעול|אזעקה|אינטרקום|חניה|כניסה""", RegexOption.IGNORE_CASE)
    }
}

/** Why something did not work, in words for the user. */
enum class HubProblem(val text: LocalizedText) {
    UNREACHABLE(LocalizedText("אין תשובה. כדאי לבדוק שהטלפון מחובר לאותה רשת Wi-Fi ושהמכשיר דולק.", "No answer. Check that the phone is on the same Wi-Fi and that the device has power.")),
    SIGN_IN(LocalizedText("צריך להתחבר מחדש.", "You need to connect again.")),
    REFUSED(LocalizedText("המכשיר סירב לפקודה.", "The device refused.")),
    PASSWORD(LocalizedText("המכשיר מוגן בסיסמה, ואולטרון לא מטפל בסיסמאות. אפשר לחבר אותו דרך Home Assistant.", "The device has a password, and Ultron does not handle passwords. Connect it through Home Assistant.")),
    UNSUPPORTED(LocalizedText("המכשיר לא יודע לעשות את זה.", "The device cannot do that.")),
}

class HubException(val problem: HubProblem) : Exception(problem.name)

/** One way to reach devices. */
interface HubRoute {
    val source: HubSource
    /** False when the user has not connected it. */
    fun connected(): Boolean
    suspend fun devices(): List<HubDevice>
    suspend fun run(device: HubDevice, order: Order)
    suspend fun picture(device: HubDevice): ByteArray? = null
}

internal fun onOff(on: Boolean?) = when (on) {
    true -> LocalizedText("דולק", "On")
    false -> LocalizedText("כבוי", "Off")
    null -> LocalizedText("לא ידוע", "Unknown")
}
