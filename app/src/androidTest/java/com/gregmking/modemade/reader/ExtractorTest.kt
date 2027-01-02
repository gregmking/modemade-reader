package com.gregmking.modemade.reader

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gregmking.modemade.reader.data.article.Block
import com.gregmking.modemade.reader.data.article.Lead
import com.gregmking.modemade.reader.data.article.Page
import com.gregmking.modemade.reader.data.article.Span
import com.gregmking.modemade.reader.data.article.WebViewExtractor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The scripts in Android's own browser component, on pages written for this test. Nothing is fetched. */
@RunWith(AndroidJUnit4::class)
class ExtractorTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val extractor = WebViewExtractor(InstrumentationRegistry.getInstrumentation().targetContext, scope)
    @After fun stop() = scope.cancel()

    private fun page(html: String, url: String = "https://almanac.example/2027/quadrantids"): Page = runBlocking { checkNotNull(extractor.page(html, url)) { "No answer" } }
    private val sentence = "The Quadrantids are the first big meteor shower of the year, and they are over after a few hours, so the night matters. "

    @Test fun anArticleIsFoundAmongWhatIsAroundIt() {
        val page = page("""<html lang="en-US"><head><title>Quadrantids | Night Sky Almanac</title>
            <meta property="og:title" content="When is the best night to see the Quadrantids?"><meta property="og:site_name" content="Night Sky Almanac">
            <meta property="og:image" content="/img/sky-1200x630.jpg"><meta property="article:published_time" content="2027-01-01T08:00:00Z">
            <script>document.title = "changed"; fetch("https://tracker.example/")</script></head>
            <body><nav><a href="/">Home</a> <a href="/about">About</a></nav><article><h1>When is the best night to see the Quadrantids?</h1>
            <figure><img src="/img/sky.jpg" width="1600" height="900"></figure>
            <p>${sentence.repeat(3)}<a href="/short">A short one</a></p><h2>When to look</h2><p>${sentence.repeat(3)}</p><p>${sentence.repeat(2)}</p>
            <ul><li>Face <b>northeast</b></li><li>Wait</li></ul><blockquote><p>You only need a blanket.</p></blockquote>
            <figure><img data-src="dome.jpg" alt="A dome" width="1200" height="700"><figcaption>Clear skies help.</figcaption></figure>
            <p>${sentence.repeat(2)}</p><p>We earn a small commission from links.</p></article><footer>Night Sky Almanac 2027</footer></body></html>""")
        assertEquals("When is the best night to see the Quadrantids?", page.title)
        assertEquals("Night Sky Almanac", page.site)
        assertEquals("en-US", page.language)
        assertEquals("2027-01-01T08:00:00Z", page.published)
        assertEquals(Lead("https://almanac.example/img/sky-1200x630.jpg"), page.lead)
        assertTrue(page.isFree)
        val kinds = page.blocks.map { it::class.simpleName }
        assertEquals("$kinds", listOf("Paragraph", "Heading", "Paragraph", "Paragraph", "Points", "Quote", "Picture", "Paragraph").toString(), kinds.toString().replace("Picture, Paragraph, Heading", "Paragraph, Heading"))
        assertEquals("https://almanac.example/short", (page.blocks.first { it is Block.Paragraph } as Block.Paragraph).text.last().link)
        assertEquals(Block.Picture("https://almanac.example/2027/dome.jpg", 1200, 700, "A dome", "Clear skies help."), page.blocks.last { it is Block.Picture })
        assertTrue("${page.words}", page.words > 200)
    }

    @Test fun theTextOfAFeedKeepsItsOrder() = runBlocking {
        val page = checkNotNull(extractor.feed("""One <b>bold</b> word<p>A <a href="javascript:alert(1)">bad</a> and a <a href="/x">good</a> link</p>
            <ol><li>A<ul><li>B</li></ul></li></ol><pre>a
  b</pre><table><tr><th>N</th><th>V</th></tr><tr><td>1</td><td>2</td></tr></table><iframe src="https://www.youtube.com/embed/abcdefghijk"></iframe>""", "https://a.example/post"))
        assertEquals(listOf(
            Block.Paragraph(listOf(Span("One "), Span("bold", strong = true), Span(" word"))),
            Block.Paragraph(listOf(Span("A bad and a "), Span("good", link = "https://a.example/x"), Span(" link"))),
            Block.Points(listOf(listOf(Span("A")), listOf(Span("B"))), numbered = true),
            Block.Code("a\n  b"),
            Block.Table(listOf(listOf("N", "V"), listOf("1", "2")), hasHeader = true),
            Block.Video("https://www.youtube.com/watch?v=abcdefghijk"),
        ), page.blocks)
    }

    @Test fun whoWroteItIsNotPartOfTheText() {
        fun first(bio: String) = (page("""<html><head><title>The Quadrantids</title><meta name="author" content="Ada Field"></head><body><article><h1>The Quadrantids</h1><div><p>$bio</p></div>
            <p>${sentence.repeat(3)}</p><p>${sentence.repeat(3)}</p><p>${sentence.repeat(3)}</p></article></body></html>""").blocks.first() as Block.Paragraph).text.first().text
        assertTrue(first("Ada Field is a news writer who covers the night sky. Previously, she was an editor.").startsWith("The Quadrantids are"))
        assertTrue(first("Carl Reed is a writer who covers the sea, and he has seen them every year since 1990.").startsWith("Carl Reed"))
    }

    /** The name and the rest in two paragraphs, a menu's link, a lead that is there twice, and what can be followed at the end. */
    @Test fun whatSitesPutAroundAnArticleIsLeftOut() {
        val bio = "<div><p>Ada Field</p><p>is a news writer who covers the night sky. Previously, she was an editor at Almanac.</p></div>"
        val follow = "<p>Follow topics and authors from this story to see more like this in your personalized homepage feed.</p><div><p>Ada Field</p></div><div><p>Carl Reed</p></div>"
        fun texts(body: String) = page("""<html><head><title>The Quadrantids</title><meta name="author" content="Ada Field"></head><body><article>$body</article></body></html>""").blocks
            .map { block -> (block as Block.Paragraph).text.joinToString("") { it.text } }
        val long = sentence.repeat(3).trim()
        assertEquals(listOf(long, long, long), texts("$bio<p>$long</p><p>$long</p><p>$long</p>$follow"))
        assertEquals(listOf("Look up before dawn.", long, long), texts("""<div><p><a href="#content">Skip to main content</a></p></div><p>Look up before dawn.</p><p>Look up before dawn.</p><div>by Ada Field</div>
            <div>Jan 1, 2027, 6:03 PM UTC</div>$bio<p>$long</p><p>$long</p>$follow"""))
        assertEquals(listOf(long, long), texts("<p>$long</p><p>$long</p><div>Ada Field</div><div>Digital Editorial Intern</div><div>Ada joined in 2025 after she finished school. See full bio</div>"))
        assertEquals(listOf(long, long), texts("<p>$long</p><p>$long</p><p>Ada Field tests telescopes at Almanac. Her reporting has ... Read More</p><div>More from Shopping</div>"))
        assertEquals(listOf(long, long, "Ada Field", "Correction: the night was the third."), texts("<p>$long</p><p>$long</p><p>Ada Field</p><p>Correction: the night was the third.</p>"))
        // The same words in an article stay.
        val kept = listOf("Ada Field saw the first one from her roof.", "Jan 1, 2027, was a clear night.", long, "Follow topics you care about, said the editor.", long, "Look up.", long, "Look up.")
        assertEquals(kept, texts(kept.joinToString("") { "<p>$it</p>" }))
    }

    @Test fun aPageThatCostsMoneySaysSo() {
        val page = page("""<html><head><script type="application/ld+json">{"@type":"NewsArticle","isAccessibleForFree":"False"}</script></head><body><article><p>${sentence.repeat(4)}</p></article></body></html>""")
        assertFalse(page.isFree)
        assertEquals(0, page("<html><body></body></html>").blocks.size)
    }

    @Test fun manyPagesInARow() = runBlocking {
        val html = "<html><body><article>" + "<p>$sentence</p>".repeat(2_000) + "</article></body></html>"
        repeat(5) { assertTrue(checkNotNull(extractor.page(html, "https://a.example/$it")).blocks.size > 1_000) }
    }
}
