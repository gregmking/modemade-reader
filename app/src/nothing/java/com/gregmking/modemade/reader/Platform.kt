package com.gregmking.modemade.reader


import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.gregmking.modemade.design.api.AppButton
import com.gregmking.modemade.design.api.AppIconButton
import com.gregmking.modemade.design.api.AppSiteMark
import com.gregmking.modemade.design.api.AppStyledText
import com.gregmking.modemade.design.api.AppText
import com.gregmking.modemade.design.api.ButtonKind
import com.gregmking.modemade.design.api.LabeledAction
import com.gregmking.modemade.design.api.Modemade
import com.gregmking.modemade.design.api.TextRole
import com.gregmking.modemade.design.api.TextTone
import com.gregmking.modemade.design.api.UiSlot
import com.gregmking.modemade.design.api.UiSymbol
import com.gregmking.modemade.design.nothing.NothingSection
import com.gregmking.modemade.design.nothing.NothingTitle

@Composable
internal fun PlatformHaptics(content: UiSlot) = content()

/** Search is in the dock, so there is no field to stand beside. */
@Composable
internal fun PlatformActions(@Suppress("UNUSED_PARAMETER") openSettings: () -> Unit) = Unit

@Composable
internal fun PlatformTabHead(title: String, action: LabeledAction?, openSettings: () -> Unit) = Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
    Box(Modifier.align(Alignment.End)) { AppIconButton(UiSymbol.Settings, stringResource(R.string.settings), openSettings) }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        NothingTitle(title, Modifier.weight(1f))
        action?.let { AppButton(it.label, it.onClick, kind = ButtonKind.Secondary, enabled = it.enabled) }
    }
}

/** What is said over a group. What can be done with the whole page is beside its name. */
@Composable
internal fun PlatformSection(title: String, @Suppress("UNUSED_PARAMETER") action: LabeledAction? = null) = NothingSection(title)

internal const val PlatformCountsSites = false

@Composable
internal fun PlatformSiteHead(title: String, address: String, icon: UiSlot?, actions: UiSlot) = Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), Arrangement.spacedBy(16.dp)) {
    Row(Modifier.padding(horizontal = Modemade.tokens.spacing.textInset), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        AppSiteMark(title, size = 72.dp, icon = icon)
        Column(Modifier.weight(1f)) {
            AppStyledText(title, Modemade.tokens.typography.hero, Modifier.semantics { heading() })
            AppText(address, role = TextRole.Supporting, tone = TextTone.Secondary)
        }
    }
    actions()
}
