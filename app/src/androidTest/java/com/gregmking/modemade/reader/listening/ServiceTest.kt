package com.gregmking.modemade.reader.listening

import android.app.Application
import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gregmking.modemade.reader.MainActivity
import com.gregmking.modemade.reader.PartsForTests
import com.gregmking.modemade.reader.data.article.ArticleJson
import com.gregmking.modemade.reader.data.article.Block
import com.gregmking.modemade.reader.data.article.Span
import com.gregmking.modemade.reader.data.article.Text
import com.gregmking.modemade.reader.data.db.Article
import com.gregmking.modemade.reader.data.db.ArticleText
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** From the button to the service and back, in the app as it is. The phone of this test may have no voice, so nothing is heard. */
@RunWith(AndroidJUnit4::class)
class ServiceTest {
    @Test fun anArticleIsOpenedAndStopped() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext.applicationContext as Application
        val parts = EntryPointAccessors.fromApplication(app, PartsForTests::class.java)
        val activity = instrumentation.startActivitySync(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val id = parts.add("a")
        instrumentation.runOnMainSync { parts.listening().start(id, -1..1) }
        val heard = withTimeout(20_000) { parts.listening().now.first { it != null }!! }
        assertEquals(listOf("A title", "One is here.", "Two is here."), heard.script.sentences.map { it.text })
        instrumentation.runOnMainSync { parts.listening().stop() }
        withTimeout(20_000) { parts.listening().now.first { it == null } }
        instrumentation.runOnMainSync { activity.finish() }
    }

    /** With no screen there, as from the home screen. */
    @Test fun aWidgetStartsIt() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
        val parts = EntryPointAccessors.fromApplication(app, PartsForTests::class.java)
        val id = parts.add("b")
        val pressed = launch(Dispatchers.Main) { parts.control().press(id) }
        assertEquals("A title", withTimeout(20_000) { parts.listening().now.first { it?.article?.id == id }!! }.article.title)
        withContext(Dispatchers.Main) { parts.listening().stop() }
        withTimeout(20_000) { parts.listening().now.first { it == null } }
        pressed.join()
    }

    private suspend fun PartsForTests.add(key: String): Long {
        val id = dao().insert(Article(siteId = null, key = key, url = "https://$key.example/", title = "A title", siteName = "A site", publishedAt = 1, seenAt = 1, language = "en-US"))
        dao().insert(ArticleText(id, ArticleJson.encodeToString(Text.serializer(), Text(listOf(Block.Paragraph(listOf(Span("One is here. Two is here."))))))))
        return id
    }
}
