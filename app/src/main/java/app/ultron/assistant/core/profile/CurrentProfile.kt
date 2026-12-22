package app.ultron.assistant.core.profile

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow

const val GUEST = 0
const val OWNER = 1

/** Whose memories, chats and voice settings are used now. Only [Profiles] changes it. */
@Singleton
class CurrentProfile @Inject constructor() { val id = MutableStateFlow(OWNER) }
