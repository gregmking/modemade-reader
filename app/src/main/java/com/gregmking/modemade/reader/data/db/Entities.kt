package com.gregmking.modemade.reader.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.FtsOptions
import androidx.room.Index
import androidx.room.PrimaryKey

/** A site that is followed, by its feed. */
@Entity(tableName = "sites", indices = [Index("feedUrl", unique = true)])
data class Site(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val feedUrl: String,
    val title: String,
    val pageUrl: String? = null,
    val iconUrl: String? = null,
    val addedAt: Long,
    /** When its feed last answered. */
    val checkedAt: Long? = null,
    /** Its last check didn't work. */
    val isFailing: Boolean = false,
    /** New articles are told about. */
    val isNotifying: Boolean = false,
)

/**
 * Something to read. Times are in epoch milliseconds, and null for what hasn't happened. One that was saved outlives
 * the site it came from.
 */
@Entity(
    tableName = "articles",
    foreignKeys = [ForeignKey(Site::class, ["id"], ["siteId"], onDelete = ForeignKey.SET_NULL)],
    indices = [Index("siteId", "key", unique = true), Index("publishedAt"), Index("savedAt"), Index("url")],
)
data class Article(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val siteId: Long?,
    /** What its feed tells it apart by. */
    val key: String,
    val url: String,
    val title: String,
    val siteName: String,
    val author: String? = null,
    val summary: String? = null,
    val pictureUrl: String? = null,
    val publishedAt: Long,
    /** When its feed last had it. */
    val seenAt: Long,
    /** [BEFORE] for one that was there already when its site was followed. */
    val readAt: Long? = null,
    val savedAt: Long? = null,
    val archivedAt: Long? = null,
    /** How long its text is, or null until that is there. */
    val words: Int? = null,
    /** The site didn't give all of it. */
    val isPartial: Boolean = false,
    /** How often its page couldn't be reached. */
    val tries: Int = 0,
    /** How much of it was read, 0 to 1. */
    val progress: Float = 0f,
    /** Where that is: the piece at the top of the screen, and how far into it in pixels. */
    val place: Int = 0,
    val placeOffset: Int = 0,
    /** The sentence someone stopped listening at, or 0. */
    val heard: Int = 0,
    /** As its page says, such as "en-US". */
    val language: String? = null,
) {
    companion object {
        const val BEFORE = 0L
        /** With this much of it, the last lines were on the screen. */
        const val READ = 0.97f
    }
}

/** The text of an article, as JSON of `data.article.Text`. Apart from [Article], so that lists never load it. */
@Entity(tableName = "article_texts", foreignKeys = [ForeignKey(Article::class, ["id"], ["articleId"], onDelete = ForeignKey.CASCADE)])
data class ArticleText(
    @PrimaryKey val articleId: Long,
    val json: String,
    /** The same as plain words, for searching. */
    val plain: String = "",
)

/** The index over [ArticleText.plain]. Room keeps it up to date as long as texts aren't replaced but updated. */
@Fts4(contentEntity = ArticleText::class, tokenizer = FtsOptions.TOKENIZER_UNICODE61)
@Entity(tableName = "article_words")
data class ArticleWords(val plain: String)

/** HTML that came with a feed, until it has been read into an [ArticleText]. */
@Entity(tableName = "feed_texts", foreignKeys = [ForeignKey(Article::class, ["id"], ["articleId"], onDelete = ForeignKey.CASCADE)])
data class FeedText(@PrimaryKey val articleId: Long, val html: String)
