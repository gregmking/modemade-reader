package com.gregmking.modemade.reader


import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.gregmking.modemade.design.api.AppIconButton
import com.gregmking.modemade.design.api.UiSlot
import com.gregmking.modemade.design.api.UiSymbol
import com.gregmking.modemade.design.material.MaterialSignatureHaptics
import com.gregmking.modemade.design.material.MaterialTabHead

@Composable
internal fun PlatformHaptics(content: UiSlot) = MaterialSignatureHaptics(content)

/** Beside the search field. */
@Composable
internal fun PlatformActions(openSettings: () -> Unit) = AppIconButton(UiSymbol.Settings, stringResource(R.string.settings), openSettings)

@Composable
internal fun PlatformTabHead(title: String, @Suppress("UNUSED_PARAMETER") openSettings: () -> Unit) = MaterialTabHead(title)
