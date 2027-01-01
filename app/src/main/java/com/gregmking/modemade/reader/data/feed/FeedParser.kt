package com.gregmking.modemade.reader.data.feed

import com.gregmking.modemade.web.FeedDate
import com.gregmking.modemade.web.FeedException
import com.gregmking.modemade.web.FeedXml
import com.gregmking.modemade.web.attribute
import com.gregmking.modemade.web.elementText
import com.gregmking.modemade.web.skipElement
import java.io.InputStream
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.xmlpull.v1.XmlPullParser

/**
 * Reads RSS, RDF and Atom. Real feeds are often sloppy, so a value that makes no sense is left out rather than failing
 * the feed, and an item needs only a title or text, and somewhere to read it.
 */
object FeedParser {
    private const val ATOM = "http://www.w3.org/2005/Atom"
    private const val CONTENT = "http://purl.org/rss/1.0/modules/content/"
    private const val DUBLIN_CORE = "http://purl.org/dc/elements/1.1/"
    private const val MEDIA = "http://search.yahoo.com/mrss/"
    private const val MAX_ITEMS = 2_000
    private const val MAX_SUMMARY = 500

    /** [address] is where the feed is, for links that are written from there. */
    fun parse(input: InputStream, parser: XmlPullParser, address: HttpUrl, encoding: String? = null, checkActive: () -> Unit = {}): Feed =
        FeedXml.read(input, parser, encoding, checkActive = checkActive) { p ->
            while (p.next() != XmlPullParser.END_DOCUMENT) {
                if (p.eventType != XmlPullParser.START_TAG) continue
                // Anything else at the top is another kind of document, such as a page.
                return@read when (p.name) { "rss", "RDF", "feed" -> Reading(p, address).feed(); else -> null }
            }
            null
        } ?: throw FeedException("Not a feed")

    private class Reading(private val p: XmlPullParser, private val address: HttpUrl) {
        private var title: String? = null
        private var page: String? = null
        private val items = mutableListOf<FeedItem>()

        fun feed(): Feed {
            children { name, ns ->
                when {
                    name == "channel" -> children { inner, innerNs -> about(inner, innerNs) }
                    else -> about(name, ns)
                }
            }
            // A few sites list the oldest first. Those without a date keep their place.
            val sorted = if (items.all { it.publishedAt != null }) items.sortedByDescending { it.publishedAt } else items
            return Feed(title, page, sorted.distinctBy { it.key })
        }

        private fun about(name: String, ns: String) {
            when {
                name == "item" || name == "entry" -> if (items.size < MAX_ITEMS) item()?.let { items += it } else p.skipElement()
                name == "title" && ns != MEDIA -> title = title ?: plain(p.elementText())
                name == "link" -> link()?.let { (url, kind) -> if (kind == "alternate" && page == null) page = url }
                else -> p.skipElement()
            }
        }

        private fun item(): FeedItem? {
            var title: String? = null
            var url: String? = null
            var id: String? = null
            var idIsLink = false
            var author: String? = null
            var published: Long? = null
            var updated: Long? = null
            var summary: String? = null
            var content: String? = null
            val pictures = mutableListOf<Pair<String, Int>>()
            fun picture(at: String?, wide: Int) { at?.let(::resolve)?.let { pictures += it to wide } }
            fun media(name: String) {
                when (name) {
                    "content", "thumbnail" -> {
                        val type = p.attribute("type") ?: p.attribute("medium")
                        val isPicture = name == "thumbnail" || type?.startsWith("image") ?: (p.attribute("url")?.let(::looksLikePicture) == true)
                        if (isPicture) picture(p.attribute("url"), p.attribute("width")?.toIntOrNull() ?: 0)
                        children { inner, ns -> if (ns == MEDIA) media(inner) else p.skipElement() }
                    }
                    "group" -> children { inner, ns -> if (ns == MEDIA) media(inner) else p.skipElement() }
                    else -> p.skipElement()
                }
            }
            val about = p.getAttributeValue("http://www.w3.org/1999/02/22-rdf-syntax-ns#", "about")
            children { name, ns ->
                when {
                    ns == MEDIA -> media(name)
                    name == "title" -> title = plain(p.elementText())
                    name == "link" -> link()?.let { (at, kind) ->
                        if (kind == "alternate") url = url ?: at else if (kind == "picture") picture(at, 0)
                    }
                    name == "guid" -> { idIsLink = p.attribute("isPermaLink")?.lowercase() != "false"; id = p.elementText().ifEmpty { null } }
                    name == "id" -> id = p.elementText().ifEmpty { null }
                    name == "pubDate" || name == "published" || name == "issued" || ns == DUBLIN_CORE && name == "date" -> published = published ?: FeedDate.parse(p.elementText())
                    name == "updated" || name == "modified" -> updated = FeedDate.parse(p.elementText())
                    ns == DUBLIN_CORE && name == "creator" -> author = plain(p.elementText()) ?: author
                    name == "author" -> author = author ?: if (ns == ATOM) person() else plain(p.elementText())?.let(::withoutAddress)
                    ns == CONTENT && name == "encoded" -> content = p.elementText().ifEmpty { null } ?: content
                    name == "content" -> content = content ?: markup()
                    name == "description" || name == "summary" -> summary = summary ?: markup()
                    name == "enclosure" -> {
                        if (p.attribute("type")?.startsWith("image") == true) picture(p.attribute("url"), 0)
                        p.skipElement()
                    }
                    else -> p.skipElement()
                }
            }
            val at = url ?: id?.takeIf { idIsLink }?.let(::resolve) ?: about?.let(::resolve) ?: return null
            val text = content ?: summary
            val name = title ?: plain(text.orEmpty())?.let { shorten(it, 100) } ?: return null
            val lead = pictures.maxByOrNull { it.second }?.first ?: text?.let(::firstPicture)?.let(::resolve)
            return FeedItem(key = id ?: at, url = at, title = name, author = author, publishedAt = published ?: updated,
                summary = plain(summary ?: content.orEmpty())?.let { shorten(it, MAX_SUMMARY) }, pictureUrl = lead, content = text)
        }

        /** An address and what it is for: "alternate" is the page itself. */
        private fun link(): Pair<String, String>? {
            val href = p.attribute("href")
            val rel = p.attribute("rel")
            val type = p.attribute("type")
            val text = p.elementText()
            val url = resolve(href ?: text) ?: return null
            return url to when {
                href == null || rel == null || rel == "alternate" -> if (type == null || "html" in type) "alternate" else "other"
                rel == "enclosure" && type?.startsWith("image") == true -> "picture"
                else -> "other"
            }
        }

        private fun person(): String? {
            var name: String? = null
            children { inner, _ -> if (inner == "name") name = plain(p.elementText()) else p.skipElement() }
            return name
        }

        /** The text of an element that holds HTML, escaped or not. */
        private fun markup(): String? {
            if (p.attribute("type") != "xhtml") return p.elementText().ifEmpty { null }
            val out = StringBuilder()
            val start = p.depth
            while (p.next() != XmlPullParser.END_DOCUMENT) {
                when (p.eventType) {
                    XmlPullParser.END_TAG -> { if (p.depth == start) break; out.append("</").append(p.name).append('>') }
                    XmlPullParser.START_TAG -> {
                        out.append('<').append(p.name)
                        for (i in 0 until p.attributeCount) out.append(' ').append(p.getAttributeName(i)).append("=\"").append(escaped(p.getAttributeValue(i))).append('"')
                        out.append('>')
                    }
                    XmlPullParser.TEXT -> out.append(escaped(p.text.orEmpty()))
                }
                if (out.length > FeedXml.MAX_FIELD_CHARS) throw FeedException("Feed text exceeds limit")
            }
            return out.toString().ifBlank { null }
        }

        private fun escaped(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace("\"", "&quot;")

        /** Every element right inside this one. [read] leaves the parser at the end of the one it gets. */
        private inline fun children(read: (name: String, ns: String) -> Unit) {
            val start = p.depth
            while (p.next() != XmlPullParser.END_DOCUMENT) {
                if (p.eventType == XmlPullParser.END_TAG && p.depth == start) return
                if (p.eventType == XmlPullParser.START_TAG) read(p.name, p.namespace.orEmpty())
            }
        }

        private fun resolve(url: String): String? = url.trim().takeIf { it.isNotEmpty() }?.let { address.resolve(it)?.toString() }
    }

    private fun looksLikePicture(url: String) = url.toHttpUrlOrNull()?.encodedPath?.lowercase()?.let { path -> listOf(".jpg", ".jpeg", ".png", ".webp", ".avif").any(path::endsWith) } == true

    private val Picture = Regex("""<img\b[^>]*?\ssrc\s*=\s*["']([^"']+)["'][^>]*>""", RegexOption.IGNORE_CASE)
    private val Tiny = Regex("""\b(?:width|height)\s*=\s*["']?[1-9]["'\s>]""", RegexOption.IGNORE_CASE)

    /** The first one that isn't there to count readers. */
    private fun firstPicture(html: String): String? = Picture.findAll(html).firstOrNull { !Tiny.containsMatchIn(it.value) && !it.groupValues[1].startsWith("data:") }
        ?.groupValues?.get(1)?.let(::decoded)

    /** "someone@example.com (June Ashby)" is June Ashby, and an address alone is nobody. */
    private fun withoutAddress(author: String): String? = Regex("""\(([^)]+)\)\s*$""").find(author)?.groupValues?.get(1)?.trim() ?: author.takeIf { '@' !in it }
}
