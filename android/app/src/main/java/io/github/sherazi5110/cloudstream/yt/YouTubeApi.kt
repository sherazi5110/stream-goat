package io.github.sherazi5110.cloudstream.yt

import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newSubtitleFile
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.newExtractorLink
import io.github.sherazi5110.cloudstream.App
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * Plays YouTube videos in the app's own player (quality, subtitles, audio boost) with the YouTube engine ([Yt]):
 * a video's id, title and picture are its data.
 */
object YouTubeApi : MainAPI() {
    override var name = "YouTube"
    override var mainUrl = "https://www.youtube.com"
    override val hasMainPage = false
    override val supportedTypes = setOf(TvType.Others)

    /** The same User-Agent MeeTube's player uses for YouTube's video servers. */
    const val MEDIA_USER_AGENT = "Mozilla/5.0 (Linux; Android 12) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/116.0.0.0 Mobile Safari/537.36"

    fun data(item: Yt.Item) = JSONObject().put("id", item.videoId).put("title", item.title).put("thumb", item.thumbnail ?: "")
        .put("by", item.subtitle).toString()

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse? = null

    override suspend fun load(url: String): LoadResponse {
        val o = JSONObject(url)
        return newMovieLoadResponse(o.optString("title", "YouTube"), url, TvType.Others, url) {
            posterUrl = o.optString("thumb").ifBlank { null }
            plot = o.optString("by").ifBlank { null }
        }
    }

    override suspend fun loadLinks(
        data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit,
    ): Boolean = withContext(Dispatchers.IO) {
        val id = JSONObject(data).getString("id")
        Yt.init(App.context)
        val info = Yt.service.mediaItemService.getFormatInfo(id) ?: error("YouTube sent nothing for this video")
        if (info.isUnplayable) error(info.playabilityReason?.takeIf { it.isNotBlank() } ?: "YouTube won't play this video here")
        val title = info.title ?: JSONObject(data).optString("title", "YouTube")
        val headers = mapOf("User-Agent" to MEDIA_USER_AGENT)
        var any = false
        if (info.isLive && !info.hlsManifestUrl.isNullOrBlank()) {
            callback(newExtractorLink(title, "YouTube live", info.hlsManifestUrl, ExtractorLinkType.M3U8) { this.headers = headers })
            any = true
        } else if (info.containsDashFormats()) {
            // The engine writes a DASH manifest of every quality; the player reads it from a file.
            val dir = File(App.context.cacheDir, "youtube").apply { mkdirs() }
            dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 6 * 3600_000 }?.forEach { it.delete() }
            val mpd = File(dir, "$id.mpd")
            info.createMpdStream().use { input -> mpd.outputStream().use { input.copyTo(it) } }
            callback(newExtractorLink(title, "YouTube", "file://" + mpd.path, ExtractorLinkType.DASH) { this.headers = headers })
            any = true
        }
        if (!info.hlsManifestUrl.isNullOrBlank() && !info.isLive) {
            callback(newExtractorLink(title, "YouTube (HLS)", info.hlsManifestUrl, ExtractorLinkType.M3U8) { this.headers = headers })
            any = true
        }
        if (info.containsUrlFormats()) info.createUrlList()?.firstOrNull()?.let {
            callback(newExtractorLink(title, "YouTube (single file)", it, ExtractorLinkType.VIDEO) { this.headers = headers })
            any = true
        }
        info.subtitles.orEmpty().forEach { s ->
            val base = s.baseUrl ?: return@forEach
            val url = if ("fmt=" in base) base.replace(Regex("fmt=[a-z0-9]+"), "fmt=vtt") else "$base&fmt=vtt"
            subtitleCallback(newSubtitleFile(s.name ?: s.languageCode ?: "Subtitles", url))
        }
        if (!any) error(if (info.isBotCheckRequired) "YouTube asks to confirm you're not a bot: sign in to YouTube in the YouTube tab" else "No playable stream for this video")
        true
    }
}
