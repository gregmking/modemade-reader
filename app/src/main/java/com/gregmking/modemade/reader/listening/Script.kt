package com.gregmking.modemade.reader.listening

import com.gregmking.modemade.design.api.ArticleBlock
import com.gregmking.modemade.design.api.words
import java.text.BreakIterator
import java.util.Locale

/** One sentence of an article. It stands in the words of [block] at [from] until [to], or is the title, which has the block [TITLE]. */
data class Sentence(val block: Int, val from: Int, val to: Int, val text: String, val startMs: Long, val lengthMs: Long) {
    companion object { const val TITLE = -1 }
}

/** What is read aloud, in order. Only the voice knows how long it really takes, so the times are estimates, at normal speed. */
class Script(val sentences: List<Sentence>) {
    val totalMs: Long = sentences.lastOrNull()?.let { it.startMs + it.lengthMs } ?: 0

    fun at(timeMs: Long): Int = sentences.indexOfLast { it.startMs <= timeMs }.coerceAtLeast(0)

    /** Where the paragraph after the one of [index] starts, or null at the last one. */
    fun nextParagraph(index: Int): Int? = (index + 1..sentences.lastIndex).firstOrNull { sentences[it].block != sentences[index].block }

    /** The start of this paragraph, or of the one before it if this one has just begun. */
    fun previousParagraph(index: Int): Int {
        val start = startOf(index)
        return if (start < index || start == 0) start else startOf(start - 1)
    }

    /** Where to begin for someone who sees the blocks [shown]: where they stopped listening if that is among them, or the first one. */
    fun begin(shown: IntRange, heard: Int): Int = when {
        heard in 1..sentences.lastIndex && sentences[heard].block in shown -> heard
        else -> sentences.indexOfFirst { it.block >= shown.first }.coerceAtLeast(0)
    }

    private fun startOf(index: Int): Int = sentences.indexOfFirst { it.block == sentences[index].block }
}

/** Code, tables and pictures have no words to read. [blocks] has null for what else is left out. */
internal fun scriptOf(title: String, blocks: List<ArticleBlock?>, language: Locale?): Script {
    val sentences = mutableListOf<Sentence>()
    fun add(block: Int, words: String) {
        for (range in sentencesIn(words, language ?: Locale.ROOT)) {
            val text = words.substring(range)
            val start = sentences.lastOrNull()?.let { it.startMs + it.lengthMs } ?: 0
            sentences += Sentence(block, range.first, range.last + 1, text, start, lengthOf(text))
        }
    }
    add(Sentence.TITLE, title)
    blocks.forEachIndexed { at, block -> if (block != null) add(at, block.words) }
    return Script(sentences)
}

/** Without the space around them, and without what has nothing to say, such as a line of stars. */
internal fun sentencesIn(words: String, language: Locale): List<IntRange> {
    val found = mutableListOf<IntRange>()
    fun add(start: Int, end: Int) {
        var from = start
        var to = end
        while (from < to && words[from].isWhitespace()) from++
        while (to > from && words[to - 1].isWhitespace()) to--
        if ((from until to).none { words[it].isLetterOrDigit() }) return
        // A voice takes only so much at once, and the mark should stay on the screen.
        while (to - from > LONGEST) {
            val cut = words.lastIndexOf(' ', from + LONGEST).takeIf { it > from + LONGEST / 2 } ?: (from + LONGEST)
            found += from until cut
            from = cut
            while (from < to && words[from].isWhitespace()) from++
        }
        if (from < to) found += from until to
    }
    val breaks = BreakIterator.getSentenceInstance(language).apply { setText(words) }
    var start = breaks.first()
    while (true) {
        val end = breaks.next().takeIf { it != BreakIterator.DONE } ?: break
        // The points of a list stand on lines of their own, mostly without a period.
        while (true) {
            val line = words.indexOf('\n', start).takeIf { it in start until end } ?: break
            add(start, line)
            start = line + 1
        }
        add(start, end)
        start = end
    }
    return found
}

/** A character of Chinese or Japanese takes about as long as a syllable. */
private fun lengthOf(text: String): Long = PAUSE_MS + text.sumOf { if (Character.isIdeographic(it.code) || it in '\u3040'..'\u30ff') 180L else 58L }

private const val PAUSE_MS = 300L
private const val LONGEST = 600
