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

    /** NewPipe's streams for a video (the app already includes NewPipe): live HLS, or the best file with sound. */
    suspend fun fallbackLinks(id: String): List<ExtractorLink> = withContext(Dispatchers.IO) {
        val info = org.schabi.newpipe.extractor.stream.StreamInfo.getInfo(org.schabi.newpipe.extractor.ServiceList.YouTube, "https://www.youtube.com/watch?v=$id")
        val out = mutableListOf<ExtractorLink>()
        info.hlsUrl?.takeIf { it.isNotBlank() }?.let { out += newExtractorLink(info.name, "YouTube (NewPipe HLS)", it, ExtractorLinkType.M3U8) }
        info.videoStreams.filter { !it.content.isNullOrBlank() }.maxByOrNull { it.height }?.let {
            out += newExtractorLink(info.name, "YouTube (NewPipe ${it.height}p)", it.content, ExtractorLinkType.VIDEO)
        }
        out
    }

    override suspend fun loadLinks(
        data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit,
    ): Boolean = withContext(Dispatchers.IO) {
        val id = JSONObject(data).getString("id")
        Yt.init(App.context)
        val info = runCatching { Yt.service.mediaItemService.getFormatInfo(id) }.getOrNull()
        // The engine had nothing (or refused): NewPipe's streams for the same video.
        if (info == null || info.isUnplayable) {
            val backup = runCatching { fallbackLinks(id) }.getOrDefault(emptyList())
            if (backup.isNotEmpty()) { backup.forEach(callback); return@withContext true }
            if (info == null) error("YouTube sent nothing for this video")
        }
        val fi = info ?: error("YouTube sent nothing for this video")
        if (fi.isUnplayable) error(fi.playabilityReason?.takeIf { it.isNotBlank() } ?: "YouTube won't play this video here")
        val title = fi.title ?: JSONObject(data).optString("title", "YouTube")
        val headers = mapOf("User-Agent" to MEDIA_USER_AGENT)
        var any = false
        if (fi.isLive && (!fi.hlsManifestUrl.isNullOrBlank() || !fi.dashManifestUrl.isNullOrBlank())) {
            // Live: YouTube refuses the HLS segments of most clients at once; the DASH manifest's play (MeeTube).
            fi.dashManifestUrl?.takeIf { it.isNotBlank() }?.let {
                callback(newExtractorLink(title, "YouTube live", it, ExtractorLinkType.DASH) { this.headers = headers })
            }
            fi.hlsManifestUrl?.takeIf { it.isNotBlank() }?.let {
                callback(newExtractorLink(title, "YouTube live (HLS)", it, ExtractorLinkType.M3U8) { this.headers = headers })
            }
            any = true
        } else if (fi.containsDashFormats()) {
            // The engine writes a DASH manifest of every quality; the player reads it from a file.
            val dir = File(App.context.cacheDir, "youtube").apply { mkdirs() }
            dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 6 * 3600_000 }?.forEach { it.delete() }
            val mpd = File(dir, "$id.mpd")
            fi.createMpdStream().use { input -> mpd.outputStream().use { input.copyTo(it) } }
            callback(newExtractorLink(title, "YouTube", "file://" + mpd.path, ExtractorLinkType.DASH) { this.headers = headers })
            any = true
        }
        if (!fi.hlsManifestUrl.isNullOrBlank() && !fi.isLive) {
            callback(newExtractorLink(title, "YouTube (HLS)", fi.hlsManifestUrl, ExtractorLinkType.M3U8) { this.headers = headers })
            any = true
        }
        if (fi.containsUrlFormats()) fi.createUrlList()?.firstOrNull()?.let {
            callback(newExtractorLink(title, "YouTube (single file)", it, ExtractorLinkType.VIDEO) { this.headers = headers })
            any = true
        }
        // The video's own caption tracks only: YouTube's machine translations (tlang=) are refused, so they're not offered.
        fi.subtitles.orEmpty().filter { it.baseUrl?.contains("tlang=") == false }.distinctBy { it.baseUrl }.forEach { s ->
            val base = s.baseUrl ?: return@forEach
            val url = if ("fmt=" in base) base.replace(Regex("fmt=[a-z0-9]+"), "fmt=vtt") else "$base&fmt=vtt"
            subtitleCallback(newSubtitleFile(s.name ?: s.languageCode ?: "Subtitles", url))
        }
        if (!any) runCatching { fallbackLinks(id) }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { it.forEach(callback); return@withContext true }
        if (!any) error(if (fi.isBotCheckRequired) "YouTube asks to confirm you're not a bot: sign in to YouTube in the YouTube tab" else "No playable stream for this video")
        true
    }
}
