package com.gregmking.modemade.reader.listening

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gregmking.modemade.design.api.ArticleBlock
import com.gregmking.modemade.design.api.ArticleSpan
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** An article from its first sentence to its last on a real Android, with sound from a voice that is made up. */
@RunWith(AndroidJUnit4::class)
class PlaybackTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val voice = FakeVoice(ms = 300)
    private val script = scriptOf("A title", listOf("One is here. Two is here.", "Three is here. Four is here.").map { ArticleBlock.Paragraph(listOf(ArticleSpan(it))) }, Locale.US)
    private val folder = File(context.cacheDir, "listening-test")
    private val heard = mutableListOf<Int>()
    private lateinit var player: ArticlePlayer

    private fun <T> onMain(what: () -> T): T { var got: Result<T>? = null; instrumentation.runOnMainSync { got = runCatching(what) }; return got!!.getOrThrow() }
    private fun waitFor(what: String, isSo: () -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (!onMain(isSo)) { check(System.currentTimeMillis() < end) { "Never: $what, at ${onMain { "${player.at}, state ${player.playbackState}, ${player.playerError}" }}" }; Thread.sleep(20) }
    }

    @After fun stop() { onMain { player.release() }; scope.cancel() }

    @Test fun anArticleIsReadToItsEnd() {
        onMain {
            player = ArticlePlayer.create(context, scope) { Recording(it, script, 0, voice, folder) }
            player.onSentence = { if (player.recording != null) heard += player.at }
            player.setMediaItem(MediaItem.Builder().setMediaId("1").build())
            player.prepare()
            player.play()
        }
        waitFor("playing") { player.isPlaying }
        waitFor("the second sentence") { player.at >= 1 }
        onMain { player.setPlaybackSpeed(2f); assertTrue(player.currentPosition >= script.sentences[1].startMs) }
        waitFor("the end") { player.playbackState == Player.STATE_ENDED }
        onMain {
            assertNull(player.playerError)
            assertEquals(script.sentences.indices.toList(), heard.distinct())
            assertEquals(script.sentences.map { it.text }, voice.said.distinct())
            player.clearMediaItems()
        }
        assertTrue(voice.isClosed)
        assertEquals(false, folder.exists())
    }
}
