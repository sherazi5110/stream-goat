// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package io.github.sherazi5110.cloudstream.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import io.github.sherazi5110.cloudstream.App
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The people and patterns of profile pictures (assets/avatars), read in the background at the size they're shown and kept in memory. */
object AvatarPictures {
    private val sized = object : android.util.LruCache<String, Bitmap>(io.github.sherazi5110.cloudstream.Memory.avatarBytes) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    fun clear() = sized.evictAll()

    /** The files are 256 pixels; small pictures take half or a quarter of that. */
    private fun step(px: Int) = when { px <= 64 -> 4; px <= 128 -> 2; else -> 1 }

    fun cached(name: String, px: Int): Bitmap? = sized.get("$name@${step(px)}")

    suspend fun get(name: String, px: Int): Bitmap? = cached(name, px) ?: withContext(Dispatchers.Default) { read(name, px) }

    private fun read(name: String, px: Int): Bitmap? = runCatching {
        App.context.assets.open("avatars/$name.webp").use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = step(px) }) }
    }.getOrNull()?.also { sized.put("$name@${step(px)}", it) }
}

@Composable
internal fun AvatarPicture(name: String, px: Int, modifier: Modifier = Modifier) {
    val bmp by produceState(AvatarPictures.cached(name, px), name, px) { value = AvatarPictures.get(name, px) }
    val b = bmp
    if (b != null) Image(b.asImageBitmap(), contentDescription = null, modifier = modifier, contentScale = ContentScale.Crop)
    else Box(modifier)
}
