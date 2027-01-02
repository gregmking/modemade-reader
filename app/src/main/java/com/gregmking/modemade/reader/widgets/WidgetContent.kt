package com.gregmking.modemade.reader.widgets

import com.gregmking.modemade.reader.data.db.ListedArticle
import com.gregmking.modemade.reader.listening.Heard
import com.gregmking.modemade.reader.ui.minutes
import com.gregmking.modemade.reader.ui.minutesLeft

/** An article as a widget has it. [left] is what remains of one that was begun, and [minutes] how long all of it takes. */
data class WidgetArticle(val id: Long, val title: String, val site: String, val picture: String?, val icon: String?, val minutes: Int?, val left: Int?, val canListen: Boolean)

/** What all the widgets show. */
data class WidgetContent(
    /** The first of what is to read, as Saved has it, out of [toRead]. */
    val saved: List<WidgetArticle> = emptyList(),
    val toRead: Int = 0,
    val newest: WidgetArticle? = null,
    /** To go on reading, or else to begin. */
    val next: WidgetArticle? = null,
    /** What is read aloud, or would be. */
    val heard: WidgetArticle? = null,
    val isPlaying: Boolean = false,
)

internal fun ListedArticle.inWidget() = WidgetArticle(article.id, article.title, article.siteName, article.pictureUrl, iconUrl, article.minutes, article.minutesLeft, (article.words ?: 0) > 0)

/** [last] is what was listened to before. */
internal fun contentOf(saved: List<ListedArticle>, newest: ListedArticle?, begun: ListedArticle?, now: Heard?, last: ListedArticle?): WidgetContent {
    val toRead = saved.filter { it.article.archivedAt == null }
    val next = (begun ?: toRead.firstOrNull())?.inWidget()
    val first = toRead.map { it.inWidget() }
    val heard = now?.let { WidgetArticle(it.article.id, it.article.title, it.article.siteName, it.article.pictureUrl, null, null, it.minutesLeft, true) }
        ?: last?.takeIf { it.article.heard > 0 }?.inWidget()?.takeIf { it.canListen } ?: next?.takeIf { it.canListen } ?: first.firstOrNull { it.canListen }
    return WidgetContent(first.take(MOST_ROWS), toRead.size, newest?.inWidget(), next, heard, now?.isPlaying == true)
}

internal const val MOST_ROWS = 5
