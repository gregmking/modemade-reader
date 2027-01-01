package com.gregmking.modemade.reader.listening

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.gregmking.modemade.common.chooseVoice
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicInteger

/** Turns words into sound. Tests have one of their own. */
interface Voice : AutoCloseable {
    /** Writes a WAV file with [text], and waits until it is done. Not for the main thread. */
    @Throws(IOException::class, InterruptedException::class)
    fun write(text: String, into: File)
}

/** The voice that is chosen in Android's settings. It works on the phone and gets the article from Reader and nothing else. */
class PhoneVoice(context: Context, private val language: Locale?) : Voice {
    private val isReady = CompletableFuture<Unit>()
    private val waiting = ConcurrentHashMap<String, CompletableFuture<Unit>>()
    private val count = AtomicInteger()
    private val speech = TextToSpeech(context) { status -> if (status == TextToSpeech.SUCCESS) isReady.complete(Unit) else isReady.completeExceptionally(IOException("No voice")) }
    private val isSetUp by lazy {
        speech.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String) = Unit
            override fun onDone(id: String) { waiting.remove(id)?.complete(Unit) }
            override fun onStop(id: String, isInterrupted: Boolean) = failed(id)
            @Deprecated("Deprecated in Java")
            override fun onError(id: String) = failed(id)
            override fun onError(id: String, code: Int) = failed(id)
            private fun failed(id: String) { waiting.remove(id)?.completeExceptionally(IOException("The voice stopped")) }
        })
        speech.chooseVoice(language)
        true
    }

    override fun write(text: String, into: File) {
        isReady.within(START_S)
        check(isSetUp)
        val id = "${count.incrementAndGet()}"
        val isDone = CompletableFuture<Unit>()
        waiting[id] = isDone
        if (speech.synthesizeToFile(text, Bundle(), into, id) != TextToSpeech.SUCCESS) { waiting.remove(id); throw IOException("The voice refused") }
        isDone.within(SENTENCE_S)
    }

    private fun CompletableFuture<Unit>.within(seconds: Long) {
        try { get(seconds, TimeUnit.SECONDS) } catch (e: ExecutionException) { throw IOException(e.cause) } catch (e: TimeoutException) { throw IOException(e) }
    }

    override fun close() {
        speech.stop()
        speech.shutdown()
        waiting.values.forEach { it.completeExceptionally(IOException("Closed")) }
        isReady.completeExceptionally(IOException("Closed"))
    }

    private companion object {
        const val START_S = 15L
        const val SENTENCE_S = 60L
    }
}
