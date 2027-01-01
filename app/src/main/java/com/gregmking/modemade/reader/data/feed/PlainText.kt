package com.gregmking.modemade.reader.data.feed

import androidx.core.text.HtmlCompat

/** What isn't part of the words: code, captions, and the "more…" link that WordPress ends its summaries with. */
private val Hidden = Regex("""<(script|style|figcaption)\b.*?</\1\s*>|<a\b[^<>]*\bmore-link\b[^<>]*>.*?</a\s*>|<!--.*?-->""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
private val Tag = Regex("""</?[a-zA-Z][^<>]*>""")
private val Space = Regex("""[\s\u00A0\uFFFC]+""")

/** HTML as one line of words, or null if there are none. Titles and summaries may hold some, whatever a feed says. */
internal fun plain(html: String): String? {
    val words = html.replace(Hidden, " ").replace(Tag, " ")
    return decoded(words).replace(Space, " ").trim().replace(Regex(""" ([.,;:!?])"""), "$1").ifEmpty { null }
}

/** Characters written as codes, such as &amp;amp;. */
internal fun decoded(text: String): String = if ('&' !in text) text else
    HtmlCompat.fromHtml(text.replace("<", "&lt;").replace("\n", " "), HtmlCompat.FROM_HTML_MODE_COMPACT).toString().trimEnd('\n')

internal fun shorten(text: String, most: Int): String {
    if (text.length <= most) return text
    val end = text.lastIndexOf(' ', most).takeIf { it > most / 2 } ?: most.let { if (text[it - 1].isHighSurrogate()) it - 1 else it }
    return text.substring(0, end).trimEnd(' ', ',', ';', ':', '.') + "…"
}
