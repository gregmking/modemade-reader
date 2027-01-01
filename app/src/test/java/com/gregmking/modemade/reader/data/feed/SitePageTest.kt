package com.gregmking.modemade.reader.data.feed

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class SitePageTest {
    private fun page(html: String) = SitePage("https://a.example/news/today".toHttpUrl(), html)

    @Test fun `finds the feeds, without those of comments`() {
        val page = page("""<LINK rel=alternate type=application/rss+xml href=/feed>
            <link href="https://a.example/comments/feed/" rel="alternate" type="application/rss+xml" title="A &raquo; Comments Feed">
            <link rel='alternate' type='application/atom+xml' href='atom?a=1&amp;b=2' />
            <link rel="alternate" hreflang="de" href="/de">""")
        assertEquals(listOf("https://a.example/feed", "https://a.example/news/atom?a=1&b=2"), page.feeds.map { it.toString() })
    }

    @Test fun `takes the largest icon that can be drawn`() {
        val page = page("""<link rel="shortcut icon" href="/favicon.ico"><link rel="icon" type="image/svg+xml" href="/i.svg" sizes="any">
            <link rel="icon" href="/32.png" sizes="32x32"><link rel="apple-touch-icon" href="/touch.png"><link rel="icon" href="/96.png" sizes="96x96">""")
        assertEquals("https://a.example/touch.png", page.icon.toString())
        assertNull(page("""<link rel="icon" href="/favicon.ico">""").icon)
    }

    @Test fun `knows an address from other words`() {
        fun at(text: String) = addressIn(text)?.toString()
        assertEquals("https://theverge.com/", at("theverge.com"))
        assertEquals("https://a.example/b?c=d", at(" https://a.example/b?c=d "))
        assertEquals("http://a.example/x", at("Read this: http://a.example/x."))
        assertEquals("https://a.example/feed", at("feed://a.example/feed"))
        assertEquals("https://a.example/feed", at("feed:https://a.example/feed"))
        assertEquals("http://nas:8080/feed", at("http://nas:8080/feed"))
        for (words in listOf("", "moon", "moon landing", "3.", "...", "Hello. World", "ftp://a.example", "https://")) assertNull(words, at(words))
    }
}
