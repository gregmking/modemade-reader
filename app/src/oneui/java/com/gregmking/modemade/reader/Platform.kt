package com.gregmking.modemade.reader


import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.gregmking.modemade.design.api.AppIconButton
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
internal fun PlatformTabHead(@Suppress("UNUSED_PARAMETER") title: String, @Suppress("UNUSED_PARAMETER") openSettings: () -> Unit) = Unit
