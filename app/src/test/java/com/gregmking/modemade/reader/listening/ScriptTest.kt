package com.gregmking.modemade.reader.listening

import com.gregmking.modemade.design.api.ArticleBlock
import com.gregmking.modemade.design.api.ArticleSpan
import com.gregmking.modemade.design.api.words
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScriptTest {
    private fun said(text: String) = ArticleBlock.Paragraph(listOf(ArticleSpan(text)))
    private val blocks = listOf(
        said("The night is short. Go out after midnight!  Bring a blanket."), ArticleBlock.Heading("Where to look", 2), null, said("* * *"),
        ArticleBlock.Code("val sky = 1"), ArticleBlock.Points(listOf(listOf(ArticleSpan("Face northeast")), listOf(ArticleSpan("Wait"))), false), said("That is all."),
    )
    private val script = scriptOf("When to look up", blocks, Locale.US)

    @Test fun sentencesComeInOrderWithoutWhatHasNoWords() {
        assertEquals(listOf("When to look up", "The night is short.", "Go out after midnight!", "Bring a blanket.", "Where to look", "Face northeast", "Wait", "That is all."), script.sentences.map { it.text })
        assertEquals(listOf(-1, 0, 0, 0, 1, 5, 5, 6), script.sentences.map { it.block })
    }
    @Test fun eachStandsWhereItIsInItsBlock() {
        for (sentence in script.sentences.filter { it.block >= 0 }) assertEquals(sentence.text, blocks[sentence.block]!!.words.substring(sentence.from, sentence.to))
    }
    @Test fun timesFollowEachOther() {
        for ((a, b) in script.sentences.zipWithNext()) assertEquals(a.startMs + a.lengthMs, b.startMs)
        assertEquals(3, script.at(script.sentences[3].startMs))
        assertEquals(2, script.at(script.sentences[3].startMs - 1))
        assertEquals(script.sentences.lastIndex, script.at(script.totalMs + 5_000))
    }
    @Test fun previousAndNextGoByParagraph() {
        assertEquals(4, script.nextParagraph(1))
        assertNull(script.nextParagraph(script.sentences.lastIndex))
        assertEquals(1, script.previousParagraph(3))
        assertEquals(0, script.previousParagraph(1))
        assertEquals(0, script.previousParagraph(0))
    }
    @Test fun itBeginsWithWhatIsOnTheScreen() {
        assertEquals(0, script.begin(-1..2, 0))
        assertEquals("Where they stopped is in sight", 2, script.begin(-1..2, 2))
        assertEquals("They went on reading since", 4, script.begin(1..3, 2))
        assertEquals("A table has nothing to read", 5, script.begin(2..3, 0))
        assertEquals("Under the last words", 0, script.begin(9..9, 0))
    }
    @Test fun aSentenceWithoutAnEndIsCutBetweenWords() {
        val long = List(400) { "word" }.joinToString(" ")
        val cut = sentencesIn(long, Locale.US)
        assertTrue(cut.size > 2)
        assertTrue(cut.all { it.last - it.first < 600 })
        assertEquals(400, cut.sumOf { long.substring(it).split(" ").size })
    }
    @Test fun nothingToReadIsNothing() = assertEquals(0, scriptOf("", listOf(said("…")), null).sentences.size)
}
