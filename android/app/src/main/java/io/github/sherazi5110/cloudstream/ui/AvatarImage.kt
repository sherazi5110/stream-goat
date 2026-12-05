package io.github.sherazi5110.cloudstream.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import io.github.sherazi5110.cloudstream.AvatarMaker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Avatars drawn from their recipe (AndroidSVG), in the background, kept in memory by recipe and size. */
object AvatarPictures {
    private val sized = object : android.util.LruCache<String, Bitmap>(io.github.sherazi5110.cloudstream.Memory.avatarBytes) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    fun clear() = sized.evictAll()

    fun cached(r: AvatarMaker.Recipe, px: Int): Bitmap? = sized.get(AvatarMaker.encode(r) + "@" + px)

    suspend fun get(r: AvatarMaker.Recipe, px: Int): Bitmap? = cached(r, px) ?: withContext(Dispatchers.Default) {
        runCatching {
            val svg = com.caverock.androidsvg.SVG.getFromString(AvatarMaker.svg(r))
            svg.documentWidth = px.toFloat(); svg.documentHeight = px.toFloat()
            val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
            svg.renderToCanvas(android.graphics.Canvas(bmp))
            bmp
        }.getOrNull()?.also { sized.put(AvatarMaker.encode(r) + "@" + px, it) }
    }
}

@Composable
fun AvatarImage(r: AvatarMaker.Recipe, px: Int, modifier: Modifier = Modifier) {
    val bmp by produceState(AvatarPictures.cached(r, px), r, px) { value = AvatarPictures.get(r, px) }
    val b = bmp
    if (b != null) Image(b.asImageBitmap(), contentDescription = null, modifier = modifier, contentScale = ContentScale.Fit)
    else Box(modifier)
}
