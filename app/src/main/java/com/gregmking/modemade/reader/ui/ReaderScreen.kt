package com.gregmking.modemade.reader.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.gregmking.modemade.design.api.AppEmptyPage
import com.gregmking.modemade.design.api.AppPageScroll
import com.gregmking.modemade.design.api.AppPageTop
import com.gregmking.modemade.design.api.AppPages
import com.gregmking.modemade.design.api.AppScaffold
import com.gregmking.modemade.design.api.AppSearchField
import com.gregmking.modemade.design.api.AppSearchPage
import com.gregmking.modemade.design.api.AppSearchState
import com.gregmking.modemade.design.api.AppSymbol
import com.gregmking.modemade.design.api.EmptyScene
import com.gregmking.modemade.design.api.LabeledAction
import com.gregmking.modemade.design.api.LocalDockPadding
import com.gregmking.modemade.design.api.LocalPageTop
import com.gregmking.modemade.design.api.Modemade
import com.gregmking.modemade.design.api.NavDestination
import com.gregmking.modemade.design.api.PageMove
import com.gregmking.modemade.design.api.ThemeMode
import com.gregmking.modemade.design.api.UiSymbol
import com.gregmking.modemade.design.api.rememberAppSearchState
import com.gregmking.modemade.reader.PlatformActions
import com.gregmking.modemade.reader.PlatformTabHead
import com.gregmking.modemade.reader.R

/** The whole app: three tabs, the pages over them, and the search over everything. */
@Composable
internal fun ReaderScreen(theme: ThemeMode, setTheme: (ThemeMode) -> Unit, nav: Navigation = rememberNavigation()) {
    val search = rememberAppSearchState()
    val kept = rememberSaveableStateHolder()
    // A page keeps its place while it is open, and gives it up once it's left.
    val opened = remember { mutableSetOf<String>() }
    val place = nav.place
    LaunchedEffect(place, nav.depth) {
        if (place == null) { opened.forEach(kept::removeState); opened.clear() } else opened += place.key
    }
    val shown = Shown(place, nav.depth)
    AppPages(shown, { from, to -> if (to.depth >= from.depth) PageMove.Open else PageMove.Close }, Modifier.fillMaxSize(),
        back = if (place != null) Shown(nav.behind, nav.depth - 1) else null, onBack = { nav.back() }) { (at) ->
        val back = { nav.back(at) }
        when (at?.page) {
            null -> Tabs(nav, search, kept::SaveableStateProvider)
            Place.Page.Settings -> kept.SaveableStateProvider(at.key) { SettingsPage(theme, setTheme, { nav.open(Place(Place.Page.Licenses), at) }, back) }
            Place.Page.Licenses -> kept.SaveableStateProvider(at.key) { LicensesPage({ nav.open(Place(Place.Page.License, it.toLong()), at) }, back) }
            Place.Page.License -> kept.SaveableStateProvider(at.key) { LicensePage(at.id.toInt(), back) }
        }
    }
    AppSearchPage(search, stringResource(R.string.search_hint), stringResource(R.string.back), stringResource(R.string.clear), onSearch = {}) {
        if (search.field.text.isNotBlank()) EmptyPage(R.string.search_nothing, R.string.search_nothing_detail)
    }
}

private data class Shown(val place: Place?, val depth: Int)

@Composable
private fun Tabs(nav: Navigation, search: AppSearchState, keep: @Composable (Any, @Composable () -> Unit) -> Unit) {
    val hint = stringResource(R.string.search_hint)
    AppScaffold(
        title = stringResource(R.string.launcher_name),
        destinations = listOf(
            NavDestination(stringResource(R.string.tab_new), { AppSymbol(UiSymbol.New) }, { AppSymbol(UiSymbol.NewSelected) }),
            NavDestination(stringResource(R.string.tab_saved), { AppSymbol(UiSymbol.Bookmark) }, { AppSymbol(UiSymbol.BookmarkFilled) }),
            NavDestination(stringResource(R.string.tab_sites), { AppSymbol(UiSymbol.Sites) }),
        ),
        selectedIndex = nav.tab.ordinal,
        onNavigate = { nav.select(Tab.entries[it]) },
        edgeToEdge = true,
        search = LabeledAction(hint, { search.open() }),
    ) {
        val openSettings = { nav.open(Place(Place.Page.Settings), null) }
        AppPageTop(Modifier.fillMaxSize(), header = { AppSearchField(search, hint, actions = { PlatformActions(openSettings) }) }) {
            AppPages(nav.tab, { _, _ -> PageMove.Sideways }, Modifier.fillMaxSize(), { from, to -> to.ordinal.compareTo(from.ordinal) },
                back = Tab.New.takeIf { nav.tab != it && nav.place == null && !search.isOpen }, onBack = { nav.back(null) }) { tab ->
                keep(tab) {
                    when (tab) {
                        Tab.New -> EmptyTab(R.string.tab_new, R.string.new_empty, R.string.new_empty_detail, openSettings)
                        Tab.Saved -> EmptyTab(R.string.tab_saved, R.string.saved_empty, R.string.saved_empty_detail, openSettings)
                        Tab.Sites -> EmptyTab(R.string.tab_sites, R.string.sites_empty, R.string.sites_empty_detail, openSettings)
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyTab(name: Int, title: Int, detail: Int, openSettings: () -> Unit) = TabPage(stringResource(name), openSettings) {
    item("empty") {
        // In the middle of what the page has left, and as high as it needs in large text.
        Box(Modifier.fillMaxWidth().heightIn(min = LocalWindowInfo.current.containerDpSize.height * 0.6f), Alignment.Center) { EmptyPage(title, detail) }
    }
}

/** What scrolls under the search field, or under the tabs. */
@Composable
internal fun TabPage(title: String, openSettings: () -> Unit, content: LazyListScope.() -> Unit) {
    val list = rememberLazyListState()
    AppPageScroll(list)
    LazyColumn(Modifier.fillMaxSize(), list, pagePadding()) {
        item("head") { PlatformTabHead(title, openSettings) }
        content()
    }
}

@Composable
internal fun pagePadding(top: Dp = 8.dp, bottom: Dp = 24.dp): PaddingValues {
    val side = Modemade.tokens.spacing.page
    return PaddingValues(side, top + LocalPageTop.current, side, bottom + LocalDockPadding.current)
}

@Composable
private fun EmptyPage(title: Int, detail: Int, modifier: Modifier = Modifier) = AppEmptyPage(stringResource(title), stringResource(detail), null, EmptyScene.Queue, modifier)
