package com.gregmking.modemade.reader.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri

/** Opens a page in the browser, or says that nothing can. Only web pages: a feed could name any address. */
internal fun openLink(context: Context, url: String): Boolean {
    val address = url.toUri()
    if (address.scheme?.lowercase() !in setOf("http", "https")) return false
    return try {
        context.startActivity(Intent(Intent.ACTION_VIEW, address).addCategory(Intent.CATEGORY_BROWSABLE))
        true
    } catch (_: ActivityNotFoundException) { false } catch (_: SecurityException) { false }
}

internal fun share(context: Context, title: String, url: String) =
    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url).putExtra(Intent.EXTRA_SUBJECT, title), null))
