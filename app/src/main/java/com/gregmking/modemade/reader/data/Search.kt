package com.gregmking.modemade.reader.data

import com.gregmking.modemade.reader.data.db.FoundArticle
import com.gregmking.modemade.reader.data.db.ListedArticle

/** What was found in the library. Each article is in one list only. */
data class Found(val words: List<String>, val saved: List<ListedArticle>, val fromSites: List<ListedArticle>, val inText: List<FoundArticle>) {
    val isEmpty get() = saved.isEmpty() && fromSites.isEmpty() && inText.isEmpty()
}

/** The words of a search, without what only separates them. */
internal fun searchWords(text: String): List<String> = Regex("[\\p{L}\\p{N}]+").findAll(text).map { it.value.lowercase() }.take(10).toList()

/** All of the words, each of which may go on. In quotes and small letters, none of them is taken for a command. */
internal fun matchOf(words: List<String>): String = words.joinToString(" ") { "\"$it*\"" }

/** [text] anywhere in a line, as a pattern. */
internal fun likeOf(text: String): String = "%" + text.trim().replace(Regex("[\\\\%_]")) { "\\" + it.value } + "%"

/** Where [words] begin a word in [text]. */
internal fun rangesOf(words: List<String>, text: String): List<IntRange> = words.flatMap { word ->
    Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(word), RegexOption.IGNORE_CASE).findAll(text).map { it.range }
}.sortedBy { it.first }.fold(emptyList()) { done, range -> if (done.isNotEmpty() && range.first <= done.last().last) done else done + listOf(range) }

/** An excerpt without its marks, and where they were. */
internal fun markedIn(excerpt: String): Pair<String, List<IntRange>> {
    val parts = excerpt.replace(Regex("\\s"), " ").split(FoundArticle.MARK)
    val ranges = mutableListOf<IntRange>()
    var at = 0
    parts.forEachIndexed { i, part -> if (i % 2 == 1 && part.isNotEmpty()) ranges += at until at + part.length; at += part.length }
    return parts.joinToString("") to ranges
}
