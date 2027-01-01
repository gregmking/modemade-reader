package com.gregmking.modemade.reader.listening

import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Silence, [ms] of it for each sentence, as the phone's voice would write it. */
internal class FakeVoice(private val ms: Int = 200, private val isBroken: Boolean = false) : Voice {
    val said = mutableListOf<String>()
    @Volatile var isClosed = false
    override fun write(text: String, into: File) {
        if (isBroken) throw IOException("No voice")
        synchronized(said) { said += text }
        val size = RATE * ms / 1000 * 2
        into.writeBytes(ByteBuffer.allocate(44 + size).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + size); put("WAVEfmt ".toByteArray()); putInt(16); putShort(1); putShort(1); putInt(RATE); putInt(RATE * 2); putShort(2); putShort(16); put("data".toByteArray()); putInt(size)
        }.array())
    }
    override fun close() { isClosed = true }
    private companion object { const val RATE = 16_000 }
}
