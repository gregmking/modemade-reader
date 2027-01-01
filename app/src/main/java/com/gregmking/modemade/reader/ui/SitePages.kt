package com.gregmking.modemade.reader.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gregmking.modemade.design.api.AppActionPair
import com.gregmking.modemade.design.api.AppButton
import com.gregmking.modemade.design.api.AppDialog
import com.gregmking.modemade.design.api.AppIconButton
import com.gregmking.modemade.design.api.AppListRow
import com.gregmking.modemade.design.api.AppPageScroll
import com.gregmking.modemade.design.api.AppPageTop
import com.gregmking.modemade.design.api.AppRowGroup
import com.gregmking.modemade.design.api.AppSiteMark
import com.gregmking.modemade.design.api.AppStatus
import com.gregmking.modemade.design.api.AppSurface
import com.gregmking.modemade.design.api.AppSymbol
import com.gregmking.modemade.design.api.AppText
import com.gregmking.modemade.design.api.ButtonKind
import com.gregmking.modemade.design.api.GroupPosition
import com.gregmking.modemade.design.api.GroupRow
import com.gregmking.modemade.design.api.LabeledAction
import com.gregmking.modemade.design.api.Modemade
import com.gregmking.modemade.design.api.StatusKind
import com.gregmking.modemade.design.api.SurfaceTone
import com.gregmking.modemade.design.api.TextRole
import com.gregmking.modemade.design.api.TextTone
import com.gregmking.modemade.design.api.UiSymbol
import com.gregmking.modemade.reader.Finding
import com.gregmking.modemade.reader.PlatformSection
import com.gregmking.modemade.reader.PlatformSiteHead
import com.gregmking.modemade.reader.R
import com.gregmking.modemade.reader.ReaderViewModel
import com.gregmking.modemade.reader.data.db.ListedSite
import com.gregmking.modemade.reader.data.feed.FoundSite

internal fun LazyListScope.siteRows(sites: List<ListedSite>, open: (Long) -> Unit) = items(sites.size, { sites[it].site.id }) { at ->
    val (site, unread) = sites[at]
    AppListRow(site.title, Modifier.animateItem().padding(top = if (at == 0) 0.dp else Modemade.tokens.spacing.groupGap),
        subtitle = when {
            site.isFailing -> stringResource(R.string.site_failing)
            unread > 0 -> pluralStringResource(R.plurals.site_unread, unread, unread)
            else -> stringResource(R.string.site_read)
        },
        leading = { AppSiteMark(site.title, size = 38.dp, icon = siteIcon(site.iconUrl)) }, groupPosition = GroupPosition(at, sites.size), onClick = { open(site.id) })
}

@Composable
internal fun SitePage(id: Long, model: ReaderViewModel, actions: ArticleActions, back: () -> Unit) {
    val site by remember(id) { model.site(id) }.collectAsStateWithLifecycle(null)
    val articles by remember(id) { model.ofSite(id) }.collectAsStateWithLifecycle(null)
    var isLeaving by rememberSaveable { mutableStateOf(false) }
    val now = rememberNow()
    val list = rememberLazyListState()
    AppSurface(Modifier.fillMaxSize(), SurfaceTone.Page) {
        AppPageTop(Modifier.fillMaxSize(), header = {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp)) { AppIconButton(UiSymbol.Back, stringResource(R.string.back), back, filled = true) }
        }) {
            AppPageScroll(list)
            LazyColumn(Modifier.fillMaxSize(), list, pagePadding()) {
                site?.let { shown ->
                    item("head") {
                        PlatformSiteHead(shown.title, plainAddress(shown.pageUrl ?: shown.feedUrl), siteIcon(shown.iconUrl)) {
                            AppButton(stringResource(R.string.following), { isLeaving = true }, kind = ButtonKind.Secondary)
                        }
                    }
                    articles?.let { articlesByDay(it, now, actions, hasLead = false, showSite = false) }
                }
            }
        }
    }
    val shown = site
    if (isLeaving && shown != null) AppDialog(stringResource(R.string.unfollow_title, shown.title), stringResource(R.string.unfollow_detail), stringResource(R.string.unfollow), stringResource(R.string.cancel),
        { isLeaving = false; back(); model.unfollow(shown) }, { isLeaving = false }, destructive = true)
}

/** What is at the address that was typed. */
@Composable
internal fun FindingPage(finding: Finding, sites: List<ListedSite>, follow: (FoundSite) -> Unit, openSite: (Long) -> Unit, openPage: (String) -> Unit, savePage: (String) -> Unit, import: () -> Unit) {
    val list = rememberLazyListState()
    LazyColumn(Modifier.fillMaxSize(), list, pagePadding()) {
        when (finding) {
            Finding.None -> Unit
            Finding.Looking -> item("looking") { AppStatus(StatusKind.Loading, stringResource(R.string.finding)) }
            is Finding.Found -> {
                val followed = sites.firstOrNull { it.site.feedUrl == finding.site.feedUrl }?.site
                item("site") {
                    PlatformSection(stringResource(R.string.site))
                    FoundSite(finding.site, followed != null, { follow(finding.site) }) { followed?.let { openSite(it.id) } }
                }
                page(finding.address, openPage, savePage)
            }
            is Finding.NoFeed -> {
                item("none") { AppStatus(StatusKind.Empty, stringResource(R.string.no_feed), detail = stringResource(R.string.no_feed_detail)) }
                page(finding.address, openPage, savePage)
            }
            is Finding.Unreachable -> item("none") { AppStatus(StatusKind.Error, stringResource(R.string.unreachable), detail = stringResource(R.string.unreachable_detail)) }
        }
        if (finding != Finding.Looking) item("more") {
            PlatformSection(stringResource(R.string.more_sites))
            AppRowGroup({ AppListRow(stringResource(R.string.import_list), leading = { AppSymbol(UiSymbol.Download) }, groupPosition = it, onClick = import) })
        }
    }
}

private fun LazyListScope.page(address: String, open: (String) -> Unit, save: (String) -> Unit) = item("page") {
    PlatformSection(stringResource(R.string.this_page))
    AppRowGroup(
        { AppListRow(stringResource(R.string.save_page), leading = { AppSymbol(UiSymbol.Bookmark) }, groupPosition = it, onClick = { save(address) }) },
        { AppListRow(stringResource(R.string.open_in_browser), leading = { AppSymbol(UiSymbol.OpenLink) }, groupPosition = it, onClick = { open(address) }) },
    )
}

@Composable
private fun FoundSite(site: FoundSite, isFollowed: Boolean, follow: () -> Unit, open: () -> Unit) {
    val now = rememberNow()
    val latest = site.feed.items.take(2)
    val rows = listOf<GroupRow> { position ->
        AppListRow(site.title, subtitle = plainAddress(site.pageUrl ?: site.feedUrl), leading = { AppSiteMark(site.title, size = 38.dp, icon = siteIcon(site.iconUrl)) },
            trailing = { if (isFollowed) AppButton(stringResource(R.string.open), open, kind = ButtonKind.Secondary) else AppButton(stringResource(R.string.follow), follow) }, groupPosition = position)
    } + latest.map<_, GroupRow> { item ->
        { position -> AppListRow(item.title, subtitle = item.publishedAt?.let { timeWords(androidx.compose.ui.platform.LocalContext.current, it, now) }, groupPosition = position) }
    }
    AppRowGroup(*rows.toTypedArray())
}

/** The name of what a panel is about. */
@Composable
internal fun ColumnScope.PanelTitle(title: String) = AppText(title, Modifier.padding(horizontal = Modemade.tokens.spacing.page + Modemade.tokens.spacing.textInset).padding(bottom = 12.dp).semantics { heading() }, TextRole.Title, maxLines = 3)
