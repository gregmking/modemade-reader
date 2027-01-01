package com.gregmking.modemade.reader.data.feed

import com.gregmking.modemade.web.FeedException
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.kxml2.io.KXmlParser
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class FeedParserTest {
    private fun read(xml: String, at: String = "https://almanac.example/feed/") = FeedParser.parse(xml.trimIndent().byteInputStream(), KXmlParser(), at.toHttpUrl())
    private fun time(s: String) = Instant.parse(s).toEpochMilli()

    @Test fun `the link to the rest isn't part of a summary`() {
        assertEquals("Two dark nights.", plain("<p>Two dark nights.</p> <a data-post-id=\"7\" href=\"https://x.example/a\" class=\"more-link\">more…</a>"))
        assertEquals("Read more about it", plain("Read <a href=\"https://x.example/a\">more about it</a>"))
    }

    @Test fun `reads RSS as WordPress writes it`() {
        val feed = read("""
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0" xmlns:content="http://purl.org/rss/1.0/modules/content/" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:atom="http://www.w3.org/2005/Atom" xmlns:media="http://search.yahoo.com/mrss/">
            <channel>
              <title>Night Sky Almanac</title>
              <atom:link href="https://almanac.example/feed/" rel="self" type="application/rss+xml"/>
              <link>https://almanac.example</link>
              <item>
                <title>Moonrise &amp;amp; moonset &amp;#8217;26</title>
                <link>https://almanac.example/moonrise/</link>
                <dc:creator><![CDATA[June Ashby]]></dc:creator>
                <pubDate>Fri, 01 Jan 2027 14:30:00 +0000</pubDate>
                <guid isPermaLink="false">https://almanac.example/?p=12</guid>
                <description><![CDATA[<div><img src="https://almanac.example/small.jpg"></div><p>When the moon is up.</p>]]></description>
                <content:encoded><![CDATA[<p>When the moon is up, all month.</p>]]></content:encoded>
                <media:content url="https://almanac.example/wide.jpg" medium="image" width="1200"><media:title type="html">A moon</media:title></media:content>
                <media:thumbnail url="https://almanac.example/thumb.jpg" width="150"/>
              </item>
            </channel></rss>""")
        assertEquals("Night Sky Almanac" to "https://almanac.example/", feed.title to feed.pageUrl)
        assertEquals(FeedItem("https://almanac.example/?p=12", "https://almanac.example/moonrise/", "Moonrise & moonset ’26", "June Ashby", time("2027-01-01T14:30:00Z"),
            "When the moon is up.", "https://almanac.example/wide.jpg", "<p>When the moon is up, all month.</p>"), feed.items.single())
    }

    @Test fun `reads Atom, with its links and XHTML`() {
        val feed = read("""
            <feed xmlns="http://www.w3.org/2005/Atom">
              <title type="text">Dark Sky Atlas</title>
              <link rel="self" href="/atom.xml"/><link rel="alternate" type="text/html" href="/"/>
              <entry><id>tag:1</id><title type="html">Where it&amp;rsquo;s &lt;b&gt;dark&lt;/b&gt;</title>
                <link rel="alternate" type="text/html" href="/dark"/><link rel="replies" href="/dark/comments"/>
                <author><name>Ana Reyes</name><email>ana@example.com</email></author>
                <published>2026-12-30T08:00:00-05:00</published><updated>2026-12-31T08:00:00Z</updated>
                <content type="xhtml"><div xmlns="http://www.w3.org/1999/xhtml"><p>Far &amp; away from <a href="/towns">towns</a></p><img src="/map.png" alt="A map"/></div></content></entry>
            </feed>""", "https://atlas.example/atom.xml")
        assertEquals("https://atlas.example/", feed.pageUrl)
        val item = feed.items.single()
        assertEquals(listOf("https://atlas.example/dark", "Where it’s dark", "Ana Reyes", "https://atlas.example/map.png"), listOf(item.url, item.title, item.author, item.pictureUrl))
        assertEquals(time("2026-12-30T13:00:00Z"), item.publishedAt)
        assertEquals("Far & away from towns", item.summary)
    }

    @Test fun `reads RDF, whose items are beside the channel`() {
        val feed = read("""
            <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#" xmlns="http://purl.org/rss/1.0/" xmlns:dc="http://purl.org/dc/elements/1.1/">
              <channel rdf:about="https://old.example/"><title>Old News</title><link>https://old.example/</link></channel>
              <item rdf:about="https://old.example/1"><title>Still here</title><dc:date>2026-12-01T00:00:00Z</dc:date></item>
            </rdf:RDF>""")
        assertEquals(Triple("Old News", "https://old.example/1", "Still here"), Triple(feed.title, feed.items.single().url, feed.items.single().title))
    }

    @Test fun `what is missing or broken is left out`() {
        val feed = read("""
            <rss version="2.0"><channel><title> </title>
              <item><title>Nowhere to read it</title></item>
              <item><link>https://a.example/words</link><description>Just some words, without a title.</description><pubDate>soon</pubDate></item>
              <item><title>Counted</title><guid>https://a.example/guid</guid><author>me@example.com</author><description>&lt;img src="https://count.example/p.gif" width="1" height="1"&gt;Hi</description></item>
              <item><title>Counted again</title><guid>https://a.example/guid</guid></item>
            </channel></rss>""")
        assertNull(feed.title)
        assertEquals(listOf("https://a.example/words" to "Just some words, without a title", "https://a.example/guid" to "Counted"), feed.items.map { it.url to it.title.trimEnd('.') })
        assertNull(feed.items[0].publishedAt)
        assertNull(feed.items[1].author)
        assertNull(feed.items[1].pictureUrl)
    }

    @Test fun `the newest comes first, whatever the order in the feed`() {
        val feed = read("""<rss><channel><title>A</title>
            <item><title>Old</title><link>https://a.example/1</link><pubDate>Fri, 01 Jan 2021 00:00:00 GMT</pubDate></item>
            <item><title>New</title><link>https://a.example/2</link><pubDate>Fri, 01 Jan 2027 00:00:00 GMT</pubDate></item></channel></rss>""")
        assertEquals(listOf("New", "Old"), feed.items.map { it.title })
    }

    @Test fun `a page is not a feed`() {
        assertThrows(FeedException::class.java) { read("<!DOCTYPE html><html><head><title>Hi</title></head><body><p>One<br>two</body></html>") }
        assertThrows(FeedException::class.java) { read("""{"no": "xml"}""") }
    }
}
