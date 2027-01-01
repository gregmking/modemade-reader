package com.gregmking.modemade.reader.data.feed

/** What a site says about itself and what it has published, newest first as far as it says when. */
data class Feed(val title: String?, val pageUrl: String?, val items: List<FeedItem>)

data class FeedItem(
    val key: String,
    val url: String,
    val title: String,
    val author: String? = null,
    val publishedAt: Long? = null,
    val summary: String? = null,
    val pictureUrl: String? = null,
    /** The article, or the part of it that the feed has, as HTML. */
    val content: String? = null,
)
