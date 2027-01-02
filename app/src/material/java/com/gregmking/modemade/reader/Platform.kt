package com.gregmking.modemade.reader


import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.gregmking.modemade.design.api.AppIconButton
import com.gregmking.modemade.design.api.AppSiteMark
import com.gregmking.modemade.design.api.AppStyledText
import com.gregmking.modemade.design.api.AppText
import com.gregmking.modemade.design.api.LabeledAction
import com.gregmking.modemade.design.api.Modemade
import com.gregmking.modemade.design.api.TextRole
import com.gregmking.modemade.design.api.TextTone
import com.gregmking.modemade.design.api.UiSlot
import com.gregmking.modemade.design.api.UiSymbol
import com.gregmking.modemade.design.material.MaterialSection
import com.gregmking.modemade.design.material.MaterialSignatureHaptics
import com.gregmking.modemade.design.material.MaterialTabHead
import com.gregmking.modemade.design.material.MaterialWelcomeArt

@Composable
internal fun PlatformHaptics(content: UiSlot) = MaterialSignatureHaptics(content)

/** Beside the search field. */
@Composable
internal fun PlatformActions(openSettings: () -> Unit) = AppIconButton(UiSymbol.Settings, stringResource(R.string.settings), openSettings)

@Composable
internal fun PlatformTabHead(title: String, action: LabeledAction?, @Suppress("UNUSED_PARAMETER") openSettings: () -> Unit) = MaterialTabHead(title, Modifier.padding(bottom = 8.dp), action)

/** What is said over a group. What can be done with the whole page is beside its name. */
@Composable
internal fun PlatformSection(title: String, @Suppress("UNUSED_PARAMETER") action: LabeledAction? = null) = MaterialSection(title)

internal const val PlatformCountsSites = false

@Composable
internal fun PlatformSiteHead(title: String, address: String, icon: UiSlot?, actions: UiSlot) = Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), Arrangement.spacedBy(16.dp)) {
    Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
        AppSiteMark(title, size = 84.dp, icon = icon)
        Column(Modifier.weight(1f)) {
            AppStyledText(title, Modemade.tokens.typography.headline, Modifier.semantics { heading() })
            AppText(address, role = TextRole.Supporting, tone = TextTone.Secondary)
        }
    }
    actions()
}

internal const val PlatformWelcomeIsCentered = true

@Composable
internal fun PlatformWelcomeGround() = Unit

/** An open book on a shape that slowly turns. */
@Composable
internal fun PlatformWelcomeArt() = MaterialWelcomeArt { Image(painterResource(R.drawable.ic_launcher_monochrome), null, Modifier.requiredSize(312.dp), colorFilter = ColorFilter.tint(Modemade.tokens.colors.accent)) }
