package com.gregmking.modemade.reader.data.article

import android.content.Context
import android.graphics.Bitmap
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.size.Scale
import coil3.toBitmap
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Gets the pictures of saved articles ahead of time, into the store the screens draw them from. */
class PictureStore @Inject constructor(@ApplicationContext private val context: Context) {
    fun keep(text: Text) {
        val loader = SingletonImageLoader.get(context)
        val urls = listOfNotNull(text.lead?.url) + text.blocks.filterIsInstance<Block.Picture>().map { it.url }
        for (url in urls.distinct().take(MOST)) loader.enqueue(ImageRequest.Builder(context).data(url).memoryCachePolicy(CachePolicy.DISABLED).size(64).build())
    }

    /** A picture about [px] wide, for what isn't a screen. Null if it can't be had, or, unless it may be [fetched], isn't here yet. */
    suspend fun get(url: String, px: Int, fetched: Boolean): Bitmap? {
        val request = ImageRequest.Builder(context).data(url).size(px).scale(Scale.FILL).allowHardware(false).networkCachePolicy(if (fetched) CachePolicy.ENABLED else CachePolicy.DISABLED).build()
        return SingletonImageLoader.get(context).execute(request).image?.toBitmap()
    }

    private companion object { const val MOST = 40 }
}
