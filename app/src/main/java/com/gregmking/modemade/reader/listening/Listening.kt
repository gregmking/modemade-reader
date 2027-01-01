package com.gregmking.modemade.reader.listening

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.gregmking.modemade.reader.data.db.Article
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.ExecutionException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** The article that is being read aloud, and how far it is: [at] is a sentence of its [script]. */
data class Heard(val article: Article, val script: Script, val at: Int, val isPlaying: Boolean, val speed: Float = 1f) {
    val sentence: Sentence get() = script.sentences[at.coerceIn(script.sentences.indices)]
    val progress: Float get() = if (script.totalMs == 0L) 0f else sentence.startMs.toFloat() / script.totalMs
    /** In minutes, as it is said. */
    val minutesLeft: Int get() = (real(script.totalMs - sentence.startMs) / 60_000f).roundToInt().coerceAtLeast(1)
    /** How long that takes at this speed. */
    fun real(ms: Long): Long = (ms / speed).toLong()
}

/** Written by the service and read by the screens, which are in the same app. */
@Singleton
class ListeningState @Inject constructor() {
    val now = MutableStateFlow<Heard?>(null)
    val failed = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
}

/** What the screens know of listening, and can do. */
interface Listening {
    /** Null while there is nothing to listen to. */
    val now: StateFlow<Heard?>
    /** The phone's voice didn't work. */
    val failed: SharedFlow<Unit>
    /** Reads an article aloud from the blocks [shown] on the screen, where -1 is its title. */
    fun start(id: Long, shown: IntRange)
    fun toggle()
    /** These two go by paragraph. */
    fun previous()
    fun next()
    fun setSpeed(speed: Float)
    fun stop()
    /** The screens are there, or not. */
    fun arrived() = Unit
    fun left() = Unit

    companion object {
        val SPEEDS = listOf(0.8f, 1f, 1.2f, 1.5f, 2f)
    }
}

/** Talks to [ListeningService] as any other app that controls sound would. */
@Singleton
class ListeningControl @Inject constructor(@ApplicationContext private val context: Context, private val state: ListeningState) : Listening {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controller: MediaController? = null
    private var last: Job? = null
    private var isShown = false
    override val now: StateFlow<Heard?> get() = state.now
    override val failed: SharedFlow<Unit> get() = state.failed

    /** In the order they were asked for, also while it still connects. */
    private fun ask(what: MediaController.() -> Unit) {
        val before = last
        last = scope.launch {
            before?.join()
            val connected = controller?.takeIf { it.isConnected } ?: try {
                MediaController.Builder(context, SessionToken(context, ComponentName(context, ListeningService::class.java))).buildAsync().await().also { controller = it }
            } catch (_: ExecutionException) { null } catch (_: SecurityException) { null }
            if (connected == null) state.failed.tryEmit(Unit) else connected.what()
        }
    }

    override fun start(id: Long, shown: IntRange) = ask {
        setMediaItem(MediaItem.Builder().setMediaId("$id").setRequestMetadata(MediaItem.RequestMetadata.Builder().setExtras(Bundle().apply { putInt(FIRST, shown.first); putInt(LAST, shown.last) }).build()).build())
        prepare()
        play()
    }

    override fun toggle() = ask { if (now.value?.isPlaying == true) pause() else { prepare(); play() } }
    override fun previous() = ask { seekToPrevious() }
    override fun next() = ask { seekToNext() }
    override fun setSpeed(speed: Float) = ask { setPlaybackSpeed(speed) }
    override fun stop() = ask { pause(); clearMediaItems() }

    /** From a widget: pauses, goes on, or reads the article [id] from where it was left. Returns once that has happened. */
    suspend fun press(id: Long) {
        val isGoing = now.value?.takeIf { it.article.id == id }?.isPlaying == true
        if (now.value?.article?.id == id) toggle() else start(id, Sentence.TITLE..Int.MAX_VALUE)
        last?.join()
        // The service stays only once it plays, if nothing else holds it.
        if (!isGoing) withTimeoutOrNull(START_MS) { now.first { it?.article?.id == id && it.isPlaying }; delay(SETTLE_MS) }
        if (!isShown) release()
    }

    override fun arrived() { isShown = true; if (now.value != null) ask { } }
    override fun left() { isShown = false; release() }

    private fun release() {
        val before = last
        last = scope.launch { before?.join(); controller?.release(); controller = null }
    }

    internal companion object {
        const val FIRST = "first"
        const val LAST = "last"
        private const val START_MS = 7_000L
        private const val SETTLE_MS = 500L
    }
}
