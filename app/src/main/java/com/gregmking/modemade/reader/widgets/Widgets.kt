package com.gregmking.modemade.reader.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.gregmking.modemade.design.api.widgetSiteMark
import com.gregmking.modemade.reader.MainActivity
import com.gregmking.modemade.reader.R
import com.gregmking.modemade.reader.ReaderApplication
import com.gregmking.modemade.reader.SelectedSkin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** One kind of widget. It is drawn for each of its [sizes], and Android shows the closest that fits. */
internal abstract class Widget(val kind: Class<out AppWidgetProvider>, val sizes: List<SizeF>) {
    abstract fun layout(context: Context, size: SizeF, content: WidgetContent, pictures: Pictures): RemoteViews
    fun views(context: Context, content: WidgetContent, pictures: Pictures) = RemoteViews(sizes.associateWith { layout(context, it, content, pictures) })

    /** In the size it starts at, or null while there is nothing to show. */
    fun preview(context: Context, content: WidgetContent, pictures: Pictures): RemoteViews? = if (isEmpty(content)) null else layout(context, sizes[start], content, pictures)
    protected abstract fun isEmpty(content: WidgetContent): Boolean
    protected open val start: Int get() = 1
}

internal val PROVIDERS: List<Widget> = listOf(Saved, Listening, Continue, Latest)

/** What is to read, as many as there's room for, with a button that reads the first of them aloud. */
internal object Saved : Widget(SavedWidget::class.java, listOf(132f, 196f, 262f, 328f, 394f).map { SizeF(230f, it) }) {
    private const val AROUND = 66f
    override fun isEmpty(content: WidgetContent) = content.saved.isEmpty()

    override fun layout(context: Context, size: SizeF, content: WidgetContent, pictures: Pictures) = RemoteViews(context.packageName, R.layout.widget_saved).apply {
        val scale = context.scale
        val room = size.height - AROUND
        val rows = (room / maxOf(65f, TWO_LINES * scale + 5)).toInt().coerceIn(1, MOST_ROWS)
        val each = room / rows
        setOnClickPendingIntent(android.R.id.background, context.openSaved())
        setViewVisibility(R.id.widget_empty, if (content.saved.isEmpty()) View.VISIBLE else View.GONE)
        setViewVisibility(R.id.widget_rows, if (content.saved.isEmpty()) View.GONE else View.VISIBLE)
        val first = content.saved.firstOrNull { it.canListen }
        setViewVisibility(R.id.widget_listen, if (first == null) View.GONE else View.VISIBLE)
        if (first != null) {
            setContentDescription(R.id.widget_listen, context.getString(R.string.listen_to, first.title))
            setOnClickPendingIntent(R.id.widget_listen, context.listen(first.id))
        }
        removeAllViews(R.id.widget_rows)
        for (at in 0 until rows) addView(R.id.widget_rows, RemoteViews(context.packageName, R.layout.widget_saved_row).apply {
            val article = content.saved.getOrNull(at)
            // Rows keep their height while there are fewer articles than there's room for.
            if (article == null) { setViewVisibility(R.id.widget_row, View.INVISIBLE); return@apply }
            setTextViewText(R.id.widget_row_title, article.title)
            setInt(R.id.widget_row_title, "setMaxLines", if (each >= TWO_LINES * scale) 2 else 1)
            setTextViewText(R.id.widget_row_about, context.about(article, withSite = true))
            setViewVisibility(R.id.widget_row_about, if (each >= ONE_LINE * scale) View.VISIBLE else View.GONE)
            picture(R.id.widget_row_picture, article.picture?.let(pictures.small::get))
            // One without a picture has its words the whole way, as in the app.
            setViewVisibility(R.id.widget_row_picture_frame, if (article.picture == null) View.GONE else View.VISIBLE)
            setOnClickPendingIntent(R.id.widget_row, context.open(article.id))
        })
    }

    private const val TWO_LINES = 60f
    private const val ONE_LINE = 38f
}

/** The article that is read aloud, or would be next, and its button. */
internal object Listening : Widget(ListeningWidget::class.java, listOf(SizeF(205f, 56f), SizeF(205f, 76f))) {
    override fun isEmpty(content: WidgetContent) = content.heard == null

    override fun layout(context: Context, size: SizeF, content: WidgetContent, pictures: Pictures) = RemoteViews(context.packageName, R.layout.widget_listening).apply {
        val article = content.heard
        setTextViewText(R.id.widget_title, article?.title ?: context.getString(R.string.saved_empty))
        setTextViewText(R.id.widget_about, article?.let { context.about(it, withSite = false) } ?: context.getString(R.string.launcher_name))
        setViewVisibility(R.id.widget_about, if (size.height - 8 >= 37 * context.scale) View.VISIBLE else View.GONE)
        val picture = if (size.height < 70) 44f else 56f
        for (set in listOf(::setViewLayoutWidth, ::setViewLayoutHeight)) set(R.id.widget_picture_frame, picture, TypedValue.COMPLEX_UNIT_DIP)
        picture(R.id.widget_picture, article?.picture?.let(pictures.small::get))
        setViewVisibility(R.id.widget_play, if (article == null) View.GONE else View.VISIBLE)
        setOnClickPendingIntent(android.R.id.background, if (article == null) context.openSaved() else context.open(article.id))
        if (article == null) return@apply
        setImageViewResource(R.id.widget_play, if (content.isPlaying) R.drawable.widget_pause_icon else R.drawable.widget_play_icon)
        setContentDescription(R.id.widget_play, if (content.isPlaying) context.getString(R.string.pause) else context.getString(R.string.listen_to, article.title))
        setOnClickPendingIntent(R.id.widget_play, context.listen(article.id))
    }
}

/** The article someone is in the middle of, over its picture. */
internal object Continue : Widget(ContinueWidget::class.java, listOf(110f, 138f, 160f).map { SizeF(110f, it) }) {
    override fun isEmpty(content: WidgetContent) = content.next == null

    override fun layout(context: Context, size: SizeF, content: WidgetContent, pictures: Pictures) = RemoteViews(context.packageName, R.layout.widget_continue).apply {
        val article = content.next
        val picture = article?.picture?.let(pictures.whole::get)
        picture(R.id.widget_picture, picture)
        setTextViewText(R.id.widget_title, article?.title ?: context.getString(R.string.saved_empty))
        setInt(R.id.widget_title, "setMaxLines", linesIn(size.height - 32 - 17 * context.scale, 20 * context.scale))
        setTextViewText(R.id.widget_about, article?.let { context.about(it, withSite = false) } ?: context.getString(R.string.launcher_name))
        setInt(R.id.widget_words, "setBackgroundResource", if (picture == null) 0 else R.drawable.widget_shade)
        if (picture == null) {
            setColor(R.id.widget_title, "setTextColor", R.color.widget_title)
            setColor(R.id.widget_about, "setTextColor", R.color.widget_subtitle)
        } else {
            setColorInt(R.id.widget_title, "setTextColor", WHITE, WHITE)
            setColorInt(R.id.widget_about, "setTextColor", PALE, PALE)
        }
        setOnClickPendingIntent(android.R.id.background, if (article == null) context.openSaved() else context.open(article.id))
    }

    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val PALE = 0xFFDCE4FA.toInt()
}

/** The newest article, or how many wait in Saved: each skin lays out one of them, and Android skips what a layout doesn't have. */
internal object Latest : Widget(LatestWidget::class.java, listOf(110f, 138f, 160f).map { SizeF(110f, it) }) {
    override fun isEmpty(content: WidgetContent) = content.toRead == 0 && content.newest == null

    override fun layout(context: Context, size: SizeF, content: WidgetContent, pictures: Pictures) = RemoteViews(context.packageName, R.layout.widget_latest).apply {
        val scale = context.scale
        val isCount = context.resources.getBoolean(R.bool.widget_latest_counts)
        val isSmall = size.height < 150
        val article = content.newest
        setOnClickPendingIntent(android.R.id.background, if (isCount || article == null) context.openSaved() else context.open(article.id))
        // What is fixed, the words under the title, and the title itself.
        val isMarked = article != null && size.height - 28 - 38 - 20 * scale >= 21 * scale
        setViewVisibility(R.id.widget_mark, if (isMarked) View.VISIBLE else View.GONE)
        if (article != null && isMarked) setImageViewBitmap(R.id.widget_mark, SelectedSkin.widgetSiteMark(article.site, article.icon?.let(pictures.icons::get), 34, context.resources.displayMetrics.density, context.resources.getFont(R.font.widget_letter)))
        setTextViewText(R.id.widget_title, article?.title ?: context.getString(R.string.new_empty))
        setInt(R.id.widget_title, "setMaxLines", linesIn(size.height - 28 - (if (isMarked) 38 else 0) - 20 * scale, 21 * scale))
        setTextViewText(R.id.widget_about, listOfNotNull(context.getString(R.string.tab_new), article?.minutes?.let { context.resources.getQuantityString(R.plurals.minutes, it, it) }).joinToString(" · ").takeIf { article != null } ?: context.getString(R.string.launcher_name))
        setTextViewText(R.id.widget_count, String.format(context.resources.configuration.locales[0], "%d", content.toRead))
        setTextViewTextSize(R.id.widget_count, TypedValue.COMPLEX_UNIT_DIP, if (isSmall) 44f else 60f)
        setViewVisibility(R.id.widget_count_about, if (size.height >= 28 + (if (isSmall) 50 else 68) + 42 * scale) View.VISIBLE else View.GONE)
        if (isCount) setContentDescription(android.R.id.background, "${context.getString(R.string.to_read)}: ${content.toRead}")
    }
}

private fun linesIn(room: Float, line: Float) = (room / line).toInt().coerceIn(1, 3)
private val Context.scale get() = resources.configuration.fontScale.coerceAtLeast(1f)

private fun Context.about(article: WidgetArticle, withSite: Boolean): String {
    val time = article.left?.let { resources.getQuantityString(R.plurals.minutes_left, it, it) } ?: article.minutes?.let { resources.getQuantityString(R.plurals.minutes, it, it) }
    return if (withSite) listOfNotNull(article.site, time).joinToString(" · ") else time ?: article.site
}

private fun RemoteViews.picture(id: Int, picture: android.graphics.Bitmap?) {
    setViewVisibility(id, if (picture == null) View.GONE else View.VISIBLE)
    if (picture != null) setImageViewBitmap(id, picture)
}

private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
private fun Context.openSaved() = PendingIntent.getActivity(this, -2, MainActivity.openSaved(this), FLAGS)
private fun Context.open(id: Long) = PendingIntent.getActivity(this, id.toInt(), MainActivity.openArticle(this, id), FLAGS)
private fun Context.listen(id: Long) = PendingIntent.getBroadcast(this, id.toInt(), Intent(this, ListenReceiver::class.java).putExtra(ListenReceiver.ARTICLE, id), FLAGS)

/** Draws when Android asks. Whatever changes later, [WidgetKeeper] sees to. */
sealed class ReaderWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = work(context) { widgets.get().run { look(); draw() } }
    override fun onDisabled(context: Context) { (context.applicationContext as? ReaderApplication)?.widgets?.get()?.look() }
}
class SavedWidget : ReaderWidget()
class ListeningWidget : ReaderWidget()
class ContinueWidget : ReaderWidget()
class LatestWidget : ReaderWidget()

/** The buttons of the widgets. Only they reach it. */
class ListenReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(ARTICLE, 0)
        if (id > 0) work(context) { withContext(Dispatchers.Main) { control.get().press(id) } }
    }

    internal companion object { const val ARTICLE = "article" }
}

/** Android waits about ten seconds for a receiver. */
private fun BroadcastReceiver.work(context: Context, what: suspend ReaderApplication.() -> Unit) {
    val app = context.applicationContext as? ReaderApplication ?: return
    val pending: BroadcastReceiver.PendingResult? = goAsync()
    app.scope.launch { try { withTimeoutOrNull(9_000) { app.what() } } finally { pending?.finish() } }
}
