package com.gregmking.modemade.reader

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gregmking.modemade.design.api.FoldAwareWindow
import com.gregmking.modemade.design.api.ModemadeTheme
import com.gregmking.modemade.design.api.ThemeMode
import com.gregmking.modemade.design.api.handOverLaunch
import com.gregmking.modemade.reader.settings.SettingsViewModel
import com.gregmking.modemade.reader.ui.ReaderScreen
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val settings: SettingsViewModel by viewModels()
    private val model: ReaderViewModel by viewModels()
    /** An article to open, from the sheet that saves from other apps. */
    private var wanted by mutableStateOf<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handOverLaunch(SelectedSkin)
        waitForTheme()
        if (savedInstanceState == null) wanted = articleIn(intent)
        setContent {
            val theme by settings.theme.collectAsStateWithLifecycle()
            val look by settings.look.collectAsStateWithLifecycle()
            val choices by settings.choices.collectAsStateWithLifecycle()
            val isWelcomed by settings.isWelcomed.collectAsStateWithLifecycle()
            ModemadeTheme(SelectedSkin, theme ?: ThemeMode.System) {
                PlatformHaptics { FoldAwareWindow { 
                    ReaderScreen(model, theme ?: ThemeMode.System, settings::setTheme, look, settings::setLook, choices, settings::setChoices,
                        isNew = isWelcomed == false, onWelcomed = settings::setWelcomed, wanted = wanted, onWanted = { wanted = null })
                 } }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        articleIn(intent)?.let { wanted = it }
    }

    override fun onStart() {
        super.onStart()
        model.arrived()
    }

    override fun onStop() {
        model.left()
        super.onStop()
    }

    /** Android's splash stays until the settings are read, or the app would open in the wrong theme for a moment. */
    private fun waitForTheme() {
        val content = findViewById<View>(android.R.id.content)
        val giveUpAt = SystemClock.uptimeMillis() + FIRST_FRAME_LIMIT_MS
        content.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                val isReady = settings.theme.value != null && settings.isWelcomed.value != null || SystemClock.uptimeMillis() >= giveUpAt
                if (isReady) content.viewTreeObserver.removeOnPreDrawListener(this)
                return isReady
            }
        })
    }

    companion object {
        private const val FIRST_FRAME_LIMIT_MS = 1_500L
        private const val ARTICLE = "article"
        private fun articleIn(intent: Intent): Long? = intent.getLongExtra(ARTICLE, 0).takeIf { it > 0 }

        /** Reader as it was left. */
        fun open(context: Context): Intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

        /** Reader with that article open. */
        fun openArticle(context: Context, id: Long): Intent = Intent(context, MainActivity::class.java).putExtra(ARTICLE, id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
}
