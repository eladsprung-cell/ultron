package app.ultron.assistant.core.control

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** The numbers that are drawn above another app, for "tap 7". */
@Singleton
class ScreenNumbers @Inject constructor() {
    private val mutable = MutableStateFlow<ScreenView?>(null)
    val shown: StateFlow<ScreenView?> = mutable
    fun show(view: ScreenView) { mutable.value = view }
    fun hide() { mutable.value = null }
}
