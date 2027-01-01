package com.gregmking.modemade.reader.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** An article in a list, with the picture of its site. */
data class ListedArticle(@Embedded val article: Article, @ColumnInfo("iconUrl") val iconUrl: String?)

/** What to add from an answer, and what to change. */
class Merged(val new: List<Article>, val changed: List<Article>)

/** A site, and how many of its articles weren't read. */
data class ListedSite(@Embedded val site: Site, @ColumnInfo("unread") val unread: Int)

private const val LISTED = "SELECT articles.*, sites.iconUrl AS iconUrl FROM articles LEFT JOIN sites ON sites.id = articles.siteId "

@Dao
interface ReaderDao {
    @Query("SELECT sites.*, (SELECT COUNT(*) FROM articles WHERE siteId = sites.id AND readAt IS NULL) AS unread FROM sites ORDER BY title COLLATE NOCASE")
    fun sites(): Flow<List<ListedSite>>

    @Query("SELECT * FROM sites") suspend fun allSites(): List<Site>
    @Query("SELECT * FROM sites WHERE id = :id") fun site(id: Long): Flow<Site?>
    @Query("SELECT * FROM sites WHERE feedUrl = :feedUrl") suspend fun siteAt(feedUrl: String): Site?
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(site: Site): Long
    @Update suspend fun update(site: Site): Int
    @Query("UPDATE sites SET isFailing = 1 WHERE id = :id") suspend fun setFailing(id: Long)
    @Query("DELETE FROM sites WHERE id = :id") suspend fun deleteSite(id: Long)

    /** What wasn't read, and what was since [since], so that nothing leaves the list while someone looks at it. */
    @Query("$LISTED WHERE articles.siteId IS NOT NULL AND (readAt IS NULL OR readAt >= :since) ORDER BY publishedAt DESC, articles.id DESC LIMIT 500")
    fun fresh(since: Long): Flow<List<ListedArticle>>

    @Query("$LISTED WHERE articles.siteId = :siteId ORDER BY publishedAt DESC, articles.id DESC LIMIT 500")
    fun ofSite(siteId: Long): Flow<List<ListedArticle>>

    @Query("$LISTED WHERE savedAt IS NOT NULL ORDER BY savedAt DESC, articles.id DESC")
    fun saved(): Flow<List<ListedArticle>>

    @Query("SELECT * FROM articles WHERE id = :id") suspend fun article(id: Long): Article?
    @Query("SELECT * FROM articles WHERE siteId = :siteId") suspend fun known(siteId: Long): List<Article>
    /** -1 for one that is there already. */
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(articles: List<Article>): List<Long>
    @Update suspend fun update(articles: List<Article>)

    @Query("UPDATE articles SET readAt = :at WHERE id IN (:ids)") suspend fun setRead(ids: List<Long>, at: Long?)
    @Query("SELECT id FROM articles WHERE siteId IS NOT NULL AND readAt IS NULL") suspend fun unreadIds(): List<Long>
    @Query("UPDATE articles SET savedAt = :at, archivedAt = NULL WHERE id = :id") suspend fun setSaved(id: Long, at: Long?)
    @Query("UPDATE articles SET archivedAt = :at WHERE id = :id") suspend fun setArchived(id: Long, at: Long?)

    /**
     * Lets go of what isn't kept: read before [read], or from before [unread] and never read, or left without a site.
     * An article its feed still has stays, since it would come back as new.
     */
    @Query("""DELETE FROM articles WHERE savedAt IS NULL AND (siteId IS NULL
        OR ((readAt IS NOT NULL AND readAt < :read OR publishedAt < :unread) AND seenAt < (SELECT checkedAt FROM sites WHERE id = siteId)))""")
    suspend fun deleteOld(read: Long, unread: Long): Int

    @Query("DELETE FROM articles WHERE siteId = :siteId AND savedAt IS NULL") suspend fun deleteUnsaved(siteId: Long)

    @Transaction
    suspend fun unfollow(siteId: Long) { deleteUnsaved(siteId); deleteSite(siteId) }

    /**
     * One answer of a feed: all of it, or nothing. [merge] gets the articles as they are now, and not as they were when
     * the site was asked: someone may have read or saved one meanwhile. Nothing happens if the site was unfollowed since.
     */
    @Transaction
    suspend fun store(site: Site, merge: (List<Article>) -> Merged): List<Article> {
        if (update(site) == 0) return emptyList()
        val merged = merge(known(site.id))
        if (merged.changed.isNotEmpty()) update(merged.changed)
        return insert(merged.new).mapIndexedNotNull { i, id -> if (id == -1L) null else merged.new[i].copy(id = id) }
    }

    /** All articles marked read, as their ids, so that it can be undone. */
    @Transaction
    suspend fun readAll(at: Long): List<Long> = unreadIds().also { ids -> ids.chunked(500).forEach { setRead(it, at) } }

    @Transaction
    suspend fun unreadAgain(ids: List<Long>) = ids.chunked(500).forEach { setRead(it, null) }
}
