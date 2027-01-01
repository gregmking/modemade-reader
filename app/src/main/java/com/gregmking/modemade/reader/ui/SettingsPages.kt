package com.gregmking.modemade.reader.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import android.widget.Toast
import com.gregmking.modemade.design.api.AppAboutCard
import com.gregmking.modemade.design.api.AppContentRow
import com.gregmking.modemade.design.api.AppIconMark
import com.gregmking.modemade.design.api.AppListRow
import com.gregmking.modemade.design.api.AppPage
import com.gregmking.modemade.design.api.AppRowGroup
import com.gregmking.modemade.design.api.AppSection
import com.gregmking.modemade.design.api.AppSettingIcon
import com.gregmking.modemade.design.api.AppSymbol
import com.gregmking.modemade.design.api.AppText
import com.gregmking.modemade.design.api.AppThemePreview
import com.gregmking.modemade.design.api.GroupRow
import com.gregmking.modemade.design.api.Modemade
import com.gregmking.modemade.design.api.SettingTone
import com.gregmking.modemade.design.api.TextRole
import com.gregmking.modemade.design.api.ThemeMode
import com.gregmking.modemade.design.api.UiSymbol
import com.gregmking.modemade.design.api.decisions
import com.gregmking.modemade.reader.BuildConfig
import com.gregmking.modemade.reader.R
import com.gregmking.modemade.reader.notices
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val HOME = "https://github.com/gregmking/modemade-reader"

@Composable
internal fun SettingsPage(theme: ThemeMode, setTheme: (ThemeMode) -> Unit, hasSites: Boolean, import: () -> Unit, export: () -> Unit, openLicenses: () -> Unit, back: () -> Unit) = AppPage(stringResource(R.string.settings), stringResource(R.string.back), back) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val links = LocalUriHandler.current
    fun open(url: String) = try { links.openUri(url) } catch (_: IllegalArgumentException) { Toast.makeText(context, resources.getString(R.string.link_failed), Toast.LENGTH_SHORT).show() }
    val name = stringResource(R.string.app_name)
    val hasCard = Modemade.decisions.aboutCard
    if (hasCard) AppAboutCard(name, BuildConfig.VERSION_NAME, { AppIconMark(painterResource(R.drawable.ic_launcher_foreground), painterResource(R.drawable.ic_launcher_background)) })
    AppRowGroup({ position ->
        AppContentRow(position) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(12.dp)) {
                AppText(stringResource(R.string.theme), role = TextRole.RowTitle)
                AppThemePreview(theme, setTheme, listOf(stringResource(R.string.theme_system), stringResource(R.string.theme_light), stringResource(R.string.theme_dark)))
            }
        }
    })
    AppSection(stringResource(R.string.library))
    AppRowGroup(
        { position -> AppListRow(stringResource(R.string.import_sites), leading = { AppSettingIcon(UiSymbol.Download, SettingTone.Green) }, groupPosition = position, onClick = import) },
        { position -> AppListRow(stringResource(R.string.export_sites), leading = { AppSettingIcon(UiSymbol.Share, SettingTone.Green) }, enabled = hasSites, groupPosition = position, onClick = export) },
    )
    AppSection(stringResource(R.string.about))
    AppRowGroup(
        if (hasCard) null else { position -> AppListRow(name, trailingText = BuildConfig.VERSION_NAME, groupPosition = position) },
        { position -> AppListRow(stringResource(R.string.licenses), leading = { AppSettingIcon(UiSymbol.Info, SettingTone.Neutral) }, groupPosition = position, onClick = openLicenses) },
        { position -> AppListRow(stringResource(R.string.feedback), leading = { AppSettingIcon(UiSymbol.Edit, SettingTone.Neutral) }, trailing = { AppSymbol(UiSymbol.OpenLink) }, groupPosition = position, onClick = { open("$HOME/issues") }) },
        { position -> AppListRow(stringResource(R.string.privacy), leading = { AppSettingIcon(UiSymbol.Shield, SettingTone.Neutral) }, trailing = { AppSymbol(UiSymbol.OpenLink) }, groupPosition = position, onClick = { open("$HOME/blob/main/PRIVACY.md") }) },
    )
}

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
