package com.gregmking.modemade.reader.data

import com.gregmking.modemade.reader.data.article.Block
import com.gregmking.modemade.reader.data.article.Extractor
import com.gregmking.modemade.reader.data.article.Page
import com.gregmking.modemade.reader.data.article.Span

/** The words of a page as its article. The real one needs Android's browser component: see `ExtractorTest` in androidTest. */
class FakeExtractor : Extractor {
    var asked = 0
    var loaded: Page? = null
    /** What else a page says. */
    var about = Page()
    override suspend fun page(html: String, url: String): Page { asked++; return words(html) }
    override suspend fun feed(html: String, url: String): Page { asked++; return words(html).copy(title = null, site = null, lead = null, isFree = true) }
    override suspend fun loaded(url: String): Page? = loaded
    private fun words(html: String) = html.replace(Regex("<[^>]*>"), " ").split(Regex("\\s+")).filter { it.isNotEmpty() }.let { words ->
        about.copy(blocks = if (words.isEmpty()) emptyList() else listOf(Block.Paragraph(listOf(Span(words.joinToString(" "))))), words = words.size)
    }
}
