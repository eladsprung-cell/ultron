package app.ultron.assistant.core.settings

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Whether the friendly setup is on the screen. It opens by itself once, on a new installation. */
@Singleton
class Setup @Inject constructor(@ApplicationContext context: Context) {
    private val file = context.getSharedPreferences("setup", Context.MODE_PRIVATE)
    private val mutableOpen = MutableStateFlow(!file.getBoolean(DONE, false) && isNew(context))
    val open: StateFlow<Boolean> = mutableOpen

    fun show() { mutableOpen.value = true }
    fun finish() { file.edit().putBoolean(DONE, true).apply(); mutableOpen.value = false }

    /** Whoever updates from an older version has already set everything up. */
    private fun isNew(context: Context) = context.packageManager.getPackageInfo(context.packageName, 0).let { it.firstInstallTime == it.lastUpdateTime }

    private companion object { const val DONE = "done" }
}
