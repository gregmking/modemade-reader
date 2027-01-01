package com.gregmking.modemade.reader.data.article

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Words that look the same. [link] is a web address. */
@Serializable
data class Span(val text: String, val strong: Boolean = false, val emphasis: Boolean = false, val code: Boolean = false, val link: String? = null)

/** A piece of an article, as `blocks.js` makes it and the library keeps it. */
@Serializable
sealed interface Block {
    @Serializable @SerialName("paragraph") data class Paragraph(val text: List<Span>) : Block
    @Serializable @SerialName("heading") data class Heading(val text: String, val level: Int = 2) : Block
    @Serializable @SerialName("quote") data class Quote(val text: List<Span>) : Block
    @Serializable @SerialName("points") data class Points(val items: List<List<Span>>, val numbered: Boolean = false) : Block
    @Serializable @SerialName("code") data class Code(val text: String) : Block
    @Serializable @SerialName("table") data class Table(val rows: List<List<String>>, val hasHeader: Boolean = false) : Block
    @Serializable @SerialName("picture") data class Picture(val url: String, val width: Int? = null, val height: Int? = null, val description: String? = null, val caption: String? = null) : Block
    /** A video is watched where it is. */
    @Serializable @SerialName("video") data class Video(val url: String) : Block
}

/** The picture a page shows for itself. */
@Serializable
data class Lead(val url: String, val width: Int? = null, val height: Int? = null, val description: String? = null)

/** What was found on a page, or in the text of a feed, which only has [blocks] and [words]. */
@Serializable
data class Page(
    val title: String? = null, val site: String? = null, val author: String? = null, val summary: String? = null, val published: String? = null,
    val language: String? = null, val lead: Lead? = null,
    /** False if the site says that it has to be paid for. */
    val isFree: Boolean = true,
    val blocks: List<Block> = emptyList(), val words: Int = 0,
)

/** What the library keeps of it. */
@Serializable
data class Text(val blocks: List<Block>, val lead: Lead? = null)

/** All its words, without how they look. */
internal val Text.plain: String get() = blocks.joinToString("\n") { block ->
    when (block) {
        is Block.Paragraph -> block.text.plain
        is Block.Heading -> block.text
        is Block.Quote -> block.text.plain
        is Block.Points -> block.items.joinToString("\n") { it.plain }
        is Block.Code -> block.text
        is Block.Table -> block.rows.joinToString("\n") { it.joinToString(" ") }
        is Block.Picture -> block.caption.orEmpty()
        is Block.Video -> ""
    }
}
private val List<Span>.plain get() = joinToString("") { it.text }

internal val ArticleJson = Json { ignoreUnknownKeys = true; explicitNulls = false }

/** What the script answered, or null if it isn't what it should be. It worked on a stranger's page, so nothing of it is taken on trust. */
internal fun pageIn(json: String): Page? {
    if (json.length > MOST_JSON) return null
    val page = try { ArticleJson.decodeFromString<Page?>(json) } catch (_: SerializationException) { null } catch (_: IllegalArgumentException) { null } ?: return null
    return page.copy(title = page.title.line(300), site = page.site.line(100), author = page.author.line(150), summary = page.summary.line(500), language = page.language?.takeIf { Regex("[A-Za-z]{2,3}([-_][A-Za-z0-9]{2,8})*").matches(it) },
        lead = page.lead?.takeIf { isWeb(it.url) }, blocks = page.blocks.take(MOST_BLOCKS).mapNotNull(::checked), words = page.words.coerceIn(0, MOST_JSON))
}

/** The same for a text from a backup. */
internal fun Text.checked() = Text(blocks.take(MOST_BLOCKS).mapNotNull(::checked), lead?.takeIf { isWeb(it.url) })

private fun checked(block: Block): Block? = when (block) {
    is Block.Paragraph -> block.copy(text = block.text.map(::checked)).takeIf { it.text.isNotEmpty() }
    is Block.Quote -> block.copy(text = block.text.map(::checked)).takeIf { it.text.isNotEmpty() }
    is Block.Points -> block.copy(items = block.items.map { it.map(::checked) }).takeIf { it.items.isNotEmpty() }
    is Block.Heading -> block.copy(level = block.level.coerceIn(2, 6))
    is Block.Table -> block.takeIf { it.rows.size in 1..100 && it.rows.all { row -> row.size <= 10 } }
    is Block.Picture -> block.takeIf { isWeb(it.url) }
    is Block.Video -> block.takeIf { isWeb(it.url) }
    is Block.Code -> block
}

private fun checked(span: Span) = if (span.link == null || isWeb(span.link)) span else span.copy(link = null)
private fun isWeb(url: String) = url.length <= 4_000 && url.toHttpUrlOrNull() != null
private fun String?.line(most: Int) = this?.replace(Regex("\\s+"), " ")?.trim()?.take(most)?.ifEmpty { null }

private const val MOST_BLOCKS = 2_000
private const val MOST_JSON = 4_000_000
