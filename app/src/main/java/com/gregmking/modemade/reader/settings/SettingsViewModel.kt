package com.gregmking.modemade.reader.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gregmking.modemade.design.api.ReadingLook
import com.gregmking.modemade.design.api.ThemeMode
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class SettingsViewModel @Inject constructor(private val settings: ReaderSettings) : ViewModel() {
    /** Null until it is read. */
    val theme: StateFlow<ThemeMode?> = settings.theme.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    /** How articles look. */
    val look: StateFlow<ReadingLook> = settings.look.stateIn(viewModelScope, SharingStarted.Eagerly, ReadingLook())
    fun setLook(look: ReadingLook) { viewModelScope.launch { settings.setLook(look) } }
    fun setTheme(mode: ThemeMode) { viewModelScope.launch { settings.setTheme(mode) } }
}
