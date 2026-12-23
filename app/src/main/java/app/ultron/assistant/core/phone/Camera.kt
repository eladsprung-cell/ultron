package app.ultron.assistant.core.phone

import android.content.Context
import android.content.Intent
import android.provider.MediaStore
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.chat.SpokenTexts
import app.ultron.assistant.core.dictation.Spot
import app.ultron.assistant.core.dictation.spot
import app.ultron.assistant.core.messages.everything
import app.ultron.assistant.core.routine.AlertBox
import app.ultron.assistant.core.speech.Speaker
import app.ultron.assistant.core.speech.awaitQuiet
import app.ultron.assistant.di.MainScope
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The phone's own camera app, seen from outside. Ultron has no camera permission of his own. */
interface CameraScreen {
    val ready: Boolean
    fun open(video: Boolean, front: Boolean): Boolean
    /** The buttons, only while the camera app is in front. */
    fun spots(): List<Spot>
    fun press(spot: Spot): Boolean
}

class AndroidCameraScreen @Inject constructor(@param:ApplicationContext private val context: Context, private val screen: ScreenControl) : CameraScreen {
    override val ready get() = screen.ready
    private fun intent(video: Boolean) = Intent(if (video) MediaStore.INTENT_ACTION_VIDEO_CAMERA else MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
    /** Every app that Android itself lists as a camera. */
    private val cameras by lazy { listOf(true, false).flatMap { context.packageManager.queryIntentActivities(intent(it), 0) }.map { it.activityInfo.packageName }.toSet() }

    // The two extras are only a wish, which some camera apps follow. The button is pressed when they do not.
    override fun open(video: Boolean, front: Boolean) = context.launch(intent(video).apply { if (front) { putExtra("android.intent.extra.USE_FRONT_CAMERA", true); putExtra("android.intent.extras.CAMERA_FACING", 1) } })
    private fun nodes() = screen.root?.takeIf { it.packageName?.toString() in cameras }?.everything().orEmpty()
    override fun spots() = nodes().map { it.spot() }
    override fun press(spot: Spot) = nodes().find { it.spot() == spot }?.let(screen::press) == true
}

/** Finds the camera's buttons by their names. Two that fit equally well count as none. */
object CameraButtons {
    private val PHOTO = Regex("""\bshutter\b|\b(?:take|capture)(?: a)? (?:picture|photo|selfie)\b|^capture$|לחצן (?:ה)?צילום|^צילום$|^צלם$|צילום תמונה|צלם תמונה|^תריס$""", RegexOption.IGNORE_CASE)
    private val RECORD = Regex("""\bshutter\b|\b(?:start|begin) (?:recording|video)|\brecord(?: video)?$|התחל(?:ת)? (?:ה)?(?:קלטה|להקליט|צילום)|^הקלט(?:ה|ת וידאו|ת סרטון)?$""", RegexOption.IGNORE_CASE)
    private val STOP = Regex("""\bstop(?: recording| video)?\b|(?:הפסק|עצור|עצירת|הפסקת|סיום) (?:ה)?(?:קלטה|הקלטה|צילום)|^(?:עצור|עצירה|הפסק)$""", RegexOption.IGNORE_CASE)
    private val FRONT = Regex("""(?:switch|flip|change|turn)\b.*\bfront|(?:החלף|מעבר|עבור|החלפה).*(?:קדמית|סלפי)""", RegexOption.IGNORE_CASE)
    private val SHUTTER_ID = Regex("""shutter|capture_button|normal_center_button|record_button|center_button""", RegexOption.IGNORE_CASE)
    private val NOT = Regex("""mode|sound|timer|gallery|speed|settings|מצב|טיימר|גלריה|הגדרות|מהירות""", RegexOption.IGNORE_CASE)

    private fun named(all: List<Spot>, name: Regex) = all.filter { it.enabled && it.clickable && it.right > it.left && name.containsMatchIn(it.label.trim()) && !NOT.containsMatchIn(it.label) }.distinct()
    private fun shutter(all: List<Spot>, name: Regex): Spot? = named(all, name).singleOrNull() ?: named(all, name).filter { SHUTTER_ID.containsMatchIn(it.id) }.singleOrNull()
        ?: all.filter { it.enabled && it.clickable && it.right > it.left && SHUTTER_ID.containsMatchIn(it.id) }.distinct().singleOrNull()

    fun stop(all: List<Spot>) = named(all, STOP).singleOrNull()
    fun photo(all: List<Spot>) = if (stop(all) != null) null else shutter(all, PHOTO)
    fun record(all: List<Spot>) = if (stop(all) != null) null else shutter(all, RECORD)
    fun front(all: List<Spot>) = named(all, FRONT).singleOrNull()
}

/** Opens the camera, counts down aloud and presses the shutter. The picture stays in the phone, and is never sent from here. */
@Singleton
class CameraVoice @Inject constructor(
    private val camera: CameraScreen, private val speaker: Speaker, private val texts: SpokenTexts, private val box: AlertBox, private val device: DeviceState, @param:MainScope private val scope: CoroutineScope,
) {
    private var job: Job? = null
    val ready get() = camera.ready
    val busy get() = job?.isActive == true

    /** Without pressing anything. */
    fun onlyOpen(video: Boolean, front: Boolean) = camera.open(video, front)

    fun shoot(video: Boolean, front: Boolean, seconds: Int) {
        job?.cancel()
        job = scope.launch {
            if (!camera.open(video, front)) return@launch say(LocalizedText("לא מצאתי אפליקציית מצלמה.", "I found no camera app."))
            fun shutter() = camera.spots().let { if (video) CameraButtons.record(it) else CameraButtons.photo(it) }
            if (!wait(8_000) { shutter() != null }) return@launch say(NoButton)
            // Some camera apps open with the side that was used last. When it already is the front, there is no such button.
            if (front) CameraButtons.front(camera.spots())?.let { camera.press(it); delay(900) }
            speaker.awaitQuiet()
            for (left in seconds downTo 1) { speaker.say(left.toString()); delay(1_000) }
            speaker.awaitQuiet()
            // A phone that was locked or an app that was left in the meantime is not touched.
            val button = if (device.isLocked()) null else shutter()
            if (button == null || !camera.press(button)) return@launch say(NoButton)
            if (video) return@launch
            delay(1_200)
            say(LocalizedText("לחצתי על הצילום. התמונה נשמרת בגלריה.", "I pressed the shutter. The photo is saved in your gallery."))
        }
    }

    /** Ends a video. False when no video is being recorded. */
    fun stopVideo() = CameraButtons.stop(camera.spots())?.let(camera::press) == true
    fun cancel(): Boolean = busy.also { job?.cancel() }

    private suspend fun wait(most: Long, until: () -> Boolean): Boolean { var left = most; while (left > 0) { if (until()) return true; delay(250); left -= 250 }; return false }

    private fun say(text: LocalizedText) { val said = text.inLanguage(texts.screenLanguage); box.show("camera", said, sound = false); speaker.say(said) }

    private companion object { val NoButton = LocalizedText("לא מצאתי במצלמה כפתור צילום ברור, אז לא לחצתי על כלום. המצלמה פתוחה, ואפשר ללחוץ.", "I found no clear shutter button in the camera, so I pressed nothing. The camera is open for you to tap.") }
}
