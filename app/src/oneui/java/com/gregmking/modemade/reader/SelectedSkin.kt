package com.gregmking.modemade.reader

import android.content.Context
import com.gregmking.modemade.design.api.UiSkin
import com.gregmking.modemade.design.oneui.OneUiNotices
import com.gregmking.modemade.design.oneui.OneUiSkin

internal val SelectedSkin: UiSkin = OneUiSkin

internal val skinLicenses: List<Pair<String, (Context) -> String>> = listOf(
    "Figtree" to OneUiNotices::figtreeLicense,
)
