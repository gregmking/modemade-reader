package com.gregmking.modemade.reader.baselineprofile

import java.io.Closeable
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.regex.Pattern
import kotlin.concurrent.thread

/** A small made-up site on the phone itself, so that recording needs nobody else's. */
internal class TestSite : Closeable {
    private var server: ServerSocket? = null
    val address = "http://127.0.0.1:$PORT/feed"

    fun start() {
        val socket = ServerSocket(PORT, 50, InetAddress.getByName("127.0.0.1")).also { server = it }
        thread(isDaemon = true) {
            while (true) {
                val client = try { socket.accept() } catch (_: SocketException) { break }
                thread(isDaemon = true) {
                    try {
                        client.use {
                            val lines = it.getInputStream().bufferedReader()
                            val path = lines.readLine()?.split(' ')?.getOrNull(1).orEmpty()
                            while (!lines.readLine().isNullOrEmpty()) { /* The rest of the request says nothing of use. */ }
                            val (type, body) = if (path == "/feed") "application/rss+xml" to feed() else "text/html" to page(path)
                            val bytes = body.toByteArray()
                            it.getOutputStream().apply {
                                write("HTTP/1.1 200 OK\r\nContent-Type: $type; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                                write(bytes)
                                flush()
                            }
                        }
                    } catch (_: java.io.IOException) { /* The app went away. */ }
                }
            }
        }
    }

    override fun close() { server?.close(); server = null }

    private fun feed(): String {
        val now = ZonedDateTime.now(ZoneOffset.UTC)
        val items = TITLES.mapIndexed { i, title -> "<item><title>$title</title><link>http://127.0.0.1:$PORT/$i</link><guid>$i</guid><pubDate>${DateTimeFormatter.RFC_1123_DATE_TIME.format(now.minusHours(i * 5L))}</pubDate></item>" }
        return "<?xml version=\"1.0\"?><rss version=\"2.0\"><channel><title>Field Notes</title><link>http://127.0.0.1:$PORT/</link>${items.joinToString("")}</channel></rss>"
    }

    private fun page(path: String): String {
        val title = TITLES.getOrNull(path.trim('/').toIntOrNull() ?: 0) ?: TITLES[0]
        val text = (1..14).joinToString("") { "<p>$WORDS It was wound every morning before the boats went out, and nobody remembers who began it. Part $it of the story is much like the one before, with a little more wind.</p>" + if (it % 5 == 0) "<h2>What came next</h2><blockquote><p>It was always right, and always late.</p></blockquote><ul><li>A spring</li><li>A float</li></ul>" else "" }
        return "<!doctype html><html lang=\"en\"><head><title>$title</title></head><body><article><h1>$title</h1>$text</article></body></html>"
    }

    companion object {
        private const val PORT = 8099
        const val WORDS = "The clock stood in the harbor office."
        private val TITLES = listOf("A natural history of the tide clock", "The lighthouse keepers", "Who names a storm?", "Letters from the long pier", "How a map forgets") + (1..20).map { "Notes from the harbor, part $it" }

        /** Any of the articles. */
        val TITLE: Pattern = Pattern.compile(TITLES.joinToString("|") { Pattern.quote(it) })
    }
}
