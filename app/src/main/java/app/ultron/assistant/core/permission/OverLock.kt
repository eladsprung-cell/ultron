package app.ultron.assistant.core.permission

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings

/**
 * Opens a screen over a locked or dark phone. Android's "full screen" switch can go off by itself, so nothing may depend
 * on it alone: an app that may appear on top is also allowed to open its own screen. False when that is not needed or not allowed.
 */
fun Context.openOverLock(screen: Intent): Boolean {
    val away = getSystemService(KeyguardManager::class.java).isKeyguardLocked || !getSystemService(PowerManager::class.java).isInteractive
    if (!away || !Settings.canDrawOverlays(this)) return false
    return runCatching { startActivity(screen.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
}
