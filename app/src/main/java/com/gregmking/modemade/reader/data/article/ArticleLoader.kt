package com.gregmking.modemade.reader.data.article

import com.gregmking.modemade.reader.data.db.Article
import com.gregmking.modemade.reader.data.db.ArticleText
import com.gregmking.modemade.reader.data.db.ReaderDao
import com.gregmking.modemade.web.FeedDate
import com.gregmking.modemade.web.await
import com.gregmking.modemade.web.boundedString
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/** Gets the text of articles, from their feed or their page, and keeps it. */
@Singleton
class ArticleLoader @Inject constructor(private val dao: ReaderDao, private val client: OkHttpClient, private val extractor: Extractor, private val pictures: PictureStore) {
    private val few = Semaphore(2)
    private val busy = HashMap<Long, Mutex>()

    /** Everything that should be there to read offline, the saved ones first. False if some of it has to be tried again. */
    suspend fun loadAll(): Boolean = coroutineScope {
        dao.withoutText(MOST_TRIES).map { id -> async { few.withPermit { load(id) } } }.awaitAll().all { it }
    }

    /** True once its text is there, or as much of it as the site gives. */
    suspend fun load(id: Long): Boolean = lock(id).withLock {
        try {
            if (dao.hasText(id)) return true
            val article = dao.article(id) ?: return true
            val fromFeed = dao.feedText(id)?.let { extractor.feed(it, article.url) }
            if (fromFeed != null && fromFeed.words >= FULL_WORDS) return keep(article, fromFeed, fromFeed, isPartial = false)
            val page = try { page(article.url) } catch (_: IOException) { dao.failed(id); return false }
            val best = listOfNotNull(page, fromFeed).maxByOrNull { it.words }
            return keep(article, page, best, isPartial = page == null || best !== page || page.blocks.isEmpty() || !page.isFree && page.words < FULL_WORDS)
        } finally {
            synchronized(busy) { busy.remove(id) }
        }
    }

    /** Opens the page like a browser does. For an article someone saved, and only when they ask for it. True if that gave more than there was. */
    suspend fun loadAgain(id: Long): Boolean = lock(id).withLock {
        try {
            val article = dao.article(id) ?: return false
            val page = (try { page(article.url) } catch (_: IOException) { null })?.takeIf { it.words > (article.words ?: 0) } ?: extractor.loaded(article.url) ?: return false
            if (page.words <= (article.words ?: 0)) return false
            return keep(article, page, page, isPartial = !page.isFree && page.words < FULL_WORDS)
        } finally {
            synchronized(busy) { busy.remove(id) }
        }
    }

    /** For one that was just saved: also its pictures. */
    suspend fun keepOffline(id: Long): Boolean {
        if (!dao.hasText(id)) return load(id)
        dao.textNow(id)?.let { json -> try { pictures.keep(ArticleJson.decodeFromString(Text.serializer(), json)) } catch (_: SerializationException) { } }
        return true
    }

    private fun lock(id: Long) = synchronized(busy) { busy.getOrPut(id) { Mutex() } }

    private suspend fun keep(article: Article, about: Page?, text: Page?, isPartial: Boolean): Boolean {
        val kept = Text(text?.blocks.orEmpty(), about?.lead)
        val json = withContext(Dispatchers.Default) { ArticleJson.encodeToString(Text.serializer(), kept) }
        val isStored = dao.storeText(ArticleText(article.id, json, kept.plain)) { now -> now.told(about).copy(words = text?.words ?: 0, isPartial = isPartial) }
        if (isStored && dao.article(article.id)?.savedAt != null) pictures.keep(kept)
        return true
    }

    /** With what its page says about it. A feed knows better, but one that was saved by its address had nothing else. */
    private fun Article.told(page: Page?): Article = if (page == null) this else {
        val isNew = siteId == null && words == null
        copy(
            title = page.title.takeIf { isNew } ?: title, siteName = page.site.takeIf { isNew } ?: siteName,
            publishedAt = page.published?.takeIf { isNew }?.let(FeedDate::parse)?.coerceAtMost(seenAt) ?: publishedAt,
            author = author ?: page.author, summary = summary ?: page.summary, pictureUrl = pictureUrl ?: page.lead?.url, language = page.language ?: language,
        )
    }

    /** The article on a page, or null if the site doesn't give it. */
    private suspend fun page(address: String): Page? {
        val url = address.toHttpUrlOrNull() ?: return null
        val (at, html) = withContext(Dispatchers.IO) {
            client.newCall(Request.Builder().url(url).header("Accept", "text/html,application/xhtml+xml").build()).await().use { response ->
                // Later it may work again. Anything else is the site's answer.
                if (response.code >= 500 && response.header("cf-mitigated") == null || response.code == 429 || response.code == 408) throw IOException("HTTP ${response.code}")
                val type = response.body.contentType()
                if (!response.isSuccessful || type != null && type.subtype !in setOf("html", "xhtml+xml")) null
                else response.body.boundedString(MOST_PAGE)?.let { response.request.url.toString() to it }
            }
        } ?: return null
        return extractor.page(html, at) ?: throw IOException("The page couldn't be read")
    }

    private companion object {
        /** With this many, it is an article and not the start of one. */
        const val FULL_WORDS = 400
        const val MOST_TRIES = 3
        const val MOST_PAGE = 4 * 1024 * 1024
    }
}
