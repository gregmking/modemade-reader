package com.gregmking.modemade.reader.ui

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.gregmking.modemade.design.api.AppActionPair
import com.gregmking.modemade.design.api.AppArticleBlock
import com.gregmking.modemade.design.api.AppArticleHeader
import com.gregmking.modemade.design.api.AppIconButton
import com.gregmking.modemade.design.api.AppPageScroll
import com.gregmking.modemade.design.api.AppPageTop
import com.gregmking.modemade.design.api.AppReadingPage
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
import com.gregmking.modemade.design.api.ReadingLook
import com.gregmking.modemade.design.api.StatusKind
import com.gregmking.modemade.design.api.SurfaceTone
import com.gregmking.modemade.design.api.TextRole
import com.gregmking.modemade.design.api.TextTone
import com.gregmking.modemade.design.api.UiSymbol
import com.gregmking.modemade.reader.R
import com.gregmking.modemade.reader.ReaderViewModel
import com.gregmking.modemade.reader.data.article.Block
import com.gregmking.modemade.reader.data.article.Span
import com.gregmking.modemade.reader.data.article.Text
import com.gregmking.modemade.reader.data.db.ListedArticle
import kotlinx.coroutines.launch

/** What stands for the text until the library has answered. */
private val Unread = Text(emptyList())

@Composable
internal fun ArticlePage(id: Long, model: ReaderViewModel, actions: ArticleActions, openPage: (String) -> Unit, openSite: (Long) -> Unit, back: () -> Unit) {
    val listed by remember(id) { model.article(id) }.collectAsStateWithLifecycle(null)
    val text by remember(id) { model.text(id) }.collectAsStateWithLifecycle(Unread)
    val scope = rememberCoroutineScope()
    val look = ReadingLook()
    var hasFailed by remember { mutableStateOf(false) }
    var isAgain by remember { mutableStateOf(false) }
    var isAll by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    LaunchedEffect(id) { model.setRead(id, true) }
    LaunchedEffect(id, text == null, hasFailed) { if (text == null && !hasFailed) hasFailed = !model.load(id) }

    AppReadingPage(look.page, Modifier.fillMaxSize()) {
        AppPageTop(Modifier.fillMaxSize(), header = {
            Row(Modifier.fillMaxWidth().padding(4.dp), Arrangement.SpaceBetween) {
                AppIconButton(UiSymbol.Back, stringResource(R.string.back), back, filled = true)
                AppIconButton(UiSymbol.More, stringResource(R.string.more_options), { listed?.let(actions.more) }, filled = true)
            }
        }) {
            AppPageScroll(list)
            val shown = listed ?: return@AppPageTop
            val article = shown.article
            val now = text
            val blocks = remember(now) { now?.blocks?.map { it.drawn() } }
            LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(top = 8.dp + LocalPageTop.current, bottom = 32.dp + LocalDockPadding.current)) {
                item("top", "top") {
                    AppArticleHeader(top(shown, now), look, onSite = article.siteId?.let { site -> LabeledAction(stringResource(R.string.open_site), { openSite(site) }) })
                }
                when {
                    now === Unread -> Unit
                    now == null && hasFailed -> item("failed") {
                        AppStatus(StatusKind.Error, stringResource(R.string.article_failed), Modifier.fillMaxWidth(), stringResource(R.string.article_failed_detail), LabeledAction(stringResource(R.string.try_again), { hasFailed = false }))
                    }
                    now == null -> item("loading") { AppStatus(StatusKind.Loading, stringResource(R.string.article_loading), Modifier.fillMaxWidth()) }
                    else -> {
                        if (blocks.isNullOrEmpty()) article.summary?.let { item("summary") { AppArticleBlock(ArticleBlock.Paragraph(listOf(ArticleSpan(it))), look) } }
                        items(blocks.orEmpty().size, contentType = { blocks!![it]::class }) { at ->
                            val block = now.blocks.getOrNull(at)
                            if (block is Block.Video) AppArticleBlock(ArticleBlock.Paragraph(listOf(ArticleSpan(stringResource(R.string.watch_video), link = block.url))), look, onLink = openPage)
                            else AppArticleBlock(blocks!![at], look, onLink = openPage)
                        }
                        if (article.isPartial) item("partial") {
                            PartialNotice(hasStart = !blocks.isNullOrEmpty() || article.summary != null, isAgain, isAll, { openPage(article.url) },
                                // Only for what someone wants to keep.
                                if (article.savedAt == null) null else ({ scope.launch { isAgain = true; isAll = !model.load(id, again = true); isAgain = false } }))
                        }
                    }
                }
            }
        }
    }
}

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
