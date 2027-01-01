package com.gregmking.modemade.reader.data

import com.gregmking.modemade.reader.data.db.Article
import com.gregmking.modemade.reader.data.db.ListedArticle
import com.gregmking.modemade.reader.data.db.ListedSite
import com.gregmking.modemade.reader.data.db.Merged
import com.gregmking.modemade.reader.data.db.ReaderDao
import com.gregmking.modemade.reader.data.db.Site
import com.gregmking.modemade.reader.data.feed.Feed
import com.gregmking.modemade.reader.data.feed.FeedItem
import com.gregmking.modemade.reader.data.feed.FoundSite
import com.gregmking.modemade.reader.data.feed.SiteFinder
import com.gregmking.modemade.web.FeedException
import com.gregmking.modemade.web.OpmlFeed
import java.io.IOException
import java.time.Clock
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** How a check of all sites went. */
data class CheckResult(val sites: Int, val failed: Int, val newIds: List<Long>)

/** The sites someone follows and everything there is to read. */
@Singleton
class ReaderRepository @Inject constructor(private val dao: ReaderDao, private val finder: SiteFinder, private val clock: Clock) {
    private val checking = Mutex()
    private val _isChecking = MutableStateFlow(false)
    val isChecking: StateFlow<Boolean> = _isChecking.asStateFlow()

    val sites: Flow<List<ListedSite>> = dao.sites()
    val saved: Flow<List<ListedArticle>> = dao.saved()
    fun fresh(since: Long): Flow<List<ListedArticle>> = dao.fresh(since)
    fun site(id: Long): Flow<Site?> = dao.site(id)
    fun ofSite(id: Long): Flow<List<ListedArticle>> = dao.ofSite(id)

    suspend fun find(url: HttpUrl): FoundSite? = finder.find(url)

    suspend fun follow(found: FoundSite): Long {
        val now = clock.millis()
        val id = dao.insert(Site(feedUrl = found.feedUrl, title = found.title, pageUrl = found.pageUrl, iconUrl = found.iconUrl, addedAt = now))
        val site = dao.siteAt(found.feedUrl) ?: return id
        // Followed already, and read by its own checks.
        if (id != -1L) take(site, found.feed, now)
        return site.id
    }

    /** Stops following. What was saved from it stays. */
    suspend fun unfollow(siteId: Long) = dao.unfollow(siteId)

    /** Follows every site in the list that isn't followed yet, and says how many those are. Their articles come with the next check. */
    suspend fun import(feeds: List<OpmlFeed>): Int = feeds.count { feed ->
        val url = feed.url.toHttpUrlOrNull() ?: return@count false
        dao.insert(Site(feedUrl = url.toString(), title = feed.title ?: url.host.removePrefix("www."), addedAt = clock.millis())) != -1L
    }

    suspend fun exported(): List<OpmlFeed> = dao.allSites().sortedBy { it.title.lowercase() }.map { OpmlFeed(it.feedUrl, it.title) }

    /** Asks every site for what's new. Someone who asks while that is going on waits for the same answer. */
    suspend fun check(): CheckResult = checking.withLock {
        _isChecking.value = true
        try {
            val sites = dao.allSites()
            val few = Semaphore(4)
            val results = coroutineScope { sites.map { site -> async { few.withPermit { check(site) } } }.awaitAll() }
            val now = clock.millis()
            dao.deleteOld(now - TimeUnit.DAYS.toMillis(KEEP_READ_DAYS), now - TimeUnit.DAYS.toMillis(KEEP_UNREAD_DAYS))
            CheckResult(sites.size, results.count { it == null }, results.filterNotNull().flatten())
        } finally {
            _isChecking.value = false
        }
    }

    /** A check, unless the sites were all asked within the last [age]. */
    suspend fun checkIfOlderThan(age: Long) {
        val sites = dao.allSites()
        if (sites.any { (it.checkedAt ?: 0) < clock.millis() - age }) check()
    }

    /** What is new on a site, or null if it didn't answer. */
    private suspend fun check(site: Site): List<Long>? {
        val url = site.feedUrl.toHttpUrlOrNull() ?: return null
        return try {
            val feed = finder.feed(url)
            // A site from an imported list hasn't shown itself yet.
            val icon = site.iconUrl ?: if (site.checkedAt == null) (feed.pageUrl ?: site.pageUrl)?.let { page ->
                try { finder.icon(page) } catch (_: IOException) { null }
            } else null
            take(site.copy(iconUrl = icon), feed, clock.millis())
        } catch (_: IOException) {
            dao.setFailing(site.id); null
        } catch (_: FeedException) {
            dao.setFailing(site.id); null
        }
    }

    private suspend fun take(site: Site, feed: Feed, now: Long): List<Long> {
        val isFirst = site.checkedAt == null
        val most = if (isFirst) FIRST_ARTICLES else MOST_AT_ONCE
        val added = dao.store(site.copy(pageUrl = feed.pageUrl ?: site.pageUrl, checkedAt = now, isFailing = false)) { known ->
            val before = known.associateBy { it.key }
            val (old, new) = feed.items.withIndex().partition { it.value.key in before }
            Merged(
                // All of them are kept, or the ones left out would seem new at the next check.
                new.mapIndexed { nth, (place, item) -> item.article(site, now, place, if (nth < most) null else Article.BEFORE) },
                old.map { (_, item) ->
                    val article = before.getValue(item.key)
                    article.copy(title = item.title, url = item.url, author = item.author ?: article.author, summary = item.summary ?: article.summary,
                        pictureUrl = item.pictureUrl ?: article.pictureUrl, siteName = site.title, seenAt = now)
                },
            )
        }
        return if (isFirst) emptyList() else added.filter { it.readAt == null }.map { it.id }
    }

    /** Without a date of its own, or with one that is yet to come, it is from now. Later in the feed is older. */
    private fun FeedItem.article(site: Site, now: Long, place: Int, readAt: Long?) = Article(siteId = site.id, key = key, url = url, title = title, siteName = site.title,
        author = author, summary = summary, pictureUrl = pictureUrl, publishedAt = publishedAt?.coerceAtMost(now) ?: (now - place), seenAt = now, readAt = readAt)

    suspend fun setRead(id: Long, isRead: Boolean) = dao.setRead(listOf(id), if (isRead) clock.millis() else null)
    suspend fun readAll(): List<Long> = dao.readAll(clock.millis())
    suspend fun unreadAgain(ids: List<Long>) = dao.unreadAgain(ids)
    suspend fun setSaved(id: Long, isSaved: Boolean) = dao.setSaved(id, if (isSaved) clock.millis() else null)
    suspend fun setArchived(id: Long, isArchived: Boolean) = dao.setArchived(id, if (isArchived) clock.millis() else null)

    companion object {
        const val FIRST_ARTICLES = 20
        const val MOST_AT_ONCE = 30
        const val KEEP_READ_DAYS = 30L
        const val KEEP_UNREAD_DAYS = 90L
    }
}
