package com.gregmking.modemade.reader

import android.graphics.Bitmap
import java.io.File

/** Which skin these tests were built with. */
internal val skinName: String get() = BuildConfig.FLAVOR

/** Drawings to look at, in app/build/screens. */
internal fun Bitmap.keep(name: String) = File(checkNotNull(System.getProperty("screens")), "$name.png").run {
    parentFile?.mkdirs()
    outputStream().use { compress(Bitmap.CompressFormat.PNG, 100, it) }
}
