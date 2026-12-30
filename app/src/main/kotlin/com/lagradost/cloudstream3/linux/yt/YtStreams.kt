package com.lagradost.cloudstream3.linux.yt

import com.liskovsoft.mediaserviceinterfaces.data.MediaFormat
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * What YouTube has for one video: a picture for each quality, the sound in each language (separate files, played
 * together), and streams with both in one address (live, or the backups).
 */
class YtStreams(
    val title: String, val live: Boolean, val videos: List<Video>, val audios: List<Audio>, val whole: List<Whole>, val captions: List<Caption>,
) {
    data class Video(val height: Int, val fps: Int, val codec: String, val url: String, val bitrate: Long) {
        /** "1080p", "1080p60", "2160p 4K". */
        val label get() = "${height}p" + (if (fps > 30) "$fps" else "") + if (height >= 2160) " 4K" else ""
    }
    data class Audio(val language: String?, val original: Boolean, val url: String, val bitrate: Long)
    data class Whole(val name: String, val url: String, val hls: Boolean, val height: Int = 0)
    data class Caption(val name: String, val language: String?, val url: String, val auto: Boolean)

    /** The qualities there are, best first. */
    val heights: List<Int> = videos.map { it.height }.distinct().sortedDescending()

    /** The video for [height] or the best under it (0: the best there is); null when there's none. */
    fun video(height: Int): Video? {
        val best = if (height <= 0) heights.firstOrNull() else heights.firstOrNull { it <= height } ?: heights.lastOrNull()
        return videos.filter { it.height == best }.maxWithOrNull(compareBy<Video> { if (it.fps > 30) 1 else 0 }.thenBy { rank(it) }.thenBy { it.bitrate })
    }

    /** H.264 up to 1080p: every computer decodes it in hardware. Above that YouTube has only VP9 and AV1; VP9 is the lighter one. */
    private fun rank(v: Video) = when {
        v.codec.startsWith("avc") -> 2
        v.codec.startsWith("vp") -> 1
        else -> 0
    }

    /** The languages with sound, the original first. */
    val languages: List<Audio> = audios.groupBy { it.language }.values.map { l -> l.maxByOrNull { it.bitrate }!! }.sortedByDescending { it.original }

    /** The best sound in [language] (null: the original). */
    fun audio(language: String? = null): Audio? =
        languages.firstOrNull { language != null && it.language == language } ?: languages.firstOrNull()

    companion object {
        /** How long the video behind one of YouTube's addresses is (ms), as the address tells; 0 when it doesn't. */
        fun lengthOf(url: String): Long = Regex("[?&]dur=([\\d.]+)").find(url)?.groupValues?.get(1)?.toDoubleOrNull()?.let { (it * 1000).toLong() } ?: 0

        /** The User-Agent the YouTube tab's player uses for YouTube's video servers on every device. */
        const val USER_AGENT = "Mozilla/5.0 (Linux; Android 12) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/116.0.0.0 Mobile Safari/537.36"

        /** Asks the engine for [id]; NewPipe's streams when it has none. Throws with YouTube's reason when nothing plays. */
        suspend fun find(id: String): YtStreams = withContext(Dispatchers.IO) {
            Yt.init()
            val info = runCatching { Yt.service.mediaItemService.getFormatInfo(id) }.onFailure { android.util.Log.w("yt", "formats: $it") }.getOrNull()
            val found = info?.takeUnless { it.isUnplayable }?.let(::of)
            if (found != null && (found.videos.isNotEmpty() || found.whole.isNotEmpty())) {
                // YouTube refuses a video's files until the ads before it would have been over: a few seconds at most.
                val wait = info.mediaReadyAtMs.takeIf { it > 0 }?.let { it - android.os.SystemClock.elapsedRealtime() } ?: 0
                if (wait in 1..15_000) delay(wait)
                return@withContext found
            }
            backup(id) ?: error(when {
                info == null -> "YouTube sent nothing for this video"
                info.isBotCheckRequired -> "YouTube asks to confirm you're not a bot: sign in to YouTube in the YouTube tab"
                info.isUnplayable -> info.playabilityReason?.takeIf { it.isNotBlank() } ?: "YouTube won't play this video here"
                else -> "No playable stream for this video"
            })
        }

        /** NewPipe's streams for a video (the app has NewPipe already): live HLS, or the best file with sound. */
        suspend fun backup(id: String): YtStreams? = withContext(Dispatchers.IO) {
            val info = runCatching {
                org.schabi.newpipe.extractor.stream.StreamInfo.getInfo(org.schabi.newpipe.extractor.ServiceList.YouTube, "https://www.youtube.com/watch?v=$id")
            }.onFailure { android.util.Log.w("yt", "NewPipe: ${it.message}") }.getOrNull() ?: return@withContext null
            val whole = listOfNotNull(
                info.hlsUrl?.takeIf { it.isNotBlank() }?.let { Whole("NewPipe HLS", it, hls = true) },
                info.videoStreams.filter { !it.content.isNullOrBlank() }.maxByOrNull { it.height }?.let { Whole("NewPipe ${it.height}p", it.content, hls = false, height = it.height) })
            YtStreams(info.name.orEmpty(), info.streamType.name.startsWith("LIVE"), emptyList(), emptyList(), whole, emptyList()).takeIf { whole.isNotEmpty() }
        }

        internal fun of(fi: MediaItemFormatInfo): YtStreams {
            val formats = if (fi.isLive) emptyList() else fi.adaptiveFormats.orEmpty().filterNotNull()
                .filter { it.url?.startsWith("http") == true && !it.isOtf && it.formatType != MediaFormat.FORMAT_TYPE_SABR }
            val videos = formats.filter { it.mimeType.orEmpty().startsWith("video/") && it.height > 0 }
                .map { Video(it.shortSide(), it.fps?.toDoubleOrNull()?.toInt() ?: 0, codec(it.mimeType), it.url, it.bitrate?.toLongOrNull() ?: 0) }
            // DRC is the same sound with the loud parts turned down.
            val audios = formats.filter { it.mimeType.orEmpty().startsWith("audio/") && !it.isDrc }
                .map { Audio(it.language?.takeIf { l -> l.isNotBlank() }, original(it), it.url, it.bitrate?.toLongOrNull() ?: 0) }
            val whole = buildList {
                if (!fi.hlsManifestUrl.isNullOrBlank()) add(Whole(if (fi.isLive) "Live" else "HLS", fi.hlsManifestUrl, hls = true))
                if (fi.isLive && !fi.dashManifestUrl.isNullOrBlank()) add(Whole("Live (DASH)", fi.dashManifestUrl, hls = false))
                if (!fi.isLive && fi.containsUrlFormats()) fi.createUrlList()?.firstOrNull()?.let { add(Whole("Single file", it, hls = false)) }
            }
            // The video's own caption tracks only: YouTube's machine translations (tlang=) are refused, so they're not offered.
            val captions = fi.subtitles.orEmpty().filter { it.baseUrl?.contains("tlang=") == false }.distinctBy { it.baseUrl }.map { s ->
                val url = if ("fmt=" in s.baseUrl) s.baseUrl.replace(Regex("fmt=[a-z0-9]+"), "fmt=vtt") else "${s.baseUrl}&fmt=vtt"
                Caption(s.name ?: s.languageCode ?: "Subtitles", s.languageCode, url, s.vssId.orEmpty().startsWith("a."))
            }
            return YtStreams(fi.title.orEmpty(), fi.isLive, videos.takeIf { audios.isNotEmpty() }.orEmpty(), audios, whole, captions)
        }

        /** A tall video's quality is its width ("1080p" is 1080×1920), and an ultra-wide one's is the 16:9 it was made for. */
        private fun MediaFormat.shortSide(): Int =
            qualityLabel?.let { Regex("^(\\d{3,4})p").find(it)?.groupValues?.get(1)?.toIntOrNull() } ?: if (width in 1 until height) width else height

        private fun codec(mime: String?) = mime.orEmpty().substringAfter("codecs=\"", "").substringBefore('"')

        /** YouTube marks dubbed sound in the track's xtags ("acont=dubbed", "acont=original"). */
        private fun original(f: MediaFormat): Boolean {
            val tags = listOfNotNull(f.xtags, f.audioTrackId).joinToString(" ")
            return "original" in tags || ("dubbed" !in tags && "descriptive" !in tags && f.audioTrackId?.endsWith(".3") != true && f.audioTrackId?.endsWith(".10") != true)
        }
    }
}
