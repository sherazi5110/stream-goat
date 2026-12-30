package com.lagradost.cloudstream3.linux

import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.newExtractorLink
import org.json.JSONObject

/**
 * Cloud library (Settings → Metadata & integrations → Debrid service, or My list): plays a file that is already on the
 * debrid account (a torrent added earlier, TorBox Usenet and web downloads, Premiumize folders). The idea comes from
 * Nuvio (github.com/NuvioMedia, GPL-3.0). Each file is a "movie" whose address names the item and the file, so
 * Continue Watching can open it again; the stream address is asked for when it plays (they expire).
 */
class CloudApi : MainAPI() {
    override var name = NAME
    override var mainUrl = "cloud://"
    override var lang = "en"
    override val hasMainPage = false
    override val supportedTypes = setOf(TvType.Movie)

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse? = null
    override suspend fun search(query: String): List<SearchResponse> = emptyList()

    override suspend fun load(url: String): LoadResponse? {
        val o = runCatching { JSONObject(url.removePrefix(PREFIX)) }.getOrNull() ?: return null
        val title = o.optString("n").substringAfterLast('/').ifBlank { "Cloud file" }
        return newMovieLoadResponse(clean(title), url, TvType.Movie, o.toString()) {
            plot = listOfNotNull(Debrid.kind?.label, o.optString("in").ifBlank { null }).joinToString(" · ")
        }
    }

    override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit): Boolean {
        val o = runCatching { JSONObject(data) }.getOrNull() ?: return false
        val item = Debrid.CloudItem(o.getString("i"), o.optString("t"), o.optString("in"), 0, true)
        val file = Debrid.File(o.getString("f"), o.optString("n"), o.optLong("s"), o.optString("l").ifBlank { null })
        val url = Debrid.cloudLink(item, file)
        callback(newExtractorLink(SOURCE, Debrid.kind?.label ?: SOURCE, url, ExtractorLinkType.VIDEO) {
            quality = com.lagradost.cloudstream3.utils.Qualities.Unknown.value
        })
        return true
    }

    companion object {
        const val NAME = "Cloud library"
        val api by lazy { CloudApi() }
        const val SOURCE = "Cloud"
        const val PREFIX = "cloud:"

        /** The address of [file] in [item]. */
        fun url(item: Debrid.CloudItem, file: Debrid.File): String = PREFIX + JSONObject()
            .put("k", Debrid.kind?.name).put("t", item.type).put("i", item.id).put("in", item.name)
            .put("f", file.id).put("n", file.path).put("s", file.size).put("l", file.link ?: "").toString()

        /** "The.Show.S01E02.1080p.mkv" → "The Show S01E02 1080p". */
        fun clean(name: String): String = name.substringBeforeLast('.').replace(Regex("[._]+"), " ").trim().ifBlank { name }
    }
}
