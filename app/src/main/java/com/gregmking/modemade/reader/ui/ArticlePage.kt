package com.gregmking.modemade.reader.ui

import android.text.format.DateUtils
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.gregmking.modemade.design.api.AppActionPair
import com.gregmking.modemade.design.api.AppArticleBlock
import com.gregmking.modemade.design.api.AppArticleHeader
import com.gregmking.modemade.design.api.AppArticleRow
import com.gregmking.modemade.design.api.AppArticleToolbar
import com.gregmking.modemade.design.api.AppIconButton
import com.gregmking.modemade.design.api.AppPageScroll
import com.gregmking.modemade.design.api.AppPageTop
import com.gregmking.modemade.design.api.AppPanel
import com.gregmking.modemade.design.api.AppReadingLook
import com.gregmking.modemade.design.api.AppReadingPage
import com.gregmking.modemade.design.api.AppReadingProgress
import com.gregmking.modemade.design.api.AppRowGroup
import com.gregmking.modemade.design.api.AppStatus
import com.gregmking.modemade.design.api.AppSurface
import com.gregmking.modemade.design.api.AppSymbol
import com.gregmking.modemade.design.api.AppText
import com.gregmking.modemade.design.api.ArticleBlock
import com.gregmking.modemade.design.api.ArticleSpan
import com.gregmking.modemade.design.api.ArticleTop
import com.gregmking.modemade.design.api.LabeledAction
import com.gregmking.modemade.design.api.LocalDockPadding
import com.gregmking.modemade.design.api.LocalPageTop
import com.gregmking.modemade.design.api.Modemade
import com.gregmking.modemade.design.api.PlayerAction
import com.gregmking.modemade.design.api.ReadingLook
import com.gregmking.modemade.design.api.ReadingLookWords
import com.gregmking.modemade.design.api.StatusKind
import com.gregmking.modemade.design.api.SurfaceTone
import com.gregmking.modemade.design.api.TextRole
import com.gregmking.modemade.design.api.TextTone
import com.gregmking.modemade.design.api.UiSymbol
import com.gregmking.modemade.design.api.decisions
import com.gregmking.modemade.design.api.words
import com.gregmking.modemade.reader.PlatformSection
import com.gregmking.modemade.reader.R
import com.gregmking.modemade.reader.ReaderViewModel
import com.gregmking.modemade.reader.data.article.Block
import com.gregmking.modemade.reader.data.article.Span
import com.gregmking.modemade.reader.data.article.Text
import com.gregmking.modemade.reader.data.db.Article
import com.gregmking.modemade.reader.data.db.ListedArticle
import com.gregmking.modemade.reader.listening.Heard
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** What stands for the text until the library has answered. */
private val Unread = Text(emptyList())

@Composable
internal fun ArticlePage(
    id: Long, model: ReaderViewModel, actions: ArticleActions, look: ReadingLook, setLook: (ReadingLook) -> Unit,
    openPage: (String) -> Unit, share: (ListedArticle) -> Unit, openSite: (Long) -> Unit, openNext: (Long) -> Unit, fill: (() -> Unit)?, back: () -> Unit,
) {
    val listed by remember(id) { model.article(id) }.collectAsStateWithLifecycle(null)
    val text by remember(id) { model.text(id) }.collectAsStateWithLifecycle(Unread)
    val saved by model.saved.collectAsStateWithLifecycle()
    var hasFailed by remember { mutableStateOf(false) }
    var isChoosingLook by rememberSaveable { mutableStateOf(false) }
    val isSpoken = rememberScreenReader()
    val hiding = remember { HidesAsItScrolls() }
    val listening = model.listening
    val heard = listening.now.collectAsStateWithLifecycle().value?.takeIf { it.article.id == id }
    var isChoosingSpeed by rememberSaveable { mutableStateOf(false) }
    val shownBlocks = remember { ShownBlocks() }
    // Filled in by the list once it is there.
    var progress by remember { mutableStateOf<(() -> Float)?>(null) }
    LaunchedEffect(id) { model.setRead(id, true) }
    LaunchedEffect(id, text == null, hasFailed) { if (text == null && !hasFailed) hasFailed = !model.load(id) }

    AppReadingPage(look.page, Modifier.fillMaxSize(), isCard = fill != null) {
        Box(Modifier.fillMaxSize().nestedScroll(hiding)) {
            AppPageTop(Modifier.fillMaxSize(), header = {
                Column {
                    Row(Modifier.fillMaxWidth().padding(4.dp), Arrangement.SpaceBetween) {
                        // Beside the list there is nothing to go back to.
                        if (fill != null) AppIconButton(UiSymbol.Fullscreen, stringResource(R.string.fill_screen), fill, filled = true)
                        else AppIconButton(UiSymbol.Back, stringResource(R.string.back), back, filled = true)
                        AppIconButton(UiSymbol.More, stringResource(R.string.more_options), { listed?.let(actions.more) }, filled = true)
                    }
                    progress?.let { AppReadingProgress(it, Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 6.dp), label = stringResource(R.string.reading_progress)) }
                }
            }) {
                val shown = listed
                // Both are there before the list is made, so that it starts where someone stopped.
                if (shown != null && text !== Unread) ArticleText(shown, text, hasFailed, { hasFailed = false }, look, model, actions, saved, openPage, openSite, openNext, back, heard, shownBlocks) { progress = it }
            }
            val shown = listed
            val place = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp)
            val enter = fadeIn() + slideInVertically { it / 2 }
            val exit = fadeOut() + slideOutVertically { it / 2 }
            if (shown != null) AnimatedVisibility(heard == null && (hiding.isShown || isSpoken), place, enter = enter, exit = exit) {
                val isSaved = shown.article.savedAt != null
                val hasWords = remember(text) { text?.blocks.orEmpty().any { !it.drawnToRead()?.words.isNullOrBlank() } }
                AppArticleToolbar(listOf(
                    PlayerAction(stringResource(R.string.text_settings), UiSymbol.TextSettings, { isChoosingLook = true }, name = stringResource(R.string.text)),
                    PlayerAction(stringResource(if (isSaved) R.string.unsave else R.string.save), if (isSaved) UiSymbol.BookmarkFilled else UiSymbol.Bookmark, { actions.setSaved(id, !isSaved) }, checked = isSaved, name = stringResource(if (isSaved) R.string.is_saved else R.string.save)),
                    PlayerAction(stringResource(R.string.share), UiSymbol.Share, { share(shown) }),
                ), listen = if (hasWords) PlayerAction(stringResource(R.string.listen), UiSymbol.Headphones, { listening.start(id, shownBlocks.now()) }) else null)
            }
            // What it last said stays while it leaves.
            var last by remember { mutableStateOf(heard) }
            if (heard != null) last = heard
            AnimatedVisibility(heard != null, place.padding(horizontal = 12.dp), enter = enter, exit = exit) { last?.let { ListeningPlayer(it, listening) { isChoosingSpeed = true } } }
        }
        if (isChoosingSpeed && heard != null) SpeedPanel(heard.speed, listening::setSpeed) { isChoosingSpeed = false }
        if (isChoosingLook) LookPanel(look, setLook) { isChoosingLook = false }
    }
}

/** How articles look, from the article and from Settings. */
@Composable
internal fun LookPanel(look: ReadingLook, setLook: (ReadingLook) -> Unit, close: () -> Unit) = AppPanel(close, stringResource(R.string.close)) {
    PanelTitle(stringResource(R.string.text))
    AppReadingLook(look, setLook, ReadingLookWords(
        fonts = listOf(R.string.text_sans, R.string.text_serif, R.string.text_mono).map { stringResource(it) }, size = stringResource(R.string.text_size),
        spacing = stringResource(R.string.text_spacing), spacings = listOf(R.string.spacing_tight, R.string.spacing_normal, R.string.spacing_wide).map { stringResource(it) },
        page = stringResource(R.string.page_color), pages = listOf(R.string.page_automatic, R.string.theme_light, R.string.page_sepia, R.string.theme_dark).map { stringResource(it) },
    ), Modifier.padding(horizontal = Modemade.tokens.spacing.page).padding(bottom = 16.dp))
}

@OptIn(FlowPreview::class)
@Composable
private fun ArticleText(
    listed: ListedArticle, text: Text?, hasFailed: Boolean, retry: () -> Unit, look: ReadingLook, model: ReaderViewModel, actions: ArticleActions, saved: List<ListedArticle>?,
    openPage: (String) -> Unit, openSite: (Long) -> Unit, openNext: (Long) -> Unit, back: () -> Unit, heard: Heard?, shownBlocks: ShownBlocks, onProgress: ((() -> Float)?) -> Unit,
) {
    val article = listed.article
    val scope = rememberCoroutineScope()
    val isFinished = article.progress >= Article.READ
    val list = rememberLazyListState(if (isFinished) 0 else article.place, if (isFinished) 0 else article.placeOffset)
    AppPageScroll(list)
    SideEffect { shownBlocks.list = list }
    heard?.let { FollowsTheVoice(it, list) }
    var isAgain by remember { mutableStateOf(false) }
    var isAll by remember { mutableStateOf(false) }
    val blocks = remember(text) { text?.blocks?.map { it.drawn() } }
    val lengths = remember(text) { text?.blocks.orEmpty().map { it.length } }
    val readTo = rememberUpdatedState(lengths)

    LaunchedEffect(article.id, lengths.isNotEmpty()) {
        if (lengths.isEmpty()) return@LaunchedEffect
        // Only what someone scrolled counts as begun.
        fun store() {
            if (list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0) model.setPlace(article.id, readTo(list.layoutInfo, readTo.value), list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        }
        try { snapshotFlow { list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset }.drop(1).debounce(1_000).collect { store() } } finally { store() }
    }
    val isUnderTop by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }
    LaunchedEffect(isUnderTop, lengths.isNotEmpty()) { onProgress(if (isUnderTop && lengths.isNotEmpty()) ({ readTo(list.layoutInfo, readTo.value) }) else null) }

    SelectionContainer {
        LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(top = 8.dp + LocalPageTop.current, bottom = TOOLBAR + LocalDockPadding.current)) {
            item("top", "top") {
                AppArticleHeader(top(listed, text), look, onSite = article.siteId?.let { site -> LabeledAction(stringResource(R.string.open_site), { openSite(site) }) })
            }
            when {
                text == null && hasFailed -> item("failed") {
                    AppStatus(StatusKind.Error, stringResource(R.string.article_failed), Modifier.fillMaxWidth(), stringResource(R.string.article_failed_detail), LabeledAction(stringResource(R.string.try_again), retry))
                }
                text == null -> item("loading") { AppStatus(StatusKind.Loading, stringResource(R.string.article_loading), Modifier.fillMaxWidth()) }
                else -> {
                    items(blocks.orEmpty().size, contentType = { blocks!![it]::class }) { at ->
                        val block = text.blocks.getOrNull(at)
                        if (block is Block.Video) AppArticleBlock(ArticleBlock.Paragraph(listOf(ArticleSpan(stringResource(R.string.watch_video), link = block.url))), look, onLink = openPage)
                        else AppArticleBlock(blocks!![at], look, onLink = openPage, isListening = heard != null, spoken = heard?.sentence?.takeIf { it.block == at }?.let { it.from until it.to })
                    }
                    if (blocks.isNullOrEmpty()) article.summary?.let { item("summary") { AppArticleBlock(ArticleBlock.Paragraph(listOf(ArticleSpan(it))), look) } }
                    item("end") {
                        DisableSelection {
                            if (article.isPartial) PartialNotice(hasStart = !blocks.isNullOrEmpty() || article.summary != null, isAgain, isAll, { openPage(article.url) },
                                // Only for what someone wants to keep.
                                if (article.savedAt == null) null else ({ scope.launch { isAgain = true; isAll = !model.load(article.id, again = true); isAgain = false } }))
                            else Column(Modifier.inColumn().padding(top = 8.dp)) {
                                val isToRead = article.savedAt != null && article.archivedAt == null
                                val page = LabeledAction(stringResource(R.string.open_page), { openPage(article.url) })
                                if (isToRead) AppActionPair(LabeledAction(stringResource(R.string.archive), { back(); actions.setArchived(article.id, true) }), page) else AppActionPair(page)
                            }
                        }
                    }
                    nextAfter(article.id, saved)?.let { next -> item("next") { DisableSelection { NextArticle(next) { openNext(next.article.id) } } } }
                }
            }
        }
    }
}

/** The one under it in Saved, or the first if it was the last or isn't there. */
internal fun nextAfter(id: Long, saved: List<ListedArticle>?): ListedArticle? {
    val toRead = saved.orEmpty().filter { it.article.archivedAt == null }
    val at = toRead.indexOfFirst { it.article.id == id }
    return (toRead.getOrNull(at + 1) ?: toRead.firstOrNull())?.takeIf { it.article.id != id }
}

@Composable
private fun NextArticle(next: ListedArticle, open: () -> Unit) = Column(Modifier.fillMaxWidth().wrapContentWidth().widthIn(max = 680.dp).fillMaxWidth().padding(horizontal = Modemade.tokens.spacing.page).padding(top = 12.dp)) {
    PlatformSection(stringResource(R.string.next_saved))
    AppRowGroup({ AppArticleRow(next.inSaved(rememberNow()), open, groupPosition = it) })
}

/** How long a piece takes, in characters. A picture is looked at for about as long as a few lines. */
private val Block.length: Int get() = when (this) {
    is Block.Paragraph -> text.sumOf { it.text.length }
    is Block.Heading -> text.length
    is Block.Quote -> text.sumOf { it.text.length }
    is Block.Points -> items.sumOf { item -> item.sumOf { it.text.length } }
    is Block.Code -> text.length
    is Block.Table -> rows.sumOf { row -> row.sumOf { it.length } }
    is Block.Picture -> 150
    is Block.Video -> 50
}

/** How much of the article has been on the screen, 0 to 1. The first thing in the list is its title. */
private fun readTo(layout: LazyListLayoutInfo, lengths: List<Int>): Float {
    val all = lengths.sum().takeIf { it > 0 } ?: return 0f
    val last = layout.visibleItemsInfo.lastOrNull() ?: return 0f
    val at = last.index - 1
    if (at >= lengths.size) return 1f
    if (at < 0) return 0f
    val part = ((layout.viewportEndOffset - layout.afterContentPadding - last.offset).toFloat() / last.size.coerceAtLeast(1)).coerceIn(0f, 1f)
    return ((lengths.subList(0, at).sum() + lengths[at] * part) / all).coerceIn(0f, 1f)
}

/** Gone while someone reads on, and back with the first scroll up. */
private class HidesAsItScrolls : NestedScrollConnection {
    var isShown by mutableStateOf(true)
        private set
    private var moved = 0f
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        // A trembling finger doesn't count, and neither does the end, where there is nothing left to scroll.
        moved = if (consumed.y * moved < 0) consumed.y else moved + consumed.y
        if (moved < -24) isShown = false else if (moved > 24 || available.y < 0) isShown = true
        return Offset.Zero
    }
}

/** With a screen reader nothing hides: there, scrolling is how one moves on. */
@Composable
private fun rememberScreenReader(): Boolean {
    val manager = LocalContext.current.getSystemService(AccessibilityManager::class.java) ?: return false
    var isOn by remember { mutableStateOf(manager.isTouchExplorationEnabled) }
    DisposableEffect(manager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { isOn = it }
        manager.addTouchExplorationStateChangeListener(listener)
        onDispose { manager.removeTouchExplorationStateChangeListener(listener) }
    }
    return isOn
}

@Composable
private fun Modifier.inColumn() = fillMaxWidth().wrapContentWidth().widthIn(max = 680.dp).fillMaxWidth().padding(horizontal = Modemade.decisions.articles.edge)

/** Room for what floats over the end. */
private val TOOLBAR = 112.dp

@Composable
private fun top(listed: ListedArticle, text: Text?): ArticleTop {
    val article = listed.article
    val context = LocalContext.current
    // The page knows how large its picture is. A feed doesn't say.
    val lead = text?.lead
    val picture = (article.pictureUrl ?: lead?.url)?.let { url ->
        remember(url, lead) { Block.Picture(url, lead?.width, lead?.height, lead?.description).drawn() as ArticleBlock.Picture }
    }
    return ArticleTop(article.title, article.siteName, lengthWords(article).orEmpty(), article.author,
        DateUtils.formatDateTime(context, article.publishedAt, DateUtils.FORMAT_SHOW_DATE), article.summary?.takeIf { !article.isPartial && it.length < 200 }, siteIcon(listed.iconUrl), picture)
}

/** Said where the text ends before the article does. */
@Composable
private fun PartialNotice(hasStart: Boolean, isTrying: Boolean, isAll: Boolean, open: () -> Unit, again: (() -> Unit)?) = Box(Modifier.fillMaxWidth().wrapContentWidth().widthIn(max = 680.dp).fillMaxWidth().padding(horizontal = Modemade.tokens.spacing.page)) {
    AppSurface(Modifier.fillMaxWidth(), SurfaceTone.Raised) {
        Column(Modifier.padding(20.dp), Arrangement.spacedBy(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                AppSymbol(UiSymbol.File)
                Column(Modifier.weight(1f)) {
                    AppText(stringResource(if (hasStart) R.string.partial else R.string.partial_none), role = TextRole.Label)
                    AppText(stringResource(if (isAll) R.string.partial_again else R.string.partial_detail), Modifier.padding(top = 3.dp), TextRole.Supporting, TextTone.Secondary)
                }
            }
            val page = LabeledAction(stringResource(R.string.open_page), open)
            AppActionPair(page, again?.takeIf { !isAll }?.let { LabeledAction(stringResource(if (isTrying) R.string.article_loading else R.string.try_again), it, !isTrying) })
        }
    }
}

private fun Span.drawn() = ArticleSpan(text, strong, emphasis, code, link)
private fun List<Span>.drawn() = map { it.drawn() }

/** Null for what isn't read aloud although it has words. */
internal fun Block.drawnToRead(): ArticleBlock? = if (this is Block.Video) null else drawn()

internal fun Block.drawn(): ArticleBlock = when (this) {
    is Block.Paragraph -> ArticleBlock.Paragraph(text.drawn())
    is Block.Heading -> ArticleBlock.Heading(text, level)
    is Block.Quote -> ArticleBlock.Quote(text.drawn())
    is Block.Points -> ArticleBlock.Points(items.map { it.drawn() }, numbered)
    is Block.Code -> ArticleBlock.Code(text)
    is Block.Table -> ArticleBlock.Table(rows, hasHeader)
    is Block.Picture -> ArticleBlock.Picture(if (width != null && height != null) width.toFloat() / height else 1.6f, description, caption) {
        AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = if (width != null && height != null) ContentScale.Crop else ContentScale.Fit)
    }
    // Its words come from the page that draws it.
    is Block.Video -> ArticleBlock.Paragraph(listOf(ArticleSpan(url, link = url)))
}
