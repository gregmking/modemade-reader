package com.gregmking.modemade.reader.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.gregmking.modemade.design.api.AppAboutCard
import com.gregmking.modemade.design.api.AppContentRow
import com.gregmking.modemade.design.api.AppIconMark
import com.gregmking.modemade.design.api.AppListRow
import com.gregmking.modemade.design.api.AppOptionRow
import com.gregmking.modemade.design.api.AppPage
import com.gregmking.modemade.design.api.AppPanel
import com.gregmking.modemade.design.api.AppRowGroup
import com.gregmking.modemade.design.api.AppSection
import com.gregmking.modemade.design.api.AppSettingIcon
import com.gregmking.modemade.design.api.AppSymbol
import com.gregmking.modemade.design.api.AppText
import com.gregmking.modemade.design.api.AppThemePreview
import com.gregmking.modemade.design.api.AppToggle
import com.gregmking.modemade.design.api.GroupRow
import com.gregmking.modemade.design.api.Modemade
import com.gregmking.modemade.design.api.ReadingFont
import com.gregmking.modemade.design.api.ReadingLook
import com.gregmking.modemade.design.api.ReadingSpacing
import com.gregmking.modemade.design.api.SettingTone
import com.gregmking.modemade.design.api.TextRole
import com.gregmking.modemade.design.api.ThemeMode
import com.gregmking.modemade.design.api.UiSymbol
import com.gregmking.modemade.design.api.decisions
import com.gregmking.modemade.reader.BuildConfig
import com.gregmking.modemade.reader.R
import com.gregmking.modemade.reader.listening.openVoices
import com.gregmking.modemade.reader.listening.voiceLanguage
import com.gregmking.modemade.reader.notices
import com.gregmking.modemade.reader.settings.Choices
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val HOME = "https://github.com/gregmking/modemade-reader"

@Composable
internal fun SettingsPage(
    theme: ThemeMode, setTheme: (ThemeMode) -> Unit, look: ReadingLook, setLook: (ReadingLook) -> Unit, choices: Choices, setChoices: (Choices) -> Unit,
    hasSites: Boolean, files: Files, openLicenses: () -> Unit, back: () -> Unit,
) = AppPage(stringResource(R.string.settings), stringResource(R.string.back), back) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val links = LocalUriHandler.current
    fun openPage(url: String) = try { links.openUri(url) } catch (_: IllegalArgumentException) { Toast.makeText(context, resources.getString(R.string.link_failed), Toast.LENGTH_SHORT).show() }
    val name = stringResource(R.string.app_name)
    val hasCard = Modemade.decisions.aboutCard
    if (hasCard) AppAboutCard(name, BuildConfig.VERSION_NAME, { AppIconMark(painterResource(R.drawable.ic_launcher_foreground), painterResource(R.drawable.ic_launcher_background)) })
    var open by rememberSaveable { mutableStateOf<Panel?>(null) }
    val close = { open = null }
    val voice by produceState<String?>(null) { value = voiceLanguage(context) }
    AppRowGroup({ position ->
        AppContentRow(position) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(12.dp)) {
                AppText(stringResource(R.string.theme), role = TextRole.RowTitle)
                AppThemePreview(theme, setTheme, listOf(stringResource(R.string.theme_system), stringResource(R.string.theme_light), stringResource(R.string.theme_dark)))
            }
        }
    }, { position -> AppListRow(stringResource(R.string.text), subtitle = lookWords(look), leading = { AppSettingIcon(UiSymbol.TextSettings) }, groupPosition = position, onClick = { open = Panel.Text }) })
    AppSection(stringResource(R.string.articles))
    AppRowGroup(
        { position -> AppListRow(stringResource(R.string.check_sites), subtitle = hoursWords(choices.checkHours), leading = { AppSettingIcon(UiSymbol.Refresh, SettingTone.Green) }, groupPosition = position, onClick = { open = Panel.Check }) },
        { position -> AppToggle(stringResource(R.string.wifi_only), choices.isWifiOnly, { setChoices(choices.copy(isWifiOnly = it)) }, leading = { AppSettingIcon(UiSymbol.Download, SettingTone.Cool) }, groupPosition = position) },
        { position -> AppListRow(stringResource(R.string.keep_read), subtitle = daysWords(choices.keepDays), leading = { AppSettingIcon(UiSymbol.History, SettingTone.Cool) }, groupPosition = position, onClick = { open = Panel.Keep }) },
    )
    AppSection(stringResource(R.string.listening))
    AppRowGroup({ position -> AppListRow(stringResource(R.string.voice), subtitle = voice, leading = { AppSettingIcon(UiSymbol.Headphones, SettingTone.Warm) }, trailing = { AppSymbol(UiSymbol.OpenLink) }, groupPosition = position, onClick = { openVoices(context) }) })
    AppSection(stringResource(R.string.library))
    AppRowGroup(
        { position -> AppListRow(stringResource(R.string.import_sites), leading = { AppSettingIcon(UiSymbol.Download, SettingTone.Green) }, groupPosition = position, onClick = files.import) },
        { position -> AppListRow(stringResource(R.string.export_sites), leading = { AppSettingIcon(UiSymbol.Share, SettingTone.Green) }, enabled = hasSites, groupPosition = position, onClick = files.export) },
        { position -> AppListRow(stringResource(R.string.backup), leading = { AppSettingIcon(UiSymbol.Folder, SettingTone.Cool) }, groupPosition = position, onClick = { open = Panel.Backup }) },
    )
    AppSection(stringResource(R.string.about))
    AppRowGroup(
        if (hasCard) null else { position -> AppListRow(name, trailingText = BuildConfig.VERSION_NAME, groupPosition = position) },
        { position -> AppListRow(stringResource(R.string.licenses), leading = { AppSettingIcon(UiSymbol.Info, SettingTone.Neutral) }, groupPosition = position, onClick = openLicenses) },
        { position -> AppListRow(stringResource(R.string.feedback), leading = { AppSettingIcon(UiSymbol.Edit, SettingTone.Neutral) }, trailing = { AppSymbol(UiSymbol.OpenLink) }, groupPosition = position, onClick = { openPage("$HOME/issues") }) },
        { position -> AppListRow(stringResource(R.string.privacy), leading = { AppSettingIcon(UiSymbol.Shield, SettingTone.Neutral) }, trailing = { AppSymbol(UiSymbol.OpenLink) }, groupPosition = position, onClick = { openPage("$HOME/blob/main/PRIVACY.md") }) },
    )
    open?.let { SettingsPanel(it, look, setLook, choices, setChoices, files, close) }
}

/** What can be done with files. [isMoving] while a backup is written or read. */
internal class Files(val import: () -> Unit, val export: () -> Unit, val backUp: () -> Unit, val restore: () -> Unit, val isMoving: Boolean)

private enum class Panel { Text, Check, Keep, Backup }

@Composable
private fun SettingsPanel(open: Panel, look: ReadingLook, setLook: (ReadingLook) -> Unit, choices: Choices, setChoices: (Choices) -> Unit, files: Files, close: () -> Unit) = when (open) {
    Panel.Text -> LookPanel(look, setLook, close)
    Panel.Check -> OptionsPanel(stringResource(R.string.check_sites), Choices.CHECK_HOURS, choices.checkHours, { hoursWords(it) }, { setChoices(choices.copy(checkHours = it)) }, close)
    Panel.Keep -> OptionsPanel(stringResource(R.string.keep_read), Choices.KEEP_DAYS, choices.keepDays, { daysWords(it) }, { setChoices(choices.copy(keepDays = it)) }, close)
    Panel.Backup -> AppPanel(close, stringResource(R.string.close)) {
        PanelTitle(stringResource(R.string.backup))
        PanelRows(
            { position -> AppListRow(stringResource(R.string.back_up), subtitle = stringResource(R.string.back_up_detail), leading = { AppSymbol(UiSymbol.Folder) }, enabled = !files.isMoving, groupPosition = position, onClick = { files.backUp(); close() }) },
            { position -> AppListRow(stringResource(R.string.restore), subtitle = stringResource(R.string.restore_detail), leading = { AppSymbol(UiSymbol.History) }, enabled = !files.isMoving, groupPosition = position, onClick = { files.restore(); close() }) },
        )
    }
}

@Composable
private fun OptionsPanel(title: String, options: List<Int>, chosen: Int, words: @Composable (Int) -> String, choose: (Int) -> Unit, close: () -> Unit) = AppPanel(close, stringResource(R.string.close)) {
    PanelTitle(title)
    PanelRows(*options.map<Int, GroupRow> { option -> { position -> AppOptionRow(words(option), null, option == chosen, { choose(option); close() }, position) } }.toTypedArray())
}

@Composable
private fun PanelRows(vararg rows: GroupRow) = Box(Modifier.padding(horizontal = Modemade.tokens.spacing.page).padding(bottom = 16.dp)) { AppRowGroup(*rows) }

@Composable
private fun hoursWords(hours: Int): String = when (hours) {
    0 -> stringResource(R.string.check_on_open)
    24 -> stringResource(R.string.every_day)
    else -> pluralStringResource(R.plurals.every_hours, hours, hours)
}

@Composable
private fun daysWords(days: Int): String = if (days == 0) stringResource(R.string.always) else pluralStringResource(R.plurals.days, days, days)

/** "Sans, normal spacing". */
@Composable
private fun lookWords(look: ReadingLook): String = stringResource(R.string.text_summary,
    stringResource(when (look.font) { ReadingFont.Sans -> R.string.text_sans; ReadingFont.Serif -> R.string.text_serif; ReadingFont.Mono -> R.string.text_mono }),
    stringResource(when (look.spacing) { ReadingSpacing.Tight -> R.string.spacing_tight_inline; ReadingSpacing.Normal -> R.string.spacing_normal_inline; ReadingSpacing.Wide -> R.string.spacing_wide_inline }))

@Composable
internal fun LicensesPage(open: (Int) -> Unit, back: () -> Unit) = AppPage(stringResource(R.string.licenses), stringResource(R.string.back), back) {
    AppRowGroup(*notices.mapIndexed<Pair<String, *>, GroupRow> { index, (name, _) -> { AppListRow(name, onClick = { open(index) }, groupPosition = it) } }.toTypedArray())
}

@Composable
internal fun LicensePage(index: Int, back: () -> Unit) {
    val context = LocalContext.current
    val (name, read) = notices[index.coerceIn(notices.indices)]
    val text by produceState("", index) { value = withContext(Dispatchers.IO) { read(context) } }
    AppPage(name, stringResource(R.string.back), back) { AppText(text, Modifier.padding(horizontal = Modemade.tokens.spacing.textInset), TextRole.Supporting) }
}
