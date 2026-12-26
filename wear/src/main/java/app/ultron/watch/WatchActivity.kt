package app.ultron.watch

import android.app.Activity
import android.app.Application
import android.app.LocaleManager
import android.app.RemoteInput
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.LocaleList
import android.speech.RecognizerIntent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import androidx.wear.input.RemoteInputIntentHelper
import androidx.wear.tiles.TileService
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import app.ultron.watchlink.Phase
import java.util.Locale
import kotlinx.coroutines.launch

/** Lives through a change of the language, which opens the screen again. */
class WatchModel(app: Application) : AndroidViewModel(app) {
    val wrist = Wrist(app)
    val session = Session(DataLine(app), wrist, viewModelScope)
    val voice = Voice(app)
    /** The watch's own speech or typing screen is in front, so the talk is not over. */
    var writing = false
    /** Opened by the tile. It asks for the microphone only once. */
    var talkNow = false

    override fun onCleared() { wrist.rest(); voice.close() }
}

/** The language of the watch app is Android's own setting for one app, so the tile follows it too. */
class WatchLanguage(private val context: Context) {
    private val saved = context.getSharedPreferences("watch", Context.MODE_PRIVATE)
    val hebrew get() = Locale.getDefault().language.let { it == "iw" || it == "he" }

    /** The language of the phone, until the user chose one here. */
    fun follow(phoneIsHebrew: Boolean) { if (!saved.getBoolean(CHOSEN, false) && phoneIsHebrew != hebrew) use(phoneIsHebrew) }

    fun change() {
        saved.edit { putBoolean(CHOSEN, true) }
        use(!hebrew)
    }

    private fun use(hebrew: Boolean) {
        context.getSystemService(LocaleManager::class.java).applicationLocales = LocaleList.forLanguageTags(if (hebrew) "he" else "en")
        TileService.getUpdater(context).requestUpdate(CoreTile::class.java)
        ComplicationDataSourceUpdateRequester.create(context, ComponentName(context, CoreComplication::class.java)).requestUpdateAll()
    }

    private companion object { const val CHOSEN = "chosen" }
}

class WatchActivity : ComponentActivity() {
    private val model: WatchModel by viewModels()
    private val language by lazy { WatchLanguage(this) }

    private val speech = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        model.writing = false
        if (result.resultCode == Activity.RESULT_OK) result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let(model.session::say)
    }
    private val typing = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        model.writing = false
        result.data?.let(RemoteInput::getResultsFromIntent)?.getCharSequence(TYPED)?.toString()?.let(model.session::say)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // What Ultron says must not stay as a picture in the list of recent apps.
        setRecentsScreenshotEnabled(false)
        if (savedInstanceState == null) model.talkNow = intent.getBooleanExtra(TALK, false)
        setContent {
            val screen by model.session.screen.collectAsStateWithLifecycle()
            val speaking by model.voice.speaking.collectAsStateWithLifecycle()
            val missing by model.voice.missing.collectAsStateWithLifecycle()
            LaunchedEffect(screen) {
                val phone = (screen as? Screen.From)?.phone
                val busy = screen == Screen.Finding || phone?.phase == Phase.THINKING || phone?.phase == Phase.ASKING
                if (busy) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                if (phone?.aloud == true && phone.text.isNotBlank()) model.voice.say(phone.text, phone.hebrew) else model.voice.stop()
            }
            WatchTheme { WatchScreen(screen, speaking, missing, Buttons(::listen, ::type, language::change, model.session::answer, { model.voice.stop(); model.session.stop() })) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(TALK, false)) listen()
    }

    override fun onStart() {
        super.onStart()
        model.wrist.follow()
        lifecycleScope.launch { model.session.hello()?.let { language.follow(it.hebrew) } }
        if (model.talkNow) { model.talkNow = false; listen() }
    }

    override fun onStop() {
        super.onStop()
        if (model.writing || isChangingConfigurations) return
        // The answer was shown, and now it is forgotten.
        model.voice.stop()
        model.session.leave()
        model.wrist.rest()
    }

    private fun listen() {
        model.voice.stop()
        val tag = if (language.hebrew) "he-IL" else "en-US"
        open(speech, Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag).putExtra(RecognizerIntent.EXTRA_PROMPT, getString(R.string.speak_now)))
    }

    private fun type() {
        model.voice.stop()
        val input = RemoteInput.Builder(TYPED).setLabel(getString(R.string.type)).build()
        open(typing, RemoteInputIntentHelper.createActionRemoteInputIntent().also { RemoteInputIntentHelper.putRemoteInputsExtra(it, listOf(input)) })
    }

    private fun open(how: androidx.activity.result.ActivityResultLauncher<Intent>, intent: Intent) {
        model.writing = true
        try { how.launch(intent) } catch (_: ActivityNotFoundException) {
            model.writing = false
            model.session.noSpeech()
        }
    }

    companion object {
        const val TALK = "talk"
        private const val TYPED = "typed"
    }
}
