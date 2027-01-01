package com.gregmking.modemade.reader.data.feed

import android.util.Xml
import com.gregmking.modemade.web.FeedException
import com.gregmking.modemade.web.await
import com.gregmking.modemade.web.boundedString
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/** A site that can be followed. */
data class FoundSite(val feedUrl: String, val title: String, val pageUrl: String?, val iconUrl: String?, val feed: Feed)

/** Reads feeds, and finds the one of a site from any address on it. */
class SiteFinder @Inject constructor(private val client: OkHttpClient) {

    suspend fun feed(url: HttpUrl): Feed = withContext(Dispatchers.IO) {
        // What is kept from last time is only used if the site says that it's still right.
        client.newCall(Request.Builder().url(url).cacheControl(ASK).header("Accept", FEEDS).build()).await().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val context = currentCoroutineContext()
            FeedParser.parse(response.body.byteStream(), Xml.newPullParser(), response.request.url, response.body.contentType()?.charset()?.name()) { context.ensureActive() }
        }
    }

    /** The site at [url], which may be its feed, its home or any page on it. Null if it has no feed. */
    suspend fun find(url: HttpUrl): FoundSite? = withContext(Dispatchers.IO) {
        try { return@withContext found(url, feed(url), null) } catch (_: FeedException) { /* A page, then. */ }
        val (at, html) = page(url) ?: return@withContext null
        val page = SitePage(at, html)
        for (feed in page.feeds.take(3) + GUESSES.mapNotNull { at.resolve(it) }.takeIf { page.feeds.isEmpty() }.orEmpty()) {
            try { return@withContext found(feed, feed(feed), page) } catch (e: IOException) { currentCoroutineContext().ensureActive() } catch (_: FeedException) { }
        }
        null
    }

    /** A picture of the site, from its home page. */
    suspend fun icon(pageUrl: String): String? = withContext(Dispatchers.IO) { pageUrl.toHttpUrlOrNull()?.let { page(it) }?.let { (at, html) -> SitePage(at, html).icon?.toString() } }

    private suspend fun found(feedUrl: HttpUrl, feed: Feed, page: SitePage?): FoundSite {
        val home = feed.pageUrl ?: page?.url?.toString()
        val icon = try { home?.let { icon(it) } } catch (e: IOException) { currentCoroutineContext().ensureActive(); null } ?: page?.icon?.toString()
        return FoundSite(feedUrl.toString(), feed.title ?: feedUrl.host.removePrefix("www."), home, icon, feed)
    }

    private suspend fun page(url: HttpUrl): Pair<HttpUrl, String>? = client.newCall(Request.Builder().url(url).header("Accept", "text/html,*/*;q=0.5").build()).await().use { response ->
        if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
        if (response.body.contentType()?.type?.let { it != "text" && it != "application" } == true) return null
        response.body.boundedString(MAX_PAGE)?.let { response.request.url to it }
    }

    private companion object {
        const val MAX_PAGE = 8 * 1024 * 1024
        const val FEEDS = "application/rss+xml, application/atom+xml, application/xml;q=0.9, text/xml;q=0.9, */*;q=0.5"
        /** Where feeds usually are, for pages that don't say. */
        val GUESSES = listOf("/feed", "/rss", "/feed.xml", "/rss.xml", "/atom.xml", "/index.xml")
        val ASK = CacheControl.Builder().noCache().build()
    }
}

/** What the head of a page says about its site. */
internal class SitePage(val url: HttpUrl, html: String) {
    private val links = Link.findAll(html).map { tag -> Attribute.findAll(tag.value).associate { it.groupValues[1].lowercase() to decoded(it.groupValues[2] + it.groupValues[3] + it.groupValues[4]).trim() } }.toList()

    /** The comments under one article aren't what someone wants to follow. */
    val feeds = links.filter { "alternate" in rel(it) && it["type"]?.lowercase() in TYPES && "comment" !in it["title"].orEmpty().lowercase() }
        .mapNotNull { at(it) }.filter { "/comments/" !in it.encodedPath }.distinct()

    /** The largest that Android can draw. */
    val icon = links.filter { link -> rel(link).any { it == "icon" || it == "apple-touch-icon" || it == "apple-touch-icon-precomposed" } }
        .filter { link -> link["type"]?.lowercase()?.let { "svg" !in it && "x-icon" !in it && "microsoft" !in it } ?: true }
        .mapNotNull { link -> at(link)?.takeIf { icon -> icon.encodedPath.lowercase().let { !it.endsWith(".ico") && !it.endsWith(".svg") } }?.let { it to size(link) } }
        .maxByOrNull { it.second }?.first

    private fun rel(link: Map<String, String>) = link["rel"].orEmpty().lowercase().split(' ')
    private fun at(link: Map<String, String>) = link["href"]?.takeIf { it.isNotEmpty() && !it.startsWith("data:") }?.let { url.resolve(it) }
    /** Those for the home screen of a phone are large, and often don't say so. */
    private fun size(link: Map<String, String>) = link["sizes"]?.substringBefore('x')?.toIntOrNull() ?: if (rel(link).any { it.startsWith("apple") }) 180 else 16

    private companion object {
        val Link = Regex("""<link\b[^>]*>""", RegexOption.IGNORE_CASE)
        val Attribute = Regex("""([a-zA-Z-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'>]+))""")
        val TYPES = setOf("application/rss+xml", "application/atom+xml", "application/rdf+xml", "text/xml", "application/xml")
    }
}

/** What someone typed or shared as an address, or null if it isn't one. */
internal fun addressIn(text: String): HttpUrl? {
    val word = Regex("""(?i)\b(?:https?|feed)://\S+""").find(text)?.value ?: text.trim().takeIf { ' ' !in it && '.' in it.trim('.') } ?: return null
    val url = word.trimEnd('.', ',', ')', '"', '\'').replaceFirst(Regex("(?i)^feed:(?://)?(?=https?:)"), "").replaceFirst(Regex("(?i)^feed://"), "https://")
    if ("://" in url) return url.toHttpUrlOrNull()
    return "https://$url".toHttpUrlOrNull()?.takeIf { '.' in it.host && !it.host.endsWith('.') }
}

/** The first web address in a text that another app shared, which often has a title before it. */
internal fun linkIn(text: String): HttpUrl? = Regex("""(?i)\bhttps?://\S+""").find(text.take(20_000))?.let { addressIn(it.value) } ?: addressIn(text)
