package app.ultron.assistant.core

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow

/** Lets an action open one of Ultron's own screens. The screen clears it once it is shown. */
@Singleton
class Navigator @Inject constructor() {
    val wanted = MutableStateFlow<String?>(null)
    fun open(screen: String) { wanted.value = screen }
}
