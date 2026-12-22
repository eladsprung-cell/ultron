package app.ultron.assistant

import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import app.ultron.assistant.ui.nav.UltronRoot
import app.ultron.assistant.ui.theme.UltronTheme
import dagger.hilt.android.AndroidEntryPoint

/** AppCompatActivity is required for switching the language inside the app. */
@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dark = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = dark, navigationBarStyle = dark)
        setContent { UltronTheme { UltronRoot() } }
    }
}
