package com.gregmking.modemade.reader

import android.content.Context
import android.net.Uri
import android.util.Xml
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gregmking.modemade.reader.data.ReaderRepository
import com.gregmking.modemade.reader.data.db.ListedArticle
import com.gregmking.modemade.reader.data.db.ListedSite
import com.gregmking.modemade.reader.data.db.Site
import com.gregmking.modemade.reader.data.feed.FoundSite
import com.gregmking.modemade.reader.data.feed.addressIn
import com.gregmking.modemade.reader.di.ApplicationScope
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
    data object ExportFailed : Happened
    data class Unfollowed(val title: String) : Happened
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ReaderViewModel @Inject constructor(
    private val repository: ReaderRepository,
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
    val isChecking: StateFlow<Boolean> = repository.isChecking

    private val _finding = MutableStateFlow<Finding>(Finding.None)
    val finding: StateFlow<Finding> = _finding.asStateFlow()
    private var look: Job? = null

    private val _happened = MutableSharedFlow<Happened>(extraBufferCapacity = 8)
    val happened: SharedFlow<Happened> = _happened.asSharedFlow()

    fun site(id: Long): Flow<Site?> = repository.site(id)
    fun ofSite(id: Long): Flow<List<ListedArticle>> = repository.ofSite(id)

    fun arrived() {
        val now = clock.millis()
        if (leftAt?.let { now - it > AWAY_MS } == true) since.value = now
        leftAt = null
        scope.launch { repository.checkIfOlderThan(STALE_MS) }
    }

    fun left() { leftAt = clock.millis() }

    /** Looks for the site at what was typed, once the typing pauses. */
    fun find(text: String) {
        look?.cancel()
        val url = addressIn(text) ?: return run { _finding.value = Finding.None }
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

    fun follow(site: FoundSite) { scope.launch { repository.follow(site) } }
    fun unfollow(site: Site) { scope.launch { repository.unfollow(site.id); _happened.emit(Happened.Unfollowed(site.title)) } }

    fun setRead(id: Long, isRead: Boolean) { scope.launch { repository.setRead(id, isRead) } }
    fun setSaved(id: Long, isSaved: Boolean) { scope.launch { repository.setSaved(id, isSaved) } }
    fun readAll() { scope.launch { repository.readAll().takeIf { it.isNotEmpty() }?.let { _happened.emit(Happened.AllRead(it)) } } }
    fun unreadAgain(ids: List<Long>) { scope.launch { repository.unreadAgain(ids) } }

    fun import(from: Uri) {
        scope.launch {
            _happened.emit(try {
                val feeds = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(from)?.use { Opml.parse(it, Xml.newPullParser()) } } ?: throw IOException("No file")
                Happened.Imported(repository.import(feeds), feeds.size)
            } catch (_: IOException) { Happened.ImportFailed } catch (_: OpmlException) { Happened.ImportFailed } catch (_: SecurityException) { Happened.ImportFailed })
            repository.check()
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

    private fun <T> Flow<T>.keep(): StateFlow<T?> = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private companion object {
        const val TYPING_MS = 500L
        const val STALE_MS = 15 * 60_000L
        const val AWAY_MS = 30 * 60_000L
    }
}
