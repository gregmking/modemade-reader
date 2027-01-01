package com.gregmking.modemade.reader.settings

import androidx.datastore.core.DataStore
import androidx.datastore.core.IOException
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.gregmking.modemade.design.api.ThemeMode
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** What someone chose. Anything that can't be read is what it was at first. */
@Singleton
class ReaderSettings @Inject constructor(private val store: DataStore<Preferences>) {
    private val all = store.data.catch { if (it is IOException) emit(emptyPreferences()) else throw it }

    val theme: Flow<ThemeMode> = all.map { saved -> ThemeMode.entries.firstOrNull { it.name == saved[THEME] } ?: ThemeMode.System }.distinctUntilChanged()
    suspend fun setTheme(mode: ThemeMode) { store.edit { it[THEME] = mode.name } }

    private companion object { val THEME = stringPreferencesKey("theme") }
}
