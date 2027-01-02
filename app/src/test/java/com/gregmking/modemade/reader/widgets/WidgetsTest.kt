package com.gregmking.modemade.reader.widgets

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Shader
import android.util.SizeF
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView
import androidx.core.graphics.applyCanvas
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ApplicationProvider
import com.gregmking.modemade.reader.R
import com.gregmking.modemade.reader.data.db.Article
import com.gregmking.modemade.reader.data.db.ListedArticle
import com.gregmking.modemade.reader.keep
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Every widget in every size, as a launcher would draw it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w412dp-h892dp-320dpi")
class WidgetsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun listed(id: Long, title: String, site: String, words: Int? = 2000, progress: Float = 0f, archivedAt: Long? = null, heard: Int = 0, picture: String? = "https://example.com/$id.jpg") =
        ListedArticle(Article(id, null, "$id", "https://example.com/$id", title, site, pictureUrl = picture, publishedAt = id, seenAt = id, savedAt = id, words = words, progress = progress, archivedAt = archivedAt, heard = heard), null)

    private val saved = listOf(
        listed(1, "Every notable app that died this year", "Android Authority"), listed(2, "How to make an old laptop feel new again", "WIRED"),
        listed(3, "The government squeezes in one more startup stake before the year is out", "TechCrunch"), listed(4, "Five small phones worth a look", "The Verge", picture = null),
        listed(5, "What to do with a drawer of cables", "CNET", words = null), listed(6, "One more that doesn’t fit", "9to5Mac"), listed(7, "Put away", "9to5Mac", archivedAt = 9),
    )
    private val begun = listed(8, "When is the best night to see the Quadrantids?", "Night Sky Almanac", words = 1500, progress = 0.4f)
    private val content = contentOf(saved, listed(9, "The best small gadgets of the year, and the ones we’re still waiting for", "The Verge", words = 1600), begun, null, null)

    private fun colored(px: Int, from: String, to: String): Bitmap = createBitmap(px, px).applyCanvas {
        drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, px.toFloat(), px.toFloat(), Color.parseColor(from), Color.parseColor(to), Shader.TileMode.CLAMP) })
    }
    private val pictures = Pictures(saved.associate { "https://example.com/${it.article.id}.jpg" to colored(112, "#7FD1AE", "#1E6B52") } + ("https://example.com/8.jpg" to colored(112, "#D694E8", "#5A1E6B")), mapOf("https://example.com/8.jpg" to colored(440, "#D694E8", "#5A1E6B")))

    private fun RemoteViews.draw(size: SizeF): View {
        val view = apply(ContextThemeWrapper(context, android.R.style.Theme_DeviceDefault), FrameLayout(context))
        val (w, h) = (size.width * 2).toInt() to (size.height * 2).toInt()
        view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, w, h)
        return view
    }

    /** As Android chooses: of the sizes that fit, the closest. If none does, the smallest. */
    private fun Widget.at(room: SizeF, content: WidgetContent = this@WidgetsTest.content): View {
        val size = sizes.filter { it.width <= room.width + 1 && it.height <= room.height + 1 }.minByOrNull { (room.width - it.width).pow(2) + (room.height - it.height).pow(2) } ?: sizes.minBy { it.width * it.height }
        return layout(context, size, content, pictures).draw(room)
    }

    private fun View.all(): List<View> = listOf(this) + ((this as? ViewGroup)?.let { group -> (0 until group.childCount).flatMap { group.getChildAt(it).all() } } ?: emptyList())
    private fun View.isSeen() = generateSequence(this) { it.parent as? View }.all { it.visibility == View.VISIBLE }
    private fun View.texts() = all().filterIsInstance<TextView>().filter { it.isSeen() }.map { it.text.toString() }

    /** Cells on Nothing's home screen, and some on a Pixel's. */
    private fun rooms(widget: Widget): List<SizeF> = widget.sizes + when (widget) {
        Saved -> listOf(293f, 370f).flatMap { w -> listOf(139f, 176f, 216f, 224f, 294f, 340f, 371f).map { SizeF(w, it) } }
        Listening -> listOf(SizeF(215f, 61f), SizeF(293f, 61f), SizeF(370f, 61f), SizeF(368f, 72f), SizeF(368f, 84f), SizeF(368f, 110f), SizeF(368f, 176f))
        else -> listOf(SizeF(138f, 139f), SizeF(176f, 176f), SizeF(176f, 224f), SizeF(215f, 139f), SizeF(370f, 216f))
    }

    private fun assertFits() {
        for (widget in PROVIDERS) for (room in rooms(widget)) for (content in listOf(content, WidgetContent())) {
            val root = widget.at(room, content) as ViewGroup
            for (view in root.all().filter { it.isSeen() && it !== root }) {
                val name = "${widget.kind.simpleName} $room ${if (view.id > 0) context.resources.getResourceEntryName(view.id) else view.javaClass.simpleName}"
                val seen = Rect(0, 0, view.width, view.height).also { root.offsetDescendantRectToMyCoords(view, it) }
                assertTrue("$name is cut: $seen of ${root.width} x ${root.height}", seen.left >= 0 && seen.top >= 0 && seen.right <= root.width && seen.bottom <= root.height)
                if (view is TextView && view.text.isNotEmpty()) assertTrue("$name has no room for “${view.text}”", view.layout.height <= view.height && view.height <= (view.parent as View).height)
                if (view.hasOnClickListeners()) assertTrue("$name is small: ${view.width / 2} x ${view.height / 2}", view.width >= 96 && view.height >= 96)
            }
        }
    }

    @Test fun `nothing is cut in any size`() = assertFits()
    @Test @Config(fontScale = 1.3f) fun `nor in large text`() = assertFits()
    @Test @Config(fontScale = 2f) fun `nor in the largest`() = assertFits()
    @Test @Config(qualifiers = "+ar-ldrtl") fun `nor from right to left`() = assertFits()

    private fun draw(name: String) {
        val rooms = listOf(Saved to SizeF(350f, 212f), Listening to SizeF(350f, 84f), Continue to SizeF(165f, 165f), Latest to SizeF(165f, 165f), Saved to SizeF(370f, 139f), Saved to SizeF(370f, 340f), Listening to SizeF(293f, 61f), Continue to SizeF(139f, 139f), Latest to SizeF(139f, 139f))
        val sheet = createBitmap(1560, 1560).apply { eraseColor(Color.parseColor("#B9B3C9")) }
        var (x, y, tall) = Triple(20, 20, 0)
        Canvas(sheet).run {
            for ((widget, room) in rooms) {
                val view = widget.at(room)
                if (x + view.width > sheet.width) { x = 20; y += tall + 20; tall = 0 }
                save(); translate(x.toFloat(), y.toFloat())
                // A launcher cuts them to the shape of their background.
                clipPath(Path().apply { addRoundRect(0f, 0f, view.width.toFloat(), view.height.toFloat(), 48f, 48f, Path.Direction.CW) })
                view.draw(this); restore()
                x += view.width + 20; tall = maxOf(tall, view.height)
            }
        }
        sheet.keep(name)
    }
    @Test fun `as they look`() = draw("widgets")
    @Test @Config(qualifiers = "+night") fun `as they look in the dark`() = draw("widgets-dark")
    @Test @Config(fontScale = 2f) fun `as they look in the largest text`() = draw("widgets-large")

    @Test fun `Saved has what is to read, in order, and what was put away isn't there`() {
        assertEquals(6, content.toRead)
        val said = Saved.at(SizeF(370f, 196f)).texts()
        assertTrue("$said", "Every notable app that died this year" in said && "How to make an old laptop feel new again" in said && "Android Authority · 9 min" in said)
        assertFalse("$said", "Put away" in said)
        assertTrue(context.getString(R.string.saved_empty) in Saved.at(SizeF(370f, 196f), WidgetContent()).texts())
    }

    @Test fun `Continue has what was begun, or else what is first`() {
        assertTrue("4 min left" in Continue.at(SizeF(165f, 165f)).texts())
        assertEquals(1L, contentOf(saved, null, null, null, null).next?.id)
        assertNull(contentOf(emptyList(), null, null, null, null).next)
    }

    @Test fun `listening goes on where it stopped, and skips what has no words yet`() {
        assertEquals(3L, contentOf(saved, null, begun, null, saved[2].let { it.copy(article = it.article.copy(heard = 4)) }).heard?.id)
        // Brought back by Android, without its text.
        assertEquals(8L, contentOf(saved, null, begun, null, saved[2].let { it.copy(article = it.article.copy(heard = 4, words = null)) }).heard?.id)
        // Heard to its end.
        assertEquals(8L, contentOf(saved, null, begun, null, saved[2]).heard?.id)
        assertEquals(2L, contentOf(listOf(listed(1, "No words", "CNET", words = null), saved[1]), null, null, null, null).heard?.id)
        val button = Listening.at(SizeF(350f, 84f)).findViewById<View>(R.id.widget_play)
        assertEquals("Listen to ${begun.article.title}", button.contentDescription)
        assertEquals("Pause", Listening.at(SizeF(350f, 84f), content.copy(isPlaying = true)).findViewById<View>(R.id.widget_play).contentDescription)
    }

    @Test fun `all sizes together stay well below what Android allows`() {
        val screen = context.resources.displayMetrics.let { it.widthPixels.toLong() * it.heightPixels * 4 }
        for (widget in PROVIDERS) {
            val used = (RemoteViews::class.java.getMethod("estimateMemoryUsage").invoke(widget.views(context, content, pictures)) as Number).toLong()
            assertTrue("${widget.kind.simpleName}: $used of ${screen * 3 / 2}", used < screen)
        }
    }
}
