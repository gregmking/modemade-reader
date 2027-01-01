package com.gregmking.modemade.reader.data

import com.gregmking.modemade.reader.data.article.ArticleJson
import com.gregmking.modemade.reader.data.article.Text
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
import com.gregmking.modemade.reader.settings.ReaderSettings
import com.gregmking.modemade.web.FeedException
import com.gregmking.modemade.web.OpmlFeed
import java.io.IOException
import java.time.Clock
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.SerializationException
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** How a check of all sites went. */
data class CheckResult(val sites: Int, val failed: Int, val newIds: List<Long>)

/** An article that was saved by its address, and how it was [before], or null if it wasn't there. */
data class SavedPage(val id: Long, val before: Article?)

/** The sites someone follows and everything there is to read. */
@Singleton
class ReaderRepository @Inject constructor(private val dao: ReaderDao, private val finder: SiteFinder, private val settings: ReaderSettings, private val clock: Clock) {
    private val checking = Mutex()
    private val _isChecking = MutableStateFlow(false)
    val isChecking: StateFlow<Boolean> = _isChecking.asStateFlow()

    val sites: Flow<List<ListedSite>> = dao.sites()
    val saved: Flow<List<ListedArticle>> = dao.saved()
    fun fresh(since: Long): Flow<List<ListedArticle>> = dao.fresh(since)
    val newest: Flow<ListedArticle?> = dao.newest()
    val begun: Flow<ListedArticle?> = dao.begun()
    fun site(id: Long): Flow<Site?> = dao.site(id)
    fun ofSite(id: Long): Flow<List<ListedArticle>> = dao.ofSite(id)

    suspend fun search(text: String): Found {
        val words = searchWords(text)
        if (words.isEmpty()) return Found(words, emptyList(), emptyList(), emptyList())
        val (saved, others) = dao.titled(likeOf(text)).partition { it.article.savedAt != null }
        val named = (saved + others).mapTo(HashSet()) { it.article.id }
        return Found(words, saved, others, dao.containing(matchOf(words)).filter { it.listed.article.id !in named })
    }

    suspend fun setNotifying(siteId: Long, isOn: Boolean) = dao.setNotifying(siteId, isOn)
    /** Those of the new articles that someone wants to be told about. */
    suspend fun toTell(ids: List<Long>): List<ListedArticle> = ids.chunked(500).flatMap { dao.toTell(it) }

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
            val days = settings.choices.first().keepDays.toLong()
            if (days == 0L) dao.deleteOld(0, 0) else dao.deleteOld(now - TimeUnit.DAYS.toMillis(days), now - TimeUnit.DAYS.toMillis(maxOf(days, KEEP_UNREAD_DAYS)))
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
        val added = dao.store(site.copy(pageUrl = feed.pageUrl ?: site.pageUrl, checkedAt = now, isFailing = false), feed.items.map { it.url }) { known ->
            val before = known.associateBy { it.key }
            val stray = known.filter { it.siteId == null }.associateBy { it.url }
            fun existing(item: FeedItem) = before[item.key] ?: stray[item.url]
            val (old, new) = feed.items.withIndex().partition { existing(it.value) != null }
            Merged(
                // All of them are kept, or the ones left out would seem new at the next check.
                new.mapIndexed { nth, (place, item) -> item.article(site, now, place, if (nth < most) null else Article.BEFORE) },
                old.map { (_, item) ->
                    val article = checkNotNull(existing(item))
                    article.copy(siteId = site.id, key = item.key, title = item.title, url = item.url, author = item.author ?: article.author, summary = item.summary ?: article.summary,
                        pictureUrl = item.pictureUrl ?: article.pictureUrl, siteName = site.title, seenAt = now)
                }.distinctBy { it.id },
                // Only what is long enough to be the whole article. The rest is on the page.
                new.take(most).mapNotNull { (_, item) -> item.content?.takeIf { it.length in MIN_TEXT..MAX_TEXT }?.let { item.key to it } }.toMap(),
            )
        }
        return if (isFirst) emptyList() else added.filter { it.readAt == null }.map { it.id }
    }

    /** Without a date of its own, or with one that is yet to come, it is from now. Later in the feed is older. */
    private fun FeedItem.article(site: Site, now: Long, place: Int, readAt: Long?) = Article(siteId = site.id, key = key, url = url, title = title, siteName = site.title,
        author = author, summary = summary, pictureUrl = pictureUrl, publishedAt = publishedAt?.coerceAtMost(now) ?: (now - place), seenAt = now, readAt = readAt)

    fun article(id: Long): Flow<ListedArticle?> = dao.listed(id)
    fun text(id: Long): Flow<Text?> = dao.text(id).map { json -> json?.let { try { ArticleJson.decodeFromString(Text.serializer(), it) } catch (_: SerializationException) { Text(emptyList()) } } }.flowOn(Dispatchers.Default)

    /** Saves the page at [url]. What is known about it until it has been loaded is [title]. */
    suspend fun save(url: HttpUrl, title: String?): SavedPage {
        val address = withoutTrackers(url).toString()
        val now = clock.millis()
        dao.articleAt(address)?.let { known ->
            if (known.savedAt == null || known.archivedAt != null) dao.setSaved(known.id, now)
            return SavedPage(known.id, known)
        }
        val host = url.host.removePrefix("www.")
        return SavedPage(dao.insert(Article(siteId = null, key = address, url = address, title = title?.trim()?.take(300)?.ifEmpty { null } ?: address.substringAfter("://").removePrefix("www."),
            siteName = host, publishedAt = now, seenAt = now, savedAt = now)), null)
    }

    /** Leaves everything as it was before [saved]. */
    suspend fun undo(saved: SavedPage) {
        restore(saved.before ?: return dao.delete(saved.id))
    }

    /** Saved and archived as it was in [before]. */
    suspend fun restore(before: Article) {
        dao.setSaved(before.id, before.savedAt)
        dao.setArchived(before.id, before.archivedAt)
    }

    suspend fun setPlace(id: Long, progress: Float, place: Int, offset: Int) = dao.setPlace(id, progress, place, offset)
    /** Listening got to the sentence [heard], which is at [place]. */
    suspend fun setHeard(id: Long, heard: Int, progress: Float, place: Int?) = dao.setHeard(id, heard, progress, place)
    suspend fun articleNow(id: Long): Article? = dao.article(id)

    suspend fun setRead(id: Long, isRead: Boolean) = dao.setRead(listOf(id), if (isRead) clock.millis() else null)
    suspend fun readAll(): List<Long> = dao.readAll(clock.millis())
    suspend fun unreadAgain(ids: List<Long>) = dao.unreadAgain(ids)
    suspend fun setSaved(id: Long, isSaved: Boolean) = dao.setSaved(id, if (isSaved) clock.millis() else null)
    suspend fun setArchived(id: Long, isArchived: Boolean) = dao.setArchived(id, if (isArchived) clock.millis() else null)

    companion object {
        const val FIRST_ARTICLES = 20
        const val MOST_AT_ONCE = 30
        private const val MIN_TEXT = 1_500
        private const val MAX_TEXT = 500_000
        const val KEEP_UNREAD_DAYS = 90L
    }
}

/** An address as the site itself gives it, without the parts that say where a reader came from. */
internal fun withoutTrackers(url: HttpUrl): HttpUrl = url.newBuilder().fragment(null).apply {
    url.queryParameterNames.filter { it.lowercase().startsWith("utm_") || it.lowercase() in TRACKERS }.forEach(::removeAllQueryParameters)
}.build()

private val TRACKERS = setOf("fbclid", "gclid", "igshid", "mc_cid", "mc_eid")
