package com.gregmking.modemade.reader.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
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
) {
    companion object { const val BEFORE = 0L }
}
