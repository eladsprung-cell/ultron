package app.ultron.assistant.core.helper

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.os.BatteryManager
import android.os.PowerManager
import android.provider.ContactsContract
import app.ultron.assistant.core.brain.BrainEvent
import app.ultron.assistant.core.brain.BrainException
import app.ultron.assistant.core.brain.BrainRequest
import app.ultron.assistant.core.brain.BrainTurn
import app.ultron.assistant.core.offline.LocalBrain
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** What the phone is doing, as far as the helper must know. */
interface Surroundings {
    val awake: Boolean
    val hot: Boolean
    val lowBattery: Boolean
    /** A call, a game, a video or navigation: no bubble now. */
    fun busy(app: String): Boolean
    fun saveContact(number: String)
}

class AndroidSurroundings @Inject constructor(@param:ApplicationContext private val context: Context) : Surroundings {
    private val power get() = context.getSystemService(PowerManager::class.java)
    override val awake get() = power.isInteractive
    override val hot get() = power.currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE
    override val lowBattery get() = power.isPowerSaveMode || context.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) < 30

    override fun busy(app: String): Boolean {
        val audio = context.getSystemService(AudioManager::class.java)
        if (audio.mode != AudioManager.MODE_NORMAL) return true
        if (NAVIGATION.containsMatchIn(app)) return true
        val kind = runCatching { context.packageManager.getApplicationInfo(app, 0).category }.getOrDefault(ApplicationInfo.CATEGORY_UNDEFINED)
        if (kind == ApplicationInfo.CATEGORY_GAME) return true
        val sideways = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        return audio.isMusicActive && (sideways || kind == ApplicationInfo.CATEGORY_VIDEO)
    }

    override fun saveContact(number: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI).putExtra(ContactsContract.Intents.Insert.PHONE, number).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    private companion object { val NAVIGATION = Regex("""waze|\.maps(?:\.|$)|moovit|navigation""", RegexOption.IGNORE_CASE) }
}

/** The small model on the phone, for one short question. Null when it is not installed or has no answer. */
fun interface SmallModel { suspend fun ask(question: String): String? }

class PhoneSmallModel @Inject constructor(private val brain: LocalBrain) : SmallModel {
    override suspend fun ask(question: String): String? {
        if (!brain.ready) return null
        val answer = StringBuilder()
        return try {
            brain.reply(BrainRequest("Answer with one line only.", listOf(BrainTurn(true, question)), emptyList())) { _, _ -> "" }.collect { if (it is BrainEvent.Text) answer.append(it.text) }
            answer.toString()
        } catch (_: BrainException) { null }
    }
}
