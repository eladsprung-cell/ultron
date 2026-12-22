package app.ultron.assistant.core.phone

import android.content.Context
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

@Singleton
class Torch @Inject constructor(@ApplicationContext context: Context) {
    private val cameras = context.getSystemService(CameraManager::class.java)

    /** Android tells about every change, also from the quick settings panel. */
    @Volatile var isOn = false
        private set

    init {
        cameras.registerTorchCallback(context.mainExecutor, object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(cameraId: String, enabled: Boolean) { if (cameraId == camera()) isOn = enabled }
        })
    }

    private fun camera(): String? = try {
        cameras.cameraIdList.firstOrNull {
            val about = cameras.getCameraCharacteristics(it)
            about[CameraCharacteristics.FLASH_INFO_AVAILABLE] == true &&
                about[CameraCharacteristics.LENS_FACING] == CameraCharacteristics.LENS_FACING_BACK
        }
    } catch (_: CameraAccessException) {
        null
    }

    /** False when there is no flash, or another app is using the camera. */
    fun set(on: Boolean): Boolean = attempt { cameras.setTorchMode(it, on) }

    /** Null when this phone cannot change the strength. */
    fun setLevel(percent: Int): Boolean? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        val most = camera()?.let { cameras.getCameraCharacteristics(it)[CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL] } ?: return null
        if (most <= 1) return null
        return attempt { cameras.turnOnTorchWithStrengthLevel(it, (most * percent / 100f).roundToInt().coerceIn(1, most)) }
    }

    private fun attempt(use: (String) -> Unit): Boolean = try {
        camera()?.let { use(it); true } ?: false
    } catch (_: CameraAccessException) {
        false
    } catch (_: IllegalArgumentException) {
        false
    }
}
