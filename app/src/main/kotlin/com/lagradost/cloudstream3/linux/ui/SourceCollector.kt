package com.lagradost.cloudstream3.linux.ui

import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.linux.Debrid
import com.lagradost.cloudstream3.linux.DebridResults
import com.lagradost.cloudstream3.linux.Engine
import com.lagradost.cloudstream3.linux.LinkEvent
import com.lagradost.cloudstream3.linux.Playable
import com.lagradost.cloudstream3.linux.Torrents
import com.lagradost.cloudstream3.utils.ExtractorLink
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Collects an extension's sources and subtitles. It starts on the loading screen and
 * keeps running during playback, so the player's Sources menu fills up over time.
 */
class SourceCollector(private val api: MainAPI, private val playable: Playable, val refreshed: Boolean = false) {
    /** The sources came from the 20-minute cache (or the search started on the title page). */
    var fromCache = false
        private set
    val links = mutableListOf<ExtractorLink>()
    val subtitles = mutableListOf<SubtitleFile>()
    var finished = false
        private set
    var error: Throwable? = null
        private set
    var lastSource: String? = null
        private set
    /** Torrents left out because no debrid service is signed in (this app plays torrents only through one). */
    var skippedTorrents = 0
        private set
    /** The debrid service is being asked which torrents are ready, after the extension finished. */
    var checkingDebrid = false
        private set
    private var job: Job? = null
    private val listeners = mutableListOf<() -> Unit>()

    fun onUpdate(listener: () -> Unit) {
        listeners += listener
    }

    fun start() {
        job?.cancel()
        links.clear(); subtitles.clear(); finished = false; error = null; skippedTorrents = 0; checkingDebrid = false
        fromCache = Engine.cached(api, playable.data)
        job = ui.launch {
            Engine.links(api, playable.data).collect { event ->
                when (event) {
                    is LinkEvent.Link -> if (Torrents.isTorrent(event.link) && !Torrents.viaDebrid(event.link)) skippedTorrents++
                    else if (links.none { it.url == event.link.url }) {
                        links += event.link
                        lastSource = event.link.source.ifBlank { event.link.name }
                    }
                    is LinkEvent.Subtitle -> if (subtitles.none { it.url == event.subtitle.url }) subtitles += event.subtitle
                    is LinkEvent.Done -> {
                        error = event.error
                        // With a debrid service, first ask it which torrents are ready, so ⚡ Cached ones go first.
                        val hashes = links.filter { Torrents.viaDebrid(it) }.mapNotNull { Debrid.hashOf(it.url) }
                        if (hashes.isNotEmpty()) {
                            checkingDebrid = true
                            listeners.toList().forEach { it() }
                            kotlinx.coroutines.withTimeoutOrNull(12_000) { runCatching { Debrid.checkCached(hashes) }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it } }
                            checkingDebrid = false
                        }
                        finished = true
                    }
                }
                listeners.toList().forEach { it() }
            }
        }
    }

    /** Best first: the preferred quality; torrents that aren't ready on the debrid service after everything else. */
    fun ranked(): List<ExtractorLink> = Engine.rank(links).sortedBy { Torrents.order(it) }.let { list ->
        // Settings → Debrid service → Torrent results (hide, order, limits).
        if (Debrid.active) DebridResults.arrange(list, Torrents::viaDebrid, Torrents::order) else list
    }

    /** Only torrents were found, and there's no debrid service to play them with. */
    val onlyTorrents: Boolean get() = finished && links.isEmpty() && skippedTorrents > 0

    fun cancel() {
        job?.cancel()
        listeners.clear()
    }
}
