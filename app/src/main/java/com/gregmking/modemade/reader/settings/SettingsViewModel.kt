package com.gregmking.modemade.reader.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gregmking.modemade.design.api.ReadingLook
import com.gregmking.modemade.design.api.ThemeMode
import com.gregmking.modemade.reader.data.CheckWorker
import com.gregmking.modemade.reader.data.TextWork
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class SettingsViewModel @Inject constructor(private val settings: ReaderSettings, private val texts: TextWork, @ApplicationContext private val context: Context) : ViewModel() {
    /** Null until it is read. */
    val theme: StateFlow<ThemeMode?> = settings.theme.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    /** How articles look. */
    val look: StateFlow<ReadingLook> = settings.look.stateIn(viewModelScope, SharingStarted.Eagerly, ReadingLook())
    fun setLook(look: ReadingLook) { viewModelScope.launch { settings.setLook(look) } }
    val choices: StateFlow<Choices> = settings.choices.stateIn(viewModelScope, SharingStarted.Eagerly, Choices())
    fun setChoices(to: Choices) {
        val before = choices.value
        viewModelScope.launch {
            settings.setChoices(to)
            if (to.checkHours != before.checkHours) CheckWorker.schedule(context, to.checkHours)
            if (to.isWifiOnly != before.isWifiOnly) texts.startOver()
        }
    }
    /** Null until it is read. */
    val isWelcomed: StateFlow<Boolean?> = settings.isWelcomed.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    fun setWelcomed() { viewModelScope.launch { settings.setWelcomed() } }
    fun setTheme(mode: ThemeMode) { viewModelScope.launch { settings.setTheme(mode) } }
}
