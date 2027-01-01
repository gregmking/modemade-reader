package com.gregmking.modemade.reader.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import com.gregmking.modemade.design.api.AppArticleLead
import com.gregmking.modemade.design.api.AppArticleRow
import com.gregmking.modemade.design.api.AppArticleTile
import com.gregmking.modemade.design.api.AppListGroup
import com.gregmking.modemade.design.api.AppListRow
import com.gregmking.modemade.design.api.AppPanel
import com.gregmking.modemade.design.api.AppRowGroup
import com.gregmking.modemade.design.api.AppSymbol
import com.gregmking.modemade.design.api.ArticleSummary
import com.gregmking.modemade.design.api.GroupPosition
import com.gregmking.modemade.design.api.GroupRow
import com.gregmking.modemade.design.api.LabeledAction
import com.gregmking.modemade.design.api.Modemade
import com.gregmking.modemade.design.api.PlayerAction
import com.gregmking.modemade.design.api.UiSlot
import com.gregmking.modemade.design.api.UiSymbol
import com.gregmking.modemade.design.api.decisions
import com.gregmking.modemade.reader.PlatformSection
import com.gregmking.modemade.reader.R
import com.gregmking.modemade.reader.data.db.Article
import com.gregmking.modemade.reader.data.db.ListedArticle
import kotlin.math.roundToInt

/** What can be done with an article from a list. */
internal class ArticleActions(
    val open: (ListedArticle) -> Unit,
    val setRead: (Long, Boolean) -> Unit,
    val setSaved: (Long, Boolean) -> Unit,
    val setArchived: (Long, Boolean) -> Unit,
    val more: (ListedArticle) -> Unit,
)

internal fun picture(url: String?): UiSlot? = url?.let { { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }

/** The icon of a site, or null while there is none, so that its letter stands there. */
@Composable
internal fun siteIcon(url: String?): UiSlot? {
    if (url == null) return null
    val context = LocalContext.current
    val painter = rememberAsyncImagePainter(remember(url) { ImageRequest.Builder(context).data(url).size(ICON_PX).build() })
    val state by painter.state.collectAsStateWithLifecycle()
    return if (state is AsyncImagePainter.State.Success) ({ Image(painter, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }) else null
}

/** The time now, renewed each time the app is back on screen. */
@Composable
internal fun rememberNow(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LifecycleResumeEffect(Unit) { now = System.currentTimeMillis(); onPauseOrDispose { } }
    return now
}

@Composable
internal fun ListedArticle.summary(now: Long): ArticleSummary = ArticleSummary(article.title, article.siteName, listOfNotNull(timeWords(LocalContext.current, article.publishedAt, now), lengthWords(article)).joinToString(" · "),
    picture = remember(article.pictureUrl) { picture(article.pictureUrl) }, mark = siteIcon(iconUrl), isRead = article.readAt != null,
    state = when {
        article.savedAt != null -> stringResource(R.string.is_saved)
        article.readAt != null -> stringResource(R.string.is_read)
        else -> null
    })

/** How long it takes to read, or null while that isn't known. */
@Composable
internal fun lengthWords(article: Article): String? = article.words?.takeIf { it > 0 && !article.isPartial }?.let { ((it + WORDS_A_MINUTE / 2) / WORDS_A_MINUTE).coerceAtLeast(1) }
    ?.let { pluralStringResource(R.plurals.minutes, it, it) }

/** Started, and not read to the end. */
internal val Article.isBegun get() = progress > 0f && progress < READ

/** What is left of one that was begun. */
@Composable
private fun leftWords(article: Article): String? = article.words?.takeIf { article.isBegun && it > 0 }?.let { (it * (1 - article.progress) / WORDS_A_MINUTE).roundToInt().coerceAtLeast(1) }
    ?.let { pluralStringResource(R.plurals.minutes_left, it, it) }

/** Articles that were saved, as rows. [isArchive] has the ones that were put away. */
internal fun LazyListScope.savedRows(articles: List<ListedArticle>, now: Long, actions: ArticleActions, isArchive: Boolean) = items(articles.size, { articles[it].article.id }, { "article" }) { at ->
    val listed = articles[at]
    val article = listed.article
    AppArticleRow(listed.inSaved(now), { actions.open(listed) }, Modifier.animateItem().padding(top = if (at == 0) 0.dp else Modemade.tokens.spacing.groupGap), GroupPosition(at, articles.size), { actions.more(listed) }, stringResource(R.string.more_options),
        swipeStart = LabeledAction(stringResource(if (isArchive) R.string.unarchive else R.string.archive), { actions.setArchived(article.id, !isArchive) }, icon = { AppSymbol(if (isArchive) UiSymbol.Undo else UiSymbol.Archive) }),
        swipeEnd = LabeledAction(stringResource(R.string.unsave), { actions.setSaved(article.id, false) }, icon = { AppSymbol(UiSymbol.Remove) }),
        interactionKey = article.id to isArchive)
}

/** The same as a wall of cards. */
internal fun LazyStaggeredGridScope.savedTiles(articles: List<ListedArticle>, now: Long, actions: ArticleActions) = items(articles.size, { articles[it].article.id }, { "article" }) { at ->
    val listed = articles[at]
    // Pictures of different heights, and the same one each time.
    AppArticleTile(listed.inSaved(now), { actions.open(listed) }, Modifier.animateItem(), ratio = TILES[(listed.article.id % TILES.size).toInt()], onLongClick = { actions.more(listed) }, onLongClickLabel = stringResource(R.string.more_options))
}

/** Everything in Saved is saved, so that isn't said, and how long it takes matters more than when it was written. */
@Composable
internal fun ListedArticle.inSaved(now: Long): ArticleSummary = ArticleSummary(article.title, article.siteName, leftWords(article) ?: lengthWords(article) ?: timeWords(LocalContext.current, article.publishedAt, now),
    picture = remember(article.pictureUrl) { picture(article.pictureUrl) }, mark = siteIcon(iconUrl), progress = article.progress.takeIf { article.isBegun })

/** Articles by day, the newest one large if [hasLead]. [action] is about all of them. */
internal fun LazyListScope.articlesByDay(articles: List<ListedArticle>, now: Long, actions: ArticleActions, hasLead: Boolean, showSite: Boolean = true, action: LabeledAction? = null) {
    val days = articles.groupBy { dayOf(it.article.publishedAt, now) }
    var isFirst = true
    for (day in Day.entries) {
        val listed = days[day] ?: continue
        val first = isFirst
        isFirst = false
        item("day-$day", "day") { PlatformSection(stringResource(day.title), action.takeIf { first }) }
        val lead = listed.first().takeIf { first && hasLead && it.article.pictureUrl != null }
        val rest = if (lead == null) listed else listed.drop(1)
        // The large one heads the group, or stands over it, as the skin has it.
        lead?.let { item(it.article.id, "lead") { ArticleLead(it, now, actions, showSite, rest.size) } }
        items(rest.size, { rest[it].article.id }, { "article" }) { at ->
            val isJoined = lead != null && !Modemade.decisions.articles.leadApart
            val position = if (isJoined) GroupPosition(at + 1, rest.size + 1) else GroupPosition(at, rest.size)
            ArticleRow(rest[at], now, actions, showSite, position, Modifier.animateItem().padding(top = if (position.index == 0) Modemade.tokens.spacing.compact * (if (lead == null) 0 else 1) else Modemade.tokens.spacing.groupGap))
        }
    }
}

@Composable
private fun ArticleLead(listed: ListedArticle, now: Long, actions: ArticleActions, showSite: Boolean, after: Int) {
    val isSaved = listed.article.savedAt != null
    val save = PlayerAction(stringResource(if (isSaved) R.string.unsave else R.string.save), if (isSaved) UiSymbol.BookmarkFilled else UiSymbol.Bookmark, { actions.setSaved(listed.article.id, !isSaved) }, checked = isSaved)
    val row: GroupRow = { AppArticleLead(listed.summary(now), { actions.open(listed) }, groupPosition = it, onLongClick = { actions.more(listed) }, onLongClickLabel = stringResource(R.string.more_options), action = save, showSite = showSite) }
    if (Modemade.decisions.articles.leadApart) AppRowGroup(row) else row(GroupPosition(0, after + 1))
}

@Composable
private fun ArticleRow(listed: ListedArticle, now: Long, actions: ArticleActions, showSite: Boolean, position: GroupPosition, modifier: Modifier) {
    val article = listed.article
    val isSaved = article.savedAt != null
    val isRead = article.readAt != null
    AppArticleRow(listed.summary(now), { actions.open(listed) }, modifier, position, { actions.more(listed) }, stringResource(R.string.more_options),
        swipeStart = LabeledAction(stringResource(if (isSaved) R.string.unsave else R.string.save), { actions.setSaved(article.id, !isSaved) }, icon = { AppSymbol(if (isSaved) UiSymbol.Remove else UiSymbol.Bookmark) }),
        swipeEnd = LabeledAction(stringResource(if (isRead) R.string.mark_unread else R.string.mark_read), { actions.setRead(article.id, !isRead) }, icon = { AppSymbol(if (isRead) UiSymbol.Undo else UiSymbol.Check) }),
        interactionKey = article.id to (isSaved to isRead), showSite = showSite)
}

/** Everything there is to do with one article. */
@Composable
internal fun ArticlePanel(listed: ListedArticle, actions: ArticleActions, share: () -> Unit, openPage: () -> Unit, openSite: (() -> Unit)?, close: () -> Unit) = AppPanel(close, stringResource(R.string.close)) {
    val article = listed.article
    val isSaved = article.savedAt != null
    val isRead = article.readAt != null
    fun row(title: Int, symbol: UiSymbol, act: () -> Unit): GroupRow = { AppListRow(stringResource(title), leading = { AppSymbol(symbol) }, groupPosition = it, onClick = { close(); act() }) }
    PanelTitle(article.title)
    AppListGroup(Modifier.padding(horizontal = Modemade.tokens.spacing.page).padding(bottom = 16.dp)) {
        val rows = listOfNotNull(
            row(if (isSaved) R.string.unsave else R.string.save, if (isSaved) UiSymbol.BookmarkFilled else UiSymbol.Bookmark) { actions.setSaved(article.id, !isSaved) },
            if (!isSaved) null else if (article.archivedAt != null) row(R.string.unarchive, UiSymbol.Undo) { actions.setArchived(article.id, false) } else row(R.string.archive, UiSymbol.Archive) { actions.setArchived(article.id, true) },
            // One from no site is never in New.
            if (article.siteId == null) null else row(if (isRead) R.string.mark_unread else R.string.mark_read, UiSymbol.Check) { actions.setRead(article.id, !isRead) },
            row(R.string.share, UiSymbol.Share, share),
            row(R.string.open_in_browser, UiSymbol.OpenLink, openPage),
            openSite?.let { row(R.string.open_site, UiSymbol.Sites, it) },
        )
        rows.forEachIndexed { i, row -> row(GroupPosition(i, rows.size)) }
    }
}

private const val ICON_PX = 192
private const val WORDS_A_MINUTE = 230
/** With this much of it, the last lines were on the screen. */
internal const val READ = 0.97f
private val TILES = floatArrayOf(1.6f, 1.15f, 1.35f)
