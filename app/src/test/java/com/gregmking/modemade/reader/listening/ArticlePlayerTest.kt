package com.gregmking.modemade.reader.listening

import android.app.Application
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** What the phone and the screens see of the player. Its sound is checked on a real Android, in the other tests. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ArticlePlayerTest {
    private val context = RuntimeEnvironment.getApplication() as Application
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val script = scriptOf("A title", listOf("One is here. Two is here.", "Three is here. Four is here.", "Five is here.").map { ArticleBlock.Paragraph(listOf(ArticleSpan(it))) }, Locale.US)
    private val voices = mutableListOf<FakeVoice>()
    private var isBroken = false
    private val player = ArticlePlayer.create(context, scope) { item ->
        if (item.mediaId == "0") null
        else Recording(item, script, 0, FakeVoice(isBroken = isBroken).also { voices += it }, File(context.cacheDir, "listening/${item.mediaId}-${voices.size}"))
    }

    @After fun stop() { player.release(); scope.cancel(); idle() }
    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun waitFor(what: String, isSo: () -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        while (!isSo()) { check(System.currentTimeMillis() < end) { "Never: $what" }; idle(); Thread.sleep(5) }
    }
    private fun open(id: String = "1") { player.setMediaItem(MediaItem.Builder().setMediaId(id).build()); player.prepare(); idle() }

    @Test fun anArticleIsOneThingToListenTo() {
        open()
        assertEquals(1, player.mediaItemCount)
        assertEquals("1", player.currentMediaItem?.mediaId)
        assertEquals(script.totalMs, player.duration)
        waitFor("the voice is asked") { voices.single().said.isNotEmpty() }
        assertEquals("A title", voices.single().said.first())
    }
    @Test fun previousAndNextGoByParagraph() {
        open()
        player.seekToNext(); idle()
        assertEquals("One is here.", script.sentences[player.at].text)
        player.seekToNext(); idle()
        assertEquals("Three is here.", script.sentences[player.at].text)
        assertEquals(script.sentences[3].startMs, player.currentPosition)
        player.seekToPrevious(); idle()
        assertEquals("One is here.", script.sentences[player.at].text)
        player.seekTo(script.sentences[4].startMs + 10); idle()
        assertEquals("Four is here.", script.sentences[player.at].text)
    }
    @Test fun anotherArticleEndsTheFirst() {
        open(); open("2")
        assertTrue(voices[0].isClosed)
        assertFalse(voices[1].isClosed)
        assertEquals("2", player.currentMediaItem?.mediaId)
        player.clearMediaItems(); idle()
        assertTrue(voices[1].isClosed)
        assertEquals(0, player.mediaItemCount)
        waitFor("nothing is left behind") { File(context.cacheDir, "listening").list().isNullOrEmpty() }
    }
    @Test fun aSentenceThatIsReadyTooLateIsNotKept() {
        val folder = File(context.cacheDir, "listening/late")
        lateinit var recording: Recording
        val slow = object : Voice {
            override fun write(text: String, into: File) { recording.close(); folder.mkdirs(); into.writeText("late") }
            override fun close() = Unit
        }
        recording = Recording(MediaItem.EMPTY, script, 0, slow, folder)
        recording.file(recording.parts[0].localConfiguration!!.uri)
        assertFalse(folder.exists())
    }
    @Test fun nothingToReadIsNoItem() { open("0"); assertEquals(0, player.mediaItemCount) }
    @Test fun aVoiceThatDoesNotWorkIsAnError() {
        isBroken = true
        open()
        waitFor("error") { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(200)); player.playerError != null }
        assertEquals(Player.STATE_IDLE, player.playbackState)
    }
}
