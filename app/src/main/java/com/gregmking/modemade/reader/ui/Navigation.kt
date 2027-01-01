package com.gregmking.modemade.reader.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

internal enum class Tab { New, Saved, Sites }

/** A page over the tabs. [id] says which one, where there are several of its kind. */
internal data class Place(val page: Page, val id: Long = 0) {
    enum class Page { Article, Site, Settings, Licenses, License }
    /** What the page saves, such as how far it is scrolled, goes by this. */
    val key get() = "${page.name}-$id"
}

/** What to open, asked for from outside the screens: an [article], or else a [tab]. */
internal data class Wanted(val article: Long? = null, val tab: Tab? = null)

/** Where someone is: a tab, and the pages opened over it. */
internal class Navigation(tab: Tab = Tab.New, open: List<Place> = emptyList()) {
    var tab by mutableStateOf(tab)
        private set
    private val opened = mutableStateListOf<Place>().apply { addAll(open) }

    /** Null on a tab. */
    val place: Place? get() = opened.lastOrNull()
    /** The one Back leads to, or null if that is a tab. */
    val behind: Place? get() = opened.getOrNull(opened.size - 2)
    val depth: Int get() = opened.size

    fun select(to: Tab) { opened.clear(); tab = to }

    /** [from] is the page that was tapped: one on its way out doesn't open anything. */
    fun open(to: Place, from: Place? = place) { if (from == place && to != place) opened += to }
    /** From the list beside the pages: instead of all of them. */
    fun show(to: Place) { if (to != place) { opened.clear(); opened += to } }
    /** Instead of the page that is open, so that Back doesn't go through everything that was read. */
    fun replace(to: Place, from: Place?) { if (from == place && from != null) opened[opened.lastIndex] = to }
    fun back(from: Place? = place) {
        if (from != place) return
        if (opened.isNotEmpty()) opened.removeAt(opened.lastIndex) else tab = Tab.New
    }

    companion object {
        val Saver = listSaver<Navigation, String>(
            { listOf(it.tab.name) + it.opened.flatMap { place -> listOf(place.page.name, place.id.toString()) } },
            { saved -> Navigation(Tab.valueOf(saved.first()), saved.drop(1).chunked(2) { (page, id) -> Place(Place.Page.valueOf(page), id.toLong()) }) },
        )
    }
}

@Composable
internal fun rememberNavigation(tab: Tab = Tab.New): Navigation = rememberSaveable(saver = Navigation.Saver) { Navigation(tab) }
