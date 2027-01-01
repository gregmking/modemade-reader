package com.gregmking.modemade.reader.data

import android.app.Application
import androidx.room.Room
import coil3.ColorImage
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.request.SuccessResult
import com.gregmking.modemade.reader.data.article.ArticleJson
import com.gregmking.modemade.reader.data.article.ArticleLoader
import com.gregmking.modemade.reader.data.article.Block
import com.gregmking.modemade.reader.data.article.Lead
import com.gregmking.modemade.reader.data.article.Page
import com.gregmking.modemade.reader.data.article.PictureStore
import com.gregmking.modemade.reader.data.article.Span
import com.gregmking.modemade.reader.data.article.pageIn
import com.gregmking.modemade.reader.data.db.ReaderDatabase
import com.gregmking.modemade.reader.data.feed.SiteFinder
import com.gregmking.modemade.reader.data.feed.linkIn
import com.gregmking.modemade.reader.settings.memorySettings
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(DelicateCoilApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class ArticleLoaderTest {
    private val context = RuntimeEnvironment.getApplication()
    private val db = Room.inMemoryDatabaseBuilder(context, ReaderDatabase::class.java).build()
    private val dao = db.dao()
    private val server = MockWebServer()
    private val pages = mutableMapOf<String, MockResponse>()
    private val extractor = FakeExtractor()
    private val now = Instant.parse("2027-01-01T12:00:00Z")
    private val repository = ReaderRepository(dao, SiteFinder(OkHttpClient()), memorySettings(), Clock.fixed(now, ZoneOffset.UTC))
    private val loader = ArticleLoader(dao, OkHttpClient(), extractor, PictureStore(context))

    @Before fun start() {
        server.dispatcher = object : Dispatcher() { override fun dispatch(request: RecordedRequest) = pages[request.url.encodedPath] ?: MockResponse(404) }
        server.start()
        // Pictures are made here, so nothing is fetched.
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(context).components {
            add(Interceptor { chain -> SuccessResult(ColorImage(), chain.request, DataSource.MEMORY) })
        }.build())
    }
    @After fun stop() { server.close(); db.close(); SingletonImageLoader.reset() }

    private fun url(path: String) = server.url(path)
    private fun page(path: String, words: Int) { pages[path] = MockResponse.Builder().addHeader("Content-Type", "text/html; charset=utf-8").body("word ".repeat(words)).build() }
    private suspend fun saved(path: String, title: String? = null) = repository.save(url(path), title).id
    private suspend fun words(id: Long) = repository.text(id).first()?.blocks?.size

    @Test fun `a saved page gets its text and says what it is`() = runBlocking {
        page("/a", 600)
        extractor.about = Page(title = "Stars over the lake", site = "Night Sky Almanac", author = "Ada Vale", published = "2026-12-30T08:00:00Z", language = "en-US", lead = Lead("https://a.example/lake.jpg"))
        val id = saved("/a", "Look at this")
        assertTrue(loader.load(id))
        val article = checkNotNull(dao.article(id))
        assertEquals(listOf("Stars over the lake", "Night Sky Almanac", "Ada Vale", "en-US", "https://a.example/lake.jpg"), listOf(article.title, article.siteName, article.author, article.language, article.pictureUrl))
        assertEquals(Instant.parse("2026-12-30T08:00:00Z").toEpochMilli(), article.publishedAt)
        assertEquals(600, article.words)
        assertFalse(article.isPartial)
        assertNotNull(repository.text(id).first())
        // Asked only once.
        val asked = extractor.asked
        assertTrue(loader.load(id))
        assertEquals(asked, extractor.asked)
    }

    @Test fun `a site that refuses leaves what there is, and says that it isn't all`() = runBlocking {
        pages["/blocked"] = MockResponse(403)
        val id = saved("/blocked", "A page")
        assertTrue(loader.load(id))
        assertTrue(checkNotNull(dao.article(id)).isPartial)
        assertEquals("A page", dao.article(id)?.title)
        // Loading it like a browser gives the rest.
        assertFalse(loader.loadAgain(id))
        extractor.loaded = Page(blocks = listOf(Block.Paragraph(listOf(Span("All of it")))), words = 900)
        assertTrue(loader.loadAgain(id))
        assertFalse(checkNotNull(dao.article(id)).isPartial)
        assertEquals(900, dao.article(id)?.words)
    }

    @Test fun `a page that has to be paid for is only the start`() = runBlocking {
        page("/paid", 90); page("/open", 900)
        extractor.about = Page(isFree = false)
        val paid = saved("/paid"); val open = saved("/open")
        loader.load(paid); loader.load(open)
        assertTrue(checkNotNull(dao.article(paid)).isPartial)
        // Many sites give all of it, and only count how much someone reads.
        assertFalse(checkNotNull(dao.article(open)).isPartial)
    }

    @Test fun `a site that is down is tried again, but not forever`() = runBlocking {
        pages["/down"] = MockResponse(503)
        val id = saved("/down")
        repeat(3) { assertFalse(loader.loadAll()) }
        assertTrue(loader.loadAll())
        assertNull(repository.text(id).first())
        page("/down", 500)
        assertTrue(loader.load(id))
        assertEquals(1, words(id))
    }

    @Test fun `a feed with the whole article is enough, and a shorter one gives way to the page`() = runBlocking {
        val long = "<p>" + "light ".repeat(450) + "</p>"; val short = "<p>" + "dark ".repeat(310) + "</p>"
        pages["/feed"] = MockResponse.Builder().body("""<rss xmlns:content="http://purl.org/rss/1.0/modules/content/"><channel><title>Almanac</title>
            <item><title>Long</title><link>/long</link><guid>1</guid><content:encoded><![CDATA[$long]]></content:encoded></item>
            <item><title>Short</title><link>/short</link><guid>2</guid><content:encoded><![CDATA[$short]]></content:encoded></item>
            <item><title>Blocked</title><link>/blocked</link><guid>3</guid><content:encoded><![CDATA[$short]]></content:encoded></item></channel></rss>""").build()
        page("/short", 800)
        repository.follow(checkNotNull(repository.find(url("/feed"))))
        assertTrue(loader.loadAll())
        val all = repository.ofSite(repository.sites.first().single().site.id).first().associate { it.article.title to it.article }
        assertEquals(mapOf("Long" to 450, "Short" to 800, "Blocked" to 310), all.mapValues { it.value.words })
        assertEquals(mapOf("Long" to false, "Short" to false, "Blocked" to true), all.mapValues { it.value.isPartial })
        assertNull(dao.feedText(all.getValue("Long").id))
    }

    @Test fun `saving the same page twice is one article, and undoing leaves what was there`() = runBlocking {
        val first = repository.save(url("/a?utm_source=x&id=7#part"), "A")
        val second = repository.save(url("/a?id=7"), "B")
        assertEquals(first.id, second.id)
        repository.undo(second)
        assertEquals(1, repository.saved.first().size)
        repository.undo(first)
        assertNull(dao.article(first.id))
    }

    @Test fun `what was saved by its address joins its site later`() = runBlocking {
        val id = saved("/1", "Kept")
        pages["/feed"] = MockResponse.Builder().body("<rss><channel><title>Almanac</title><item><title>One</title><link>/1</link><guid>g1</guid></item></channel></rss>").build()
        repository.follow(checkNotNull(repository.find(url("/feed"))))
        val listed = repository.ofSite(repository.sites.first().single().site.id).first().single()
        assertEquals(id, listed.article.id)
        assertNotNull(listed.article.savedAt)
    }

    @Test fun `nothing in an answer is taken on trust`() {
        val page = checkNotNull(pageIn("""{"title":" A\n title ","language":"<b>","lead":{"url":"file:///etc/hosts"},"words":-4,"new":1,"blocks":[
            {"type":"paragraph","text":[{"text":"x","link":"javascript:alert(1)"}]},{"type":"picture","url":"content://x/y"},{"type":"heading","text":"h","level":40}]}"""))
        assertEquals("A title", page.title)
        assertNull(page.language); assertNull(page.lead); assertEquals(0, page.words)
        assertEquals(listOf(Block.Paragraph(listOf(Span("x"))), Block.Heading("h", 6)), page.blocks)
        assertNull(pageIn("null")); assertNull(pageIn("{")); assertNull(pageIn("""{"blocks":[{"type":"other"}]}"""))
        assertEquals(page.blocks, ArticleJson.decodeFromString<Page>(ArticleJson.encodeToString(Page.serializer(), page)).blocks)
    }

    @Test fun `the link is found in what an app shares`() {
        assertEquals("https://a.example/x?y=1", linkIn("Stars over the lake https://a.example/x?y=1 via Chrome").toString())
        assertEquals("https://a.example/x", linkIn("(https://a.example/x).").toString())
        assertNull(linkIn("No link in here"))
        assertEquals("https://a.example/?a=1", withoutTrackers("https://a.example/?utm_medium=b&a=1&fbclid=3#x".toHttpUrl()).toString())
    }
}
