package com.gregmking.modemade.reader.ui

import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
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
import com.gregmking.modemade.design.api.ReadingFont
import com.gregmking.modemade.design.api.ReadingLook
import com.gregmking.modemade.design.api.ReadingPage
import com.gregmking.modemade.design.api.ThemeMode
import com.gregmking.modemade.reader.PlatformHaptics
import com.gregmking.modemade.reader.R
import com.gregmking.modemade.reader.ReaderViewModel
import com.gregmking.modemade.reader.SelectedSkin
import com.gregmking.modemade.reader.data.FakeExtractor
import com.gregmking.modemade.reader.data.Notifier
import com.gregmking.modemade.reader.data.ReaderRepository
import com.gregmking.modemade.reader.data.article.ArticleJson
import com.gregmking.modemade.reader.data.article.ArticleLoader
import com.gregmking.modemade.reader.data.article.Block
import com.gregmking.modemade.reader.data.article.Lead
import com.gregmking.modemade.reader.data.article.Page
import com.gregmking.modemade.reader.data.article.PictureStore
import com.gregmking.modemade.reader.data.article.Span
import com.gregmking.modemade.reader.data.article.Text
import com.gregmking.modemade.reader.data.backup.Backup
import com.gregmking.modemade.reader.data.backup.LibrarySnapshot
import com.gregmking.modemade.reader.data.db.Article
import com.gregmking.modemade.reader.data.db.ArticleText
import com.gregmking.modemade.reader.data.db.ListedArticle
import com.gregmking.modemade.reader.data.db.ReaderDatabase
import com.gregmking.modemade.reader.data.db.Site
import com.gregmking.modemade.reader.data.feed.SiteFinder
import com.gregmking.modemade.reader.keep
import com.gregmking.modemade.reader.listening.Heard
import com.gregmking.modemade.reader.listening.Listening
import com.gregmking.modemade.reader.listening.scriptOf
import com.gregmking.modemade.reader.settings.Choices
import com.gregmking.modemade.reader.settings.memorySettings
import com.gregmking.modemade.reader.skinName
import java.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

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
    /** The addresses in these articles are made up. */
    private val offline = OkHttpClient.Builder().addInterceptor { throw java.io.IOException("Offline") }.build()
    private val listening = FakeListening()
    private lateinit var model: ReaderViewModel
    private var theme by mutableStateOf(ThemeMode.Light)
    private var choices by mutableStateOf(Choices())
    private var isNew by mutableStateOf(false)
    private var look by mutableStateOf(ReadingLook())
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
        val repository = ReaderRepository(dao, SiteFinder(OkHttpClient()), memorySettings(), Clock.systemUTC())
        val backup = Backup(dao, memorySettings(), Clock.systemUTC())
        model = ReaderViewModel(repository, ArticleLoader(dao, offline, extractor, PictureStore(rule.activity)), { }, listening, Notifier(rule.activity, repository), backup, LibrarySnapshot(rule.activity, scope, backup), Clock.systemUTC(), rule.activity, scope)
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
        ModemadeTheme(SelectedSkin, theme) { PlatformHaptics { FoldAwareWindow { ReaderScreen(model, theme, { theme = it }, look, { look = it }, choices, { choices = it }, isNew, { isNew = false }, rememberNavigation(tab)) } } }
    }
    private fun text(id: Int) = rule.activity.getString(id)
    private fun waitFor(words: String) = rule.waitUntil(10_000) { rule.onAllNodesWithText(words, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun button(id: Int) = rule.onAllNodes((hasText(text(id)) or hasContentDescription(text(id))) and hasClickAction()).onFirst()
    private fun draw(name: String) {
        rule.waitForIdle()
        // A panel, a dialog and the search each have a window of their own.
        val windows = rule.onAllNodes(isDialog())
        (if (windows.fetchSemanticsNodes().isEmpty()) rule.onAllNodes(isRoot()).onFirst() else windows.onLast()).captureToImage().asAndroidBitmap().keep(name)
        assertUsable(name)
    }

    /** All that can be pressed has a name to read out, and room for a finger. What the edge of a list cuts is left out. */
    private fun assertUsable(screen: String) {
        val least = 48 * rule.activity.resources.displayMetrics.density - 1
        for (node in rule.onAllNodes(hasClickAction()).fetchSemanticsNodes()) {
            // A link within a text is read, and offered, as part of it.
            if (node.config.any { it.key.name == "LinkTestMarker" }) continue
            val said = node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + listOfNotNull(node.config.getOrNull(SemanticsProperties.EditableText)?.text, node.config.getOrNull(SemanticsActions.OnClick)?.label)
            assertTrue("$screen: something at ${node.boundsInRoot} has no name", said.any { it.isNotBlank() })
            val seen = node.boundsInRoot
            if (seen.width < node.size.width - 1 || seen.height < node.size.height - 1) continue
            val touch = node.touchBoundsInRoot
            assertTrue("$screen: $said is small: $touch", touch.width >= least && touch.height >= least)
        }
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

    private fun words(vararg of: String) = Block.Paragraph(of.map { Span(it) })
    private val quadrantids = Text(listOf(
        Block.Paragraph(listOf(Span("The Quadrantids are the first big meteor shower of the year, and "), Span("one of the shortest", link = "https://a.example/short"), Span(". The best night is usually January 3."))),
        words("This year, the best night runs from January 3 into the early morning of January 4. Go out after midnight and stay until dawn."),
        words("The peak lasts only about six hours. The night before or after shows far fewer."),
        Block.Heading("Where to look"),
        Block.Paragraph(listOf(Span("Face northeast, near the handle of the "), Span("Big Dipper", strong = true), Span(". A wide, dark view matters more than anything you could bring."))),
        Block.Picture("https://a.example/dome.jpg", 1200, 700, "A dome under the stars", "Clear skies help more than a telescope."),
        Block.Quote(listOf(Span("Give your eyes twenty minutes. The sky fills in slowly, and then all at once."))),
        Block.Heading("What to bring"),
        Block.Points(listOf(listOf(Span("Warm layers, and one more than you think")), listOf(Span("A chair that leans back")), listOf(Span("A red light, so your eyes stay used to the dark")))),
        words("The Moon is a thin crescent that night and sets early, so the sky stays dark until dawn. In a town, look for a park or a roof without lamps, and keep the nearest light behind you."),
        words("If clouds cover your sky, try the next morning. There will be fewer meteors, but the bright ones are worth getting up for."),
        words("After that, the next large shower is the Lyrids in April, with the Eta Aquariids following in early May."),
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

    private fun openQuadrantids() {
        fillSaved(); show(Tab.Saved)
        waitFor("TechCrunch")
        // In large text it is further down.
        scrollTo("Quadrantids")
        rule.onNodeWithText("Quadrantids", substring = true).performClick()
        waitFor("first big meteor shower")
    }
    private fun scrollTo(words: String) = rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText(words, substring = true))

    @Test fun `a saved article opens with all its parts`() {
        openQuadrantids()
        both("article")
        scrollTo(text(R.string.watch_video))
        draw("article-middle")
        scrollTo(text(R.string.next_saved))
        both("article-end")
        assertEquals(0, extractor.asked)
        rule.onNodeWithText("Every notable app", substring = true).assertExists()
    }

    @Test fun `the place is kept, and Saved continues from there`() {
        openQuadrantids()
        scrollTo("If clouds cover")
        rule.onNodeWithContentDescription(text(R.string.reading_progress)).assertExists()
        rule.onNodeWithContentDescription(text(R.string.back)).performClick()
        waitFor("min left")
        both("saved-continue")
        rule.onNodeWithText("Quadrantids", substring = true).performClick()
        waitFor("If clouds cover")
        rule.onNodeWithText("first big meteor shower", substring = true).assertDoesNotExist()
    }

    @Test fun `the toolbar makes room while reading on`() {
        openQuadrantids()
        rule.onNodeWithContentDescription(text(R.string.share)).assertExists()
        rule.onNode(hasScrollToNodeAction()).performTouchInput { swipeUp(endY = centerY) }
        rule.waitForIdle()
        rule.onNodeWithContentDescription(text(R.string.share)).assertDoesNotExist()
        rule.onNode(hasScrollToNodeAction()).performTouchInput { swipeDown(startY = centerY, endY = centerY + 200) }
        rule.waitForIdle()
        rule.onNodeWithContentDescription(text(R.string.share)).assertExists()
    }

    @Test fun `the first page leads to the search, and can be skipped`() {
        isNew = true
        show()
        waitFor(text(R.string.welcome_detail))
        both("welcome")
        rule.onNodeWithText(text(R.string.skip)).performClick()
        rule.waitForIdle()
        assertEquals(false, isNew)
        // Once the library has been read.
        waitFor(text(R.string.sites_empty))
        rule.onNodeWithText(text(R.string.sites_empty)).assertIsDisplayed()
        isNew = true
        rule.onNodeWithText(text(R.string.welcome_add)).performClick()
        waitFor(text(R.string.import_list))
        assertEquals(false, isNew)
    }

    @Test
    @Config(sdk = [36], qualifiers = "w640dp-h360dp-land-420dpi", fontScale = 2f)
    fun `all of the first page can be reached on a small screen with large text`() {
        isNew = true
        show()
        rule.onNodeWithText(text(R.string.skip)).performScrollTo().assertIsDisplayed()
        draw("welcome-small")
    }

    @Test
    @Config(sdk = [36], qualifiers = "w1280dp-h800dp-land-240dpi")
    fun `on a wide screen the first picture leaves room for what is below it`() {
        fill(); show()
        waitFor("The small phone")
        rule.onNodeWithText("The small phone", substring = true).assertIsDisplayed()
        draw("wide-new")
    }

    @Test
    @Config(sdk = [36], qualifiers = "w1280dp-h800dp-land-240dpi")
    fun `on a wide screen an article stands beside its list`() {
        fillSaved()
        show(Tab.Saved)
        waitFor("Quadrantids")
        draw("wide-list")
        rule.onAllNodesWithText("Quadrantids", substring = true).onFirst().performClick()
        waitFor("first big meteor shower")
        both("wide")
        // Another one from the list takes its place, and Back leads to the list alone.
        rule.onAllNodesWithText("Every notable app", substring = true).onFirst().performClick()
        rule.waitForIdle()
        draw("wide-other")
        rule.onNodeWithContentDescription(text(R.string.fill_screen)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.to_read)).assertDoesNotExist()
        draw("wide-full")
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.onNodeWithText(text(R.string.to_read)).assertIsDisplayed()
        rule.onNodeWithContentDescription(text(R.string.fill_screen)).assertIsDisplayed()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        rule.onNodeWithContentDescription(text(R.string.fill_screen)).assertDoesNotExist()
        rule.onNodeWithText(text(R.string.to_read)).assertIsDisplayed()
    }

    private fun openSettings() {
        show()
        rule.waitForIdle()
        if (skinName == "oneui") { rule.onNodeWithContentDescription(text(R.string.more_options)).performClick(); rule.onNodeWithText(text(R.string.settings)).performClick() }
        else rule.onNodeWithContentDescription(text(R.string.settings)).performClick()
        waitFor(text(R.string.check_sites))
    }

    @Test fun `what is chosen in Settings is kept`() {
        fill()
        openSettings()
        both("settings-filled")
        rule.onNodeWithText(text(R.string.check_sites)).performClick()
        waitFor(text(R.string.check_on_open))
        both("settings-check")
        rule.onNodeWithText(text(R.string.every_day)).performClick()
        rule.onNodeWithText(text(R.string.wifi_only)).performClick()
        rule.onNodeWithText(text(R.string.keep_read)).performScrollTo().performClick()
        rule.onNodeWithText(text(R.string.always)).performClick()
        rule.waitForIdle()
        assertEquals(Choices(24, false, 0), choices)
        rule.onNodeWithText(text(R.string.backup)).performScrollTo()
        draw("settings-end")
        rule.onNodeWithText(text(R.string.backup)).performClick()
        waitFor(text(R.string.back_up_detail))
        both("settings-backup")
    }

    @Test fun `text settings apply at once`() {
        openQuadrantids()
        rule.onNodeWithContentDescription(text(R.string.text_settings)).performClick()
        waitFor(text(R.string.page_color))
        draw("text-settings")
        rule.onNodeWithText(text(R.string.text_serif)).performClick()
        rule.onNodeWithText(text(R.string.page_sepia)).performClick()
        rule.waitForIdle()
        assertEquals(ReadingLook(font = ReadingFont.Serif, page = ReadingPage.Sepia), look)
    }

    @Test fun `an article keeps the look someone chose`() {
        look = ReadingLook(ReadingFont.Serif, 4, page = ReadingPage.Sepia)
        openQuadrantids()
        draw("article-sepia")
    }

    @Test fun `everything can be read in the largest text`() {
        RuntimeEnvironment.setFontScale(2f)
        openQuadrantids()
        draw("article-large")
        scrollTo(text(R.string.next_saved))
        draw("article-end-large")
        rule.onNodeWithContentDescription(text(R.string.back)).performClick()
        waitFor(text(R.string.tab_saved))
        draw("saved-large")
    }

    @Test fun `the lists and a site can be read in the largest text`() {
        RuntimeEnvironment.setFontScale(2f)
        fill(); show()
        waitFor("The small phone")
        draw("new-large")
        button(R.string.tab_sites).performClick()
        waitFor("9to5Google")
        draw("sites-large")
        rule.onNodeWithText("9to5Google").performClick()
        waitFor(text(R.string.notify))
        draw("site-large")
    }

    @Test fun `settings can be read in the largest text`() {
        RuntimeEnvironment.setFontScale(2f)
        fill(); openSettings()
        draw("settings-large")
    }

    @Test fun `text settings can be used in the largest text`() {
        RuntimeEnvironment.setFontScale(2f)
        openQuadrantids()
        rule.onNodeWithContentDescription(text(R.string.text_settings)).performClick()
        waitFor(text(R.string.text_serif))
        draw("text-settings-large")
    }

    @Test fun `with a screen reader the toolbar stays`() {
        shadowOf(rule.activity.getSystemService(android.view.accessibility.AccessibilityManager::class.java)).setTouchExplorationEnabled(true)
        openQuadrantids()
        rule.onNode(hasScrollToNodeAction()).performTouchInput { swipeUp(endY = centerY) }
        rule.waitForIdle()
        rule.onNodeWithContentDescription(text(R.string.share)).assertExists()
    }

    @Test fun `listening marks the sentence and has its own controls`() {
        openQuadrantids()
        button(R.string.listen).performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription(text(R.string.speed)).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription(text(R.string.share)).assertDoesNotExist()
        listening.sentence(5)
        rule.waitForIdle()
        both("listening")
        button(R.string.pause).performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription(text(R.string.play)).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription(text(R.string.speed)).performClick()
        waitFor("1.5×")
        draw("listening-speed")
        rule.onNodeWithText("1.5×").performClick()
        rule.runOnIdle { assertEquals(1.5f, listening.now.value?.speed) }
    }

    @Test fun `the page follows the voice until someone looks elsewhere`() {
        openQuadrantids()
        button(R.string.listen).performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription(text(R.string.speed)).fetchSemanticsNodes().isNotEmpty() }
        for (at in 1..12) { listening.sentence(at); rule.waitForIdle() }
        draw("listening-further")
        rule.onNodeWithText(listening.block(12), substring = true).assertIsDisplayed()
        rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText(text(R.string.next_saved)))
        listening.sentence(13)
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.next_saved)).assertIsDisplayed()
    }

    @Test fun `a small player stays over the tabs`() {
        fillSaved(); show(Tab.Saved)
        waitFor("WIRED")
        listening.now.value = heard(6)
        waitFor("min left")
        both("listening-small")
        rule.onAllNodesWithContentDescription(text(R.string.stop_listening)).onFirst().performClick()
        rule.runOnIdle { assertEquals(null, listening.now.value) }
    }

    @Test fun `search finds what is saved, on sites and in the text`() {
        fillSaved()
        runBlocking {
            val laptop = dao.saved().first().first { "laptop" in it.article.title }.article
            dao.storeText(ArticleText(laptop.id, "{}", "It takes an evening. Turn off what starts by itself on the best night of the week, then restart twice.")) { it }
        }
        show(Tab.Saved)
        waitFor("WIRED")
        button(R.string.search_hint).performClick()
        rule.onNode(hasSetTextAction()).performTextInput("night")
        waitFor(text(R.string.in_text))
        both("search")
        rule.onAllNodesWithText("laptop", substring = true).onLast().performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription(text(R.string.back)).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun `a site can be asked to notify`() {
        fill(); show(Tab.Sites)
        waitFor("9to5Google")
        rule.onNodeWithText("9to5Google").performClick()
        waitFor(text(R.string.notify))
        both("site-notify-off")
        rule.onNodeWithText(text(R.string.notify)).performClick()
        rule.waitUntil(5_000) { runBlocking { dao.allSites().any { it.isNotifying } } }
        draw("site-notify")
    }

    private fun heard(at: Int, isPlaying: Boolean = true): Heard = runBlocking {
        val article = dao.saved().first().first { "Quadrantids" in it.article.title }.article
        val blocks = ArticleJson.decodeFromString(Text.serializer(), dao.text(article.id).first()!!).blocks.map { it.drawnToRead() }
        Heard(article, scriptOf(article.title, blocks, java.util.Locale.US), at, isPlaying)
    }

    /** Does at once what the service does. */
    private inner class FakeListening : Listening {
        override val now = MutableStateFlow<Heard?>(null)
        override val failed = MutableSharedFlow<Unit>()
        override fun start(id: Long, shown: IntRange) { now.value = heard(0) }
        override fun toggle() { now.value = now.value?.let { it.copy(isPlaying = !it.isPlaying) } }
        override fun previous() = Unit
        override fun next() = Unit
        override fun setSpeed(speed: Float) { now.value = now.value?.copy(speed = speed) }
        override fun stop() { now.value = null }
        fun sentence(at: Int) { now.value = now.value?.copy(at = at) }
        fun block(at: Int) = now.value!!.script.sentences[at].text
    }

    @Test fun `archiving at the end goes back, and can be undone`() {
        openQuadrantids()
        scrollTo(text(R.string.next_saved))
        rule.onNodeWithText(text(R.string.archive)).performClick()
        waitFor(text(R.string.archived))
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Quadrantids", substring = true).fetchSemanticsNodes().isEmpty() }
        rule.onNodeWithText(text(R.string.undo)).performClick()
        waitFor("Quadrantids")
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
