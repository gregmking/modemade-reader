package com.gregmking.modemade.reader.data.article

import android.content.Context
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Gets the pictures of saved articles ahead of time, into the store the screens draw them from. */
class PictureStore @Inject constructor(@ApplicationContext private val context: Context) {
    fun keep(text: Text) {
        val loader = SingletonImageLoader.get(context)
        val urls = listOfNotNull(text.lead?.url) + text.blocks.filterIsInstance<Block.Picture>().map { it.url }
        for (url in urls.distinct().take(MOST)) loader.enqueue(ImageRequest.Builder(context).data(url).memoryCachePolicy(CachePolicy.DISABLED).size(64).build())
    }

    private companion object { const val MOST = 40 }
}
