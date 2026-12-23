package app.ultron.assistant.core.files

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow

/** What the last search found, for the screen. In memory only. */
@Singleton
class FileShelf @Inject constructor() { val found = MutableStateFlow<Pair<FileKind, List<FoundFile>>?>(null) }
