package com.lagradost.cloudstream3.linux

import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import java.net.URLEncoder

/**
 * Torrent sources (magnet links from extensions, Torrentio and other Stremio add-ons). The desktop app doesn't join
 * torrents itself: they play through a debrid service (see [Debrid]), which turns them into normal HTTPS streams.
 */
object Torrents {
    fun isTorrent(link: ExtractorLink) =
        link.type == ExtractorLinkType.MAGNET || link.type == ExtractorLinkType.TORRENT || link.url.startsWith("magnet:")

    /** Torrents the signed-in debrid service handles: magnet links with an info hash (a .torrent file address has none). */
    fun viaDebrid(link: ExtractorLink) = isTorrent(link) && Debrid.active && Debrid.hashOf(link.url) != null

    /** Direct links and ⚡ cached torrents first, torrents the service says nothing about next, not-ready ones last. */
    fun order(link: ExtractorLink): Int {
        if (!isTorrent(link)) return 0
        return when (Debrid.hashOf(link.url)?.let { Debrid.isCached(it) }) { true -> 0; null -> 1; false -> 2 }
    }

    /** "⚡ Cached" (plays at once), "Not ready on TorBox" (downloading there first) or the service's name; null for other links. */
    fun tag(link: ExtractorLink): String? {
        if (!viaDebrid(link)) return null
        return when (Debrid.hashOf(link.url)?.let { Debrid.isCached(it) }) {
            true -> "⚡ Cached"
            false -> "Not ready on ${Debrid.kind?.label}"
            null -> Debrid.kind?.label
        }
    }

    /** A Stremio-style torrent as a magnet link; [fileIdx] is kept as "so" (BEP 53: the file to fetch). */
    fun magnet(infoHash: String, name: String?, trackers: List<String>, fileIdx: Int?): String = buildString {
        append("magnet:?xt=urn:btih:").append(infoHash.lowercase())
        name?.takeIf { it.isNotBlank() }?.let { append("&dn=").append(URLEncoder.encode(it, "UTF-8")) }
        (trackers + DEFAULT_TRACKERS).distinct().forEach { append("&tr=").append(URLEncoder.encode(it, "UTF-8")) }
        fileIdx?.takeIf { it >= 0 }?.let { append("&so=").append(it) }
    }

    /** Public trackers added to every magnet, so the service finds peers faster than through DHT alone. */
    private val DEFAULT_TRACKERS = listOf(
        "udp://tracker.opentrackr.org:1337/announce", "udp://open.stealth.si:80/announce", "udp://tracker.torrent.eu.org:451/announce",
        "udp://exodus.desync.com:6969/announce", "udp://open.demonii.com:1337/announce",
    )
}
