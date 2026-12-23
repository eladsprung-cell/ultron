package app.ultron.assistant.core

import java.io.File
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.CoroutineExceptionHandler

/**
 * The last problems, for "Send Feedback". Only kinds of errors and places in the code are kept. The
 * message of an error can contain what someone wrote, so it is never saved.
 */
object ErrorLog {
    private var file: File? = null
    private const val MOST = 20

    fun start(folder: File) {
        file = File(folder, "errors.txt")
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error -> note("crash", error); before?.uncaughtException(thread, error) }
    }

    /** For work in the background: what broke is written down, and the rest of Ultron goes on. */
    fun keepRunning(where: String) = CoroutineExceptionHandler { _, error -> android.util.Log.e("Ultron", "$where: ${error.javaClass.simpleName}"); note(where, error) }

    fun note(where: String, error: Throwable? = null) {
        val place = error?.let { problem ->
            generateSequence(problem) { it.cause }.take(3).joinToString(" < ") { e ->
                e.javaClass.simpleName + (e.stackTrace.firstOrNull { it.className.startsWith("app.ultron") } ?: e.stackTrace.firstOrNull())?.let { " ${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }.orEmpty()
            }
        }
        runCatching { file?.let { it.writeText((read() + "${LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS)} $where${place?.let { p -> ": $p" }.orEmpty()}").takeLast(MOST).joinToString("\n")) } }
    }

    fun read(): List<String> = runCatching { file?.readLines() }.getOrNull().orEmpty().filter { it.isNotBlank() }
}
