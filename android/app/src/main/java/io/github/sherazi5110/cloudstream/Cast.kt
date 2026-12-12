package io.github.sherazi5110.cloudstream

import android.content.Context
import android.net.Uri
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastOptions
import com.google.android.gms.cast.framework.OptionsProvider
import com.google.android.gms.cast.framework.SessionProvider
import com.google.android.gms.common.images.WebImage
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType

/**
 * Chromecast (phones and tablets): sends what's playing to a Cast device on the same Wi-Fi. The device fetches the
 * video through this phone ([StreamProxy.wrapForCast]), which adds the headers extension sites need — a Chromecast
 * can't send those itself, so most extension streams wouldn't play on it otherwise. Uses Google's default receiver
 * (no app to install on the TV).
 */
object Cast {
    /** Phones and tablets with Google Play services; never on a TV (it's the thing being cast to). */
    fun available(context: Context): Boolean = !App.isTv && runCatching {
        com.google.android.gms.common.GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) ==
            com.google.android.gms.common.ConnectionResult.SUCCESS
    }.getOrDefault(false)

    fun context(context: Context): CastContext? = if (!available(context)) null else runCatching { CastContext.getSharedInstance(context) }.getOrNull()

    fun connected(context: Context): Boolean = context(context)?.sessionManager?.currentCastSession?.isConnected == true

    /** Starts [link] on the Cast device at [positionMs]. False when it can't (no session, no Wi-Fi address). */
    fun play(context: Context, link: ExtractorLink, title: String, subtitle: String?, poster: String?, positionMs: Long): Boolean {
        val client = context(context)?.sessionManager?.currentCastSession?.remoteMediaClient ?: return false
        val hls = link.type == ExtractorLinkType.M3U8 || link.url.substringBefore('?').endsWith(".m3u8")
        val local = link.url.startsWith("file:") || link.url.startsWith("content:")
        if (local) return false   // a file on this phone: not served to other devices
        val url = StreamProxy.wrapForCast(link.url, link.getAllHeaders()) ?: return false
        val meta = MediaMetadata(MediaMetadata.MEDIA_TYPE_MOVIE).apply {
            putString(MediaMetadata.KEY_TITLE, title)
            subtitle?.let { putString(MediaMetadata.KEY_SUBTITLE, it) }
            poster?.takeIf { it.startsWith("http") }?.let { addImage(WebImage(Uri.parse(it))) }
        }
        val info = MediaInfo.Builder(url)
            .setStreamType(MediaInfo.STREAM_TYPE_BUFFERED)
            .setContentType(if (hls) "application/x-mpegURL" else "video/mp4")
            .setMetadata(meta)
            .build()
        client.load(MediaLoadRequestData.Builder().setMediaInfo(info).setAutoplay(true).setCurrentTime(positionMs.coerceAtLeast(0)).build())
        return true
    }

    /** Casting ended: close the proxy's Wi-Fi door. */
    fun ended() = StreamProxy.stopCasting()

    /** Named in the manifest (OPTIONS_PROVIDER_CLASS_NAME): Google's default media receiver. */
    class Options : OptionsProvider {
        override fun getCastOptions(context: Context): CastOptions = CastOptions.Builder()
            .setReceiverApplicationId(com.google.android.gms.cast.CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID)
            .build()

        override fun getAdditionalSessionProviders(context: Context): List<SessionProvider>? = null
    }
}
