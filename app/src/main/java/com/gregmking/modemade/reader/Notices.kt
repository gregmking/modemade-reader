package com.gregmking.modemade.reader

import android.content.Context

/** Who made what Reader is built from, and the license each is used under. */
internal val notices: List<Pair<String, (Context) -> String>> = skinLicenses + listOf<Pair<String, (Context) -> String>>(
    "AndroidX, Kotlin, Hilt, OkHttp, Coil and Mozilla Readability" to { it.resources.openRawResource(R.raw.license_apache_2_0).bufferedReader().use { text -> text.readText() } },
)
