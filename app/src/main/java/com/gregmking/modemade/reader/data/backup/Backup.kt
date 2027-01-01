package com.gregmking.modemade.reader.data.backup

import com.gregmking.modemade.reader.data.article.ArticleJson
import com.gregmking.modemade.reader.data.article.Text
import com.gregmking.modemade.reader.data.article.checked
import com.gregmking.modemade.reader.data.article.plain
import com.gregmking.modemade.reader.data.db.ArticleText
import com.gregmking.modemade.reader.data.db.ReaderDao
import com.gregmking.modemade.reader.settings.ReaderSettings
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.Clock
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException

/** What a restore added: sites that weren't followed, and articles that weren't saved. */
data class Restored(val sites: Int, val saved: Int)

/**
 * The library as a file. Android's own backup gets [collect] without the texts, which are on their pages.
 * A file someone saves is a ZIP with that, and the texts of saved articles, in case their pages are gone by then.
 */
@Singleton
class Backup @Inject constructor(private val dao: ReaderDao, private val settings: ReaderSettings, private val clock: Clock) {
    suspend fun collect(withSettings: Boolean): Library {
        val sites = dao.allSites()
        val feeds = sites.associate { it.id to it.feedUrl }
        return Library(settings = if (withSettings) settings.exported() else emptyMap(), sites = sites.map { it.kept() }, articles = dao.toKeep().map { it.kept(feeds[it.siteId]) })
    }

    @Throws(IOException::class)
    suspend fun write(to: OutputStream) = withContext(Dispatchers.IO) {
        val library = collect(withSettings = true)
        ZipOutputStream(to).use { zip ->
            zip.putNextEntry(ZipEntry(LIBRARY))
            zip.write(library.encoded())
            zip.closeEntry()
            library.articles.forEachIndexed { at, article ->
                if (article.savedAt == null) return@forEachIndexed
                val json = dao.articleAt(article.url)?.let { dao.textNow(it.id) } ?: return@forEachIndexed
                zip.putNextEntry(ZipEntry("$TEXTS$at.json"))
                zip.write(json.encodeToByteArray())
                zip.closeEntry()
            }
        }
    }

    /** Adds what is in the file to what is here. */
    @Throws(IOException::class)
    suspend fun read(from: InputStream): Restored = withContext(Dispatchers.IO) {
        ZipInputStream(from).use { zip ->
            val first = try { zip.nextEntry } catch (e: IllegalArgumentException) { throw IOException(e) }
            if (first?.name != LIBRARY) throw IOException("Another kind of file")
            val library = Library.read(zip)
            val added = restore(library)
            settings.restore(library.settings)
            while (true) {
                val entry = zip.nextEntry ?: break
                val article = entry.name.removePrefix(TEXTS).removeSuffix(".json").toIntOrNull()?.let(library.articles::getOrNull) ?: continue
                val id = dao.articleAt(article.url)?.id ?: continue
                if (dao.hasText(id)) continue
                // One that can't be read is asked for again, like any that is missing.
                val text = try { ArticleJson.decodeFromString(Text.serializer(), zip.bounded(MOST_TEXT).decodeToString()).checked() } catch (_: SerializationException) { continue }
                dao.storeText(ArticleText(id, ArticleJson.encodeToString(Text.serializer(), text), text.plain)) { it.copy(words = article.words ?: it.words, isPartial = article.isPartial) }
            }
            added
        }
    }

    suspend fun restore(library: Library): Restored = dao.restore(library, clock.millis())

    private companion object {
        const val LIBRARY = "library.json"
        const val TEXTS = "texts/"
        const val MOST_TEXT = 8 * 1024 * 1024
    }
}
