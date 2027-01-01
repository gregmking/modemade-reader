package com.gregmking.modemade.reader.ui

import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.Looper
import com.gregmking.modemade.reader.data.FakeExtractor
import com.gregmking.modemade.reader.data.article.ArticleJson
import com.gregmking.modemade.reader.data.article.ArticleLoader
import com.gregmking.modemade.reader.data.article.Block
import com.gregmking.modemade.reader.data.article.Lead
import com.gregmking.modemade.reader.data.article.Page
import com.gregmking.modemade.reader.data.article.PictureStore
import com.gregmking.modemade.reader.data.article.Span
import com.gregmking.modemade.reader.data.article.Text
import com.gregmking.modemade.reader.data.db.ArticleText
import com.gregmking.modemade.reader.data.db.ListedArticle
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasScrollAction
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.core.graphics.createBitmap
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.asImage
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.request.SuccessResult
import com.gregmking.modemade.design.api.FoldAwareWindow
import com.gregmking.modemade.design.api.ModemadeTheme
import com.gregmking.modemade.design.api.ThemeMode
import com.gregmking.modemade.reader.PlatformHaptics
import com.gregmking.modemade.reader.R
import com.gregmking.modemade.reader.ReaderViewModel
import com.gregmking.modemade.reader.SelectedSkin
import com.gregmking.modemade.reader.data.ReaderRepository
import com.gregmking.modemade.reader.data.db.Article
import com.gregmking.modemade.reader.data.db.ReaderDatabase
import com.gregmking.modemade.reader.data.db.Site
import com.gregmking.modemade.reader.data.feed.SiteFinder
import com.gregmking.modemade.reader.keep
import com.gregmking.modemade.reader.skinName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.junit.Assert.assertEquals
import java.time.Clock

/** The pages with something in them. The headlines are made up, except for those from the mockups' feeds. */
@OptIn(DelicateCoilApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h914dp-420dpi")
class ReaderScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val server = MockWebServer()
    private val db by lazy { Room.inMemoryDatabaseBuilder(rule.activity, ReaderDatabase::class.java).build() }
    private val dao by lazy { db.dao() }
    private val extractor = FakeExtractor()
    private lateinit var model: ReaderViewModel
    private var theme by mutableStateOf(ThemeMode.Light)
    private val now = System.currentTimeMillis()

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = when (request.url.encodedPath) {
                "/feed" -> MockResponse.Builder().body("<rss><channel><title>Night Sky Almanac</title><link>${server.url("/")}</link>" +
                    "<item><title>When is the best night to see the Quadrantids?</title><link>/1</link></item><item><title>Moonrise and moonset in early January</title><link>/2</link></item></channel></rss>").build()
                else -> MockResponse(404)
            }
        }
        server.start()
        // Pictures are drawn here, so nothing is fetched.
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(rule.activity).components {
            add(Interceptor { chain -> SuccessResult(scene(chain.request.data.toString()).asImage(), chain.request, DataSource.MEMORY) })
        }.build())
        val repository = ReaderRepository(dao, SiteFinder(OkHttpClient()), Clock.systemUTC())
        model = ReaderViewModel(repository, ArticleLoader(dao, OkHttpClient(), extractor, PictureStore(rule.activity)), { }, Clock.systemUTC(), rule.activity, scope)
    }
    @After fun stop() {
        runBlocking { scope.coroutineContext.job.cancelAndJoin() }
        // The screen still reads the database, and needs this thread to stop doing so.
        val reading = model.viewModelScope.coroutineContext.job
        reading.cancel()
        rule.waitUntil(10_000) { shadowOf(Looper.getMainLooper()).idle(); reading.isCompleted }
        server.close(); db.close(); SingletonImageLoader.reset()
    }

    private fun scene(name: String) = createBitmap(480, 300).also {
        val hue = (name.hashCode() and 0xffff) % 360f
        val paint = Paint().apply { shader = LinearGradient(0f, 0f, 480f, 300f, android.graphics.Color.HSVToColor(floatArrayOf(hue, .35f, .9f)), android.graphics.Color.HSVToColor(floatArrayOf(hue, .7f, .35f)), Shader.TileMode.CLAMP) }
        android.graphics.Canvas(it).drawPaint(paint)
    }

    private val hour = 3_600_000L
    private fun fill() = runBlocking {
        val ids = listOf("9to5Google", "9to5Mac", "Android Authority", "CNET", "TechCrunch", "The Verge", "WIRED").associateWith {
            dao.insert(Site(feedUrl = "https://${it.lowercase().replace(" ", "")}.com/feed", title = it, pageUrl = "https://${it.lowercase().replace(" ", "")}.com/", addedAt = now, checkedAt = now, isFailing = it == "CNET"))
        }
        fun article(site: String, title: String, ago: Long, read: Boolean = false) = Article(siteId = ids[site], key = title, url = "https://a.example/$ago", title = title, siteName = site,
            publishedAt = now - ago, seenAt = now, pictureUrl = "https://a.example/$title.jpg".takeIf { ago != 3 * 60_000L }, readAt = if (read) now else null)
        dao.insert(listOf(
            article("The Verge", "The small phone is back, and this time it might stay", 60_000),
            article("9to5Google", "Gmail for Android gets big M3 Expressive settings redesign", 2 * 60_000),
            article("WIRED", "How to make an old laptop feel new again", 3 * 60_000),
            article("TechCrunch", "A quiet year for app stores", 4 * 60_000, read = true),
            article("9to5Google", "Chrome’s colorful Settings redesign is ready to try", 50 * hour),
            article("Android Authority", "These are the e-readers worth buying", 400 * hour),
        ))
    }

    private fun show(tab: Tab = Tab.New) = rule.setContent {
        ModemadeTheme(SelectedSkin, theme) { PlatformHaptics { FoldAwareWindow { ReaderScreen(model, theme, { theme = it }, rememberNavigation(tab)) } } }
    }
    private fun text(id: Int) = rule.activity.getString(id)
    private fun waitFor(words: String) = rule.waitUntil(10_000) { rule.onAllNodesWithText(words, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun button(id: Int) = rule.onAllNodes((hasText(text(id)) or hasContentDescription(text(id))) and hasClickAction()).onFirst()
    private fun draw(name: String) {
        rule.waitForIdle()
        // A panel, a dialog and the search each have a window of their own.
        val windows = rule.onAllNodes(isDialog())
        (if (windows.fetchSemanticsNodes().isEmpty()) rule.onAllNodes(isRoot()).onFirst() else windows.onLast()).captureToImage().asAndroidBitmap().keep(name)
    }
    private fun both(name: String) { draw(name); theme = ThemeMode.Dark; draw("$name-dark"); theme = ThemeMode.Light; rule.waitForIdle() }

    @Test fun `New shows articles by day`() {
        fill(); show()
        waitFor("The small phone")
        rule.onNodeWithText(text(R.string.today)).assertIsDisplayed()
        both("new")
    }

    @Test fun `all can be marked read, and back`() {
        fill(); show()
        waitFor("The small phone")
        button(R.string.mark_all_read).performClick()
        waitFor(text(R.string.all_read))
        rule.waitUntil(5_000) { runCatching { button(R.string.mark_all_read).assertIsNotEnabled() }.isSuccess }
        draw("new-all-read")
        assertEquals(0, runBlocking { dao.unreadIds().size })
        rule.onNodeWithText(text(R.string.undo)).performClick()
        rule.waitUntil(5_000) { runBlocking { dao.unreadIds().size } == 5 }
    }

    @Test fun `tapping an article opens its page and marks it read`() {
        fill(); show()
        waitFor("How to make")
        rule.onNodeWithText("How to make", substring = true).performClick()
        rule.waitUntil(5_000) { runBlocking { dao.unreadIds().size } == 4 }
        rule.onNodeWithContentDescription(text(R.string.back)).performClick()
        // It doesn't leave the list under the finger.
        rule.onNodeWithText("How to make", substring = true).assertIsDisplayed()
    }

    @Test fun `holding an article shows what can be done with it`() {
        fill(); show()
        waitFor("How to make")
        rule.onNodeWithText("How to make", substring = true).performTouchInput { longClick() }
        waitFor(text(R.string.open_site))
        draw("article-panel")
        rule.onNodeWithText(text(R.string.open_site)).performClick()
        waitFor("wired.com")
    }

    @Test fun `Sites lists them with what is new`() {
        fill(); show(Tab.Sites)
        waitFor("Android Authority")
        waitFor("2 new")
        waitFor(text(R.string.site_failing))
        both("sites")
        rule.onNodeWithText("9to5Google").performClick()
        waitFor("9to5google.com")
        waitFor("Gmail for Android")
        both("site")
        button(R.string.following).performClick()
        draw("unfollow")
        button(R.string.unfollow).performClick()
        waitFor(rule.activity.getString(R.string.unfollowed, "9to5Google"))
        rule.waitUntil(5_000) { runBlocking { dao.allSites().size } == 6 }
    }

    @Test fun `typing an address finds the site, and Follow follows it`() {
        show()
        waitFor(text(R.string.sites_empty))
        draw("new-first")
        rule.onNodeWithText(text(R.string.add_site)).performClick()
        rule.waitForIdle()
        rule.onAllNodes(hasSetTextAction()).onLast().performTextInput(server.url("/feed").toString())
        waitFor("Night Sky Almanac")
        draw("add")
        rule.onAllNodesWithText(text(R.string.follow)).onLast().performClick()
        rule.waitUntil(5_000) { runBlocking { dao.allSites().size } == 1 }
        rule.waitUntil(5_000) { rule.onAllNodesWithText(text(R.string.open)).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithText(text(R.string.open)).onLast().performClick()
        waitFor("localhost")
        draw("add-opened")
    }

    @Test fun `an address without a site says so`() {
        show()
        rule.onNodeWithText(text(R.string.sites_empty)).let { waitFor(text(R.string.sites_empty)) }
        rule.onNodeWithText(text(R.string.add_site)).performClick()
        rule.waitForIdle()
        rule.onAllNodes(hasSetTextAction()).onLast().performTextInput(server.url("/nothing").toString())
        waitFor(text(R.string.unreachable))
        draw("add-unreachable")
    }

    private val quadrantids = Text(listOf(
        Block.Paragraph(listOf(Span("The Quadrantids are the first big meteor shower of the year, and "), Span("one of the shortest", link = "https://a.example/short"), Span(". The best night is usually January 3."))),
        Block.Heading("When to look"),
        Block.Paragraph(listOf(Span("Go outside after midnight and give your eyes "), Span("twenty minutes", strong = true), Span(" to get used to the dark."))),
        Block.Picture("https://a.example/dome.jpg", 1200, 700, "A dome under the stars", "Clear skies help more than a telescope."),
        Block.Quote(listOf(Span("You only need a blanket and some patience."))),
        Block.Points(listOf(listOf(Span("Face northeast")), listOf(Span("Keep your phone away")))),
        Block.Video("https://www.youtube.com/watch?v=abcdefghijk"),
    ), Lead("https://a.example/sky.jpg", 1600, 900))

    private fun fillSaved() = runBlocking {
        fill()
        suspend fun saved(title: String, site: String, words: Int, archived: Boolean = false, partial: Boolean = false, text: Text? = null) = dao.insert(Article(siteId = null, key = title, url = "https://a.example/$title", title = title, siteName = site,
            publishedAt = now - 30 * hour, seenAt = now, savedAt = now, archivedAt = if (archived) now else null, words = words, isPartial = partial, author = "Ada Vale", pictureUrl = "https://a.example/$title.jpg"))
            .also { id -> text?.let { dao.insert(ArticleText(id, ArticleJson.encodeToString(Text.serializer(), it))) } }
        saved("When is the best night to see the Quadrantids?", "Night Sky Almanac", 1400, text = quadrantids)
        saved("The government squeezes in one more startup stake", "TechCrunch", 120, partial = true, text = Text(listOf(Block.Paragraph(listOf(Span("As the year draws to a close, the government is lining up one last stake."))))))
        saved("How to make an old laptop feel new again", "WIRED", 1800)
        saved("Every notable app that died this year", "Android Authority", 2100)
        saved("A reading lamp that gets out of the way", "The Verge", 700, archived = true)
    }

    @Test fun `Saved keeps what is to be read apart from the archive`() {
        fillSaved(); show(Tab.Saved)
        waitFor("Quadrantids")
        both("saved")
        rule.onNodeWithText("A reading lamp", substring = true).assertDoesNotExist()
        rule.onAllNodesWithText(text(R.string.archive_tab)).onFirst().performClick()
        waitFor("A reading lamp")
        rule.onNodeWithText("Quadrantids", substring = true).assertDoesNotExist()
        draw("saved-archive")
    }

    @Test fun `removing from Saved can be undone`() {
        fillSaved(); show(Tab.Saved)
        waitFor("Quadrantids")
        rule.onNodeWithText("Quadrantids", substring = true).performTouchInput { longClick() }
        button(R.string.unsave).performClick()
        waitFor(text(R.string.unsaved))
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Quadrantids", substring = true).fetchSemanticsNodes().isEmpty() }
        rule.onNodeWithText(text(R.string.undo)).performClick()
        waitFor("Quadrantids")
    }

    @Test fun `a saved article opens with all its parts`() {
        fillSaved(); show(Tab.Saved)
        waitFor("Quadrantids")
        rule.onNodeWithText("Quadrantids", substring = true).performClick()
        waitFor("first big meteor shower")
        both("article")
        rule.onNode(hasScrollAction()).performScrollToNode(hasText(text(R.string.watch_video)))
        draw("article-end")
        assertEquals(0, extractor.asked)
    }

    @Test fun `one that wasn't saved in full says so, and can be tried again`() {
        fillSaved(); show(Tab.Saved)
        waitFor("The government")
        rule.onNodeWithText("The government", substring = true).performClick()
        waitFor(text(R.string.partial))
        both("article-partial")
        rule.onNodeWithText(text(R.string.open_page)).performClick()
        assertEquals("https://a.example/The%20government%20squeezes%20in%20one%20more%20startup%20stake", shadowOf(rule.activity).nextStartedActivity.dataString!!.replace(" ", "%20"))
        extractor.loaded = Page(blocks = listOf(Block.Paragraph(listOf(Span("All of it is here now.")))), words = 500)
        rule.onNodeWithText(text(R.string.try_again)).performClick()
        waitFor("All of it is here now.")
        rule.onNodeWithText(text(R.string.partial)).assertDoesNotExist()
    }

    @Test fun `the sheet says what was saved`() {
        val listed = ListedArticle(Article(id = 1, siteId = null, key = "a", url = "https://a.example/", title = "How to make an old laptop feel new again", siteName = "WIRED", publishedAt = now, seenAt = now, savedAt = now, pictureUrl = "https://a.example/laptop.jpg"), null)
        var undone = 0
        rule.setContent { ModemadeTheme(SelectedSkin, theme) { PlatformHaptics { SaveSheet(listed, { undone++ }, {}, {}) } } }
        waitFor("old laptop")
        both("save-sheet")
        rule.onNodeWithText(text(R.string.undo)).performClick()
        assertEquals(1, undone)
    }
}
