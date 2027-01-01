package com.gregmking.modemade.reader


import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.gregmking.modemade.design.api.AppIconButton
import com.gregmking.modemade.design.api.UiSlot
import com.gregmking.modemade.design.api.UiSymbol
import com.gregmking.modemade.design.nothing.NothingTitle

@Composable
internal fun PlatformHaptics(content: UiSlot) = content()

/** Search is in the dock, so there is no field to stand beside. */
@Composable
internal fun PlatformActions(@Suppress("UNUSED_PARAMETER") openSettings: () -> Unit) = Unit

@Composable
internal fun PlatformTabHead(title: String, openSettings: () -> Unit) = Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
    Box(Modifier.align(Alignment.End)) { AppIconButton(UiSymbol.Settings, stringResource(R.string.settings), openSettings) }
    NothingTitle(title)
}
