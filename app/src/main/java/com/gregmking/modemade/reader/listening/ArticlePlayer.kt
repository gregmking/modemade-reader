@file:OptIn(UnstableApi::class)

package com.gregmking.modemade.reader.listening

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.wav.WavExtractor
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.guava.future

/**
 * Reads an article aloud. Inside, each sentence is a sound of its own in a playlist, which makes going back to one exact
 * and lets a voice that is slow stay just ahead. Outside it is one thing to listen to, and previous and next go by paragraph.
 * The player being Android's usual one, headset buttons, calls and other sound are handled as for music.
 */
class ArticlePlayer private constructor(private val sentences: ExoPlayer, private val scope: CoroutineScope, private val now: Holder, private val load: suspend (MediaItem) -> Recording?) : ForwardingSimpleBasePlayer(sentences) {
    /** Read from the player's loading thread too. */
    private class Holder { @Volatile var recording: Recording? = null }
    /** Another sentence is heard. */
    var onSentence: () -> Unit = {}
    private var loading: ListenableFuture<*>? = null

    init {
        sentences.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = onSentence()
        })
    }

    val recording: Recording? get() = now.recording
    /** The sentence that is heard now. */
    val at: Int get() = sentences.currentMediaItemIndex.coerceIn(0, maxOf(0, (recording?.script?.sentences?.size ?: 1) - 1))

    override fun getState(): State {
        val inner = super.getState()
        val state = inner.buildUpon().setAvailableCommands(COMMANDS).clearPositionDiscontinuity()
        val recording = recording ?: return state.setPlaylist(emptyList()).setCurrentMediaItemIndex(C.INDEX_UNSET).setContentPositionMs(0).setContentBufferedPositionMs { 0 }.setTotalBufferedDurationMs { 0 }
            .setIsLoading(false).setPlaybackState(if (inner.playbackState == Player.STATE_IDLE) Player.STATE_IDLE else Player.STATE_ENDED).build()
        val item = MediaItemData.Builder(recording).setMediaItem(recording.item).setDurationUs(recording.script.totalMs * 1000).setIsSeekable(true).build()
        return state.setPlaylist(listOf(item)).setCurrentMediaItemIndex(0).setContentPositionMs(::position).setContentBufferedPositionMs(::position).setTotalBufferedDurationMs { 0 }.build()
    }

    /** How far into the estimated time. */
    private fun position(): Long {
        val sentence = recording?.script?.sentences?.getOrNull(at) ?: return 0
        val length = sentences.duration
        val part = if (length == C.TIME_UNSET || length <= 0) 0f else (sentences.currentPosition.toFloat() / length).coerceIn(0f, 1f)
        return sentence.startMs + (sentence.lengthMs * part).toLong()
    }

    override fun handleSetMediaItems(mediaItems: List<MediaItem>, startIndex: Int, startPositionMs: Long): ListenableFuture<*> {
        clear()
        val item = mediaItems.firstOrNull() ?: return Futures.immediateVoidFuture()
        return scope.future {
            val loaded = load(item) ?: return@future
            now.recording = loaded
            sentences.setMediaItems(loaded.parts, loaded.startAt, 0)
        }.also { loading = it }
    }

    override fun handleRemoveMediaItems(fromIndex: Int, toIndex: Int): ListenableFuture<*> {
        clear()
        return Futures.immediateVoidFuture()
    }

    private fun clear() {
        loading?.cancel(false)
        sentences.clearMediaItems()
        now.recording?.close()
        now.recording = null
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        val script = recording?.script ?: return Futures.immediateVoidFuture()
        when (seekCommand) {
            Player.COMMAND_SEEK_TO_NEXT -> script.nextParagraph(at)
            Player.COMMAND_SEEK_TO_PREVIOUS -> script.previousParagraph(at)
            else -> if (positionMs == C.TIME_UNSET) 0 else script.at(positionMs)
        }?.let { sentences.seekTo(it, 0) }
        return Futures.immediateVoidFuture()
    }

    override fun handleRelease(): ListenableFuture<*> {
        clear()
        return super.handleRelease()
    }

    /** For the phone's controls, once it is there. */
    fun setPicture(id: String, picture: ByteArray) {
        val item = recording?.item?.takeIf { it.mediaId == id } ?: return
        recording?.item = item.buildUpon().setMediaMetadata(item.mediaMetadata.buildUpon().setArtworkData(picture, MediaMetadata.PICTURE_TYPE_FRONT_COVER).build()).build()
        invalidateState()
    }

    companion object {
        private val COMMANDS = Player.Commands.Builder().addAll(
            Player.COMMAND_PLAY_PAUSE, Player.COMMAND_PREPARE, Player.COMMAND_STOP, Player.COMMAND_RELEASE, Player.COMMAND_SET_SPEED_AND_PITCH,
            Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM, Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SET_MEDIA_ITEM, Player.COMMAND_CHANGE_MEDIA_ITEMS, Player.COMMAND_GET_CURRENT_MEDIA_ITEM, Player.COMMAND_GET_TIMELINE, Player.COMMAND_GET_METADATA, Player.COMMAND_GET_AUDIO_ATTRIBUTES,
        ).build()

        /** [load] gets the article of an item, or null if there is nothing to read. */
        fun create(context: Context, scope: CoroutineScope, load: suspend (MediaItem) -> Recording?): ArticlePlayer {
            val now = Holder()
            val player = ExoPlayer.Builder(context, ProgressiveMediaSource.Factory({ SentenceSource { now.recording } }, ExtractorsFactory { arrayOf(WavExtractor()) }))
                // A few sentences ahead are enough, and someone may stop.
                .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(15_000, 20_000, 500, 500).build())
                .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true)
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_LOCAL)
                .build()
            return ArticlePlayer(player, scope, now, load)
        }
    }
}
