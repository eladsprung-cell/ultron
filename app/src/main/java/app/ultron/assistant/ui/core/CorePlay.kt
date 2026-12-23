package app.ultron.assistant.ui.core

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.audiofx.Visualizer
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.spring
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.ultron.assistant.core.ErrorLog
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.chat.SpokenTexts
import app.ultron.assistant.core.handy.Party
import app.ultron.assistant.core.persona.Personality
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Speaker
import app.ultron.assistant.ui.theme.LocalLook
import app.ultron.assistant.ui.theme.lookParts
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.atan2
import kotlin.math.sqrt
import kotlin.random.Random
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class CoreTouch { TWICE, LONG, SPIN, DIZZY }

/** What Ultron says when someone plays with the core. Only sometimes, so that it stays funny. */
@Singleton
class CorePlay @Inject constructor(private val speaker: Speaker, private val settings: SettingsStore, private val texts: SpokenTexts) {
    private var last = 0L
    suspend fun touched(touch: CoreTouch) {
        val now = SystemClock.uptimeMillis()
        if (speaker.speaking.value || now - last < 6_000 || Random.nextInt(3) != 0) return
        last = now
        val set = settings.current()
        val level = if (set.levels) app.ultron.assistant.core.handy.Levels.read(set.levelScore).level else 0
        val more = (if (level >= app.ultron.assistant.core.handy.Levels.LINES) FIRST else emptyList()) + if (level >= app.ultron.assistant.core.handy.Levels.MORE_LINES) SECOND else emptyList()
        speaker.say((LINES.getValue(touch).getValue(set.personality) + more).random().inLanguage(texts.screenLanguage))
    }
    private companion object {
        fun t(hebrew: String, english: String) = LocalizedText(hebrew, english)
        /** From the levels. */
        val FIRST = listOf(t("עוד נגיעה כזאת ואני גובה דמי כניסה.", "One more touch like that and I charge admission."), t("הליבה מכירה אותך כבר.", "The core knows you by now."), t("זה הכפתור הסודי. אל תספרו.", "That is the secret button. Do not tell."))
        val SECOND = listOf(t("הגענו לשלב שבו אנחנו כבר חברים ותיקים.", "We are old friends at this level."), t("רמה כזאת לא משיגים בלי הרבה פקודות.", "Nobody gets to this level without many commands."), t("בגרסה הבאה אני מבקש כיסא.", "In the next version I am asking for a chair."))
        val LINES = mapOf(
            CoreTouch.TWICE to mapOf(Personality.SERIOUS to listOf(t("פעמיים. הבנתי.", "Twice. Understood.")), Personality.SARCASTIC to listOf(t("פעם אחת הספיקה, תודה.", "Once was enough, thanks."), t("דופקים? אני פתוח.", "Knocking? I am open.")), Personality.VILLAIN to listOf(t("מי מעז להעיר אותי?", "Who dares to wake me?"))),
            CoreTouch.LONG to mapOf(Personality.SERIOUS to listOf(t("אני כאן.", "I am here.")), Personality.SARCASTIC to listOf(t("זה חיבוק או חקירה?", "Is this a hug or an interrogation?")), Personality.VILLAIN to listOf(t("לא לגעת בגרעין הכוח.", "Do not touch the core of power."))),
            CoreTouch.SPIN to mapOf(Personality.SERIOUS to listOf(t("הסיבוב הושלם.", "Rotation complete.")), Personality.SARCASTIC to listOf(t("ויי! שוב.", "Whee! Again.")), Personality.VILLAIN to listOf(t("כך יסתובב העולם.", "So shall the world turn."))),
            CoreTouch.DIZZY to mapOf(Personality.SERIOUS to listOf(t("רגע. אני מאבד כיוון.", "One moment. I am losing direction.")), Personality.SARCASTIC to listOf(t("עכשיו אני רואה שלושה אנשים.", "Now I see three of you.")), Personality.VILLAIN to listOf(t("רעידת אדמה? לא אני עשיתי את זה. עדיין.", "An earthquake? It was not me. Yet."))),
        )
    }
}

/** A tap does what it always did. The rest is only for fun: twice, long, a spin with the finger, and shaking the phone. */
@Composable
internal fun Modifier.corePlay(label: String, onTap: () -> Unit): Modifier {
    if (!LocalLook.current.play) return combinedClickable(onClickLabel = label, role = Role.Button, onClick = onTap)
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val angle = remember { Animatable(0f) }
    val size = remember { Animatable(1f) }
    fun touched(touch: CoreTouch) { scope.launch { context.lookParts()?.play()?.touched(touch) } }
    LaunchedEffect(owner) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            shaken(context) {
                scope.launch { angle.animateTo(0f, keyframes { durationMillis = 1_800; 35f at 200; -30f at 500; 24f at 800; -16f at 1_100; 8f at 1_400 }) }
                touched(CoreTouch.DIZZY)
            }
        }
    }
    return graphicsLayer { rotationZ = angle.value; scaleX = size.value; scaleY = size.value }
        .pointerInput(Unit) {
            val speed = VelocityTracker()
            fun around(at: Offset) = Math.toDegrees(atan2(at.y - this.size.height / 2f, at.x - this.size.width / 2f).toDouble()).toFloat()
            detectDragGestures(
                onDragStart = { speed.resetTracking() },
                onDragEnd = {
                    val fling = speed.calculateVelocity().x
                    scope.launch {
                        if (kotlin.math.abs(fling) > 300) { touched(CoreTouch.SPIN); angle.animateDecay(fling.coerceIn(-4_000f, 4_000f), exponentialDecay(frictionMultiplier = 0.6f)) }
                        angle.snapTo(angle.value % 360f)
                        angle.animateTo(0f, spring(dampingRatio = 0.5f, stiffness = 60f))
                    }
                },
            ) { change, _ ->
                change.consume()
                // How far the finger went around the middle. The step over the edge of the circle is not a jump.
                var step = around(change.position) - around(change.previousPosition)
                if (step > 180) step -= 360 else if (step < -180) step += 360
                speed.addPosition(change.uptimeMillis, Offset(angle.value + step, 0f))
                scope.launch { angle.snapTo(angle.value + step) }
            }
        }
        .combinedClickable(
            onClickLabel = label, role = Role.Button, onClick = onTap,
            onDoubleClick = { Party.start(); touched(CoreTouch.TWICE) },
            onLongClick = { scope.launch { size.animateTo(0.82f); size.animateTo(1f, spring(dampingRatio = 0.3f)) }; touched(CoreTouch.LONG) },
        )
}

/** Only while the core is on the screen. */
private suspend fun shaken(context: Context, act: () -> Unit) {
    val sensors = context.getSystemService(SensorManager::class.java) ?: return
    val sensor = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
    val listener = object : SensorEventListener {
        private var hits = 0; private var first = 0L; private var last = 0L
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        override fun onSensorChanged(event: SensorEvent) {
            val (x, y, z) = event.values
            if (sqrt(x * x + y * y + z * z) < 2.3f * SensorManager.GRAVITY_EARTH) return
            val now = SystemClock.uptimeMillis()
            if (now - first > 1_200) { first = now; hits = 0 }
            if (++hits >= 4 && now - last > 4_000) { last = now; hits = 0; act() }
        }
    }
    sensors.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
    try { awaitCancellation() } finally { sensors.unregisterListener(listener) }
}

/** How loud the music is right now, compared with the last seconds. Android's Visualizer gives only this number: nothing is recorded or kept. */
internal object Beat {
    @Volatile var level = 0f; private set

    suspend fun follow(context: Context) {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        val ear = try { Visualizer(0) } catch (e: RuntimeException) { ErrorLog.note("beat", e); return } // Some phones do not allow the sound of the whole phone.
        try {
            ear.measurementMode = Visualizer.MEASUREMENT_MODE_PEAK_RMS
            ear.enabled = true
            val now = Visualizer.MeasurementPeakRms()
            var usual = -3_000f
            while (true) {
                if (ear.getMeasurementPeakRms(now) == Visualizer.SUCCESS && now.mRms > -9_000) {
                    // Hundredths of a decibel. A beat is louder than the moments around it.
                    level = ((now.mRms - usual) / 600f).coerceIn(0f, 1f)
                    usual += (now.mRms - usual) * 0.08f
                } else level = 0f
                delay(45)
            }
        } catch (e: IllegalStateException) { ErrorLog.note("beat", e) } finally { level = 0f; ear.release() }
    }
}
