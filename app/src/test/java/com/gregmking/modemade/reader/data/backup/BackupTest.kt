package com.gregmking.modemade.reader.data.backup

import android.app.Application
import android.content.Context
import androidx.room.Room
import com.gregmking.modemade.design.api.ReadingFont
import com.gregmking.modemade.design.api.ReadingLook
import com.gregmking.modemade.design.api.ThemeMode
import com.gregmking.modemade.reader.data.article.ArticleJson
import com.gregmking.modemade.reader.data.article.Block
import com.gregmking.modemade.reader.data.article.Span
import com.gregmking.modemade.reader.data.article.Text
import com.gregmking.modemade.reader.data.db.Article
import com.gregmking.modemade.reader.data.db.ArticleText
import com.gregmking.modemade.reader.data.db.ReaderDatabase
import com.gregmking.modemade.reader.data.db.Site
import com.gregmking.modemade.reader.settings.Choices
import com.gregmking.modemade.reader.settings.memorySettings
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.time.Clock
import java.util.zip.GZIPInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** From one phone to another: each has a library and settings of its own. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class BackupTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private inner class Phone {
        val db = Room.inMemoryDatabaseBuilder(context, ReaderDatabase::class.java).build().also { opened += it }
        val dao = db.dao()
        val settings = memorySettings()
        val backup = Backup(dao, settings, Clock.systemUTC())
        suspend fun written() = ByteArrayOutputStream().also { backup.write(it) }.toByteArray()
        suspend fun at(url: String) = checkNotNull(dao.articleAt(url))
    }
    private val opened = mutableListOf<ReaderDatabase>()
    private val old = Phone()
    private val new = Phone()
    private val feed = "https://almanac.example/feed"
    private val file = File(context.filesDir, LibrarySnapshot.PATH)
    private fun snapshot(phone: Phone) = LibrarySnapshot(context, CoroutineScope(Dispatchers.IO), phone.backup)

    @After fun stop() { opened.forEach { it.close() }; LibrarySnapshot.isRestoringHere = false }

    private fun article(name: String, siteId: Long?) = Article(siteId = siteId, key = name, url = "https://almanac.example/$name", title = name, siteName = "Almanac", publishedAt = 5, seenAt = 6)
    private fun text(words: String) = Text(listOf(Block.Paragraph(listOf(Span(words)))))

    /** A site, one article saved and begun, one read, one new, and one saved from a site that isn't followed. */
    private suspend fun fill() {
        val site = old.dao.insert(Site(feedUrl = feed, title = "Almanac", iconUrl = "https://almanac.example/icon.png", addedAt = 1, checkedAt = 2, isNotifying = true))
        val begun = old.dao.insert(article("begun", site).copy(savedAt = 10, progress = .4f, place = 7, placeOffset = 30, heard = 12, words = 900))
        old.dao.insert(article("read", site).copy(readAt = 11))
        old.dao.insert(article("new", site))
        old.dao.insert(article("single", null).copy(savedAt = 12, archivedAt = 13))
        old.dao.storeText(ArticleText(begun, ArticleJson.encodeToString(Text.serializer(), text("Meteors before dawn")), "Meteors before dawn")) { it }
        old.settings.setTheme(ThemeMode.Dark)
        old.settings.setLook(ReadingLook(font = ReadingFont.Serif))
        old.settings.setChoices(Choices(checkHours = 12, isWifiOnly = false, keepDays = 0))
    }

    @Test fun `a file brings back sites, saved articles with their text, your place and settings`() = runBlocking {
        fill()
        assertEquals(Restored(1, 2), new.backup.read(old.written().inputStream()))
        val site = new.dao.allSites().single()
        assertEquals(listOf("Almanac", feed, true, null), listOf(site.title, site.feedUrl, site.isNotifying, site.checkedAt))
        new.at("https://almanac.example/begun").run {
            assertEquals(listOf(site.id, 10L, .4f, 7, 30, 12, 900), listOf(siteId, savedAt, progress, place, placeOffset, heard, words))
            assertEquals("Meteors before dawn", new.dao.search("meteors"))
        }
        assertEquals(11L, new.at("https://almanac.example/read").readAt)
        assertEquals(13L, new.at("https://almanac.example/single").archivedAt)
        // Its site has it still, and brings it as new.
        assertNull(new.dao.articleAt("https://almanac.example/new"))
        assertEquals(ThemeMode.Dark, new.settings.theme.first())
        assertEquals(ReadingFont.Serif, new.settings.look.first().font)
        assertEquals(Choices(12, false, 0), new.settings.choices.first())
    }
    private suspend fun com.gregmking.modemade.reader.data.db.ReaderDao.search(word: String) = containing("\"$word*\"").single().excerpt.replace("\u0001", "")

    @Test fun `what was done here since stands`() = runBlocking {
        fill()
        val file = old.written()
        val site = new.dao.insert(Site(feedUrl = feed, title = "My name for it", addedAt = 1))
        new.dao.insert(article("begun", site).copy(progress = .9f, place = 20))
        new.dao.insert(article("single", null).copy(savedAt = 50))
        assertEquals(Restored(0, 1), new.backup.read(file.inputStream()))
        assertEquals("My name for it", new.dao.allSites().single().title)
        new.at("https://almanac.example/begun").run { assertEquals(listOf(10L, .9f, 20), listOf(savedAt, progress, place)) }
        new.at("https://almanac.example/single").run { assertEquals(listOf(50L, null), listOf(savedAt, archivedAt)) }
        assertEquals(Restored(0, 0), new.backup.read(file.inputStream()))
    }

    private fun zip(name: String, content: String) = ByteArrayOutputStream().also { out -> ZipOutputStream(out).use { it.putNextEntry(ZipEntry(name)); it.write(content.encodeToByteArray()) } }.toByteArray()

    @Test fun `another file changes nothing`() = runBlocking {
        for (other in listOf("hello".encodeToByteArray(), zip("notes.txt", "hello"), zip("library.json", "hello"), zip("library.json", """{"format":"something-else"}"""), zip("library.json", """{"version":2}""")))
            assertThrows(IOException::class.java) { runBlocking { new.backup.read(other.inputStream()) } }
        assertTrue(new.dao.allSites().isEmpty())
    }

    @Test fun `only web addresses are taken from a file`() = runBlocking {
        new.backup.read(zip("library.json", """{"sites":[{"feedUrl":"file:///data/a","title":"a"},{"feedUrl":"$feed","title":"b","iconUrl":"content://x/1"}],
            "articles":[{"key":"1","url":"javascript:alert(1)","title":"c","siteName":"d","savedAt":1},{"key":"2","url":"https://almanac.example/2","title":"e","siteName":"d","savedAt":1,"pictureUrl":"file:///x","progress":7}]}""").inputStream())
        assertEquals(listOf(feed to null), new.dao.allSites().map { it.feedUrl to it.iconUrl })
        new.dao.toKeep().single().run { assertEquals(listOf("e", null, 1f), listOf(title, pictureUrl, progress)) }
    }

    @Test fun `Android gets the library without texts, and the next start brings it back`() = runBlocking {
        fill()
        snapshot(old).save()
        val kept = GZIPInputStream(file.inputStream()).use { it.readBytes().decodeToString() }
        assertTrue("begun" in kept && "Meteors" !in kept)
        // Nobody put it back: this is the phone it was made on.
        assertFalse(snapshot(new).begin())

        LibrarySnapshot.restoring(context)
        // The app may run while Android is still writing.
        assertFalse(snapshot(new).begin())
        LibrarySnapshot.isRestoringHere = false
        // Leaving the app before that is done doesn't write over it.
        snapshot(new).save()
        assertEquals(kept, GZIPInputStream(file.inputStream()).use { it.readBytes().decodeToString() })

        assertTrue(snapshot(new).begin())
        assertEquals(.4f, new.at("https://almanac.example/begun").progress)
        assertFalse(new.dao.hasText(new.at("https://almanac.example/begun").id))
        // Nothing offers to read it aloud until its text is here again.
        assertEquals(null, new.at("https://almanac.example/begun").words)
        assertEquals(listOf(new.at("https://almanac.example/begun").id, new.at("https://almanac.example/single").id).toSet(), new.dao.withoutText(3).toSet())
        assertFalse(snapshot(new).begin())
    }

    @Test fun `a damaged copy is given up, and a move without one is no mistake`() = runBlocking {
        for (content in listOf("half", null)) {
            file.parentFile?.mkdirs()
            if (content == null) file.delete() else file.writeText(content)
            LibrarySnapshot.restoring(context)
            LibrarySnapshot.isRestoringHere = false
            assertFalse(snapshot(new).begin())
            assertFalse(LibrarySnapshot.mark(context).exists())
        }
    }

    @Test fun `a text in the file is only as good as it can be read`() = runBlocking {
        fill()
        val out = ByteArrayOutputStream()
        ZipInputStream(old.written().inputStream()).use { from ->
            ZipOutputStream(out).use { to ->
                while (true) { val entry = from.nextEntry ?: break; to.putNextEntry(ZipEntry(entry.name)); if (entry.name.startsWith("texts/")) to.write("{".encodeToByteArray()) else from.copyTo(to) }
            }
        }
        new.backup.read(out.toByteArray().inputStream())
        assertNotNull(new.dao.articleAt("https://almanac.example/begun"))
        assertFalse(new.dao.hasText(new.at("https://almanac.example/begun").id))
        // Nothing offers to read it aloud until its text is here again.
        assertEquals(null, new.at("https://almanac.example/begun").words)
    }

    @Test fun `the app says who makes its backup`() {
        assertEquals(LibraryBackupAgent::class.java.name, context.applicationInfo.backupAgentName)
    }
}
