package com.gregmking.modemade.reader


import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.gregmking.modemade.design.api.AppButton
import com.gregmking.modemade.design.api.AppIconButton
import com.gregmking.modemade.design.api.AppIconMark
import com.gregmking.modemade.design.api.AppSection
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
import com.gregmking.modemade.design.oneui.OneUiMenu
import com.gregmking.modemade.design.oneui.OneUiMenuItem

@Composable
internal fun PlatformHaptics(content: UiSlot) = content()

/** The settings are behind the sign for more, as in Samsung's apps. */
@Composable
internal fun PlatformActions(openSettings: () -> Unit) = Box {
    var isOpen by remember { mutableStateOf(false) }
    AppIconButton(UiSymbol.More, stringResource(R.string.more_options), { isOpen = true })
    if (isOpen) OneUiMenu(listOf(listOf(OneUiMenuItem(stringResource(R.string.settings), { isOpen = false; openSettings() }))), { isOpen = false })
}

/** The tab has said its name. */
@Composable
internal fun PlatformTabHead(@Suppress("UNUSED_PARAMETER") title: String, @Suppress("UNUSED_PARAMETER") action: LabeledAction?, @Suppress("UNUSED_PARAMETER") openSettings: () -> Unit) = Unit

/** What is said over a group, and beside it what can be done with all of them. */
@Composable
internal fun PlatformSection(title: String, action: LabeledAction? = null) = Row(Modifier.fillMaxWidth().padding(top = if (action == null) 12.dp else 0.dp, bottom = if (action == null) 8.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
    AppSection(title, Modifier.weight(1f))
    action?.let { AppButton(it.label, it.onClick, kind = ButtonKind.Text, enabled = it.enabled) }
}

/** Its name is in the tab, so over the list stands how many there are. */
internal const val PlatformCountsSites = true

@Composable
internal fun PlatformSiteHead(title: String, address: String, icon: UiSlot?, actions: UiSlot) = Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    AppSiteMark(title, size = 84.dp, icon = icon)
    AppStyledText(title, Modemade.tokens.typography.display, Modifier.padding(top = 14.dp).semantics { heading() }, align = TextAlign.Center)
    AppText(address, Modifier.padding(top = 2.dp, bottom = 16.dp), TextRole.Supporting, TextTone.Secondary)
    actions()
}

internal const val PlatformWelcomeIsCentered = true

/** The app's color, coming up from the end of the screen. */
@Composable
internal fun PlatformWelcomeGround() {
    val glow = if (Modemade.tokens.colors.page.luminance() > 0.5f) Color(0xFF9FD8D0) else Color(0xFF0E4F4B)
    Box(Modifier.fillMaxSize().drawBehind {
        val end = Offset(size.width / 2, size.height)
        drawRect(Brush.radialGradient(listOf(glow, glow.copy(alpha = 0f)), end, size.height * 0.42f))
    })
}

@Composable
internal fun PlatformWelcomeArt() = Box(Modifier.size(92.dp).clip(RoundedCornerShape(28.dp))) {
    AppIconMark(painterResource(R.drawable.ic_launcher_foreground), painterResource(R.drawable.ic_launcher_background))
}
