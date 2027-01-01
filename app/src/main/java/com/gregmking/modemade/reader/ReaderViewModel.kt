package com.gregmking.modemade.reader

import android.content.Context
import android.net.Uri
import android.util.Xml
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gregmking.modemade.reader.data.Found
import com.gregmking.modemade.reader.data.Notifier
import com.gregmking.modemade.reader.data.ReaderRepository
import com.gregmking.modemade.reader.data.TextWork
import com.gregmking.modemade.reader.data.article.ArticleLoader
import com.gregmking.modemade.reader.data.article.Text
import com.gregmking.modemade.reader.data.backup.Backup
import com.gregmking.modemade.reader.data.backup.LibrarySnapshot
import com.gregmking.modemade.reader.data.backup.Restored
import com.gregmking.modemade.reader.data.db.Article
import com.gregmking.modemade.reader.data.db.ListedArticle
import com.gregmking.modemade.reader.data.db.ListedSite
import com.gregmking.modemade.reader.data.db.Site
import com.gregmking.modemade.reader.data.feed.FoundSite
import com.gregmking.modemade.reader.data.feed.addressIn
import com.gregmking.modemade.reader.di.ApplicationScope
import com.gregmking.modemade.reader.listening.Listening
import com.gregmking.modemade.web.Opml
import com.gregmking.modemade.web.OpmlException
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.time.Clock
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** What came of an address that was typed. */
sealed interface Finding {
    /** It isn't one. */
    data object None : Finding
    data object Looking : Finding
    data class Found(val site: FoundSite, val address: String) : Finding
    /** The page is there, but has no feed. */
    data class NoFeed(val address: String) : Finding
    data class Unreachable(val address: String) : Finding
}

/** Something that happened, to be told once. */
sealed interface Happened {
    data class AllRead(val ids: List<Long>) : Happened
    data class Imported(val added: Int, val listed: Int) : Happened
    data object ImportFailed : Happened
    data object Exported : Happened
    data object BackedUp : Happened
    data object BackupFailed : Happened
    data class RestoredFile(val added: Restored) : Happened
    data object ExportFailed : Happened
    data class Unfollowed(val title: String) : Happened
    /** An article left the list it was in. [before] brings it back. */
    data class Unsaved(val before: Article) : Happened
    data class Archived(val before: Article) : Happened
    data object Saved : Happened
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ReaderViewModel @Inject constructor(
    private val repository: ReaderRepository,
    private val loader: ArticleLoader,
    private val texts: TextWork,
    val listening: Listening,
    private val notifier: Notifier,
    private val backup: Backup,
    private val library: LibrarySnapshot,
    private val clock: Clock,
    @ApplicationContext private val context: Context,
    /** What someone asked for is finished, also when they leave. */
    @ApplicationScope private val scope: CoroutineScope,
) : ViewModel() {
    /** What is read while someone looks at the list stays in it until they have been away. */
    private val since = MutableStateFlow(clock.millis())
    private var leftAt: Long? = null

    /** Each is null until it is read. */
    val fresh: StateFlow<List<ListedArticle>?> = since.flatMapLatest { repository.fresh(it) }.keep()
    val sites: StateFlow<List<ListedSite>?> = repository.sites.keep()
    val saved: StateFlow<List<ListedArticle>?> = repository.saved.keep()
    val isChecking: StateFlow<Boolean> = repository.isChecking

    private val _finding = MutableStateFlow<Finding>(Finding.None)
    val finding: StateFlow<Finding> = _finding.asStateFlow()
    /** What the library has for the words that were typed, or null before it was searched. */
    private val _found = MutableStateFlow<Found?>(null)
    val found: StateFlow<Found?> = _found.asStateFlow()
    private var look: Job? = null

    private val _happened = MutableSharedFlow<Happened>(extraBufferCapacity = 8)
    val happened: SharedFlow<Happened> = _happened.asSharedFlow()

    fun site(id: Long): Flow<Site?> = repository.site(id)
    fun article(id: Long): Flow<ListedArticle?> = repository.article(id)
    fun text(id: Long): Flow<Text?> = repository.text(id)
    fun ofSite(id: Long): Flow<List<ListedArticle>> = repository.ofSite(id)

    fun arrived() {
        val now = clock.millis()
        if (leftAt?.let { now - it > AWAY_MS } == true) since.value = now
        leftAt = null
        listening.arrived()
        scope.launch { repository.checkIfOlderThan(STALE_MS); texts.start() }
    }

    fun left() { leftAt = clock.millis(); listening.left(); library.saveSoon() }

    /** Looks for the site at what was typed, once the typing pauses. */
    fun find(text: String) {
        look?.cancel()
        val url = addressIn(text)
        if (url == null) {
            _finding.value = Finding.None
            if (text.isBlank()) { _found.value = null; return }
            look = viewModelScope.launch { delay(SEARCH_MS); _found.value = repository.search(text) }
            return
        }
        _found.value = null
        _finding.value = Finding.Looking
        look = viewModelScope.launch {
            delay(TYPING_MS)
            _finding.value = try {
                repository.find(url)?.let { Finding.Found(it, url.toString()) } ?: Finding.NoFeed(url.toString())
            } catch (_: IOException) {
                Finding.Unreachable(url.toString())
            }
        }
    }

    fun follow(site: FoundSite) { scope.launch { repository.follow(site); texts.start() } }
    fun unfollow(site: Site) { scope.launch { repository.unfollow(site.id); _happened.emit(Happened.Unfollowed(site.title)) } }

    /** False if the phone doesn't let Reader tell anything. */
    fun setNotifying(siteId: Long, isOn: Boolean): Boolean {
        if (isOn && !notifier.isAllowed) return false
        scope.launch { repository.setNotifying(siteId, isOn) }
        return true
    }
    fun setRead(id: Long, isRead: Boolean) { scope.launch { repository.setRead(id, isRead); if (isRead) notifier.forget(listOf(id)) } }
    fun setSaved(id: Long, isSaved: Boolean) {
        scope.launch {
            val before = repository.articleNow(id) ?: return@launch
            repository.setSaved(id, isSaved)
            if (isSaved) { if (!loader.keepOffline(id)) texts.start() } else _happened.emit(Happened.Unsaved(before))
        }
    }
    fun setArchived(id: Long, isArchived: Boolean) {
        scope.launch {
            val before = repository.articleNow(id) ?: return@launch
            repository.setArchived(id, isArchived)
            if (isArchived) _happened.emit(Happened.Archived(before))
        }
    }
    /** Goes on when they leave, which is when it matters. */
    fun setPlace(id: Long, progress: Float, place: Int, offset: Int) { scope.launch { repository.setPlace(id, progress, place, offset) } }
    fun restore(before: Article) { scope.launch { repository.restore(before) } }

    /** Saves the page someone typed the address of. */
    fun save(address: String) {
        val url = address.toHttpUrlOrNull() ?: return
        scope.launch { val page = repository.save(url, null); _happened.emit(Happened.Saved); if (!loader.load(page.id)) texts.start() }
    }

    /** Gets the text of an article that is open. It goes on when they leave. [again] asks the site once more. False if there is nothing more. */
    suspend fun load(id: Long, again: Boolean = false): Boolean = scope.async { if (again) loader.loadAgain(id) else loader.load(id) }.await()
    fun readAll() { scope.launch { notifier.forget(null); repository.readAll().takeIf { it.isNotEmpty() }?.let { _happened.emit(Happened.AllRead(it)) } } }
    fun unreadAgain(ids: List<Long>) { scope.launch { repository.unreadAgain(ids) } }

    fun import(from: Uri) {
        scope.launch {
            _happened.emit(try {
                val feeds = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(from)?.use { Opml.parse(it, Xml.newPullParser()) } } ?: throw IOException("No file")
                Happened.Imported(repository.import(feeds), feeds.size)
            } catch (_: IOException) { Happened.ImportFailed } catch (_: OpmlException) { Happened.ImportFailed } catch (_: SecurityException) { Happened.ImportFailed })
            repository.check()
            texts.start()
        }
    }

    fun export(to: Uri) {
        scope.launch {
            _happened.emit(try {
                val file = Opml.encode(repository.exported(), context.getString(R.string.app_name), DateTimeFormatter.RFC_1123_DATE_TIME.format(ZonedDateTime.now(clock)))
                withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(to, "wt")?.use { it.write(file) } ?: throw IOException("No file") }
                Happened.Exported
            } catch (_: IOException) { Happened.ExportFailed } catch (_: OpmlException) { Happened.ExportFailed } catch (_: SecurityException) { Happened.ExportFailed })
        }
    }

    fun backUp(to: Uri) = withFile(Happened.BackupFailed) {
        backup.write(context.contentResolver.openOutputStream(to, "wt") ?: throw IOException("No file"))
        _happened.emit(Happened.BackedUp)
    }

    fun restoreFrom(file: Uri) = withFile(Happened.ImportFailed) {
        val added = backup.read(context.contentResolver.openInputStream(file) ?: throw IOException("No file"))
        _happened.emit(Happened.RestoredFile(added))
        repository.check()
        texts.start()
    }

    private val _isMoving = MutableStateFlow(false)
    /** A backup is being written or read. */
    val isMoving: StateFlow<Boolean> = _isMoving.asStateFlow()

    private fun withFile(failed: Happened, work: suspend () -> Unit) {
        if (!_isMoving.compareAndSet(expect = false, update = true)) return
        scope.launch {
            try { work() } catch (_: IOException) { _happened.emit(failed) } catch (_: SecurityException) { _happened.emit(failed) } finally { _isMoving.value = false }
        }
    }

    private fun <T> Flow<T>.keep(): StateFlow<T?> = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private companion object {
        const val TYPING_MS = 500L
        const val SEARCH_MS = 150L
        const val STALE_MS = 15 * 60_000L
        const val AWAY_MS = 30 * 60_000L
    }
}
