package com.gregmking.modemade.reader

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.gregmking.modemade.design.api.ModemadeTheme
import com.gregmking.modemade.design.api.ThemeMode
import com.gregmking.modemade.reader.data.ReaderRepository
import com.gregmking.modemade.reader.data.SavedPage
import com.gregmking.modemade.reader.data.TextWork
import com.gregmking.modemade.reader.data.article.ArticleLoader
import com.gregmking.modemade.reader.data.backup.LibrarySnapshot
import com.gregmking.modemade.reader.data.db.ListedArticle
import com.gregmking.modemade.reader.data.feed.linkIn
import com.gregmking.modemade.reader.di.ApplicationScope
import com.gregmking.modemade.reader.settings.SettingsViewModel
import com.gregmking.modemade.reader.ui.SaveSheet
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Saves the link another app shared, and says so in a sheet over that app. */
@AndroidEntryPoint
class SaveActivity : ComponentActivity() {
    private val settings: SettingsViewModel by viewModels()
    private val model: SaveViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val link = intent.takeIf { it.action == Intent.ACTION_SEND }?.getStringExtra(Intent.EXTRA_TEXT)?.let(::linkIn)
        if (link != null) model.save(link, intent.getStringExtra(Intent.EXTRA_SUBJECT))
        setContent {
            val theme by settings.theme.collectAsStateWithLifecycle()
            val article by model.article.collectAsStateWithLifecycle()
            // It opens in the right theme, or a moment later.
            val mode = theme ?: return@setContent
            ModemadeTheme(SelectedSkin, mode) {
                PlatformHaptics {
                    if (link == null || article != null) SaveSheet(article, undo = { model.undo(); finish() },
                        open = { article?.let { startActivity(MainActivity.openArticle(this, it.article.id)) }; finish() }, close = ::finish)
                }
            }
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SaveViewModel @Inject constructor(private val repository: ReaderRepository, private val loader: ArticleLoader, private val texts: TextWork, private val library: LibrarySnapshot, @ApplicationScope private val scope: CoroutineScope) : ViewModel() {
    private val saved = MutableStateFlow<SavedPage?>(null)
    private var isAsked = false
    val article: StateFlow<ListedArticle?> = saved.filterNotNull().flatMapLatest { repository.article(it.id) }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Once, also when the screen turns. It goes on when the sheet is closed. */
    fun save(link: okhttp3.HttpUrl, title: String?) {
        if (isAsked) return
        isAsked = true
        scope.launch {
            val page = repository.save(link, title)
            saved.value = page
            library.saveSoon()
            // The app that shared may be all that keeps this one alive, so the work is also asked for.
            texts.start()
            loader.keepOffline(page.id)
        }
    }

    fun undo() { scope.launch { repository.undo(saved.filterNotNull().first()) } }
}
