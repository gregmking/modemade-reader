package com.gregmking.modemade.reader.settings

import androidx.datastore.core.DataStore
import androidx.datastore.core.IOException
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.gregmking.modemade.design.api.ReadingFont
import com.gregmking.modemade.design.api.ReadingLook
import com.gregmking.modemade.design.api.ReadingPage
import com.gregmking.modemade.design.api.ReadingSpacing
import com.gregmking.modemade.design.api.ThemeMode
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** How articles come and go. */
data class Choices(
    /** Every so many hours, or 0 for only when Reader is opened. */
    val checkHours: Int = 4,
    /** Ahead of time. What someone opens or saves comes over any connection. */
    val isWifiOnly: Boolean = true,
    /** Or 0 for always. */
    val keepDays: Int = 30,
) {
    companion object {
        val CHECK_HOURS = listOf(1, 4, 12, 24, 0)
        val KEEP_DAYS = listOf(7, 30, 90, 0)
    }
}

/** What someone chose. Anything that can't be read is what it was at first. */
@Singleton
class ReaderSettings @Inject constructor(private val store: DataStore<Preferences>) {
    private val all = store.data.catch { if (it is IOException) emit(emptyPreferences()) else throw it }

    val theme: Flow<ThemeMode> = all.map { saved -> ThemeMode.entries.firstOrNull { it.name == saved[THEME] } ?: ThemeMode.System }.distinctUntilChanged()
    suspend fun setTheme(mode: ThemeMode) { store.edit { it[THEME] = mode.name } }

    val look: Flow<ReadingLook> = all.map { saved ->
        val first = ReadingLook()
        ReadingLook(
            font = ReadingFont.entries.firstOrNull { it.name == saved[FONT] } ?: first.font,
            size = saved[SIZE]?.coerceIn(0, ReadingLook.LARGEST) ?: first.size,
            spacing = ReadingSpacing.entries.firstOrNull { it.name == saved[SPACING] } ?: first.spacing,
            page = ReadingPage.entries.firstOrNull { it.name == saved[PAGE] } ?: first.page,
        )
    }.distinctUntilChanged()
    suspend fun setLook(look: ReadingLook) {
        store.edit { it[FONT] = look.font.name; it[SIZE] = look.size; it[SPACING] = look.spacing.name; it[PAGE] = look.page.name }
    }

    /** How fast articles are read aloud. */
    val speed: Flow<Float> = all.map { it[SPEED]?.coerceIn(0.5f, 3f) ?: 1f }.distinctUntilChanged()
    suspend fun setSpeed(speed: Float) { store.edit { it[SPEED] = speed } }

    val choices: Flow<Choices> = all.map { saved ->
        val first = Choices()
        Choices(
            checkHours = saved[HOURS]?.takeIf { it in Choices.CHECK_HOURS } ?: first.checkHours,
            isWifiOnly = saved[WIFI] ?: first.isWifiOnly,
            keepDays = saved[KEEP]?.takeIf { it in Choices.KEEP_DAYS } ?: first.keepDays,
        )
    }.distinctUntilChanged()
    suspend fun setChoices(choices: Choices) { store.edit { it[HOURS] = choices.checkHours; it[WIFI] = choices.isWifiOnly; it[KEEP] = choices.keepDays } }

    /** The first page was seen. */
    val isWelcomed: Flow<Boolean> = all.map { it[WELCOMED] ?: false }.distinctUntilChanged()
    suspend fun setWelcomed() { store.edit { it[WELCOMED] = true } }

    /** All of it as a backup file has it. */
    suspend fun exported(): Map<String, String> = all.first().asMap().entries.associate { (key, value) -> key.name to value.toString() }

    /** From a backup file. What this version doesn't know is left out, and what makes no sense is read as what it was at first. */
    suspend fun restore(saved: Map<String, String>) {
        store.edit { now ->
            for (key in listOf(THEME, FONT, SPACING, PAGE)) saved[key.name]?.let { now[key] = it }
            for (key in listOf(SIZE, HOURS, KEEP)) saved[key.name]?.toIntOrNull()?.let { now[key] = it }
            saved[SPEED.name]?.toFloatOrNull()?.takeIf { it.isFinite() }?.let { now[SPEED] = it }
            saved[WIFI.name]?.toBooleanStrictOrNull()?.let { now[WIFI] = it }
        }
    }

    private companion object {
        val HOURS = intPreferencesKey("check_hours")
        val WIFI = booleanPreferencesKey("wifi_only")
        val KEEP = intPreferencesKey("keep_read_days")
        val WELCOMED = booleanPreferencesKey("welcomed")
        val SPEED = floatPreferencesKey("listening_speed")
        val THEME = stringPreferencesKey("theme")
        val FONT = stringPreferencesKey("reading_font")
        val SIZE = intPreferencesKey("reading_size")
        val SPACING = stringPreferencesKey("reading_spacing")
        val PAGE = stringPreferencesKey("reading_page")
    }
}
