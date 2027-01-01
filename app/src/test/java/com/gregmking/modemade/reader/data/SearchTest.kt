package com.gregmking.modemade.reader.data

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import androidx.room.Room
import com.gregmking.modemade.reader.data.db.Article
import com.gregmking.modemade.reader.data.db.ArticleText
import com.gregmking.modemade.reader.data.db.ReaderDatabase
import com.gregmking.modemade.reader.data.db.Site
import com.gregmking.modemade.reader.data.feed.SiteFinder
import com.gregmking.modemade.reader.settings.memorySettings
import java.time.Clock
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Finding things in the library, and being told about new ones. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class SearchTest {
    private val context = RuntimeEnvironment.getApplication()
    private val db = Room.inMemoryDatabaseBuilder(context, ReaderDatabase::class.java).build()
    private val dao = db.dao()
    private val repository = ReaderRepository(dao, SiteFinder(OkHttpClient()), memorySettings(), Clock.systemUTC())
    private val notifier = Notifier(context, repository)
    private val manager = context.getSystemService(NotificationManager::class.java)
    private var site = 0L

    @Before fun fill() { runBlocking { site = dao.insert(Site(feedUrl = "https://a.example/feed", title = "Almanac", addedAt = 1)) } }
    @After fun stop() = db.close()

    private suspend fun add(title: String, text: String = "", isSaved: Boolean = false, site: Long? = this.site): Long {
        val id = dao.insert(Article(siteId = site, key = title, url = "https://a.example/$title", title = title, siteName = "Almanac", publishedAt = 1, seenAt = 1, savedAt = if (isSaved) 1 else null))
        dao.storeText(ArticleText(id, "{}", text)) { it }
        return id
    }
    private suspend fun found(text: String) = repository.search(text).let { found -> listOf(found.saved.map { it.article.title }, found.fromSites.map { it.article.title }, found.inText.map { it.listed.article.title }) }

    @Test fun `each article is found once, in its title before its text`() = runBlocking {
        add("Chrome settings", "settings and settings", isSaved = true); add("Gmail settings"); add("An old laptop", "Turn off what starts by itself in settings, then restart.")
        assertEquals(listOf(listOf("Chrome settings"), listOf("Gmail settings"), listOf("An old laptop")), found("Settings"))
    }
    @Test fun `words are found from their start, in any order and with accents`() = runBlocking {
        add("One", "The Quadrantids are over after a few hours in the cafe\u0301, or café.")
        for (typed in listOf("quadr", "hours quadrantids", "cafe", "OVER", "a-few!")) assertEquals(typed, listOf("One"), found(typed)[2])
        for (typed in listOf("rantids", "quadrantids moon", "over NOT hours")) assertEquals(typed, emptyList<String>(), found(typed)[2])
    }
    @Test fun `what is typed is never a command`() = runBlocking {
        add("100% sure"); add("Anything", "near OR far")
        assertEquals(listOf("100% sure"), found("100%")[1])
        assertEquals(emptyList<String>(), found("%")[1])
        for (typed in listOf("\"", "*", "near OR", "plain:near", "(", "_", "\\", "' --")) found(typed)
        assertEquals(listOf("Anything"), found("near OR")[2])
    }
    @Test fun `the excerpt marks what was found`() = runBlocking {
        add("One", "First words.\nTurn off what starts by itself in settings, then restart.")
        val (words, ranges) = markedIn(repository.search("sett").inText.single().excerpt)
        assertEquals(listOf("settings"), ranges.map { words.substring(it) })
        assertEquals(listOf("Sett", "sett"), rangesOf(listOf("sett"), "Settings, unsettled settings").map { "Settings, unsettled settings".substring(it) })
    }
    @Test fun `a text that changed or is gone isn't found by its old words`() = runBlocking {
        val id = add("One", "before")
        dao.storeText(ArticleText(id, "{}", "after")) { it }
        assertEquals(emptyList<String>(), found("before")[2])
        assertEquals(listOf("One"), found("after")[2])
        repository.unfollow(site)
        assertEquals(emptyList<String>(), found("after")[2])
    }

    private fun shown() = manager.activeNotifications.map { it.notification.extras.getString(Notification.EXTRA_TITLE) }.sortedBy { it }
    @Test fun `only sites someone asked for tell about new articles`() = runBlocking {
        val first = add("First")
        notifier.tell(listOf(first))
        assertEquals(emptyList<String>(), shown())
        repository.setNotifying(site, true)
        notifier.tell(listOf(first))
        assertEquals(listOf("First"), shown())
        val more = listOf(add("Second"), add("Third"))
        notifier.forget(null)
        notifier.tell(more)
        assertEquals(listOf("2 new articles", "Second", "Third"), shown())
        notifier.forget(listOf(more[0]))
        assertEquals(listOf("2 new articles", "Third"), shown())
        notifier.forget(listOf(more[1]))
        assertTrue("The summary goes with the last one", shown().isEmpty())
    }
}
