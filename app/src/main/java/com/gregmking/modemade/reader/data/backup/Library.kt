package com.gregmking.modemade.reader.data.backup

import com.gregmking.modemade.reader.data.article.ArticleJson
import com.gregmking.modemade.reader.data.db.Article
import com.gregmking.modemade.reader.data.db.Site
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** A site as a backup names it. */
@Serializable
data class KeptSite(val feedUrl: String, val title: String, val pageUrl: String? = null, val iconUrl: String? = null, val addedAt: Long = 0, val isNotifying: Boolean = false)

/** An article that was saved or read, without its text. It belongs to the site with [feedUrl], if that was still followed. */
@Serializable
data class KeptArticle(
    val feedUrl: String? = null, val key: String, val url: String, val title: String, val siteName: String, val author: String? = null, val summary: String? = null,
    val pictureUrl: String? = null, val publishedAt: Long = 0, val readAt: Long? = null, val savedAt: Long? = null, val archivedAt: Long? = null,
    val words: Int? = null, val isPartial: Boolean = false, val progress: Float = 0f, val place: Int = 0, val placeOffset: Int = 0, val heard: Int = 0, val language: String? = null,
)

/** Everything a backup holds besides texts. [settings] are missing where Android brings them back by itself. */
@Serializable
data class Library(val format: String = FORMAT, val version: Int = VERSION, val settings: Map<String, String> = emptyMap(), val sites: List<KeptSite> = emptyList(), val articles: List<KeptArticle> = emptyList()) {
    fun encoded(): ByteArray = ArticleJson.encodeToString(serializer(), this).encodeToByteArray()

    companion object {
        const val FORMAT = "modemade-reader-backup"
        const val VERSION = 1
        private const val MOST = 64 * 1024 * 1024

        /** What [input] holds. It may come from anywhere, so what isn't a web address is left out. */
        @Throws(IOException::class)
        fun read(input: InputStream): Library {
            val library = try { ArticleJson.decodeFromString(serializer(), input.bounded(MOST).decodeToString()) } catch (e: SerializationException) { throw IOException(e) } catch (e: IllegalArgumentException) { throw IOException(e) }
            if (library.format != FORMAT || library.version !in 1..VERSION) throw IOException("Another kind of file")
            return library.copy(
                sites = library.sites.filter { isWeb(it.feedUrl) }.map { it.copy(pageUrl = it.pageUrl?.takeIf(::isWeb), iconUrl = it.iconUrl?.takeIf(::isWeb)) },
                articles = library.articles.filter { isWeb(it.url) }.map { it.copy(pictureUrl = it.pictureUrl?.takeIf(::isWeb), progress = it.progress.coerceIn(0f, 1f), place = it.place.coerceAtLeast(0), placeOffset = it.placeOffset.coerceAtLeast(0), heard = it.heard.coerceAtLeast(0)) },
            )
        }

        private fun isWeb(url: String) = url.toHttpUrlOrNull() != null
    }
}

/** All of it, unless that is more than [most] bytes. */
@Throws(IOException::class)
internal fun InputStream.bounded(most: Int): ByteArray {
    val whole = ByteArrayOutputStream()
    val part = ByteArray(64 * 1024)
    while (true) {
        val count = read(part)
        if (count < 0) return whole.toByteArray()
        if (whole.size() + count > most) throw IOException("Too large")
        whole.write(part, 0, count)
    }
}

internal fun Site.kept() = KeptSite(feedUrl, title, pageUrl, iconUrl, addedAt, isNotifying)
internal fun KeptSite.asSite() = Site(feedUrl = feedUrl, title = title, pageUrl = pageUrl, iconUrl = iconUrl, addedAt = addedAt, isNotifying = isNotifying)

internal fun Article.kept(feedUrl: String?) = KeptArticle(feedUrl, key, url, title, siteName, author, summary, pictureUrl, publishedAt, readAt, savedAt, archivedAt, words, isPartial, progress, place, placeOffset, heard, language)
/** Without [KeptArticle.words], which an article only has once its text is there. */
internal fun KeptArticle.asArticle(siteId: Long?, now: Long) = Article(siteId = siteId, key = key, url = url, title = title, siteName = siteName, author = author, summary = summary, pictureUrl = pictureUrl,
    publishedAt = publishedAt, seenAt = now, readAt = readAt, savedAt = savedAt, archivedAt = archivedAt, progress = progress, place = place, placeOffset = placeOffset, heard = heard, language = language)

/** One that is here already, with what the backup knows more about it. What was done here since stands. */
internal fun Article.with(kept: KeptArticle): Article {
    val isSavedHere = savedAt != null
    val isBegunHere = progress > 0f
    return copy(
        readAt = readAt ?: kept.readAt, savedAt = savedAt ?: kept.savedAt, archivedAt = if (isSavedHere) archivedAt else kept.archivedAt,
        progress = if (isBegunHere) progress else kept.progress, place = if (isBegunHere) place else kept.place,
        placeOffset = if (isBegunHere) placeOffset else kept.placeOffset, heard = if (isBegunHere) heard else kept.heard,
    )
}
