@file:OptIn(UnstableApi::class)

package com.gregmking.modemade.reader.listening

import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.gregmking.modemade.common.languageOf
import com.gregmking.modemade.design.api.words
import com.gregmking.modemade.reader.MainActivity
import com.gregmking.modemade.reader.R
import com.gregmking.modemade.reader.data.ReaderRepository
import com.gregmking.modemade.reader.data.db.Article
import com.gregmking.modemade.reader.di.ApplicationScope
import com.gregmking.modemade.reader.settings.ReaderSettings
import com.gregmking.modemade.reader.ui.drawnToRead
import dagger.hilt.android.AndroidEntryPoint
import java.io.ByteArrayOutputStream
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Goes on reading aloud when Reader is closed or the screen is off, and gives the phone its controls. */
@AndroidEntryPoint
class ListeningService : MediaSessionService() {
    @Inject lateinit var repository: ReaderRepository
    @Inject lateinit var settings: ReaderSettings
    @Inject lateinit var state: ListeningState
    @Inject lateinit var voices: Voices
    @Inject @ApplicationScope lateinit var appScope: CoroutineScope
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var player: ArticlePlayer
    private var session: MediaSession? = null
    private var article: Article? = null
    private var kept: Pair<Long, Int>? = null
    private var pictureJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        cacheDir.resolve(FOLDER).let { old -> appScope.launch(Dispatchers.IO) { old.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - OLD_MS }?.forEach { it.deleteRecursively() } } }
        setMediaNotificationProvider(DefaultMediaNotificationProvider.Builder(this).build().apply { setSmallIcon(R.drawable.ic_notification) })
        player = ArticlePlayer.create(this, scope, ::load)
        player.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) = tell()
            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) { if (player.recording != null) appScope.launch { settings.setSpeed(playbackParameters.speed) } }
            override fun onPlayerError(error: PlaybackException) { state.failed.tryEmit(Unit) }
        })
        // Within an article nothing outside changes from one sentence to the next.
        player.onSentence = ::tell
        session = MediaSession.Builder(this, player).setCallback(OnlyReader()).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    private suspend fun load(item: MediaItem): Recording? {
        val id = item.mediaId.toLongOrNull() ?: return null
        val article = repository.articleNow(id) ?: return null
        val text = repository.text(id).first() ?: return null
        val (script, language) = withContext(Dispatchers.Default) {
            val blocks = text.blocks.map { it.drawnToRead() }
            val language = article.language?.let { Locale.forLanguageTag(it.replace('_', '-')) } ?: languageOf((listOf(article.title) + blocks.mapNotNull { it?.words }).joinToString(" ").take(SAMPLE))
            scriptOf(article.title, blocks, language) to language
        }
        if (script.sentences.isEmpty()) return null
        player.setPlaybackSpeed(settings.speed.first())
        this.article = article
        val extras = item.requestMetadata.extras
        val startAt = if (extras == null) article.heard.coerceIn(script.sentences.indices) else script.begin(extras.getInt(ListeningControl.FIRST, Sentence.TITLE)..extras.getInt(ListeningControl.LAST, Int.MAX_VALUE), article.heard)
        session?.setSessionActivity(PendingIntent.getActivity(this, 0, MainActivity.openArticle(this, id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        val shown = MediaItem.Builder().setMediaId(item.mediaId).setMediaMetadata(MediaMetadata.Builder().setTitle(article.title).setArtist(article.siteName).setMediaType(MediaMetadata.MEDIA_TYPE_NEWS).build()).build()
        getPicture(article)
        return Recording(shown, script, startAt, voices.open(language), cacheDir.resolve("$FOLDER/$id-${SystemClock.elapsedRealtimeNanos()}"))
    }

    /** From where the screens have it, so that it isn't asked for twice. */
    private fun getPicture(article: Article) {
        pictureJob?.cancel()
        val url = article.pictureUrl ?: return
        pictureJob = scope.launch {
            val request = ImageRequest.Builder(this@ListeningService).data(url).size(PICTURE_PX).allowHardware(false).build()
            val picture = SingletonImageLoader.get(this@ListeningService).execute(request).image?.toBitmap() ?: return@launch
            val bytes = withContext(Dispatchers.Default) { ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray() }
            player.setPicture("${article.id}", bytes)
        }
    }

    /** To the screens, and to the library, so that it goes on from here another day. */
    private fun tell() {
        val article = article
        val script = player.recording?.script
        if (article == null || script == null) { kept = null; state.now.value = null; return }
        val isOver = player.playbackState == Player.STATE_ENDED
        val at = player.at
        if (isOver) {
            appScope.launch { repository.setHeard(article.id, 0, 1f, null) }
            kept = null
            player.pause()
            player.clearMediaItems()
            return
        }
        val heard = Heard(article, script, at, player.playWhenReady && player.playbackState != Player.STATE_IDLE && player.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE, player.playbackParameters.speed)
        state.now.value = heard
        // The title alone isn't a beginning.
        if (at > 0 && kept != article.id to at) {
            kept = article.id to at
            appScope.launch { repository.setHeard(article.id, at, heard.progress, heard.sentence.block + 1) }
        }
    }

    override fun onDestroy() {
        session?.release()
        session = null
        player.release()
        state.now.value = null
        scope.cancel()
        super.onDestroy()
    }

    /** Anyone may pause and go on, as the phone's own controls do. Only Reader says what is read. */
    private inner class OnlyReader : MediaSession.Callback {
        override fun onAddMediaItems(session: MediaSession, controller: MediaSession.ControllerInfo, items: List<MediaItem>): ListenableFuture<List<MediaItem>> =
            if (controller.packageName == packageName) Futures.immediateFuture(items) else Futures.immediateFailedFuture(SecurityException())
    }

    private companion object {
        const val FOLDER = "listening"
        const val OLD_MS = 24 * 60 * 60_000L
        const val SAMPLE = 500
        const val PICTURE_PX = 512
    }
}

/** Opens the phone's voice for a language. */
fun interface Voices { fun open(language: Locale?): Voice }
