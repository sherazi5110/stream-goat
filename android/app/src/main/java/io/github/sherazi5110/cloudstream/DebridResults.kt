package io.github.sherazi5110.cloudstream

import com.lagradost.cloudstream3.utils.ExtractorLink

/**
 * Torrent results through a debrid service, as the user set them (Settings → Debrid service → Torrent results): hide the
 * ones that aren't ready, cinema recordings or ones too big; order by size; at most N per resolution or in all.
 * Direct (non-torrent) sources keep their place. The idea comes from Nuvio's result management (GPL-3.0).
 */
object DebridResults {
    private val sizeRe = Regex("(?i)(\\d+(?:[.,]\\d+)?)\\s*(TB|TiB|GB|GiB|MB|MiB)\\b")
    private val camRe = Regex("(?i)\\b(cam|camrip|hdcam|hd-?ts|telesync|ts(?:rip)?|tc|telecine|scr|screener|dvdscr)\\b")
    private val resRe = Regex("(?i)\\b(2160p|4k|uhd|1440p|1080p|720p|576p|480p|360p)\\b")

    /** The size a torrent's description gives ("💾 12.3 GB"), in bytes. */
    fun size(text: String): Long? {
        val m = (text.substringAfter("💾", "").takeIf { it.isNotEmpty() }?.let { sizeRe.find(it) }) ?: sizeRe.find(text) ?: return null
        val n = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        val mul = when (m.groupValues[2].uppercase()) { "TB", "TIB" -> 1L shl 40; "GB", "GIB" -> 1L shl 30; else -> 1L shl 20 }
        return (n * mul).toLong()
    }

    fun resolution(link: ExtractorLink): Int {
        if (link.quality in 144..4320) return link.quality
        return when (resRe.find(link.name + " " + link.source)?.value?.lowercase()) {
            "2160p", "4k", "uhd" -> 2160; "1440p" -> 1440; "1080p" -> 1080; "720p" -> 720; "576p" -> 576; "480p" -> 480; "360p" -> 360
            else -> 0
        }
    }

    fun isCam(link: ExtractorLink) = camRe.containsMatchIn(link.name.replace('.', ' '))

    /**
     * [ranked] in the player's order; [viaDebrid] says which are torrents played through the service, [bucket] their
     * order group (0 ready, 1 unknown, 2 not ready). Returns the list to show and play from.
     */
    fun arrange(ranked: List<ExtractorLink>, viaDebrid: (ExtractorLink) -> Boolean, bucket: (ExtractorLink) -> Int): List<ExtractorLink> {
        val onlyCached = Settings.debridOnlyCached
        val hideCam = Settings.debridHideCam
        val maxBytes = Settings.debridMaxGb.takeIf { it > 0 }?.let { it.toLong() shl 30 }
        val sort = Settings.debridSort
        val perRes = Settings.debridPerResolution
        val max = Settings.debridMaxResults
        if (!onlyCached && !hideCam && maxBytes == null && sort == "best" && perRes <= 0 && max <= 0) return ranked

        val sizes = HashMap<String, Long?>()
        fun sizeOf(l: ExtractorLink) = sizes.getOrPut(l.url) { size(l.name + "\n" + l.source) }
        val kept = ranked.filter { l ->
            if (!viaDebrid(l)) return@filter true
            if (onlyCached && bucket(l) == 2) return@filter false
            if (hideCam && isCam(l)) return@filter false
            if (maxBytes != null && (sizeOf(l) ?: 0L) > maxBytes) return@filter false
            true
        }
        // Reordered among the torrents' own places, ready ones still first.
        val torrents = kept.filter(viaDebrid)
        val ordered = when (sort) {
            "largest" -> torrents.sortedWith(compareBy<ExtractorLink> { bucket(it) }.thenByDescending { sizeOf(it) ?: 0L })
            "smallest" -> torrents.sortedWith(compareBy<ExtractorLink> { bucket(it) }.thenBy { sizeOf(it) ?: Long.MAX_VALUE })
            else -> torrents
        }
        val perCount = HashMap<Int, Int>()
        var total = 0
        val allowed = ordered.filter { l ->
            val r = resolution(l)
            if (perRes > 0 && (perCount[r] ?: 0) >= perRes) return@filter false
            if (max > 0 && total >= max) return@filter false
            perCount[r] = (perCount[r] ?: 0) + 1; total++
            true
        }.iterator()
        val slots = kept.count(viaDebrid)
        var used = 0
        return kept.mapNotNull { l ->
            if (!viaDebrid(l)) l
            else { used++; if (allowed.hasNext()) allowed.next() else null }
        }.also { if (used != slots) Debrid.note("arrange: slot count changed") }
    }
}
