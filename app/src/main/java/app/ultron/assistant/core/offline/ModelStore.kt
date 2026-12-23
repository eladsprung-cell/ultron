package app.ultron.assistant.core.offline

import app.ultron.assistant.core.speech.Language
import android.app.ActivityManager
import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.ultron.assistant.R
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.schedule.inAppLanguage
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * [size] is what is downloaded. A file with [whole] arrives compressed with gzip, and takes that much on the phone.
 * [sha256] is of the file on the phone. It is null only when the publisher's server tells it with the download.
 */
data class ModelFile(val name: String, val urls: List<String>, val size: Long, val sha256: String?, val whole: Long? = null)

enum class ModelUse { HEAR_HEBREW, HEAR_ENGLISH, CHAT, WHO }

/** A model that is downloaded only when the user asks. [memory] is what the phone should have, in GB. An [old] one is not offered any more, but works where it is. */
data class OfflineModel(val id: String, val use: ModelUse, val name: String, val note: LocalizedText, val credit: String, val source: String, val files: List<ModelFile>, val memory: Int = 0, val old: Boolean = false) {
    val size get() = files.sumOf { it.size }
    /** What it takes while it is unpacked. */
    val room get() = files.sumOf { it.size + (it.whole ?: 0) }
}

private const val HUB = "https://huggingface.co"
private const val HE = "$HUB/ivrit-ai/zipformer2-66m-streaming-he/resolve/ee769a2a13b887f91572eec349458bfb0fe79e7a/sherpa-onnx"
/** Made smaller by tools/hearing and published by the workflow "Hearing files". */
private const val OWN = "https://github.com/eladsprung-cell/ultron-releases/releases/download/hearing"
private const val EN = "$HUB/csukuangfj/sherpa-onnx-nemo-streaming-fast-conformer-transducer-en-1040ms-int8/resolve/8fa6b38d75fcaff6ecbf94f52f2e0e0b7395da22"

val OFFLINE_MODELS = listOf(
    OfflineModel(
        "hear_he_4", ModelUse.HEAR_HEBREW, "Zipformer2 66M Hebrew", LocalizedText("הבנת עברית בלי אינטרנט", "Understands Hebrew without internet"),
        "zipformer2-66m-streaming-he, Yakov Kolani, ivrit.ai. CC BY 4.0. Made smaller (4 bits) for Ultron", "$HUB/ivrit-ai/zipformer2-66m-streaming-he",
        listOf(
            ModelFile("encoder.int8.onnx", listOf("$OWN/hebrew-encoder.gz"), 42_539_707, "2679e1440ea5f51444eee1d7630f3edb181c9609362dd13bab79a7ed82fa2821", whole = 46_435_802),
            ModelFile("decoder.int8.onnx", listOf("$HE/decoder.int8.onnx"), 1_049_105, "feb03e7c8aa761593a9284a6fa1e91259be3702de75f630062256c1a59c5a906"),
            ModelFile("joiner.int8.onnx", listOf("$HE/joiner.int8.onnx"), 771805, "1d2c6d8e6dabc5eb52de52e95718e9bdfbffbfe7ead3808fb5ffd74e83bd9cae"),
            ModelFile("tokens.txt", listOf("$HE/tokens.txt"), 17086, "e4ebb5e72a6aeef47437a55fa2308ebbedb7c51c557de7a89bf965c23ea9af4a"),
        ),
    ),
    OfflineModel(
        "hear_he", ModelUse.HEAR_HEBREW, "Zipformer2 66M Hebrew, 8 bits", LocalizedText("הבנת עברית בלי אינטרנט, הקובץ הישן", "Understands Hebrew without internet, the old file"),
        "zipformer2-66m-streaming-he, Yakov Kolani, ivrit.ai. CC BY 4.0", "$HUB/ivrit-ai/zipformer2-66m-streaming-he",
        listOf(
            ModelFile("encoder.int8.onnx", listOf("$HE/encoder.int8.onnx"), 70_478_964, "6c6febcb74a09435315a1d872a6539f6e7fc2c333533f14c74edc0e85c49ffcd"),
            ModelFile("decoder.int8.onnx", listOf("$HE/decoder.int8.onnx"), 1_049_105, "feb03e7c8aa761593a9284a6fa1e91259be3702de75f630062256c1a59c5a906"),
            ModelFile("joiner.int8.onnx", listOf("$HE/joiner.int8.onnx"), 771805, "1d2c6d8e6dabc5eb52de52e95718e9bdfbffbfe7ead3808fb5ffd74e83bd9cae"),
            ModelFile("tokens.txt", listOf("$HE/tokens.txt"), 17086, "e4ebb5e72a6aeef47437a55fa2308ebbedb7c51c557de7a89bf965c23ea9af4a"),
        ), old = true,
    ),
    OfflineModel(
        "hear_en_small", ModelUse.HEAR_ENGLISH, "NeMo Conformer small English", LocalizedText("הבנת אנגלית בלי אינטרנט", "Understands English without internet"),
        "stt_en_conformer_ctc_small, NVIDIA. CC BY 4.0. Converted by k2-fsa", "$HUB/csukuangfj/sherpa-onnx-nemo-ctc-en-conformer-small",
        listOf(
            ModelFile("model.int8.onnx", listOf("$OWN/english.gz"), 18_961_576, "66cfde4ce0b6da9e1a4352e58f0c968f87da23070cf229c81ae0d520cddad2a2", whole = 46_419_854),
            ModelFile("tokens.txt", listOf("$OWN/english-tokens.txt"), 11_611, "1adce7866285e6a4aac6208b120d5b8e4302b7cae5f2ae541c343097773fd988"),
        ),
    ),
    OfflineModel(
        "hear_en", ModelUse.HEAR_ENGLISH, "NeMo FastConformer English", LocalizedText("הבנת אנגלית מדויקת יותר, קובץ גדול. לא חובה", "Understands English more exactly, a large file. Optional"),
        "stt_en_fastconformer_hybrid_large_streaming_1040ms, NVIDIA. CC BY 4.0. Converted by k2-fsa", "$HUB/csukuangfj/sherpa-onnx-nemo-streaming-fast-conformer-transducer-en-1040ms-int8",
        listOf(
            ModelFile("encoder.int8.onnx", listOf("$EN/encoder.int8.onnx"), 131_507_616, "d6e9d453b71556ef03bf80def322a403e406625be3f648f5ff6743a40a071686"),
            ModelFile("decoder.int8.onnx", listOf("$EN/decoder.int8.onnx"), 3_955_864, "1324c145c9695e92f6377d24daadb8881b4fa5706bf580461d1a571a6dee4862"),
            ModelFile("joiner.int8.onnx", listOf("$EN/joiner.int8.onnx"), 1_408_181, "a9861a0b32aa8a2de65d882e2a3607b531d6ffa0b77f92a9cc3261930437f2fc"),
            ModelFile("tokens.txt", listOf("$EN/tokens.txt"), 11_896, "618dc110fc2213886b52e063ff42329bbdf37a266ca7705184090fa5f39f3131"),
        ),
    ),
    OfflineModel(
        "who", ModelUse.WHO, "ERES2Net base 200k", LocalizedText("זיהוי מי מדבר, לפרופילים", "Recognizes who is speaking, for profiles"),
        "ERES2Net, 3D-Speaker, Alibaba. Apache 2.0. Converted by k2-fsa", "https://github.com/modelscope/3D-Speaker",
        listOf(ModelFile("speaker.onnx", listOf("https://github.com/k2-fsa/sherpa-onnx/releases/download/speaker-recongition-models/3dspeaker_speech_eres2net_base_200k_sv_zh-cn_16k-common.onnx"), 39_593_766, "78d4730ad5a6dc1ed86914e2d76c796c6bfc6852f558dd1cbb9b16abd3c3f672")),
    ),
    OfflineModel(
        "chat_small", ModelUse.CHAT, "Qwen3 0.6B", LocalizedText("שיחה פשוטה בלי אינטרנט. קטן ומהיר, וטועה בערך בתשובה אחת מכל שלוש", "Simple chat without internet. Small and quick, and wrong in about one answer of three"),
        "Qwen3-0.6B, Alibaba Cloud. Apache 2.0. Converted by the LiteRT community", "$HUB/litert-community/Qwen3-0.6B",
        listOf(ModelFile("model.litertlm", listOf("$HUB/litert-community/Qwen3-0.6B/resolve/8d42ab5f1db14cad987fac57aeb17d070f9e180d/Qwen3-0.6B.litertlm"), 613_722_264, "c5f39b4191926786c3e6668b62af4d6eb15248dfc7a5348252a9b406f33f2108")), memory = 6,
    ),
    OfflineModel(
        "chat_large", ModelUse.CHAT, "Gemma 4 E2B", LocalizedText("שיחה פשוטה בלי אינטרנט. טוב יותר, אבל גדול ואיטי. בטלפון עם 8 גיגה זיכרון הוא עלול לסגור אפליקציות אחרות", "Simple chat without internet. Better, but large and slower. On a phone with 8 GB of memory it can close other apps"),
        "Gemma 4 E2B, Google. Apache 2.0", "$HUB/litert-community/gemma-4-E2B-it-litert-lm",
        listOf(ModelFile("model.litertlm", listOf("$HUB/litert-community/gemma-4-E2B-it-litert-lm/resolve/c6a1202a829ddd234650c1adaebfa7215c935c8b/gemma-4-E2B-it.litertlm"), 2_481_831_936, "3bbd6af6e175fec302cf1a0ebbbf13a0dd15a446215e20abec980042d9f27415")), memory = 8,
    ),
)

/** The smallest file that hears [language] without internet. */
fun hearingModel(language: Language) = OFFLINE_MODELS.filter { it.use == if (language == Language.HEBREW) ModelUse.HEAR_HEBREW else ModelUse.HEAR_ENGLISH }.minBy { it.size }

/** "72 MB" on one line, and in this order inside Hebrew too. */
fun megabytes(bytes: Long) = "\u2066" + (if (bytes >= 1_000_000_000) "%.1f\u00A0GB".format(java.util.Locale.US, bytes / 1e9) else "${bytes / 1_000_000}\u00A0MB") + "\u2069"

enum class ModelProblem { NETWORK, NO_ROOM, DAMAGED, MISSING }

sealed interface ModelState {
    data object None : ModelState
    /** Waits for a network it may use, or was interrupted. What already arrived is kept. */
    data class Waiting(val done: Long) : ModelState
    data class Loading(val done: Long) : ModelState
    data object Checking : ModelState
    data object Ready : ModelState
    data class Failed(val problem: ModelProblem) : ModelState
}

/** Downloads, checks and deletes the offline models. */
@Singleton
class ModelStore @Inject constructor(@param:ApplicationContext private val context: Context) {
    internal var models = OFFLINE_MODELS
    private val root = File(context.noBackupFilesDir, "models")
    private val client by lazy { OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build() }
    private val mutable = MutableStateFlow(models.associate { it.id to found(it) })
    val state: StateFlow<Map<String, ModelState>> = mutable

    /** The memory of this phone in GB, rounded the way it is sold. */
    val memory: Int by lazy {
        val info = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        ((info.totalMem / 1_000_000_000.0 + 0.9).toInt() + 1) / 2 * 2
    }

    fun folder(model: OfflineModel) = File(root, model.id)
    fun ready(use: ModelUse): OfflineModel? = models.filter { it.use == use && state.value[it.id] == ModelState.Ready }.maxByOrNull { it.size }

    private fun found(model: OfflineModel): ModelState {
        val files = model.files.map { File(folder(model), it.name) }
        if (files.all { it.exists() }) return ModelState.Ready
        val done = arrived(model)
        return if (done > 0) ModelState.Waiting(done) else ModelState.None
    }

    private fun arrived(model: OfflineModel) = model.files.sumOf { if (File(folder(model), it.name).exists()) it.size else File(folder(model), it.name + PART).length() }
    private fun set(id: String, state: ModelState) = mutable.update { it + (id to state) }

    fun start(model: OfflineModel, mobileData: Boolean) {
        set(model.id, ModelState.Waiting(arrived(model)))
        val work = OneTimeWorkRequestBuilder<DownloadWorker>().setInputData(workDataOf("id" to model.id))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(if (mobileData) NetworkType.CONNECTED else NetworkType.UNMETERED).build())
            .setBackoffCriteria(BackoffPolicy.LINEAR, 15, TimeUnit.SECONDS).build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK + model.id, ExistingWorkPolicy.REPLACE, work)
    }

    fun pause(model: OfflineModel) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK + model.id)
        set(model.id, found(model))
    }

    fun delete(model: OfflineModel) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK + model.id)
        folder(model).deleteRecursively()
        set(model.id, ModelState.None)
    }

    /** Continues where it stopped. Throws [IOException] when the network fails, so that it can be tried again. */
    suspend fun fetch(id: String): Unit = withContext(Dispatchers.IO) {
        val model = models.first { it.id == id }
        val folder = folder(model).apply { mkdirs() }
        try {
            if (folder.usableSpace < model.room - arrived(model) + SPARE) return@withContext set(id, ModelState.Failed(ModelProblem.NO_ROOM))
            for (file in model.files) {
                val target = File(folder, file.name)
                if (target.exists()) continue
                val part = File(folder, file.name + PART)
                val hash = file.sha256 ?: load(file, part) { set(id, ModelState.Loading(arrived(model))) }
                if (file.sha256 != null && part.length() != file.size) load(file, part) { set(id, ModelState.Loading(arrived(model))) }
                set(id, ModelState.Checking)
                val whole = if (file.whole == null) part else unpacked(part)
                if (hash == null || whole == null || hash(whole) != hash || !whole.renameTo(target)) {
                    part.delete()
                    whole?.delete()
                    return@withContext set(id, ModelState.Failed(ModelProblem.DAMAGED))
                }
                part.delete()
            }
            set(id, ModelState.Ready)
        } catch (gone: MissingModel) {
            set(id, ModelState.Failed(ModelProblem.MISSING))
        } catch (problem: IOException) {
            set(id, ModelState.Waiting(arrived(model)))
            throw problem
        } catch (stopped: CancellationException) {
            throw stopped
        }
    }

    private class MissingModel : IOException()

    /** Null when the compressed file is damaged. */
    private fun unpacked(part: File): File? {
        val whole = File(part.path + OPEN)
        return try {
            java.util.zip.GZIPInputStream(part.inputStream().buffered()).use { input -> whole.outputStream().use { input.copyTo(it, 1 shl 16) } }
            whole
        } catch (_: java.util.zip.ZipException) { whole.delete(); null } catch (_: java.io.EOFException) { whole.delete(); null }
    }

    /** Returns the hash that the publisher's server gives for the file, if it does. */
    private suspend fun load(file: ModelFile, part: File, progress: () -> Unit): String? {
        var last: IOException? = null
        for (url in file.urls) {
            try {
                val start = part.length()
                val request = Request.Builder().url(url).apply { if (start > 0) header("Range", "bytes=$start-") }.build()
                client.newCall(request).execute().use { reply ->
                    val published = generateSequence(reply) { it.priorResponse }.firstNotNullOfOrNull { it.header("X-Linked-Etag") }?.trim('"')?.takeIf { it.length == 64 }
                    // The whole file had already arrived.
                    if (reply.code == 416) return published
                    if (reply.code == 401 || reply.code == 403 || reply.code == 404) throw MissingModel()
                    if (!reply.isSuccessful) throw IOException("HTTP ${reply.code}")
                    var shown = 0L
                    FileOutputStream(part, reply.code == 206).use { out ->
                        val buffer = ByteArray(1 shl 16)
                        val input = reply.body.byteStream()
                        while (true) {
                            kotlinx.coroutines.currentCoroutineContext().ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            out.write(buffer, 0, count)
                            shown += count
                            if (shown > 500_000) { shown = 0; progress() }
                        }
                    }
                    return published
                }
            } catch (problem: IOException) {
                last = problem
            }
        }
        throw last ?: MissingModel()
    }

    private fun hash(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(1 shl 20)
            while (true) { val count = input.read(buffer); if (count < 0) break; digest.update(buffer, 0, count) }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val PART = ".part"
        const val OPEN = ".open"
        const val WORK = "model_"
        const val SPARE = 300_000_000L
    }
}

class DownloadWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    @EntryPoint @InstallIn(SingletonComponent::class) interface Parts { fun models(): ModelStore; fun translator(): app.ultron.assistant.core.translate.Translator }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val words = applicationContext.inAppLanguage()
        val channels = applicationContext.getSystemService(android.app.NotificationManager::class.java)
        channels.createNotificationChannel(android.app.NotificationChannel("downloads", words.getString(R.string.offline_downloads), android.app.NotificationManager.IMPORTANCE_LOW))
        val note = android.app.Notification.Builder(applicationContext, "downloads").setSmallIcon(R.drawable.ic_mic).setContentTitle(words.getString(R.string.offline_downloading)).setOngoing(true).build()
        return ForegroundInfo(NOTE, note, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    override suspend fun doWork(): Result {
        val models = EntryPointAccessors.fromApplication(applicationContext, Parts::class.java).models()
        // Without this the system stops a long download after ten minutes. It then goes on by itself later.
        runCatching { setForeground(getForegroundInfo()) }
        return try {
            val id = inputData.getString("id") ?: return Result.failure()
            models.fetch(id)
            // In Hebrew the chat model needs the translation files too. If they do not arrive now, the first Hebrew question tries again.
            if (OFFLINE_MODELS.any { it.id == id && it.use == ModelUse.CHAT }) runCatching {
                val translator = EntryPointAccessors.fromApplication(applicationContext, Parts::class.java).translator()
                translator.translate("שלום", app.ultron.assistant.core.speech.Language.HEBREW, app.ultron.assistant.core.speech.Language.ENGLISH)
            }
            Result.success()
        } catch (_: IOException) {
            Result.retry()
        }
    }

    private companion object { const val NOTE = 72 }
}
