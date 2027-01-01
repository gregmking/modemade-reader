package com.gregmking.modemade.reader.data

import android.app.Application
import androidx.room.Room
import com.gregmking.modemade.reader.data.db.ReaderDatabase
import com.gregmking.modemade.reader.data.feed.SiteFinder
import com.gregmking.modemade.reader.settings.Choices
import com.gregmking.modemade.reader.settings.memorySettings
import com.gregmking.modemade.web.OpmlFeed
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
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

/** Following sites on a server of its own. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class ReaderRepositoryTest {
    private val server = MockWebServer()
    private val pages = mutableMapOf<String, MockResponse>()
    /** Something that happens while a site is being asked. */
    private var meanwhile: suspend () -> Unit = {}
    private var now = Instant.parse("2027-01-01T12:00:00Z")
    private val clock = object : Clock() {
        override fun getZone() = ZoneOffset.UTC
        override fun withZone(zone: java.time.ZoneId?) = this
        override fun instant() = now
    }
    private val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), ReaderDatabase::class.java).build()
    private val dao = db.dao()
    private val settings = memorySettings()
    private val repository = ReaderRepository(dao, SiteFinder(OkHttpClient()), settings, clock)

    @Before fun start() {
        server.dispatcher = object : Dispatcher() { override fun dispatch(request: RecordedRequest): MockResponse { runBlocking { meanwhile() }; return pages[request.url.encodedPath] ?: MockResponse(404) } }
        server.start()
    }
    @After fun stop() { server.close(); db.close() }

    private fun page(path: String, body: String, type: String = "text/html") { pages[path] = MockResponse.Builder().setHeader("Content-Type", type).body(body).build() }
    private fun feed(vararg ids: Int, path: String = "/feed", name: String = "Almanac") = page(path, "<rss><channel><title>$name</title><link>${server.url("/")}</link>" +
        ids.joinToString("") { "<item><title>Night $it</title><link>/$it</link><guid>n$it</guid></item>" } + "</channel></rss>", "application/rss+xml")
    private suspend fun fresh() = repository.fresh(now.toEpochMilli()).first().map { it.article.title }
    private suspend fun followed(path: String = "/"): Long = repository.follow(checkNotNull(repository.find(server.url(path))))

    @Test fun `finds the site from any of its pages`() = runBlocking {
        page("/", """<link rel="apple-touch-icon" href="/icon.png">""")
        page("/story", """<head><link rel="alternate" type="application/rss+xml" href="/feed"></head>""")
        feed(1, 2)
        for (path in listOf("/story", "/feed")) {
            val site = checkNotNull(repository.find(server.url(path)))
            assertEquals(listOf("Almanac", server.url("/feed").toString(), server.url("/icon.png").toString()), listOf(site.title, site.feedUrl, site.iconUrl))
        }
        page("/story", "<p>It doesn't say where its feed is.</p>")
        assertEquals(server.url("/feed").toString(), repository.find(server.url("/story"))?.feedUrl)
        pages.remove("/feed")
        assertNull(repository.find(server.url("/story")))
    }

    @Test fun `following brings in the latest, and twice is once`() = runBlocking {
        feed(*(30 downTo 1).toList().toIntArray())
        val id = followed("/feed")
        assertEquals((30 downTo 11).map { "Night $it" }, fresh())
        assertEquals(id, followed("/feed"))
        assertEquals(30, repository.ofSite(id).first().size)
        assertEquals(20, repository.sites.first().single().unread)
    }

    @Test fun `a check adds only what is new, and keeps what was done`() = runBlocking {
        feed(2, 1)
        val id = followed("/feed")
        val first = repository.ofSite(id).first().first { it.article.key == "n1" }.article
        repository.setRead(first.id, true); repository.setSaved(first.id, true)
        now += Duration.ofHours(5)
        feed(3, 2, 1)
        val result = repository.check()
        assertEquals(listOf("Night 3"), result.newIds.map { dao.article(it)?.title })
        assertEquals(1 to 0, result.sites to result.failed)
        assertEquals(listOf("Night 3", "Night 2"), fresh())
        checkNotNull(dao.article(first.id)).let { assertNotNull(it.readAt); assertNotNull(it.savedAt) }
        assertTrue(repository.check().newIds.isEmpty())
    }

    @Test fun `what is done during a check stays done`() = runBlocking {
        feed(2, 1)
        val id = followed("/feed")
        val first = repository.ofSite(id).first().first().article.id
        meanwhile = { repository.setRead(first, true); repository.setSaved(first, true) }
        repository.check()
        checkNotNull(dao.article(first)).let { assertNotNull(it.readAt); assertNotNull(it.savedAt) }
        // A site unfollowed meanwhile doesn't come back, nor do its articles.
        feed(3, 2, 1)
        meanwhile = { repository.unfollow(id) }
        assertTrue(repository.check().newIds.isEmpty())
        assertTrue(repository.sites.first().isEmpty())
        assertEquals(listOf(first), repository.saved.first().map { it.article.id })
    }

    @Test fun `what nobody read goes after three months, and what was kept stays`() = runBlocking {
        feed(3, 2, 1)
        val id = followed("/feed")
        val kept = repository.ofSite(id).first().last().article.id
        repository.setSaved(kept, true)
        now += Duration.ofDays(60)
        feed(4)
        repository.check()
        assertEquals(4, repository.ofSite(id).first().size)
        now += Duration.ofDays(31)
        repository.check()
        assertEquals(setOf("Night 4", "Night 1"), repository.ofSite(id).first().map { it.article.title }.toSet())
    }

    @Test fun `a site that is down is told apart, and recovers`() = runBlocking {
        feed(1); feed(5, path = "/other", name = "Other")
        followed("/feed"); followed("/other")
        pages["/feed"] = MockResponse(503)
        assertEquals(1, repository.check().failed)
        assertEquals(mapOf("Almanac" to true, "Other" to false), repository.sites.first().associate { it.site.title to it.site.isFailing })
        feed(1)
        assertEquals(0, repository.check().failed)
        assertFalse(repository.sites.first().any { it.site.isFailing })
    }

    @Test fun `unfollowing keeps what was saved`() = runBlocking {
        feed(2, 1)
        val id = followed("/feed")
        val kept = repository.ofSite(id).first().last().article.id
        repository.setSaved(kept, true)
        repository.unfollow(id)
        assertTrue(repository.sites.first().isEmpty())
        assertEquals(listOf(kept), repository.saved.first().map { it.article.id })
        assertEquals(emptyList<String>(), fresh())
        assertNull(dao.article(kept)?.siteId)
    }

    @Test fun `what was read goes after a month, once its feed has let go of it`() = runBlocking {
        feed(3, 2, 1)
        val id = followed("/feed")
        repository.readAll()
        now += Duration.ofDays(31)
        feed(4, 3)
        repository.check()
        // 3 is still in the feed: without it here, it would come back as new.
        assertEquals(setOf("Night 4", "Night 3"), repository.ofSite(id).first().map { it.article.title }.toSet())
    }

    @Test fun `marking all read can be undone`() = runBlocking {
        feed(3, 2, 1)
        val id = followed("/feed")
        repository.setRead(repository.ofSite(id).first().last().article.id, true)
        val marked = repository.readAll()
        assertEquals(2 to 0, marked.size to repository.sites.first().single().unread)
        repository.unreadAgain(marked)
        assertEquals(2, repository.sites.first().single().unread)
    }

    @Test fun `a list adds the sites that are not there yet, and their articles come with the next check`() = runBlocking {
        feed(1); page("/", """<link rel="icon" href="/i.png" sizes="64x64">"""); feed(7, path = "/two", name = "Two")
        followed("/two")
        val feeds = listOf(OpmlFeed(server.url("/feed").toString(), null), OpmlFeed(server.url("/two").toString(), "Two"), OpmlFeed("not an address", "x"))
        assertEquals(1, repository.import(feeds))
        repository.checkIfOlderThan(60_000)
        val site = repository.sites.first().first { it.site.feedUrl.endsWith("/feed") }
        assertEquals(1 to server.url("/i.png").toString(), site.unread to site.site.iconUrl)
        assertEquals(listOf(server.url("/feed").toString(), server.url("/two").toString()), repository.exported().map { it.url }.sorted())
    }

    @Test fun `read articles stay as long as someone chose`() = runBlocking {
        for ((days, isKept) in listOf(7 to false, 30 to true, 0 to true)) {
            settings.setChoices(Choices(keepDays = days))
            feed(1, path = "/$days")
            val id = followed("/$days")
            repository.ofSite(id).first().forEach { repository.setRead(it.article.id, true) }
            // The feed goes on without it.
            feed(2, path = "/$days")
            now += Duration.ofDays(8)
            repository.check()
            assertEquals("$days days", isKept, repository.ofSite(id).first().any { it.article.title == "Night 1" })
            if (days == 0) { now += Duration.ofDays(400); repository.check(); assertEquals(2, repository.ofSite(id).first().size) }
            repository.unfollow(id)
        }
    }
}
