package com.gregmking.modemade.reader.ui

import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NavigationTest {
    private val settings = Place(Place.Page.Settings)
    private val licenses = Place(Place.Page.Licenses)

    @Test fun `back closes one page at a time and then returns to New`() {
        val nav = Navigation(Tab.Sites, listOf(settings, licenses))
        assertEquals(settings, nav.behind)
        nav.back(); assertEquals(settings, nav.place)
        nav.back(); assertNull(nav.place); assertEquals(Tab.Sites, nav.tab)
        nav.back(); assertEquals(Tab.New, nav.tab)
    }

    @Test fun `a page on its way out does nothing`() {
        val nav = Navigation(open = listOf(settings))
        nav.open(licenses, from = null)
        nav.back(licenses)
        assertEquals(listOf(settings, 1), listOf(nav.place, nav.depth))
    }

    @Test fun `tapping twice opens a page once`() {
        val nav = Navigation()
        nav.open(settings, null); nav.open(settings, null)
        assertEquals(1, nav.depth)
    }

    @Test fun `it comes back as it was`() {
        val nav = Navigation(Tab.Saved, listOf(settings, Place(Place.Page.License, 2)))
        val saved = with(Navigation.Saver) { SaverScope { true }.save(nav) }
        val back = checkNotNull(Navigation.Saver.restore(checkNotNull(saved)))
        assertEquals(Triple(nav.tab, nav.place, nav.behind), Triple(back.tab, back.place, back.behind))
    }
}
