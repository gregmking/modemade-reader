package com.gregmking.modemade.reader

import android.content.Context
import com.gregmking.modemade.design.api.UiSkin
import com.gregmking.modemade.design.nothing.NothingNotices
import com.gregmking.modemade.design.nothing.NothingSkin

internal val SelectedSkin: UiSkin = NothingSkin

internal val skinLicenses: List<Pair<String, (Context) -> String>> = listOf(
    "Geist" to NothingNotices::geistLicense,
    "Geist Serif" to NothingNotices::geistLegacyLicense,
    "Lucide" to NothingNotices::lucideLicense,
)
