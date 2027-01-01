package com.gregmking.modemade.reader

import android.content.Context
import com.gregmking.modemade.design.api.UiSkin
import com.gregmking.modemade.design.material.MaterialNotices
import com.gregmking.modemade.design.material.MaterialSkin

internal val SelectedSkin: UiSkin = MaterialSkin

internal val skinLicenses: List<Pair<String, (Context) -> String>> = listOf(
    "Google Sans Flex" to MaterialNotices::googleSansFlexLicense,
    "Material Symbols" to MaterialNotices::materialSymbolsLicense,
    "MaterialKolor" to MaterialNotices::materialKolorLicense,
)
