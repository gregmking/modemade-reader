@file:OptIn(UnstableApi::class)

package com.gregmking.modemade.reader.listening

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.locks.ReentrantLock

/** An article that is being read aloud: what the phone shows of it, and its sentences as files that are made when the player needs them. */
class Recording(var item: MediaItem, val script: Script, val startAt: Int, private val voice: Voice, private val folder: File) : AutoCloseable {
    private val one = ReentrantLock()
    private val tries = AtomicInteger()
    /** So that the player never takes a sentence of one article for that of another. */
    private val name = folder.name
    @Volatile private var isClosed = false

    /** What the player plays, one after another. */
    val parts: List<MediaItem> = script.sentences.indices.map { MediaItem.fromUri(Uri.Builder().scheme("sentence").authority(name).appendPath("$it").build()) }

    fun owns(uri: Uri) = uri.authority == name

    @Throws(IOException::class, InterruptedException::class)
    fun file(uri: Uri): File {
        val at = uri.lastPathSegment!!.toInt()
        one.lockInterruptibly()
        try {
            if (isClosed) throw IOException("Closed")
            val file = File(folder, "$at.wav")
            if (file.exists()) return file
            folder.mkdirs()
            // What was heard a while ago is made again if someone goes back to it.
            folder.listFiles()?.forEach { old -> if ((old.nameWithoutExtension.toIntOrNull() ?: 0) < at - KEPT) old.delete() }
            // One that was given up may still be written to.
            val part = File(folder, "$at-${tries.incrementAndGet()}.part")
            voice.write(script.sentences[at].text, part)
            if (!part.renameTo(file)) throw IOException("No space")
            return file
        } finally {
            // Closing may have cleared the folder before this sentence was in it.
            if (isClosed) folder.deleteRecursively()
            one.unlock()
        }
    }

    override fun close() {
        isClosed = true
        voice.close()
        folder.deleteRecursively()
    }

    private companion object { const val KEPT = 20 }
}

/** Gives the player the sentences of the [recording] of now. Opening one waits for the voice. */
class SentenceSource(private val recording: () -> Recording?) : BaseDataSource(false) {
    private var uri: Uri? = null
    private var file: RandomAccessFile? = null
    private var left = 0L

    override fun open(spec: DataSpec): Long {
        uri = spec.uri
        transferInitializing(spec)
        val made = try {
            (recording()?.takeIf { it.owns(spec.uri) } ?: throw IOException("Another article")).file(spec.uri)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            throw InterruptedIOException()
        }
        val opened = RandomAccessFile(made, "r").also { file = it }
        if (spec.position > opened.length()) throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
        opened.seek(spec.position)
        left = if (spec.length == C.LENGTH_UNSET.toLong()) opened.length() - spec.position else spec.length
        transferStarted(spec)
        return left
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (left == 0L) return C.RESULT_END_OF_INPUT
        val count = file!!.read(buffer, offset, minOf(left, length.toLong()).toInt())
        if (count == -1) throw EOFException()
        left -= count
        bytesTransferred(count)
        return count
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        uri = null
        val opened = file ?: return
        file = null
        try { opened.close() } finally { transferEnded() }
    }
}
