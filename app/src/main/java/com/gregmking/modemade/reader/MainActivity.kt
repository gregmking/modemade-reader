package com.gregmking.modemade.reader

import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handOverLaunch(SelectedSkin)
        waitForTheme()
        setContent {
            val theme by settings.theme.collectAsStateWithLifecycle()
            ModemadeTheme(SelectedSkin, theme ?: ThemeMode.System) {
                PlatformHaptics { FoldAwareWindow { ReaderScreen(model, theme ?: ThemeMode.System, settings::setTheme) } }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        model.arrived()
    }

    override fun onStop() {
        model.left()
        super.onStop()
    }

    /** Android's splash stays until the theme is read, or the app would open in the wrong one for a moment. */
    private fun waitForTheme() {
        val content = findViewById<View>(android.R.id.content)
        val giveUpAt = SystemClock.uptimeMillis() + FIRST_FRAME_LIMIT_MS
        content.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                val isReady = settings.theme.value != null || SystemClock.uptimeMillis() >= giveUpAt
                if (isReady) content.viewTreeObserver.removeOnPreDrawListener(this)
                return isReady
            }
        })
    }

    private companion object { const val FIRST_FRAME_LIMIT_MS = 1_500L }
}
