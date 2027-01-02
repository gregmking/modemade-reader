package com.gregmking.modemade.reader.ui

import android.content.ActivityNotFoundException
import android.content.res.Resources
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gregmking.modemade.design.api.AppEmptyPage
import com.gregmking.modemade.design.api.AppLoading
import com.gregmking.modemade.design.api.AppMessageBar
import com.gregmking.modemade.design.api.AppPageScroll
import com.gregmking.modemade.design.api.AppPageTop
import com.gregmking.modemade.design.api.AppPages
import com.gregmking.modemade.design.api.AppScaffold
import com.gregmking.modemade.design.api.AppSearchField
import com.gregmking.modemade.design.api.AppSearchPage
import com.gregmking.modemade.design.api.AppSearchState
import com.gregmking.modemade.design.api.AppSegmented
import com.gregmking.modemade.design.api.AppSymbol
import com.gregmking.modemade.design.api.EmptyScene
import com.gregmking.modemade.design.api.LabeledAction
import com.gregmking.modemade.design.api.LocalDockPadding
import com.gregmking.modemade.design.api.LocalPageTop
import com.gregmking.modemade.design.api.LocalUiMessages
import com.gregmking.modemade.design.api.Modemade
import com.gregmking.modemade.design.api.NavDestination
import com.gregmking.modemade.design.api.PageMove
import com.gregmking.modemade.design.api.ReadingLook
import com.gregmking.modemade.design.api.ThemeMode
import com.gregmking.modemade.design.api.UiMessage
import com.gregmking.modemade.design.api.UiMessageTimeout
import com.gregmking.modemade.design.api.UiMessages
import com.gregmking.modemade.design.api.UiSymbol
import com.gregmking.modemade.design.api.decisions
import com.gregmking.modemade.design.api.libraryPaneWidth
import com.gregmking.modemade.design.api.rememberAppSearchState
import com.gregmking.modemade.reader.Finding
import com.gregmking.modemade.reader.Happened
import com.gregmking.modemade.reader.PlatformActions
import com.gregmking.modemade.reader.PlatformCountsSites
import com.gregmking.modemade.reader.PlatformSection
import com.gregmking.modemade.reader.PlatformTabHead
import com.gregmking.modemade.reader.R
import com.gregmking.modemade.reader.ReaderViewModel
import com.gregmking.modemade.reader.data.db.ListedArticle
import com.gregmking.modemade.reader.settings.Choices
import java.time.LocalDate

/** The whole app: three tabs, the pages over them, and the search over everything. */
@Composable
internal fun ReaderScreen(model: ReaderViewModel, theme: ThemeMode, setTheme: (ThemeMode) -> Unit, look: ReadingLook, setLook: (ReadingLook) -> Unit,
    choices: Choices = Choices(), setChoices: (Choices) -> Unit = {}, isNew: Boolean = false, onWelcomed: () -> Unit = {}, nav: Navigation = rememberNavigation(), wanted: Wanted? = null, onWanted: () -> Unit = {}) {
    val context = LocalContext.current
    val search = rememberAppSearchState()
    val kept = rememberSaveableStateHolder()
    val messages = remember { UiMessages() }
    val sites by model.sites.collectAsStateWithLifecycle()
    var more by remember { mutableStateOf<ListedArticle?>(null) }
    // A page keeps its place while it is open, and gives it up once it's left.
    val opened = remember { mutableSetOf<String>() }
    val place = nav.place
    LaunchedEffect(place, nav.depth) {
        if (place == null) { opened.forEach(kept::removeState); opened.clear() } else opened += place.key
    }
    // From the sheet that saves from other apps.
    LaunchedEffect(wanted) { if (wanted != null) { onWelcomed(); search.close(); wanted.tab?.let(nav::select); wanted.article?.let { nav.open(Place(Place.Page.Article, it)) }; onWanted() } }
    val resources = LocalResources.current
    LaunchedEffect(model) { model.happened.collect { messages.show(messageFor(it, resources, model)) } }
    LaunchedEffect(model) { model.listening.failed.collect { messages.show(resources.getString(R.string.listening_failed)) } }
    UiMessageTimeout(messages)

    fun failed() = messages.show(resources.getString(R.string.link_failed))
    val reader = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let { file -> onWelcomed(); model.import(file) } }
    val writer = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/x-opml")) { it?.let(model::export) }
    // Lists of sites come under all kinds of names, so any file can be picked.
    val import = { try { reader.launch(arrayOf("*/*")) } catch (_: ActivityNotFoundException) { failed() } }
    val export = { try { writer.launch(resources.getString(R.string.export_name)) } catch (_: ActivityNotFoundException) { failed() } }
    val backupWriter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { it?.let(model::backUp) }
    val backupReader = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(model::restoreFrom) }
    val isMoving by model.isMoving.collectAsStateWithLifecycle()
    val files = Files(import, export,
        backUp = { try { backupWriter.launch(resources.getString(R.string.backup_name, LocalDate.now().toString())) } catch (_: ActivityNotFoundException) { failed() } },
        restore = { try { backupReader.launch(arrayOf("application/zip", "application/octet-stream")) } catch (_: ActivityNotFoundException) { failed() } }, isMoving)
    fun openPage(url: String) { if (!openLink(context, url)) failed() }
    val actions = ArticleActions(
        open = { nav.open(Place(Place.Page.Article, it.article.id)) },
        setRead = model::setRead, setSaved = model::setSaved, setArchived = model::setArchived, more = { more = it },
    )

    var isFull by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(place == null) { if (place == null) isFull = false }

    CompositionLocalProvider(LocalUiMessages provides messages) { BoxWithConstraints(Modifier.fillMaxSize()) {
        // On a wide screen an article or a site stands beside the list it came from.
        val pane = libraryPaneWidth(maxWidth - RAIL, maxHeight, LocalDensity.current.fontScale)
        val isBeside = pane != null && place != null && place.page in BESIDE
        fun backFrom(at: Place?) { if (isBeside && isFull && at == place) isFull = false else nav.back(at) }
        val page: @Composable (Place) -> Unit = { at ->
            val back = { backFrom(at) }
            kept.SaveableStateProvider(at.key) {
                when (at.page) {
                    Place.Page.Article -> ArticlePage(at.id, model, actions, look, setLook, ::openPage, { share(context, it.article.title, it.article.url) },
                        { nav.open(Place(Place.Page.Site, it), at) }, { nav.replace(Place(Place.Page.Article, it), at) }, if (isBeside && !isFull) ({ isFull = true }) else null, back)
                    Place.Page.Site -> SitePage(at.id, model, actions, back)
                    Place.Page.Settings -> SettingsPage(theme, setTheme, look, setLook, choices, setChoices, sites?.isNotEmpty() == true, files, ::openPage, { nav.open(Place(Place.Page.Licenses), at) }, back)
                    Place.Page.Licenses -> LicensesPage({ nav.open(Place(Place.Page.License, it.toLong()), at) }, back)
                    Place.Page.License -> LicensePage(at.id.toInt(), back)
                }
            }
        }
        val move = { from: Shown, to: Shown -> if (to.depth >= from.depth) PageMove.Open else PageMove.Close }
        // Nothing of the list changes when a page opens beside it.
        val over = if (isBeside) Shown(null, 0) else Shown(place, nav.depth)
        if (isNew && !search.isOpen) WelcomePage(add = { onWelcomed(); search.open() }, import, skip = onWelcomed)
        else AppPages(over, move, Modifier.fillMaxSize(), back = if (over.place != null) Shown(nav.behind.takeIf { pane == null || it?.page !in BESIDE }, nav.depth - 1) else null, onBack = { backFrom(nav.place) }) { (at) ->
            if (at != null) page(at)
            else Tabs(
                nav, model, search,
                if (!isBeside) actions else actions.beside(place.id.takeIf { place.page == Place.Page.Article } ?: 0) { nav.show(Place(Place.Page.Article, it.article.id)) },
                pane.takeIf { isBeside }, isBeside && isFull,
                beside = {
                    Box(if (isFull) Modifier.fillMaxSize() else Modifier.fillMaxSize().safeDrawingPadding().padding(top = 12.dp, end = 12.dp, bottom = 12.dp).clip(RoundedCornerShape(28.dp))) {
                        AppPages(Shown(place, nav.depth), move, Modifier.fillMaxSize()) { (open) -> if (open != null) page(open) }
                    }
                }, kept::SaveableStateProvider,
            )
        }
        BackHandler(isBeside && !search.isOpen) { backFrom(place) }
        // On a tab it stands over the dock instead.
        if (place != null && !isBeside || isNew) Box(Modifier.fillMaxSize().safeDrawingPadding(), Alignment.BottomCenter) { AppMessageBar(stringResource(R.string.close), Modifier.widthIn(max = 560.dp)) }
        LaunchedEffect(search) { snapshotFlow { search.field.text.toString() }.collect(model::find) }
        AppSearchPage(search, stringResource(R.string.search_hint), stringResource(R.string.back), stringResource(R.string.clear), onSearch = {}) {
            val finding by model.finding.collectAsStateWithLifecycle()
            val found by model.found.collectAsStateWithLifecycle()
            val typed = search.field.text.toString().trim()
            val named = if (finding == Finding.None && typed.isNotEmpty()) sites.orEmpty().filter { it.site.title.contains(typed, ignoreCase = true) } else emptyList()
            val library = found
            if (finding == Finding.None && typed.isNotEmpty()) {
                if (library != null && library.isEmpty && named.isEmpty()) EmptyPage(R.string.search_nothing, R.string.search_nothing_detail)
                else if (library != null) FoundPage(library, named, { search.close(); nav.open(Place(Place.Page.Article, it)) }, { search.close(); nav.open(Place(Place.Page.Site, it)) })
            }
            else FindingPage(finding, sites.orEmpty(), model::follow, { search.close(); nav.open(Place(Place.Page.Site, it)) }, ::openPage, { search.close(); model.save(it) }, import)
        }
        more?.let { listed ->
            val siteId = listed.article.siteId?.takeIf { place != Place(Place.Page.Site, it) }
            ArticlePanel(listed, actions, { share(context, listed.article.title, listed.article.url) }, { openPage(listed.article.url) }, siteId?.let { { nav.open(Place(Place.Page.Site, it)) } }) { more = null }
        }
    } }
}

private data class Shown(val place: Place?, val depth: Int)

/** What opens beside a list. */
private val BESIDE = setOf(Place.Page.Article, Place.Page.Site)
/** What the tabs take at the side of a wide screen. */
private val RAIL = 96.dp

private fun messageFor(happened: Happened, resources: Resources, model: ReaderViewModel): UiMessage = when (happened) {
    is Happened.AllRead -> UiMessage(resources.getString(R.string.all_read), LabeledAction(resources.getString(R.string.undo), { model.unreadAgain(happened.ids) }))
    is Happened.Imported -> UiMessage(when {
        happened.listed == 0 -> resources.getString(R.string.import_empty)
        happened.added == 0 -> resources.getString(R.string.sites_known)
        else -> resources.getQuantityString(R.plurals.sites_added, happened.added, happened.added)
    })
    Happened.ImportFailed -> UiMessage(resources.getString(R.string.import_failed))
    Happened.Exported -> UiMessage(resources.getString(R.string.exported))
    Happened.ExportFailed -> UiMessage(resources.getString(R.string.export_failed))
    is Happened.Unsaved -> UiMessage(resources.getString(R.string.unsaved), LabeledAction(resources.getString(R.string.undo), { model.restore(happened.before) }))
    is Happened.Archived -> UiMessage(resources.getString(R.string.archived), LabeledAction(resources.getString(R.string.undo), { model.restore(happened.before) }))
    Happened.BackedUp -> UiMessage(resources.getString(R.string.backed_up))
    Happened.BackupFailed -> UiMessage(resources.getString(R.string.export_failed))
    is Happened.RestoredFile -> {
        val sites = happened.added.sites.takeIf { it > 0 }?.let { resources.getQuantityString(R.plurals.site_count, it, it) }
        val saved = happened.added.saved.takeIf { it > 0 }?.let { resources.getQuantityString(R.plurals.saved_count, it, it) }
        UiMessage(when {
            sites != null && saved != null -> resources.getString(R.string.restored_both, sites, saved)
            sites != null || saved != null -> resources.getString(R.string.restored, sites ?: saved)
            else -> resources.getString(R.string.restored_nothing)
        })
    }
    Happened.Saved -> UiMessage(resources.getString(R.string.is_saved))
    is Happened.Unfollowed -> UiMessage(resources.getString(R.string.unfollowed, happened.title))
}

@Composable
private fun Tabs(nav: Navigation, model: ReaderViewModel, search: AppSearchState, actions: ArticleActions,
    /** How wide the list is, with [beside] next to it. Null if it has all of the screen. */
    pane: Dp?, isHidden: Boolean, beside: @Composable () -> Unit, keep: @Composable (Any, @Composable () -> Unit) -> Unit,
) {
    val hint = stringResource(R.string.search_hint)
    AppScaffold(
        title = stringResource(R.string.launcher_name),
        destinations = if (isHidden) emptyList() else listOf(
            NavDestination(stringResource(R.string.tab_new), { AppSymbol(UiSymbol.New) }, { AppSymbol(UiSymbol.NewSelected) }),
            NavDestination(stringResource(R.string.tab_saved), { AppSymbol(UiSymbol.Bookmark) }, { AppSymbol(UiSymbol.BookmarkFilled) }),
            NavDestination(stringResource(R.string.tab_sites), { AppSymbol(UiSymbol.Sites) }),
        ),
        selectedIndex = nav.tab.ordinal,
        onNavigate = { nav.select(Tab.entries[it]) },
        accessory = {
            Column {
                AppMessageBar(stringResource(R.string.close))
                model.listening.now.collectAsStateWithLifecycle().value?.takeIf { it.article.id != actions.selected }?.let { heard -> SmallPlayer(heard, model.listening) { val to = Place(Place.Page.Article, heard.article.id); if (pane == null) nav.open(to, null) else nav.show(to) } }
            }
        },
        edgeToEdge = true,
        search = if (isHidden) null else LabeledAction(hint, { search.open() }),
    ) {
        val openSettings = { nav.open(Place(Place.Page.Settings)) }
        Row(Modifier.fillMaxSize()) {
            if (!isHidden) AppPageTop(if (pane == null) Modifier.fillMaxSize() else Modifier.width(pane).fillMaxHeight(),
                header = { AppSearchField(search, hint, actions = { PlatformActions(openSettings) }) }) {
                AppPages(nav.tab, { _, _ -> PageMove.Sideways }, Modifier.fillMaxSize(), { from, to -> to.ordinal.compareTo(from.ordinal) },
                    back = Tab.New.takeIf { nav.tab != it && nav.place == null && !search.isOpen }, onBack = { nav.back(null) }) { tab ->
                    keep(tab) {
                        when (tab) {
                            Tab.New -> NewTab(model, actions, { search.open() }, openSettings)
                            Tab.Saved -> SavedTab(model, actions, openSettings)
                            Tab.Sites -> SitesTab(model, if (pane == null) null else nav.place?.takeIf { it.page == Place.Page.Site }?.id ?: 0, { if (pane == null) nav.open(Place(Place.Page.Site, it), null) else nav.show(Place(Place.Page.Site, it)) }, { search.open() }, openSettings)
                        }
                    }
                }
            }
            if (pane != null) Box(Modifier.weight(1f).fillMaxHeight()) { beside() }
        }
    }
}

@Composable
private fun NewTab(model: ReaderViewModel, actions: ArticleActions, add: () -> Unit, openSettings: () -> Unit) {
    val articles by model.fresh.collectAsStateWithLifecycle()
    val sites by model.sites.collectAsStateWithLifecycle()
    val isChecking by model.isChecking.collectAsStateWithLifecycle()
    val name = stringResource(R.string.tab_new)
    val shown = articles
    val now = rememberNow()
    when {
        shown == null || sites == null -> TabPage(name, null, openSettings) { }
        sites.isNullOrEmpty() && shown.isEmpty() -> EmptyTab(R.string.tab_new, R.string.sites_empty, R.string.sites_empty_detail, LabeledAction(stringResource(R.string.add_site), add), openSettings)
        shown.isEmpty() && isChecking -> TabPage(name, null, openSettings) { item("checking") { AppLoading(stringResource(R.string.checking), Modifier.fillMaxWidth()) } }
        shown.isEmpty() -> EmptyTab(R.string.tab_new, R.string.new_empty, R.string.new_empty_detail, null, openSettings)
        else -> {
            val readAll = LabeledAction(stringResource(R.string.mark_all_read), model::readAll, shown.any { it.article.readAt == null }, { AppSymbol(UiSymbol.MarkAllRead) })
            TabPage(name, readAll, openSettings) { articlesByDay(shown, now, actions, hasLead = true, action = readAll) }
        }
    }
}

@Composable
private fun SavedTab(model: ReaderViewModel, actions: ArticleActions, openSettings: () -> Unit) {
    val saved by model.saved.collectAsStateWithLifecycle()
    var isArchive by rememberSaveable { mutableStateOf(false) }
    val name = stringResource(R.string.tab_saved)
    val now = rememberNow()
    val all = saved ?: return TabPage(name, null, openSettings) { }
    if (all.isEmpty()) return EmptyTab(R.string.tab_saved, R.string.saved_empty, R.string.saved_empty_detail, null, openSettings)
    val shown = remember(all, isArchive) { all.filter { (it.article.archivedAt != null) == isArchive } }
    val choice: @Composable () -> Unit = {
        AppSegmented(listOf(stringResource(R.string.to_read), stringResource(R.string.archive_tab)), if (isArchive) 1 else 0, { isArchive = it == 1 }, Modifier.padding(bottom = 12.dp))
    }
    val nothing: @Composable () -> Unit = {
        Box(Modifier.fillMaxWidth().heightIn(min = LocalWindowInfo.current.containerDpSize.height * 0.45f), Alignment.Center) {
            EmptyPage(if (isArchive) R.string.archive_empty else R.string.to_read_empty, if (isArchive) R.string.archive_empty_detail else R.string.saved_empty_detail)
        }
    }
    if (Modemade.decisions.articles.wall && actions.selected == null) {
        val grid = rememberLazyStaggeredGridState()
        AppPageScroll(grid)
        LazyVerticalStaggeredGrid(StaggeredGridCells.Adaptive(160.dp), Modifier.fillMaxSize(), grid, pagePadding(), verticalItemSpacing = 8.dp, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item("head", span = StaggeredGridItemSpan.FullLine) { Column { PlatformTabHead(name, null, openSettings); choice() } }
            if (shown.isEmpty()) item("empty", span = StaggeredGridItemSpan.FullLine) { nothing() }
            savedTiles(if (isArchive) shown else shown.sortedByDescending { it.article.isBegun }, now, actions)
        }
    } else TabPage(name, null, openSettings) {
        item("choice") { choice() }
        if (shown.isEmpty()) item("empty") { nothing() }
        // What was begun comes first, and then the rest needs a name too.
        val (begun, rest) = if (isArchive) emptyList<ListedArticle>() to shown else shown.partition { it.article.isBegun }
        if (begun.isNotEmpty()) {
            item("begun") { PlatformSection(stringResource(R.string.continue_reading)) }
            savedRows(begun, now, actions, false)
            if (rest.isNotEmpty()) item("rest") { PlatformSection(name) }
        }
        savedRows(rest, now, actions, isArchive)
    }
}

@Composable
private fun SitesTab(model: ReaderViewModel, selected: Long?, open: (Long) -> Unit, add: () -> Unit, openSettings: () -> Unit) {
    val sites by model.sites.collectAsStateWithLifecycle()
    val shown = sites
    val addSite = LabeledAction(stringResource(R.string.add_site), add, icon = { AppSymbol(UiSymbol.Add) })
    if (shown?.isEmpty() == true) return EmptyTab(R.string.tab_sites, R.string.sites_empty, R.string.sites_empty_detail, addSite.copy(icon = null), openSettings)
    TabPage(stringResource(R.string.tab_sites), addSite, openSettings) {
        if (shown == null) return@TabPage
        if (PlatformCountsSites) item("count") { PlatformSection(pluralStringResource(R.plurals.site_count, shown.size, shown.size), addSite) }
        siteRows(shown, open, selected)
    }
}

@Composable
private fun EmptyTab(name: Int, title: Int, detail: Int, action: LabeledAction?, openSettings: () -> Unit) = TabPage(stringResource(name), null, openSettings) {
    item("empty") {
        // In the middle of what the page has left, and as high as it needs in large text.
        Box(Modifier.fillMaxWidth().heightIn(min = LocalWindowInfo.current.containerDpSize.height * 0.6f), Alignment.Center) { EmptyPage(title, detail, action) }
    }
}

/** What scrolls under the search field, or under the tabs. [action] is about all of it. */
@Composable
internal fun TabPage(title: String, action: LabeledAction?, openSettings: () -> Unit, content: LazyListScope.() -> Unit) {
    val list = rememberLazyListState()
    AppPageScroll(list)
    LazyColumn(Modifier.fillMaxSize(), list, pagePadding()) {
        item("head") { PlatformTabHead(title, action, openSettings) }
        content()
    }
}

@Composable
internal fun pagePadding(top: Dp = 8.dp, bottom: Dp = 24.dp): PaddingValues {
    val side = Modemade.tokens.spacing.page
    return PaddingValues(side, top + LocalPageTop.current, side, bottom + LocalDockPadding.current)
}

@Composable
private fun EmptyPage(title: Int, detail: Int, action: LabeledAction? = null, modifier: Modifier = Modifier) = AppEmptyPage(stringResource(title), stringResource(detail), action, EmptyScene.Queue, modifier)
