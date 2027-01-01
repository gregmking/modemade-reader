package com.gregmking.modemade.reader.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import com.gregmking.modemade.reader.data.backup.Library
import com.gregmking.modemade.reader.data.backup.Restored
import com.gregmking.modemade.reader.data.backup.asArticle
import com.gregmking.modemade.reader.data.backup.asSite
import com.gregmking.modemade.reader.data.backup.with
import kotlinx.coroutines.flow.Flow

/** An article in a list, with the picture of its site. */
data class ListedArticle(@Embedded val article: Article, @ColumnInfo("iconUrl") val iconUrl: String?)

/** What to add from an answer, and what to change. [texts] is the HTML that came with the new ones, by their key. */
class Merged(val new: List<Article>, val changed: List<Article>, val texts: Map<String, String> = emptyMap())

/** An article with the piece of its text where something was found. */
data class FoundArticle(@Embedded val listed: ListedArticle, @ColumnInfo("excerpt") val excerpt: String) {
    companion object { const val MARK = '\u0001' }
}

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

    /** The newest that wasn't read. */
    @Query("$LISTED WHERE articles.siteId IS NOT NULL AND readAt IS NULL ORDER BY publishedAt DESC, articles.id DESC LIMIT 1")
    fun newest(): Flow<ListedArticle?>

    /** The last one that was begun and not read to the end. */
    @Query("$LISTED WHERE progress > 0 AND progress < ${Article.READ} AND archivedAt IS NULL ORDER BY readAt DESC, articles.id DESC LIMIT 1")
    fun begun(): Flow<ListedArticle?>

    /** By its title or its site. [like] is a pattern, with \ before what stands for itself. */
    @Query("$LISTED WHERE articles.title LIKE :like ESCAPE '\\' OR articles.siteName LIKE :like ESCAPE '\\' ORDER BY savedAt IS NULL, publishedAt DESC LIMIT 100")
    suspend fun titled(like: String): List<ListedArticle>

    /** By its text. Each word found stands between two [FoundArticle.MARK]s in the excerpt. */
    @Query("""SELECT articles.*, sites.iconUrl AS iconUrl, snippet(article_words, char(1), char(1), '…', -1, 16) AS excerpt FROM article_words
        JOIN articles ON articles.id = article_words.docid LEFT JOIN sites ON sites.id = articles.siteId
        WHERE article_words MATCH :words ORDER BY savedAt IS NULL, publishedAt DESC LIMIT 100""")
    suspend fun containing(words: String): List<FoundArticle>

    @Query("UPDATE sites SET isNotifying = :isOn WHERE id = :id") suspend fun setNotifying(id: Long, isOn: Boolean)
    /** What is unread among these, of sites that someone wants to hear from. */
    @Query("$LISTED WHERE articles.id IN (:ids) AND readAt IS NULL AND sites.isNotifying = 1 ORDER BY publishedAt DESC") suspend fun toTell(ids: List<Long>): List<ListedArticle>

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
    suspend fun store(site: Site, urls: List<String>, merge: (List<Article>) -> Merged): List<Article> {
        if (update(site) == 0) return emptyList()
        // Saved by its address, or from when the site was followed before: the same article, and not a second one.
        val stray = urls.chunked(500).flatMap { withoutSite(it) }
        val merged = merge(known(site.id) + stray)
        if (merged.changed.isNotEmpty()) update(merged.changed)
        val added = insert(merged.new).mapIndexedNotNull { i, id -> if (id == -1L) null else merged.new[i].copy(id = id) }
        added.forEach { article -> merged.texts[article.key]?.let { insert(FeedText(article.id, it)) } }
        return added
    }

    @Query("UPDATE articles SET progress = :progress, place = :place, placeOffset = :offset WHERE id = :id") suspend fun setPlace(id: Long, progress: Float, place: Int, offset: Int)
    @Query("UPDATE articles SET heard = :heard, progress = :progress, place = COALESCE(:place, place), placeOffset = CASE WHEN :place IS NULL THEN placeOffset ELSE 0 END WHERE id = :id") suspend fun setHeard(id: Long, heard: Int, progress: Float, place: Int?)
    @Query("SELECT * FROM articles WHERE siteId IS NULL AND url IN (:urls)") suspend fun withoutSite(urls: List<String>): List<Article>
    @Query("$LISTED WHERE articles.id = :id") fun listed(id: Long): Flow<ListedArticle?>
    @Query("SELECT * FROM articles WHERE url = :url ORDER BY savedAt IS NULL, siteId IS NULL LIMIT 1") suspend fun articleAt(url: String): Article?
    @Insert suspend fun insert(article: Article): Long
    @Query("DELETE FROM articles WHERE id = :id") suspend fun delete(id: Long)

    /** What a backup holds: all that isn't new. What is new its site brings again. */
    @Query("SELECT * FROM articles WHERE savedAt IS NOT NULL OR readAt IS NOT NULL OR progress > 0 ORDER BY id") suspend fun toKeep(): List<Article>

    /** Adds a backup to what is here: all of it, or nothing. */
    @Transaction
    suspend fun restore(library: Library, now: Long): Restored {
        var sites = 0
        var saved = 0
        for (kept in library.sites) {
            if (insert(kept.asSite()) != -1L) sites++ else if (kept.isNotifying) siteAt(kept.feedUrl)?.let { setNotifying(it.id, true) }
        }
        val ids = allSites().associate { it.feedUrl to it.id }
        for (kept in library.articles) {
            val siteId = kept.feedUrl?.let(ids::get)
            val here = siteId?.let { ofKey(it, kept.key) } ?: articleAt(kept.url)
            // Without its site there is no place to see one that wasn't saved.
            if (here == null && siteId == null && kept.savedAt == null) continue
            if (kept.savedAt != null && here?.savedAt == null) saved++
            if (here == null) insert(kept.asArticle(siteId, now)) else update(listOf(here.with(kept)))
        }
        return Restored(sites, saved)
    }

    @Query("SELECT * FROM articles WHERE siteId = :siteId AND `key` = :key") suspend fun ofKey(siteId: Long, key: String): Article?
    @Query("SELECT json FROM article_texts WHERE articleId = :id") fun text(id: Long): Flow<String?>
    @Query("SELECT json FROM article_texts WHERE articleId = :id") suspend fun textNow(id: Long): String?
    @Query("SELECT EXISTS (SELECT 1 FROM article_texts WHERE articleId = :id)") suspend fun hasText(id: Long): Boolean
    @Query("SELECT html FROM feed_texts WHERE articleId = :id") suspend fun feedText(id: Long): String?
    /** Updated and never replaced, or its old words could still be found. */
    @Upsert suspend fun insert(text: ArticleText)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insert(text: FeedText)
    @Query("DELETE FROM feed_texts WHERE articleId = :id") suspend fun deleteFeedText(id: Long)
    @Query("UPDATE articles SET tries = tries + 1 WHERE id = :id") suspend fun failed(id: Long)

    /** What should be there to read but isn't: the saved ones first, and then what is new. */
    @Query("""SELECT id FROM articles WHERE tries < :most AND (savedAt IS NOT NULL OR (readAt IS NULL AND siteId IS NOT NULL))
        AND NOT EXISTS (SELECT 1 FROM article_texts WHERE articleId = articles.id) ORDER BY savedAt IS NULL, publishedAt DESC LIMIT 300""")
    suspend fun withoutText(most: Int): List<Long>

    /** Keeps a text, and what it tells about its article. False if that is gone by now. */
    @Transaction
    suspend fun storeText(text: ArticleText, change: (Article) -> Article): Boolean {
        val article = article(text.articleId) ?: return false
        update(listOf(change(article)))
        insert(text)
        deleteFeedText(article.id)
        return true
    }

    /** All articles marked read, as their ids, so that it can be undone. */
    @Transaction
    suspend fun readAll(at: Long): List<Long> = unreadIds().also { ids -> ids.chunked(500).forEach { setRead(it, at) } }

    @Transaction
    suspend fun unreadAgain(ids: List<Long>) = ids.chunked(500).forEach { setRead(it, null) }
}
