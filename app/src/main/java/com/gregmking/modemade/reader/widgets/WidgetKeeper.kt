package com.gregmking.modemade.reader.widgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.core.content.edit
import com.gregmking.modemade.design.api.updateWidgetPreview
import com.gregmking.modemade.reader.data.ReaderRepository
import com.gregmking.modemade.reader.data.article.PictureStore
import com.gregmking.modemade.reader.listening.ListeningState
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Keeps the widgets on the home screen up to date for as long as the app runs. */
@Singleton
class WidgetKeeper @Inject constructor(@ApplicationContext private val context: Context, private val repository: ReaderRepository, private val listening: ListeningState, private val pictures: PictureStore) {
    private val prefs = context.getSharedPreferences("widgets", Context.MODE_PRIVATE)
    private val last = MutableStateFlow(prefs.getLong(LAST, 0))
    private val placed = MutableStateFlow(false)
    private val drawing = Mutex()

    @OptIn(ExperimentalCoroutinesApi::class)
    internal val content: Flow<WidgetContent> = combine(
        repository.saved, repository.newest, repository.begun,
        listening.now.onEach { heard -> heard?.article?.id?.let { if (it != last.value) { last.value = it; prefs.edit { putLong(LAST, it) } } } },
        last.flatMapLatest { if (it == 0L) flowOf(null) else repository.article(it) }, ::contentOf,
    ).distinctUntilChanged()

    /** Whether there are any may have changed. */
    fun look() { placed.value = PROVIDERS.any { ids(it).isNotEmpty() } }

    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    suspend fun keep() {
        look()
        trying { preview(content.first()) }
        placed.flatMapLatest { if (it) content.debounce(SETTLE_MS) else emptyFlow() }.collectLatest { draw(it) }
    }

    /** All of them as things are now. */
    suspend fun draw() = draw(content.first())

    /** With the pictures that are here, and then with those that had to be fetched. */
    private suspend fun draw(content: WidgetContent) {
        val here = Pictures.of(content, fetched = false)
        show(content, here)
        if (here.isMissing(content)) show(content, Pictures.of(content, fetched = true))
    }

    private suspend fun show(content: WidgetContent, pictures: Pictures) = drawing.withLock {
        trying {
            val manager = AppWidgetManager.getInstance(context) ?: return@trying
            for (provider in PROVIDERS) ids(provider).takeIf { it.isNotEmpty() }?.let { manager.updateAppWidget(it, provider.views(context, content, pictures)) }
        }
    }

    /** From Android 15 the widget picker shows the widgets themselves, here with what someone has. */
    private suspend fun preview(content: WidgetContent) {
        val pictures = Pictures.of(content, fetched = false)
        for (provider in PROVIDERS) updateWidgetPreview(context, provider.kind, context.getSharedPreferences("widget-${provider.kind.simpleName}", Context.MODE_PRIVATE)) { provider.preview(context, content, pictures) }
    }

    private suspend fun trying(what: suspend () -> Unit) = try { what() } catch (e: CancellationException) { throw e } catch (e: Exception) { Log.w("WidgetKeeper", "Widgets failed", e); Unit }

    private fun ids(widget: Widget) = AppWidgetManager.getInstance(context)?.getAppWidgetIds(ComponentName(context, widget.kind)) ?: intArrayOf()

    private suspend fun Pictures.Companion.of(content: WidgetContent, fetched: Boolean): Pictures {
        val density = context.resources.displayMetrics.density
        suspend fun get(urls: List<String?>, dp: Int): Map<String, Bitmap> = urls.filterNotNull().distinct().mapNotNull { url -> pictures.get(url, (dp * density).roundToInt().coerceAtMost(LARGEST_PX), fetched)?.let { url to it } }.toMap()
        return Pictures(get(content.saved.map { it.picture } + content.heard?.picture, SMALL_DP), get(listOf(content.next?.picture), WHOLE_DP), get(listOf(content.newest?.icon), SMALL_DP))
    }

    private companion object {
        const val LAST = "last"
        const val SETTLE_MS = 300L
        const val SMALL_DP = 56
        const val WHOLE_DP = 220
        /** Android refuses a widget whose pictures take more than one and a half screens. */
        const val LARGEST_PX = 720
    }
}

/** The pictures of [WidgetContent], by their addresses. */
internal class Pictures(val small: Map<String, Bitmap> = emptyMap(), val whole: Map<String, Bitmap> = emptyMap(), val icons: Map<String, Bitmap> = emptyMap()) {
    fun isMissing(content: WidgetContent): Boolean = (content.saved.map { it.picture } + content.heard?.picture).any { it != null && it !in small } ||
        content.next?.picture.let { it != null && it !in whole } || content.newest?.icon.let { it != null && it !in icons }

    companion object
}
