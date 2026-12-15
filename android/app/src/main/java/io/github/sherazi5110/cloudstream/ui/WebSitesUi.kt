package io.github.sherazi5110.cloudstream.ui

import io.github.sherazi5110.cloudstream.Engine
import io.github.sherazi5110.cloudstream.WebSites
import io.github.sherazi5110.cloudstream.WebSitesApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** One of Your websites, opened as the extension it is: Home with its rows. */
fun openSiteOnHome(site: WebSites.Site) {
    val api = WebSites.apis().firstOrNull { it.mainUrl == site.url } ?: return
    openOnHome(api)
}

/** A video's own address (an .m3u8, .mpd, .mp4…) pasted in: plays at once in the app's player. False if it isn't one. */
fun playVideoLink(scope: CoroutineScope, raw: String, name: String = ""): Boolean {
    val url = WebSites.normalize(raw) ?: return false
    val kind = WebSites.mediaKind(url) ?: return false
    val title = name.trim().ifBlank { url.substringBefore('?').substringAfterLast('/').ifBlank { "Video" } }
    // Its own address: no page it came from (some servers refuse a Referer that is the video itself).
    val f = WebSites.Found(url, kind, "", title, "", emptyMap())
    scope.launch {
        val r = runCatching { WebSitesApi.load(WebSitesApi.data(f)) }.getOrNull() ?: return@launch
        Engine.playables(r).firstOrNull()?.let { Playback.play(WebSitesApi, r, it) }
    }
    return true
}
