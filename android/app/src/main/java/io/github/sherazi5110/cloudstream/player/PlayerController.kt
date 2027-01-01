package io.github.sherazi5110.cloudstream.player

import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lagradost.cloudstream3.LiveStreamLoadResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.USER_AGENT
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import io.github.sherazi5110.cloudstream.App
import io.github.sherazi5110.cloudstream.Engine
import io.github.sherazi5110.cloudstream.Library
import io.github.sherazi5110.cloudstream.LinkEvent
import io.github.sherazi5110.cloudstream.Playable
import io.github.sherazi5110.cloudstream.Preferred
import io.github.sherazi5110.cloudstream.Settings
import io.github.sherazi5110.cloudstream.SkipTimes
import io.github.sherazi5110.cloudstream.StreamProxy
import io.github.sherazi5110.cloudstream.WatchEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.libvlc.util.VLCVideoLayout

/** The one libVLC instance (it is heavy to create). A new subtitle style needs a new one ([restart]). */
object Vlc {
    @Volatile private var instance: LibVLC? = null
    /** The subtitle look [instance] was made with. */
    @Volatile var look: SubtitleStyle.Look? = null
        private set

    val lib: LibVLC
        get() = instance ?: synchronized(this) {
            instance ?: SubtitleStyle.current().let { l ->
                look = l
                LibVLC(App.context, arrayListOf(
                    "--http-reconnect",
                    // 1.5 s of buffer before playing (was 3 s): starts as quickly as the official app's player.
                    "--network-caching=1500",
                    "--audio-time-stretch", // keeps the pitch at other speeds
                    "--subsdec-encoding=UTF-8",
                ).apply { addAll(SubtitleStyle.vlcOptions(l)) })
            }.also { instance = it }
        }

    /** Drops the instance so the next player gets the current subtitle style (released after the players queued before). */
    fun restart() {
        val old = synchronized(this) { instance.also { instance = null } } ?: return
        VlcThread.run { old.release() }
    }
}

/** Zoom modes, the Linux player's names. */
enum class Zoom(val label: String, val scale: MediaPlayer.ScaleType) {
    FIT("Fit", MediaPlayer.ScaleType.SURFACE_BEST_FIT),
    FILL("Fill", MediaPlayer.ScaleType.SURFACE_FIT_SCREEN),
    STRETCH("Stretch", MediaPlayer.ScaleType.SURFACE_FILL),
    ORIGINAL("Original", MediaPlayer.ScaleType.SURFACE_ORIGINAL),
    WIDE("16:9", MediaPlayer.ScaleType.SURFACE_16_9),
    TV("4:3", MediaPlayer.ScaleType.SURFACE_4_3),
}

/**
 * One playback: finds sources (streamed in as the extension reports them), starts the best one,
 * falls back to the next source when one fails, and records progress for Continue Watching.
 * State is Compose state, so the screen simply reads it.
 */
class PlayerController(
    val api: MainAPI,
    val response: LoadResponse,
    val playable: Playable,
    chooseSource: Boolean,
    /** Live TV channel: no progress or history, no seeking. */
    live: Boolean = false,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val main = Handler(Looper.getMainLooper())
    /** The video engine playing now (ExoPlayer or VLC): Settings → Player → Player engine, Auto per source. */
    var engine by mutableStateOf(firstEngine(api))
        private set
    /** True while the engine opens a source: calls that would wait for it are skipped. */
    private val opening: Boolean get() = engine.opening
    /** Engines already tried on each source (a source that fails on one is tried on the next before giving up). */
    private val enginesTried = mutableMapOf<String, MutableSet<EngineKind>>()
    /** The engine the player menu pinned for this playback (null = Settings). */
    var pinnedEngine by mutableStateOf<EngineKind?>(null)
        private set

    val links = mutableStateListOf<ExtractorLink>()
    val subtitles = mutableStateListOf<SubtitleFile>()
    var searching by mutableStateOf(true)
    var searchError by mutableStateOf<String?>(null)
    var current by mutableStateOf<ExtractorLink?>(null)
    var started by mutableStateOf(false)
    var playing by mutableStateOf(false)
    /** The playing video's real size, e.g. "3840×2160" (null until it's known). */
    var measured by mutableStateOf<String?>(null)
    /** The video is taller than wide (a phone-filmed clip, a short): the "As the video" rotation turns to portrait. */
    var videoTall by mutableStateOf<Boolean?>(null)
    /** Set after the hardware decoder stalled on this title: decode in software from then on. */
    private var softwareDecode = false
    var buffering by mutableStateOf(true)
    var time by mutableLongStateOf(0L)
    var length by mutableLongStateOf(0L)
    var speed by mutableFloatStateOf(1f)
    /** Volume in percent: above 100 boosts quiet streams (libVLC amplifies up to 200). */
    var boost by mutableIntStateOf(Settings.volumeBoost)
        private set
    var zoom by mutableStateOf(runCatching { Zoom.valueOf(Settings.playerZoom) }.getOrDefault(Zoom.FIT))
    var selectedSubtitle by mutableStateOf<String?>(null)
    var error by mutableStateOf<String?>(null)
    /** Set when a stream that answers fine still doesn't play: what to send the developer (a problem in the app). */
    var appIssue by mutableStateOf<String?>(null)
    var ended by mutableStateOf(false)

    /** Auto-play waits for this; "Choose source" turns it off. */
    var autoPlay = !chooseSource
        private set
    private val tried = mutableSetOf<String>()
    private var startAt: Long = 0
    /** The last position that played, kept when a source fails or is switched. */
    private var lastGoodTime: Long = 0
    private var grace: Job? = null
    private var findJob: Job? = null
    private var watchdog: Job? = null
    private var saver: Job? = null
    val isLive = live || response is LiveStreamLoadResponse
    /** A Live TV channel's key in its list (for "Hide not working"). */
    private val channelKey: String? = if (api is io.github.sherazi5110.cloudstream.LiveApi)
        runCatching { org.json.JSONObject(response.url).optString("key").ifBlank { null } }.getOrNull() else null
    private var languagesApplied = false
    private var playCalledAt = 0L

    /** Intro/recap/credits times (anime, from AniSkip) and the one the playhead is in, if any. */
    var segments by mutableStateOf<List<SkipTimes.Segment>>(emptyList())
    var activeSegment by mutableStateOf<SkipTimes.Segment?>(null)
    private var segmentsRequested = false
    private val autoSkipped = mutableSetOf<SkipTimes.Segment>()

    val playables = Engine.playables(response)
    // In the same language only: anime lists every subbed episode, then every dubbed one, so the last subbed
    // episode went on to the first dubbed one.
    val next: Playable? = playables.indexOfFirst { it.data == playable.data && it.dub == playable.dub }
        .takeIf { it >= 0 }?.let { playables.getOrNull(it + 1) }?.takeIf { it.dub == playable.dub }

    init {
        Library.progress(api.name, playable.data)?.let { p ->
            if (Library.begun(p.position, p.duration) && p.position / p.duration <= 0.92) startAt = (p.position * 1000).toLong()
        }
        listen()
        findJob = scope.launch { findSources() }
        saver = scope.launch {
            while (true) { delay(10_000); if (playing) { save(); trakr?.tick(percent()) } }
        }
        // Some phones' hardware video decoders stall ("buffer deadlock"): the picture freezes while the player still
        // says it's playing. If the clock stops for 8 s, reload the same source at the same place, decoded in software.
        scope.launch {
            var last = -1L; var still = 0
            while (true) {
                delay(2_000)
                if (playing && !softwareDecode && !buffering && time > 0 && time == last) still++ else still = 0
                last = time
                if (still >= 4) {
                    still = 0; softwareDecode = true
                    App.toast("The video stalled: switching to software decoding")
                    current?.let { play(it, lastVariantUrl) }
                }
            }
        }
    }

    /** You paused it (a pause while it loads isn't being stuck). */
    private var heldPaused = false

    init {
        // Stopped to load mid-video and nothing came for 45 s (a connection the server dropped without saying so): the
        // player waited for ever. The same source is opened again from here, and if that's stuck too, the next one.
        scope.launch {
            var last = -1L; var still = 0; var reopened = false
            while (true) {
                delay(3_000)
                val torrent = current?.let { io.github.sherazi5110.cloudstream.Torrents.isTorrent(it) } == true
                if (time != last && time > 0 && !buffering) reopened = false
                val stuck = started && buffering && !heldPaused && !ended && error == null && !torrent && time == last
                last = time
                if (!stuck) { still = 0; continue }
                if (++still < 15 || !io.github.sherazi5110.cloudstream.App.online()) continue
                still = 0
                val link = current ?: continue
                android.util.Log.w("player", "${link.name}: no data for 45 s, ${if (reopened) "trying another" else "opening it again"}")
                if (!reopened) { reopened = true; App.toast("Stuck loading: connecting again…"); play(link, lastVariantUrl) }
                else if (!refreshSources()) failover()
            }
        }
    }

    private fun listen() {
        engine.listener = object : PlaybackEngine.Listener {
            override fun onPlaying() {
                // Next time (Continue Watching, Resume) this title starts with the same source.
                current?.takeIf { api !is io.github.sherazi5110.cloudstream.LiveApi }?.let { io.github.sherazi5110.cloudstream.LastSource.remember(api.name, response.url, it) }
                playing = true; buffering = false; started = true; error = null; watchdog?.cancel()
                channelKey?.let { io.github.sherazi5110.cloudstream.LiveTv.markWorking(it) }
                trakr?.playing(percent())
                if (!languagesApplied) { languagesApplied = true; main.postDelayed({ applyLanguages() }, 1500) }
                applyDelays()
                restoreTracks?.let { (a, sp) ->
                    restoreTracks = null
                    main.postDelayed({ if (a >= 0) setAudio(a); sp?.let { setSpu(it) } }, 1200)
                }
            }
            override fun onPaused() { playing = false; trakr?.paused(percent()) }
            override fun onBuffering(buffering: Boolean) {
                // A pause to load in the middle of playing (not the start, not right after a jump).
                if (buffering && !this@PlayerController.buffering && started && android.os.SystemClock.elapsedRealtime() - lastSeekAt > 4000) stalled()
                this@PlayerController.buffering = buffering
            }
            override fun onTime(ms: Long) {
                time = ms; if (ms > 0) lastGoodTime = ms
                if (buffering && playing) buffering = false
                updateSkip(ms)
            }
            override fun onLength(ms: Long) { length = ms; loadSegments() }
            override fun onEnded() { onEndReached() }
            override fun onError(message: String?) {
                message?.let { android.util.Log.w("player", "${engine.kind.label}: $it") }
                // Refused (403/401/410): the address has expired (they last minutes, and found sources
                // are kept up to 20), so ask the extension for a fresh one at once instead of trying other players.
                val refused = message != null && Regex("HTTP (401|403|410)").containsMatchIn(message)
                // A stream that played for a while and then stopped, with sources over 3 minutes old: its address most
                // likely ran out (NetMirror's last minutes), and so did the others found with it. Fresh ones, from here.
                val old = android.os.SystemClock.elapsedRealtime() - sourcesAt > 3 * 60_000
                val ranOut = started && lastGoodTime > 60_000 && old
                // Sources kept from an earlier search that fail before playing: the rest are as old, so ask again now
                // instead of trying each expired one in turn ("fails to load after a few minutes").
                val staleCache = !started && fromCache && old
                if ((refused || ranOut || staleCache) && refreshSources()) return
                failover()
            }
            override fun onVideoSize(width: Int, height: Int) {
                // The real picture size (extensions sometimes label a 4K file as 1080p): shown in the player and
                // remembered for the source list. With several qualities, Auto starts low: the playlist's best counts.
                measured = if (width > 0 && height > 0) "$width×$height" else null
                if (width > 0 && height > 0) videoTall = height > width
                val best = variants.mapNotNull { it.height }.maxOrNull()
                current?.let { l ->
                    if (best != null) io.github.sherazi5110.cloudstream.MeasuredQuality.remember(l.url, best * 16 / 9, best)
                    else io.github.sherazi5110.cloudstream.MeasuredQuality.remember(l.url, width, height)
                }
            }
        }
    }

    /** Subtitle and audio sync in milliseconds (positive = later). libVLC resets them with every source. */
    var subtitleDelay by mutableLongStateOf(0L)
        private set
    var audioDelay by mutableLongStateOf(0L)
        private set
    fun syncSubtitles(ms: Long) { subtitleDelay = ms.coerceIn(-600_000, 600_000); applyDelays() }
    fun syncAudio(ms: Long) { audioDelay = ms.coerceIn(-600_000, 600_000); applyDelays() }
    private fun applyDelays() {
        engine.setDelays(audioDelay, subtitleDelay)
    }

    /** Audio and subtitle track to pick again after [restyle] (subtitle null = a file, re-added by play). */
    private var restoreTracks: Pair<Int, Int?>? = null

    /**
     * Applies a new subtitle look: libVLC reads it only when it starts, so a new libVLC and player take over
     * and the source opens again where it was (like VLC for Android does after changing subtitle settings).
     * True when the player was replaced (a chosen subtitle file is then shown again by play).
     */
    fun restyle(): Boolean {
        // ExoPlayer (NetMirror and most extension streams) takes the new style at once, without reopening.
        (engine as? ExoEngine)?.let { if (!released) it.restyle(); return false }
        if (released || engine.kind != EngineKind.VLC || Vlc.look == SubtitleStyle.current()) return false
        val keep = if (started) audioTrack() to (if (selectedSubtitle == null) spuTrack() else null) else null
        val l = engine.view
        engine.release()
        Vlc.restart()
        engine = VlcEngine()
        listen()
        l?.let { attach(it) }
        val link = current ?: return true
        // Ended, or a torrent still joining (it plays on the new player when ready): nothing to reopen.
        if (ended || lastVariantUrl == null && io.github.sherazi5110.cloudstream.Torrents.isTorrent(link)) return true
        restoreTracks = keep
        replay(link, lastVariantUrl)
        return true
    }

    /** The cleaned-up subtitles settings changed: show the chosen subtitle file again with them. */
    fun reloadSubtitle() {
        if (released) return
        val sel = selectedSubtitle ?: return
        subtitles.firstOrNull { it.url == sel }?.let { addSubtitle(it); return }
        addedFiles.firstOrNull { it.first.absolutePath == sel }?.let { selectFile(it.first) }
    }

    /** These sources came from the 20-minute cache (or the search started on the title page). */
    private var fromCache = false
    /** When the extension was last asked again for fresh sources (0: not yet). */
    private var refreshedAt = 0L
    /** When these sources were found (cached ones count as old: they may be 20 minutes old). */
    private var sourcesAt = 0L

    private suspend fun findSources() {
        fromCache = Engine.cached(api, playable.data)
        sourcesAt = android.os.SystemClock.elapsedRealtime() - (if (fromCache) Engine.cachedAgeMs(api, playable.data) ?: 0L else 0L)
        Engine.links(api, playable.data).collect { event ->
            when (event) {
                is LinkEvent.Link -> {
                    val link = event.link
                    // Torrents play only with torrent streaming on (Settings → Metadata & integrations → Torrents); otherwise they're counted, to say so.
                    if (!torrentPlayable(link)) {
                        skippedTorrents++
                        return@collect
                    }
                    if (links.none { it.url == link.url }) { links.add(link); defaultFilter() }
                    // The source that last played this title starts as soon as it's found (Continue Watching, Resume).
                    if (autoPlay && current == null && io.github.sherazi5110.cloudstream.LastSource.find(api.name, response.url, listOf(link)) != null) {
                        App.toast("Continuing with ${link.name}")
                        play(link)
                    }
                    onNewLink()
                }
                // Added to the player when picked in the Subtitles menu.
                is LinkEvent.Subtitle -> if (subtitles.none { it.url == event.subtitle.url }) subtitles.add(event.subtitle)
                is LinkEvent.Done -> {
                    searching = false
                    event.error?.let { searchError = it.message ?: it.toString() }
                    // With a debrid service, first ask it which torrents are ready, so ⚡ Cached ones go first.
                    val hashes = if (io.github.sherazi5110.cloudstream.Debrid.active) links.filter { io.github.sherazi5110.cloudstream.Torrents.isTorrent(it) }.mapNotNull { io.github.sherazi5110.cloudstream.Debrid.hashOf(it.url) } else emptyList()
                    if (hashes.isEmpty()) startBest()
                    else scope.launch {
                        try { io.github.sherazi5110.cloudstream.Debrid.checkCached(hashes) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Throwable) {}
                        // Closed meanwhile: nothing to start.
                        if (released) return@launch
                        debridChecked++
                        startBest()
                        prepareDebrid()
                    }
                    if (links.isEmpty()) searchError = if (skippedTorrents > 0)
                        "Only torrent sources were found ($skippedTorrents). Sign in to a debrid service (Settings → Metadata & integrations → Debrid service) " +
                            "or turn on Settings → Metadata & integrations → Torrent streaming."
                    else searchError ?: "No sources found"
                }
            }
        }
    }

    /** Sources → Search all extensions / one extension: what that search is doing ("Searching 12 extensions…", "Found 8 in 3"). */
    var otherSearch by mutableStateOf<String?>(null)
    /** Which extension each source from another extension came from (by address); the rest are this title's own. */
    val sourceOf = androidx.compose.runtime.mutableStateMapOf<String, String>()
    /** The source list shows only this extension's sources (its chip); null = all. */
    var onlyFrom by mutableStateOf<String?>(null)
    fun extensionOf(link: ExtractorLink): String = sourceOf[link.url]
        // A Discover title's sources come from every extension: each extension is its own group.
        ?: (if (api is io.github.sherazi5110.cloudstream.DiscoverApi) io.github.sherazi5110.cloudstream.DiscoverApi.origin[link.url] else null)
        // A Stremio catalog's title gets streams from every Stremio add-on: each add-on is its own group.
        ?: if (api is io.github.sherazi5110.cloudstream.StremioApi) link.source.ifBlank { api.name } else api.name
    /** The chips were used: the list shows what you picked, not the default. */
    var filterChosen = false

    /** By default the list shows only the sources of the extension (or add-on) the title was opened from. */
    private fun defaultFilter() {
        if (filterChosen || onlyFrom != null) return
        val groups = links.map { extensionOf(it) }.distinct()
        if (groups.size > 1 && api.name in groups) onlyFrom = api.name
    }
    private var otherJob: kotlinx.coroutines.Job? = null

    /** Extensions that can be searched for this title from the source list (not this one, not WeTrakr/MDBList). */
    fun otherExtensions(): List<MainAPI> = Engine.providers().filter {
        it.name != api.name && it !is io.github.sherazi5110.cloudstream.WeTrakrApi && it !is io.github.sherazi5110.cloudstream.MdbListApi && it !is io.github.sherazi5110.cloudstream.DiscoverApi && it !is io.github.sherazi5110.cloudstream.LocalApi &&
            !io.github.sherazi5110.cloudstream.LiveTv.isTvType(it.supportedTypes.firstOrNull()?.name ?: "")
    }

    /**
     * Finds this title in [targets] (by name, then the same year and type), the same episode in each, and adds their
     * sources to the list as they come: no going back to change extensions when this one hasn't got it.
     */
    fun searchOthers(targets: List<MainAPI>) {
        otherJob?.cancel()
        if (targets.isEmpty()) return
        otherSearch = if (targets.size == 1) "Searching ${targets[0].name}…" else "Searching ${targets.size} extensions…"
        // One extension searched: show only its sources (its chip; All shows everything again). All of them: everything.
        onlyFrom = targets.singleOrNull()?.name
        filterChosen = true
        otherJob = scope.launch {
            val before = links.size
            kotlinx.coroutines.coroutineScope { targets.forEach { other -> launch { searchIn(Place(other.name, Place.Kind.EXTENSION, api = other)) } } }
            val found = links.size - before
            val from = links.drop(before).map { extensionOf(it) }.distinct()
            otherSearch = if (found == 0) "Not found in ${if (targets.size == 1) targets[0].name else "the other extensions"}"
                else "Found $found more in ${from.joinToString()}"
        }
    }

    /** Somewhere else to look for this title: an extension, a Stremio add-on, or all the Nuvio plugins. */
    data class Place(val name: String, val kind: Kind, val api: MainAPI? = null, val addon: io.github.sherazi5110.cloudstream.StremioAddons.Addon? = null) {
        enum class Kind { EXTENSION, ADDON, PLUGINS }
    }
    enum class PlaceState { SEARCHING, DONE, FAILED }
    /** How the search in each [Place] is going, by its name; not here: not searched yet. */
    val placeStates = androidx.compose.runtime.mutableStateMapOf<String, PlaceState>()

    private val series get() = playable.episode != null

    /** Everywhere this title can still be looked for, besides where it was opened from. */
    val places: List<Place> by lazy {
        // Discover asks every extension and add-on by itself.
        if (api is io.github.sherazi5110.cloudstream.DiscoverApi) return@lazy emptyList()
        val type = if (series) "series" else "movie"
        fun byImdb(a: io.github.sherazi5110.cloudstream.StremioAddons.Addon) = a.manifest.serves("stream", type, "tt1")
        // A Stremio catalog's own search already asks the add-ons and plugins. Else each is a place of its own, asked by
        // the title's IMDb id; an add-on with streams under ids of its own is searched by name, like an extension.
        val own = api is io.github.sherazi5110.cloudstream.StremioApi
        val extensions = otherExtensions().filter { it !is io.github.sherazi5110.cloudstream.StremioApi || !own && !byImdb(it.addon) && it.addon.manifest.resources.any { r -> r.name == "stream" } }
            .filter { e -> e.supportedTypes.any { it != com.lagradost.cloudstream3.TvType.NSFW } }
        val addons = if (own) emptyList() else io.github.sherazi5110.cloudstream.StremioAddons.enabled().filter(::byImdb)
        val plugins = !own && io.github.sherazi5110.cloudstream.NuvioPlugins.active(series).isNotEmpty()
        (extensions.map { Place(it.name, Place.Kind.EXTENSION, api = it) } + addons.map { Place(it.manifest.name, Place.Kind.ADDON, addon = it) } +
            (if (plugins) listOf(Place("Nuvio plugins", Place.Kind.PLUGINS)) else emptyList())).filter { it.name != api.name }.distinctBy { it.name }
    }

    /** Looks for this title in [where], all at once; their sources join the list as they come. */
    fun look(where: List<Place>) {
        where.filter { placeStates[it.name] != PlaceState.SEARCHING }.forEach { p ->
            placeStates[p.name] = PlaceState.SEARCHING
            placeJobs += scope.launch { searchIn(p) }
        }
    }
    private val placeJobs = mutableListOf<Job>()
    private var imdb: kotlinx.coroutines.Deferred<String?>? = null

    /** This title's IMDb id, which add-ons and plugins know titles by (looked up once). */
    private suspend fun imdbId(): String? = (imdb ?: scope.async(Dispatchers.IO) {
        runCatching { io.github.sherazi5110.cloudstream.Metadata.details(response)?.imdbId?.takeIf { it.startsWith("tt") } }.getOrNull()
    }.also { imdb = it }).await()

    private suspend fun searchIn(place: Place) {
        placeStates[place.name] = PlaceState.SEARCHING
        // From any thread: the list itself is only touched on the main one.
        fun link(link: ExtractorLink) { scope.launch {
            if (!torrentPlayable(link) || links.any { it.url == link.url }) return@launch
            sourceOf[link.url] = place.name; links.add(link); onNewLink()
        } }
        fun subtitle(s: SubtitleFile) { scope.launch { if (subtitles.none { it.url == s.url }) subtitles.add(s) } }
        val ok = try {
            withContext(Engine.dispatcher) {
                kotlinx.coroutines.withTimeoutOrNull(if (place.kind == Place.Kind.PLUGINS) 90_000 else 60_000) {
                    val other = place.api
                    if (other != null) matchIn(other)?.let { p ->
                        Engine.links(other, p.data).transformWhile { e -> emit(e); e !is LinkEvent.Done }.collect { e ->
                            if (e is LinkEvent.Link) link(e.link) else if (e is LinkEvent.Subtitle) subtitle(e.subtitle)
                        }
                    } else imdbId()?.let { id ->
                        val season = playable.season ?: 1; val type = if (series) "series" else "movie"
                        if (place.addon != null) io.github.sherazi5110.cloudstream.addonStreams(place.addon, type, if (series) "$id:$season:${playable.episode}" else id, ::link)
                        else io.github.sherazi5110.cloudstream.NuvioPlugins.links(io.github.sherazi5110.cloudstream.NuvioPlugins.Title(id, null, series, season.takeIf { series }, playable.episode), ::subtitle, ::link)
                    }
                    true
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Throwable) { null }
        placeStates[place.name] = if (ok == null) PlaceState.FAILED else PlaceState.DONE
    }

    /** "Look again": every source is forgotten and asked for afresh, in the same places. */
    fun lookAgain() {
        if (current != null) return
        val again = places.filter { it.name in placeStates }
        placeJobs.forEach { it.cancel() }; placeJobs.clear(); placeStates.clear(); findJob?.cancel()
        Engine.forget(api, playable.data)
        links.clear(); sourceOf.clear(); tried.clear(); enginesTried.clear(); skippedTorrents = 0
        searching = true; searchError = null
        findJob = scope.launch { findSources() }
        look(again)
    }

    /** A source that's still starting is given up: back to choosing one. */
    fun stopStarting() {
        if (started || released) return
        autoPlay = false
        grace?.cancel(); watchdog?.cancel(); mastersJob?.cancel(); closeTorrent()
        current = null; error = null; debridStatus = null; buffering = true
        // The engine may be opening it: a new one, so it can't start playing behind the list.
        val view = engine.view
        engine.release()
        engine = firstEngine(api)
        listen()
        view?.let { attach(it) }
    }

    /** This title (and episode) in [other]: the search result with the same name, year and kind; null when unsure. */
    private suspend fun matchIn(other: MainAPI): Playable? {
        val series = playable.episode != null
        val results = other.search(response.name, 1)?.items.orEmpty()
        val want = norm(response.name)
        val year = response.year
        val best = results.filter { norm(it.name) == want || norm(it.name).removePrefix("the") == want.removePrefix("the") }
            .filter { r -> val y = yearOf(r); year == null || y == null || kotlin.math.abs(y - year) <= 1 }
            .filter { r -> r.type == null || (r.type in setOf(com.lagradost.cloudstream3.TvType.Movie, com.lagradost.cloudstream3.TvType.AnimeMovie)) != series }
            .firstOrNull() ?: return null
        val loaded = io.github.sherazi5110.cloudstream.Titles.load(other, best.url) ?: return null
        val list = Engine.playables(loaded)
        return if (!series) list.firstOrNull()
        else list.firstOrNull { it.episode == playable.episode && (it.season ?: 1) == (playable.season ?: 1) }
    }

    private fun norm(s: String) = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD)
        .replace(Regex("\\(\\d{4}\\)|[^a-z0-9]"), "")

    private fun yearOf(r: com.lagradost.cloudstream3.SearchResponse): Int? = when (r) {
        is com.lagradost.cloudstream3.MovieSearchResponse -> r.year
        is com.lagradost.cloudstream3.TvSeriesSearchResponse -> r.year
        is com.lagradost.cloudstream3.AnimeSearchResponse -> r.year
        else -> null
    }

    /** Best first: closest to the preferred quality without going over it; torrents after direct links. */
    fun ranked(): List<ExtractorLink> = Engine.rank(links.toList()).sortedBy { torrentOrder(it) }.let { list ->
        // Settings → Debrid service → Torrent results (hide, order, limits).
        if (io.github.sherazi5110.cloudstream.Debrid.active) io.github.sherazi5110.cloudstream.DebridResults.arrange(list, ::viaDebrid, ::torrentOrder) else list
    }

    /** Torrents play with torrent streaming on, or through a debrid service. */
    private fun torrentPlayable(link: ExtractorLink) = !io.github.sherazi5110.cloudstream.Torrents.isTorrent(link) || io.github.sherazi5110.cloudstream.Torrents.enabled || io.github.sherazi5110.cloudstream.Debrid.active && io.github.sherazi5110.cloudstream.Debrid.hashOf(link.url) != null

    /** The debrid service turned a torrent down (not ready there, or signed out) during this playback. */
    private var debridRefused = false

    /** Torrents the debrid service handles: magnet links with an info hash (a .torrent file address has none). */
    private fun viaDebrid(link: ExtractorLink) = io.github.sherazi5110.cloudstream.Debrid.active && io.github.sherazi5110.cloudstream.Torrents.isTorrent(link) && io.github.sherazi5110.cloudstream.Debrid.hashOf(link.url) != null

    /** Direct links first; with a debrid service its ⚡ cached torrents count as direct, unknown ones next, not-ready last. */
    private fun torrentOrder(l: ExtractorLink): Int {
        if (!io.github.sherazi5110.cloudstream.Torrents.isTorrent(l)) return 0
        if (!viaDebrid(l)) return 2
        return when (io.github.sherazi5110.cloudstream.Debrid.hashOf(l.url)?.let { io.github.sherazi5110.cloudstream.Debrid.isCached(it) }) { true -> 0; null -> 1; false -> 2 }
    }

    /**
     * Prepare links (Settings → Debrid service): the next ⚡ cached torrents get their stream address in the
     * background, so choosing one, or moving on when a source fails, starts at once. Only ready ones: preparing
     * adds the torrent to the account, and services limit how many links are made in a while.
     */
    private fun prepareDebrid() {
        val n = io.github.sherazi5110.cloudstream.Settings.debridPrepare
        if (n <= 0) return
        scope.launch {
            kotlinx.coroutines.delay(3_000)
            val picks = ranked().filter { viaDebrid(it) && torrentOrder(it) == 0 && it.url !in tried && it.url != current?.url }.take(n)
            for (l in picks) {
                if (released) return@launch
                runCatching {
                    io.github.sherazi5110.cloudstream.Debrid.resolve(l.url, io.github.sherazi5110.cloudstream.Debrid.Want(season = playable.season, episode = playable.episode))
                }.onSuccess { io.github.sherazi5110.cloudstream.Debrid.note("prepared ${l.name.lineSequence().firstOrNull().orEmpty()}") }
                    .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
            }
        }
    }

    /** Bumped when the debrid service said which torrents are cached (the sources list shows ⚡ Cached). */
    var debridChecked by mutableIntStateOf(0)
        private set
    /** What the debrid service is doing for the torrent being started ("Adding it to TorBox…"), else null. */
    var debridStatus by mutableStateOf<String?>(null)
        private set

    /** Torrent sources left out because torrent streaming is off. */
    private var skippedTorrents = 0
    /** While a torrent connects and buffers: peers, speed, how much of the start is there. */
    var torrentStatus by mutableStateOf<io.github.sherazi5110.cloudstream.Torrents.Status?>(null)
        private set
    private var torrentJob: Job? = null
    private var openTorrent: String? = null

    private fun closeTorrent() {
        torrentJob?.cancel()
        torrentStatus = null
        openTorrent?.let { uri -> openTorrent = null; Thread { io.github.sherazi5110.cloudstream.Torrents.close(uri) }.start() }
    }

    /**
     * Like the official app: while the extension is still finding links nothing starts, so the best of all of
     * them plays (starting with an early, weaker link made extensions that ask many sites at once, such as
     * Eclipsia, fail over from link to link). "Play now (N)" on the loading screen starts at once, like the
     * official "Skip loading (N)"; the search itself ends after Settings → Player → Wait for sources.
     */
    private fun onNewLink() = Unit

    /** Starts by itself only with a source in your language (Settings → Player); set by the screen. */
    var languageOnly = false
    /** None of the sources is in your language: the screen shows them all. */
    var noneInLanguage by mutableStateOf(false)
        private set

    private fun startBest() {
        if (!autoPlay || current != null) return
        val list = ranked()
        val best = (if (languageOnly) list.firstOrNull { Engine.inYourLanguage(it) } else null) ?: list.firstOrNull() ?: return
        if (languageOnly && !Engine.inYourLanguage(best)) { autoPlay = false; noneInLanguage = true } else play(best)
    }

    fun stopAutoPlay() { autoPlay = false; grace?.cancel() }

    /** Starts [link], keeping the current position when switching sources mid-playback. */
    /** The qualities inside the current HLS source (empty when it has one), and the one pinned (null = automatic). */
    var variants by mutableStateOf<List<HlsVariants.Variant>>(emptyList())
        private set
    var variant by mutableStateOf<HlsVariants.Variant?>(null)
        private set
    private var master: HlsVariants.Master? = null
    private var mastersJob: Job? = null

    /** Pins a quality of the current source ([v] null = automatic), keeping the position. */
    fun setQuality(v: HlsVariants.Variant?) {
        val link = current ?: return
        val m = master ?: return
        scope.launch {
            val target = when {
                v == null -> null
                !m.separateAudio -> v.url
                else -> withContext(Dispatchers.IO) {
                    // The audio is separate: a master with only this quality, so it keeps its sound.
                    val headers = headersOf(link)
                    val proxied = true // through the local proxy, like every HLS source (see play())
                    val text = HlsVariants.single(m, v) { if (proxied) StreamProxy.wrap(it, headers) else it }
                    val file = java.io.File(App.context.cacheDir, "quality-${v.url.hashCode()}.m3u8").apply { writeText(text) }
                    Uri.fromFile(file).toString()
                }
            }
            variant = v
            replay(link, target)
        }
    }

    private fun headersOf(link: ExtractorLink) = buildMap {
        putAll(link.headers)
        if (link.referer.isNotBlank() && keys.none { it.equals("Referer", true) }) put("Referer", link.referer)
    }

    /** Reads an HLS source's master playlist for its qualities (in the background; nothing waits for it). */
    private fun loadVariants(link: ExtractorLink) {
        mastersJob?.cancel()
        master = null; variants = emptyList(); variant = null
        if (!(link.isM3u8 || link.url.substringBefore('?').endsWith(".m3u8") || link.url.startsWith("data:", true))) return
        mastersJob = scope.launch {
            val m = withContext(Dispatchers.IO) {
                io.github.sherazi5110.cloudstream.DataUrl.decode(link.url)?.let { text ->
                    return@withContext runCatching { HlsVariants.parse(text, link.referer.ifBlank { "https://localhost/" }) }.getOrNull()
                }
                runCatching {
                    val request = okhttp3.Request.Builder().url(link.url).apply {
                        headersOf(link).forEach { (k, v) -> header(k, v) }
                        if (headersOf(link).keys.none { it.equals("User-Agent", true) }) header("User-Agent", USER_AGENT)
                    }.build()
                    com.lagradost.cloudstream3.app.baseClient.newCall(request).execute().use { r ->
                        if (!r.isSuccessful) null else HlsVariants.parse(r.body.string().take(512 * 1024), r.request.url.toString())
                    }
                }.getOrNull()
            }
            if (current?.url == link.url && m != null) { master = m; variants = m.variants }
        }
    }

    /** Set by [replay] for the next [play]: open the source paused. */
    private var reopenPaused = false

    /** Plays the current source again (a quality, sound, subtitle style or engine change): paused stays paused. */
    private fun replay(link: ExtractorLink, variantUrl: String?) {
        reopenPaused = started && !playing && !ended && error == null
        play(link, variantUrl)
    }

    /** Starts [link] ([variantUrl]: one of its qualities instead), keeping the position when switching mid-playback. */
    fun play(link: ExtractorLink, variantUrl: String? = null) {
        val startPaused = reopenPaused.also { reopenPaused = false }
        heldPaused = startPaused
        // About the stream before this one.
        slowWarning = false
        if (variantUrl == null && openTorrent != null && openTorrent != link.url) closeTorrent()
        if (variantUrl == null) debridStatus = null
        // A torrent with a debrid service: the service gives a normal HTTPS link for the video, played like any source.
        if (variantUrl == null && viaDebrid(link)) {
            grace?.cancel(); watchdog?.cancel()
            // The last source's qualities don't belong to this one (a debrid link is a single file).
            mastersJob?.cancel(); master = null; variants = emptyList(); variant = null
            current = link
            tried += link.url
            error = null; ended = false; buffering = true
            torrentJob?.cancel()
            // Until the service answers there's no stream address (a failure then moves on to the next source).
            lastVariantUrl = null
            debridStatus = "Asking ${io.github.sherazi5110.cloudstream.Debrid.kind?.label ?: "the debrid service"}…"
            torrentJob = scope.launch {
                val direct = runCatching {
                    io.github.sherazi5110.cloudstream.Debrid.resolve(link.url, io.github.sherazi5110.cloudstream.Debrid.Want(season = playable.season, episode = playable.episode)) { step ->
                        scope.launch { if (current?.url == link.url) debridStatus = step }
                    }
                }
                if (current?.url != link.url) return@launch
                debridStatus = null
                direct.onSuccess { url -> play(link, url) }.onFailure { e ->
                    if (e is kotlinx.coroutines.CancellationException) return@onFailure
                    if (e is io.github.sherazi5110.cloudstream.Debrid.Problem && (e.notCached || e.signedOut)) debridRefused = true
                    io.github.sherazi5110.cloudstream.Debrid.note("${link.name}: ${e.message}")
                    App.toast(e.message ?: "The debrid service couldn't play this torrent")
                    failover()
                }
            }
            return
        }
        // A torrent: join it and buffer its start, then play it from this device's own little server.
        if (variantUrl == null && io.github.sherazi5110.cloudstream.Torrents.isTorrent(link)) {
            grace?.cancel(); watchdog?.cancel()
            current = link
            tried += link.url
            error = null; ended = false; buffering = true
            openTorrent = link.url
            torrentJob?.cancel()
            torrentJob = scope.launch {
                val local = runCatching { io.github.sherazi5110.cloudstream.Torrents.open(link.url) { st -> torrentStatus = st } }
                if (current?.url != link.url) return@launch
                local.onSuccess { url -> play(link, url) }.onFailure { e ->
                    if (e is kotlinx.coroutines.CancellationException) return@onFailure
                    torrentStatus = null
                    App.toast("Torrent: ${e.message}")
                    failover()
                }
            }
            return
        }
        grace?.cancel()
        if (askingEngine) { waiting = link to variantUrl; current = link; buffering = false; return }
        lastVariantUrl = variantUrl
        playCalledAt = android.os.SystemClock.elapsedRealtime()
        // Switching or reloading a source goes on from where it was, even after it failed (the clock then reads 0).
        val keep = lastGoodTime.takeIf { it > 0 } ?: startAt
        if (variantUrl == null && (current?.url != link.url || variant != null)) loadVariants(link.also { current = it })
        current = link
        matchSurface(link)
        tried += link.url
        error = null
        ended = false
        buffering = true
        val headers = buildMap {
            putAll(link.headers)
            if (link.referer.isNotBlank() && keys.none { it.equals("Referer", true) }) put("Referer", link.referer)
            if (keys.none { it.equals("User-Agent", true) }) put("User-Agent", USER_AGENT)
        }
        val source = (variantUrl ?: link.url).removeSuffix(io.github.sherazi5110.cloudstream.LiveApi.EXPIRED_MARK)
        // HLS (not Live TV) always goes through the local proxy: libVLC's own HTTP/2 client gave up on servers that
        // reset streams ("http demux: local stream error: Stream closed", then "cannot peek" and the video stopped),
        // while OkHttp retries and reuses connections; the proxy also fixes disguised video segments.
        val hls = api !is io.github.sherazi5110.cloudstream.LiveApi && !source.startsWith("file:") &&
            (link.isM3u8 || source.substringBefore('?').endsWith(".m3u8", true))
        // A playlist given inline (data: address, e.g. NetMirror): only the proxy can serve it to libVLC.
        val inline = source.startsWith("data:", true)
        val headersNeedProxy = inline || headers.keys.any { !it.equals("Referer", true) && !it.equals("User-Agent", true) }
        // The engine for this source (Settings → Player → Player engine; Auto: ExoPlayer for extension streams).
        val kind = engineFor(link, source)
        if (engine.kind != kind) switchTo(kind)
        enginesTried.getOrPut(link.url) { mutableSetOf() } += kind
        // VLC fetches through the local proxy (headers, cookies, DNS over HTTPS, disguised segments, inline
        // playlists); a source that failed through it is tried once directly with VLC. ExoPlayer fetches itself,
        // with the app's network client, like the official app.
        val viaProxyForHls = kind != EngineKind.EXO && hls && !headersNeedProxy && link.url !in directTried
        proxiedOnlyForHls = viaProxyForHls
        // A Live TV server with an expired (but genuine) certificate: through the local proxy, which accepts it.
        val expiredOk = link.name == io.github.sherazi5110.cloudstream.LiveApi.EXPIRED
        val needsProxy = expiredOk || kind != EngineKind.EXO && (viaProxyForHls || headersNeedProxy)
        // Building the proxied playlist (and its addresses) isn't for the main thread: it froze the app for over a minute.
        val dash = link.type == ExtractorLinkType.DASH || source.substringBefore('?').endsWith(".mpd", true)
        io.github.sherazi5110.cloudstream.CrashReport.playing("${api.name}: ${response.name} (${playable.label}); source ${link.name} [${link.type}] from " +
            "${runCatching { Uri.parse(link.url).host }.getOrNull() ?: "?"} · ${kind.label}", link.url, kind.name)
        io.github.sherazi5110.cloudstream.GlitchReport.step("Playing source ${link.name} [${link.type}] from ${runCatching { Uri.parse(link.url).host }.getOrNull() ?: "?"}" +
            (variant?.let { " at ${it.label}" } ?: "") + " with ${kind.label}")
        if (inline) io.github.sherazi5110.cloudstream.DataUrl.decode(source)?.let { t ->
            android.util.Log.i("player", "Inline playlist from ${link.name} (first lines):\n" + t.lineSequence().take(12).joinToString("\n"))
        }
        val opened = engine
        scope.launch {
            val url = if (source.startsWith("file:") || !needsProxy) source
                else withContext(Dispatchers.Default) { StreamProxy.wrap(source, headers, expiredOk) }
            // A TV address that only redirects to a live playlist (Samsung TV Plus, Plex): ExoPlayer must be told.
            val liveHls = !hls && !inline && api is io.github.sherazi5110.cloudstream.LiveApi &&
                io.github.sherazi5110.cloudstream.LiveTv.isHls(source, headers)
            if (engine !== opened || current?.url != link.url || released) return@launch
            val ahead = bufferAheadMs(variantUrl)
            engine.open(OpenRequest(
                url = url, original = source, headers = headers, proxied = needsProxy, startMs = keep,
                hls = hls || inline || liveHls, dash = dash, softwareDecode = softwareDecode,
                bufferAheadMs = ahead, startBufferMs = Settings.startBufferMs, bufferMemoryMb = bufferMemoryMb(),
                levelAudio = Settings.levelAudio, passthrough = Settings.passthrough, volume = boost, rate = speed,
                zoom = zoom, hdrSurface = hdrSurface, live = isLive,
                drm = (link as? com.lagradost.cloudstream3.utils.DrmExtractorLink)?.let { d ->
                    Drm(java.util.UUID(d.uuid.toLongs { m, l -> m }, d.uuid.toLongs { _, l -> l }), d.kid, d.key, d.kty, d.licenseUrl, d.keyRequestParameters)
                },
                audioFiles = link.audioTracks.map { it.url to (it.headers ?: emptyMap()) },
                startPaused = startPaused,
            ))
        }
        // A source that hasn't started after 25 s (dead host, endless redirect) gives way to the next one;
        // a TV channel after 12 s (it has nothing else to wait for).
        watchdog?.cancel()
        if (!started) watchdog = scope.launch {
            delay(if (api is io.github.sherazi5110.cloudstream.LiveApi) 12_000 else if (io.github.sherazi5110.cloudstream.Torrents.isTorrent(link)) 60_000 else 25_000)
            if (!started && current?.url == link.url) failover()
        }
        selectedSubtitle?.let { url ->
            subtitles.firstOrNull { it.url == url }?.let { addSubtitle(it) }
                ?: addedFiles.firstOrNull { it.first.absolutePath == url }?.let { selectFile(it.first) }
        }
    }

    /** Shows an already added subtitle file again (a new source starts without it). */
    fun selectFile(file: java.io.File) {
        selectedSubtitle = file.absolutePath
        showSubtitle(file.absolutePath, null)
    }

    /** Adds a subtitle file to the player: cleaned first (Subtitle style: captions, ads, capitals) when it is SRT/VTT. */
    private fun showSubtitle(source: String, headers: Map<String, String>?) {
        stopLiveTranslation()
        val direct = if (source.startsWith("/")) Uri.fromFile(java.io.File(source))
            else headers?.takeIf { it.isNotEmpty() }?.let { Uri.parse(StreamProxy.wrap(source, it)) } ?: Uri.parse(source)
        val clean = SubtitleStyle.currentClean()
        if (!clean.active) { engine.addSubtitle(direct); return }
        val wanted = selectedSubtitle
        scope.launch {
            val file = runCatching { cleanedFile(source, headers, clean) }
                .onFailure { android.util.Log.w("StreamGoat", "subtitle clean-up failed", it) }.getOrNull()
            if (selectedSubtitle != wanted) return@launch // something else was picked meanwhile
            val uri = file?.let { Uri.fromFile(it) } ?: direct
            engine.addSubtitle(uri)
        }
    }

    /** [source] cleaned with [c], cached; null when it isn't a text subtitle file (left to libVLC as it is). */
    private suspend fun cleanedFile(source: String, headers: Map<String, String>?, c: SubtitleStyle.Clean): java.io.File? = withContext(Dispatchers.IO) {
        val dir = java.io.File(App.context.cacheDir, "subtitles").apply { mkdirs() }
        val prefix = "c-${source.hashCode().toUInt()}-${c.key}."
        dir.listFiles()?.firstOrNull { it.name.startsWith(prefix) && it.length() > 0 }?.let { return@withContext it }
        val bytes = when {
            source.startsWith("/") -> java.io.File(source).readBytes()
            source.startsWith("file:") -> java.io.File(Uri.parse(source).path!!).readBytes()
            else -> {
                val h = headers ?: listOfNotNull(current?.referer?.takeIf { it.isNotBlank() }?.let { "Referer" to it }).toMap()
                val r = com.lagradost.cloudstream3.app.get(source, headers = h, timeout = 20)
                if (!r.isSuccessful) throw java.io.IOException("HTTP ${r.code}")
                r.body.bytes()
            }
        }
        val text = SubtitleStyle.decode(bytes)
        if (!text.contains("-->")) return@withContext null
        val out = SubtitleStyle.clean(text, c)
        val ext = if (out.trimStart().startsWith("WEBVTT")) "vtt" else if (out === text) "ass" else "srt"
        java.io.File(dir, prefix + ext).apply { writeText(out) }
    }

    /**
     * libVLC also reports "end reached" when a source fails to open or drops mid-way. Only a real end
     * (close to the length) finishes the episode; otherwise it's a failed source, like Android's player.
     */
    private fun onEndReached() {
        // A late event from the media that was just replaced (a source picked by hand): the player is
        // already opening the new one, so it isn't "ended". Ignore it.
        if (opening || !engine.reallyEnded() && android.os.SystemClock.elapsedRealtime() - playCalledAt < 5_000) return
        val len = length
        val t = time
        playing = false
        // Some hosts send a short "error" clip instead of failing; a real episode is longer than 3 minutes.
        if (started && !isLive && len >= 180_000 && t >= len - maxOf(20_000L, len / 20)) {
            ended = true
            save(finished = true)
        } else failover()
    }

    /** Skips to the next source not tried yet ("Next source" on the loading screen). */
    fun nextSource() = failover()

    /**
     * Forgets the found sources and asks the extension again; playing goes on from where it was. At most every 3
     * minutes (a long film can outlive several addresses), so a source that's simply broken can't make it loop.
     */
    private fun refreshSources(): Boolean {
        val now = android.os.SystemClock.elapsedRealtime()
        if (api is io.github.sherazi5110.cloudstream.LiveApi || refreshedAt != 0L && now - refreshedAt < 3 * 60_000) return false
        refreshedAt = now
        Engine.forget(api, playable.data)
        links.clear(); tried.clear(); enginesTried.clear(); current = null
        searching = true; error = null
        App.toast("Those sources expired; looking again…")
        findJob?.cancel()
        findJob = scope.launch { findSources() }
        return true
    }

    /** A source failed: try the next untried one, like the Linux player. */
    private fun failover() {
        val cur = current
        // A debrid link that failed isn't handed out again (the service is asked afresh next time).
        if (cur != null && viaDebrid(cur)) lastVariantUrl?.let { io.github.sherazi5110.cloudstream.Debrid.forget(it) }
        // The same source on the next engine before giving up on it (Auto, or the engine picked failed).
        if (cur != null && (!io.github.sherazi5110.cloudstream.Torrents.isTorrent(cur) || viaDebrid(cur) && lastVariantUrl != null)) {
            val tried = enginesTried[cur.url].orEmpty()
            fallbackOrder().firstOrNull { it !in tried }?.let { nextKind ->
                android.util.Log.w("player", "${cur.name}: ${engine.kind.label} couldn't play it, trying ${nextKind.label}")
                App.toast("${engine.kind.label} couldn't play it: trying ${nextKind.label}")
                forcedEngine = nextKind
                play(cur, lastVariantUrl)
                return
            }
        }
        if (cur != null && proxiedOnlyForHls && directTried.add(cur.url)) {
            android.util.Log.w("player", "${cur.name}: failed through the proxy, trying it directly")
            play(cur, lastVariantUrl)
            return
        }
        forcedEngine = null
        // After a debrid service said a torrent isn't ready, other torrents it can't vouch for aren't tried one after
        // another (each would be added to the account): only direct links and ⚡ cached ones.
        val next = ranked().firstOrNull { it.url !in tried && (!debridRefused || torrentOrder(it) == 0) }
        if (next != null) {
            App.toast("${current?.name ?: "Source"} failed, trying ${next.name}")
            play(next)
        } else if (fromCache && refreshSources()) {
            // Every remembered source failed: they've probably expired. Asked the extension again, once.
        } else {
            // A TV channel has one stream: find out what stops it (an expired certificate, no answer…) and say so.
            if (api is io.github.sherazi5110.cloudstream.LiveApi) {
                val first = links.firstOrNull { it.name != io.github.sherazi5110.cloudstream.LiveApi.PLAIN } ?: current
                error = "Checking why ${response.name} doesn't play…"
                if (first != null) scope.launch {
                    val why = io.github.sherazi5110.cloudstream.LiveTv.diagnose(first.url, first.headers)
                    if (why == null) {
                        // The stream answers like a stream, yet the player couldn't play it: likely the app's fault, not the link's.
                        error = "${response.name}'s stream is online, but the player couldn't play it. This looks like a problem in Stream Goat, not the channel."
                        appIssue = buildString {
                            appendLine("Live TV channel that answers but doesn't play")
                            appendLine("Channel: ${response.name}")
                            appendLine("Address: ${first.url.take(300)}")
                            if (first.headers.isNotEmpty()) appendLine("Headers sent: ${first.headers.keys.joinToString()}")
                            appendLine("Addresses tried: ${tried.size}")
                        }
                    } else {
                        error = io.github.sherazi5110.cloudstream.LiveTv.failureMessage(response.name, first.url, first.headers,
                            plainTried = tried.any { it.startsWith("http://") } && first.url.startsWith("https://"))
                        // A broken link: "Hide not working" then leaves it out of the list too.
                        channelKey?.let { io.github.sherazi5110.cloudstream.LiveTv.markNotWorking(it, why) }
                    }
                }
            } else error = "This source can't be played. Pick another one in Sources."
            buffering = false
        }
    }

    /** Picks the audio and subtitle languages from Settings → Player, once per playback. */
    private fun applyLanguages() {
        if (opening) { languagesApplied = false; return } // a source switch is under way: on its Playing event
        // What you picked in this show's earlier episodes comes first.
        val (audioDone, subsDone) = applyRemembered()
        if (subsDone) onlineTried = true
        // Your first language, and only without it your second…
        if (!audioDone) Preferred.pick(audioTracks().filter { it.id != -1 }, Preferred.languages(Settings.audioLanguage)) { it.name }?.let { setAudio(it.id) }
        val subs = Settings.subtitleLanguage.split(',').map { it.trim() }.filter { it.isNotBlank() }
        if (selectedSubtitle != null || subsDone) return
        when (Settings.subtitleStart) {
            "OFF" -> { if (spuTrack() != -1) setSpu(-1); return }
            "VIDEO" -> return
        }
        if (subs.isEmpty()) return
        val OS = io.github.sherazi5110.cloudstream.OnlineSubtitles
        // Your languages in order: the first one found wins (in the video, else the source's files), then the next.
        val embeddedTracks = spuTracks().filter { it.id != -1 }
        for (w in subs) {
            embeddedTracks.firstOrNull { t -> Preferred.speaks(t.name, w) }
                ?.let { setSpu(it.id); return }
            subtitles.firstOrNull { OS.matches(it.lang, w) || Preferred.speaks(it.lang, w) }?.let { addSubtitle(it); return }
        }
        // None of them here: OpenSubtitles (once per playback), again in your order.
        if (onlineTried || isLive || !Settings.subtitleOnline) return
        onlineTried = true
        scope.launch {
            val found = runCatching { OS.search(OS.query(response, playable.season, playable.episode)) }.getOrNull().orEmpty()
            if (selectedSubtitle != null) return@launch
            subs.firstNotNullOfOrNull { w -> found.firstOrNull { OS.matches(it.language, w) } }?.let { addOnlineSubtitle(it) }
        }
    }

    /** OpenSubtitles was asked already for this playback (auto-load). */
    private var onlineTried = false

    /** A subtitle file downloaded from the internet (OpenSubtitles) or translated. */
    /** Downloads an OpenSubtitles result and shows it (lives as long as the player, not the menu it was picked in). */
    fun addOnlineSubtitle(r: io.github.sherazi5110.cloudstream.OnlineSubtitles.Result) {
        App.toast("Downloading ${r.languageName} subtitles…")
        scope.launch {
            runCatching { io.github.sherazi5110.cloudstream.OnlineSubtitles.download(r) }
                .onSuccess { addSubtitleFile(it, r.languageName) }
                .onFailure { e -> if (e !is kotlinx.coroutines.CancellationException) App.toast("Couldn't download the subtitles: ${e.message}") }
        }
    }

    fun addSubtitleFile(file: java.io.File, name: String = file.name) {
        selectedSubtitle = file.absolutePath
        addedFiles += file to name
        showSubtitle(file.absolutePath, null)
    }

    /** "English → Urdu" while the subtitles in the video are translated as they show (ExoPlayer). */
    var liveTranslation by mutableStateOf<String?>(null)
        private set
    private fun stopLiveTranslation() { (engine as? ExoEngine)?.liveTranslate = null; liveTranslation = null }

    /** Subtitle files added during this playback (online, translated), with their names. */
    val addedFiles = mutableStateListOf<Pair<java.io.File, String>>()
    var translating by mutableStateOf<String?>(null)
        private set

    /** What "Translate subtitles" starts from: the subtitles showing, else the first ones on offer. */
    fun translateSourceName(): String? {
        val sel = selectedSubtitle
        // Subtitles in the video (ExoPlayer): translated as they show.
        if (sel == null && engine is ExoEngine) spuTracks().firstOrNull { it.id != -1 && it.id == spuTrack() }?.let { return it.name }
        addedFiles.firstOrNull { it.first.absolutePath == sel }?.let { return it.second }
        subtitles.firstOrNull { it.url == sel }?.let { return it.lang }
        return subtitles.firstOrNull()?.lang ?: addedFiles.firstOrNull()?.second
    }

    private suspend fun translateSourceFile(): java.io.File? = withContext(Dispatchers.IO) {
        val sel = selectedSubtitle
        addedFiles.firstOrNull { it.first.absolutePath == sel }?.let { return@withContext it.first }
        val sub = subtitles.firstOrNull { it.url == sel } ?: subtitles.firstOrNull()
            ?: return@withContext addedFiles.firstOrNull()?.first
        if (sub.url.startsWith("file:")) return@withContext java.io.File(Uri.parse(sub.url).path!!)
        if (sub.url.startsWith("/")) return@withContext java.io.File(sub.url)
        val dir = java.io.File(App.context.cacheDir, "subtitles").apply { mkdirs() }
        val file = java.io.File(dir, "x-${sub.url.hashCode().toUInt()}.sub")
        if (!file.isFile || file.length() == 0L) {
            val headers = sub.headers ?: listOfNotNull(current?.referer?.takeIf { it.isNotBlank() }?.let { "Referer" to it }).toMap()
            val r = com.lagradost.cloudstream3.app.get(sub.url, headers = headers, timeout = 20)
            // Said as what failed (#123 read "HTTP 404" as the translation failing): the subtitle file is gone.
            if (!r.isSuccessful) throw java.io.IOException("the subtitles (${sub.lang}) couldn't be downloaded (HTTP ${r.code}); pick other subtitles or search online first")
            file.writeBytes(r.body.bytes())
        }
        file
    }

    /** Translates the current subtitles into [lang] and switches to them. */
    fun translateSubtitles(lang: String) {
        val name = io.github.sherazi5110.cloudstream.SubtitleTranslator.languageName(lang)
        val from = translateSourceName() ?: return
        val exo = engine as? ExoEngine
        if (selectedSubtitle == null && exo != null && spuTrack() != -1) {
            exo.liveTranslate = lang
            liveTranslation = "$from → $name"
            App.toast("Subtitles: $name (translated as they show)")
            return
        }
        translating = name
        App.toast(if (io.github.sherazi5110.cloudstream.AiTranslator.ready) "Translating subtitles to $name with AI…" else "Translating subtitles to $name…")
        scope.launch {
            try {
                val src = translateSourceFile() ?: throw java.io.IOException("No subtitles to translate")
                val out = io.github.sherazi5110.cloudstream.SubtitleTranslator.translateFile(src, lang, java.io.File(App.context.cacheDir, "subtitles")) { p ->
                    scope.launch { if (translating != null) translating = "$name ($p%)" }
                }
                addSubtitleFile(out, "$from → $name")
                val ai = io.github.sherazi5110.cloudstream.AiTranslator
                val aiError = io.github.sherazi5110.cloudstream.SubtitleTranslator.lastAiError
                App.toast(when {
                    !ai.ready -> "Subtitles: $name (translated)"
                    aiError != null -> "Subtitles: $name. Some lines used Google Translate: $aiError"
                    else -> "Subtitles: $name (translated by ${ai.provider.label})"
                })
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                App.toast("Couldn't translate: ${t.message ?: t}")
            } finally {
                translating = null
            }
        }
    }

    private fun loadSegments() {
        if (segmentsRequested || isLive || length <= 0) return
        if (!Settings.skipButtons && !Settings.autoSkip && !Settings.autoPlayNext) return
        segmentsRequested = true
        scope.launch { segments = runCatching { SkipTimes.forEpisode(response, playable.season, playable.episode, length) }.getOrDefault(emptyList()) }
    }

    private fun updateSkip(t: Long) {
        val seg = segments.firstOrNull { t >= it.start && t < it.end - 1000 }
        if (seg != null && Settings.autoSkip && seg !in autoSkipped) {
            autoSkipped += seg
            seekTo(seg.end)
            activeSegment = null
            return
        }
        activeSegment = seg?.takeIf { Settings.skipButtons }
    }

    fun skipSegment() { activeSegment?.let { seekTo(it.end) }; activeSegment = null }

    /** Where the next-episode countdown starts: at the credits if known, else 20 s before the end. */
    fun countdownStart(): Long? {
        if (next == null || isLive || length < 5 * 60_000) return null
        val credits = segments.firstOrNull { it.kind == SkipTimes.Kind.CREDITS && it.start > length / 2 && it.start < length - 5000 }
        return credits?.start ?: (length - 20_000)
    }

    // Everything that changes playback goes through the VLC thread, in order; what the screen shows comes from
    // libVLC's events (time, playing), so the screen never waits for libVLC.
    fun togglePause() = if (playing) pause() else resume()
    fun pause() { heldPaused = true; engine.pause() }
    fun resume() { heldPaused = false; engine.play() }

    fun seekBy(ms: Long) = seekTo((time + ms).coerceIn(0, length.takeIf { it > 0 } ?: Long.MAX_VALUE))

    fun seekTo(ms: Long) {
        time = ms; lastGoodTime = ms; lastSeekAt = android.os.SystemClock.elapsedRealtime()
        engine.seekTo(ms)
    }

    /**
     * Settings → Player → Buffering: how much loads before starting (and after a jump), how far ahead it keeps
     * loading, and the most memory that may take. The time ahead is cut to what fits in that memory at the stream's
     * bitrate (3 minutes of a 25 Mbit/s 4K stream would be over 500 MB).
     */
    private fun bufferMemoryMb() = Settings.bufferMemoryMb.takeIf { it > 0 } ?: io.github.sherazi5110.cloudstream.Memory.bufferMb
    private fun bufferAheadMs(variantUrl: String?): Int {
        val bitrate = (variants.firstOrNull { it.url == variantUrl } ?: variants.maxByOrNull { it.bandwidth ?: 0 })?.bandwidth
        val fits = bitrate?.takeIf { it > 0 }?.let { (bufferMemoryMb() * 8L * 1024 * 1024 / it).toInt() } ?: Int.MAX_VALUE
        return minOf(Settings.bufferAheadSec, fits).coerceAtLeast(10) * 1000
    }

    /** Set when the video keeps stopping to load: the player suggests a lower quality or another source. */
    var slowWarning by mutableStateOf(false)
    private val stalls = ArrayDeque<Long>()

    /** Counts a pause to load mid-video; three within two minutes means the connection can't keep up. */
    private fun stalled() {
        val now = android.os.SystemClock.elapsedRealtime()
        stalls.addLast(now)
        while (stalls.isNotEmpty() && now - stalls.first() > 120_000) stalls.removeFirst()
        if (stalls.size >= 3 && !slowWarningShown) { slowWarning = true; slowWarningShown = true }
    }
    private var slowWarningShown = false
    private var lastSeekAt = 0L
    /** Sources already tried without the proxy, and whether the current one went through it only because it's HLS. */
    private val directTried = mutableSetOf<String>()
    private var proxiedOnlyForHls = false

    fun changeBoost(percent: Int) {
        boost = percent.coerceIn(100, 200)
        Settings.volumeBoost = boost
        engine.setVolume(boost)
    }

    fun setRate(rate: Float) {
        speed = rate
        engine.setRate(rate)
    }

    /** The resize button: Fit → Fill → Stretch → Fit (the others stay in Settings → Player). */
    fun cycleZoom(): Zoom {
        val next = when (zoom) { Zoom.FIT -> Zoom.FILL; Zoom.FILL -> Zoom.STRETCH; else -> Zoom.FIT }
        setZoomMode(next)
        return next
    }

    /** Reopens the current source where it is (after changing something that applies when a source opens). */
    fun reopen() { current?.let { replay(it, lastVariantUrl) } }
    private var lastVariantUrl: String? = null

    fun setZoomMode(z: Zoom) {
        zoom = z
        engine.setZoom(z)
        Settings.playerZoom = z.name
    }

    // Track lists are read when a menu opens; while a source is opening they're empty.
    fun audioTracks(): List<TrackInfo> = engine.audioTracks()
    fun audioTrack(): Int = engine.audioTrack()
    fun setAudio(id: Int) = engine.setAudio(id)

    /** Embedded subtitle tracks (id -1 = off) plus the extension's subtitle files. */
    fun spuTracks(): List<TrackInfo> = engine.subtitleTracks()
    fun spuTrack(): Int = engine.subtitleTrack()
    fun setSpu(id: Int) { stopLiveTranslation(); selectedSubtitle = null; engine.setSubtitle(id) }

    // ---------- your choice for this show: the next episodes use it too ----------

    private val choicePrefs get() = App.context.getSharedPreferences("player_choices", 0)
    private val showKey get() = api.name + "|" + response.url

    /** Audio picked in the Audio menu: remembered for this show (by the track's name). */
    fun pickAudio(id: Int) {
        setAudio(id)
        audioTracks().firstOrNull { it.id == id }?.name?.let { choicePrefs.edit().putString("audio|$showKey", it).apply() }
    }

    /** Subtitles picked in the Subtitles menu (a track in the video, -1 = off): remembered for this show. */
    fun pickSpu(id: Int) {
        setSpu(id)
        val name = if (id == -1) "off" else spuTracks().firstOrNull { it.id == id }?.name ?: return
        choicePrefs.edit().putString("subs|$showKey", "track:$name").apply()
    }

    /** A subtitle file of the source picked: remembered for this show (by its language). */
    fun pickSubtitle(s: SubtitleFile) {
        addSubtitle(s)
        choicePrefs.edit().putString("subs|$showKey", "file:${s.lang}").apply()
    }

    /** The choices remembered for this show, put back on a new episode. True for the subtitles when they were. */
    private fun applyRemembered(): Pair<Boolean, Boolean> {
        var audioDone = false; var subsDone = false
        choicePrefs.getString("audio|$showKey", null)?.let { name ->
            audioTracks().filter { it.id != -1 }.let { tracks -> tracks.firstOrNull { it.name == name } ?: tracks.firstOrNull { it.name.equals(name, true) } }
                ?.let { setAudio(it.id); audioDone = true }
        }
        choicePrefs.getString("subs|$showKey", null)?.let { v ->
            when {
                v == "track:off" -> { setSpu(-1); subsDone = true }
                v.startsWith("track:") -> spuTracks().firstOrNull { it.id != -1 && it.name == v.removePrefix("track:") }?.let { setSpu(it.id); subsDone = true }
                v.startsWith("file:") -> subtitles.firstOrNull { it.lang == v.removePrefix("file:") }?.let { addSubtitle(it); subsDone = true }
            }
        }
        return audioDone to subsDone
    }

    fun addSubtitle(s: SubtitleFile) {
        selectedSubtitle = s.url
        showSubtitle(s.url, s.headers)
    }

    /** The view the picture is on (made by the engine; a new engine needs a new view, see PlayerScreen). */
    private var videoView: android.view.View? = null

    /** True while the video is on a SurfaceView (HDR output) rather than a TextureView (VLC). */
    var hdrSurface by mutableStateOf(false)
        private set
    private val screenHdr by lazy { io.github.sherazi5110.cloudstream.Picture.screenHdrTypes(viewActivity()).isNotEmpty() }

    private fun viewActivity(): android.app.Activity? {
        var ctx = videoView?.context
        while (ctx is android.content.ContextWrapper) { if (ctx is android.app.Activity) return ctx; ctx = ctx.baseContext }
        return null
    }

    fun createView(context: android.content.Context): android.view.View = engine.createView(context)

    fun attach(view: android.view.View) {
        videoView?.takeIf { it !== view }?.let { engine.detach(it) }
        videoView = view
        hdrSurface = engine.kind != EngineKind.VLC || io.github.sherazi5110.cloudstream.Picture.useHdrSurface(current, screenHdr)
        engine.attach(view, hdrSurface)
    }

    /** A new source may need the other kind of surface (HDR or not, VLC): re-attach before it plays. */
    private fun matchSurface(link: ExtractorLink) {
        if (engine.kind != EngineKind.VLC) return
        val want = io.github.sherazi5110.cloudstream.Picture.useHdrSurface(link, screenHdr)
        if (want == hdrSurface) return
        val v = videoView ?: run { hdrSurface = want; return }
        engine.detach(v)
        hdrSurface = want
        engine.attach(v, want)
    }

    /** A view leaving the screen: detach only if the video is still on it (the next view may already have taken over). */
    fun detach(view: Any) { if (view === videoView) { (view as? android.view.View)?.let { engine.detach(it) }; videoView = null } }

    // ---------- engines ----------

    /** Set while failing over to another engine for the same source. */
    private var forcedEngine: EngineKind? = null

    /**
     * The engine for a source: the one picked in the player, else Settings; Auto = ExoPlayer (what extensions are
     * made for) except Live TV, torrents and files, which VLC plays best.
     */
    private fun engineFor(link: ExtractorLink, source: String): EngineKind {
        // Protected video and separate audio play only with ExoPlayer (as in the official app).
        if (link is com.lagradost.cloudstream3.utils.DrmExtractorLink || link.audioTracks.isNotEmpty()) return EngineKind.EXO
        // The device's own videos (content:// addresses): ExoPlayer reads them directly.
        if (link.source == io.github.sherazi5110.cloudstream.LocalApi.SOURCE && forcedEngine == null) return EngineKind.EXO
        // Downloads: ExoPlayer opens them at once; VLC sat on some (HLS downloads joined into one MP4).
        if ((api is io.github.sherazi5110.cloudstream.OfflineApi || source.startsWith("file:") || link.source == io.github.sherazi5110.cloudstream.OfflineApi.SOURCE) && forcedEngine == null) return EngineKind.EXO
        // DASH (.mpd): ExoPlayer, even when VLC was picked by hand. VLC's DASH reader closes the whole app on a
        // segment list without lengths (#124, #136).
        if (link.type == ExtractorLinkType.DASH || source.substringBefore('?').endsWith(".mpd", true)) return EngineKind.EXO
        forcedEngine?.let { return it }
        pinnedEngine?.let { return it }
        val kind = runCatching { EngineKind.valueOf(Settings.engineFor(sourceKind(link, source).key)) }.getOrDefault(EngineKind.EXO)
        // VLC closed the app on an HLS film or episode lately (its HLS reader aborts on some streams): HLS from
        // extensions and add-ons plays with ExoPlayer for a week. Live TV keeps VLC (live HLS plays fine there).
        val hls = link.type == ExtractorLinkType.M3U8 || source.substringBefore('?').endsWith(".m3u8", true)
        if (kind == EngineKind.VLC && hls && sourceKind(link, source) in setOf(PlayerSource.EXTENSION, PlayerSource.STREMIO) &&
            io.github.sherazi5110.cloudstream.CrashReport.vlcHlsCrashed()) {
            if (!vlcHlsToastShown) { vlcHlsToastShown = true; App.toast("VLC closed the app on an HLS stream: these play with ExoPlayer for a week") }
            return EngineKind.EXO
        }
        // This source crashed the app with this engine last time: another engine this time.
        val crashed = io.github.sherazi5110.cloudstream.CrashReport.crashedEngine(link.url)
        if (crashed == kind.name) {
            val other = if (kind == EngineKind.EXO) EngineKind.VLC else EngineKind.EXO
            App.toast("${kind.label} closed the app on this source last time: playing it with ${other.label}")
            return other
        }
        return kind
    }

    private var vlcHlsToastShown = false

    /** What kind of source this is, for its default engine. */
    fun sourceKind(link: ExtractorLink? = current, source: String = link?.url.orEmpty()): PlayerSource = when {
        api is io.github.sherazi5110.cloudstream.LiveApi -> PlayerSource.LIVE
        link != null && io.github.sherazi5110.cloudstream.Torrents.isTorrent(link) -> PlayerSource.TORRENT
        api is io.github.sherazi5110.cloudstream.OfflineApi || source.startsWith("file:") || source.startsWith("/") -> PlayerSource.FILE
        api is io.github.sherazi5110.cloudstream.StremioApi -> PlayerSource.STREMIO
        else -> PlayerSource.EXTENSION
    }

    /** Settings → Player → Ask every time: the first source waits until an engine is picked ([chooseEngine]). */
    var askingEngine by mutableStateOf(Settings.askEngine)
        private set
    private var waiting: Pair<ExtractorLink, String?>? = null

    /** The engine picked when asked ([remember]: make it this kind of source's default). */
    fun chooseEngine(kind: EngineKind, remember: Boolean) {
        val link = waiting?.first ?: current
        if (remember && link != null) Settings.setEngineFor(sourceKind(link).key, kind.name)
        pinnedEngine = kind
        askingEngine = false
        waiting?.let { (l, v) -> waiting = null; play(l, v) }
    }

    /** "Play with" → Another app: the waiting source goes to another player app; returns whether one opened. */
    fun playElsewhere(context: android.content.Context): Boolean {
        val link = waiting?.first ?: current ?: return false
        val headers = link.headers + listOfNotNull(link.referer.takeIf { it.isNotBlank() }?.let { "Referer" to it })
        return io.github.sherazi5110.cloudstream.ExternalApps.play(context, link.url, headers, link.name)
    }

    /** The order engines are tried in for one source. */
    private fun fallbackOrder(): List<EngineKind> = listOf(EngineKind.EXO, EngineKind.VLC)
        .let { all -> val first = enginesTried[current?.url].orEmpty().firstOrNull(); if (first == EngineKind.VLC) listOf(EngineKind.VLC, EngineKind.EXO) else all }

    /** Replaces the engine; the screen makes a view for the new one (it watches [engine]). */
    private fun switchTo(kind: EngineKind) {
        val old = engine
        videoView?.let { old.detach(it) }
        videoView = null
        old.release()
        engine = runCatching {
            when (kind) {
                EngineKind.EXO -> ExoEngine(App.context)
                EngineKind.VLC -> VlcEngine()
            }
        }.getOrElse {
            android.util.Log.w("player", "Couldn't start ${kind.label}", it)
            App.toast("${kind.label} isn't available on this device: using VLC")
            VlcEngine()
        }
        listen()
    }

    /** The player menu's engine choice: plays the current source again on [kind] where it was. */
    fun useEngine(kind: EngineKind?) {
        pinnedEngine = kind
        forcedEngine = null
        current?.let { link -> enginesTried.remove(link.url); replay(link, lastVariantUrl) }
    }

    /** Records progress for Continue Watching and the episode list. */
    /** WeTrakr sync for this playback (movies and episodes; not Live TV). */
    private val trakr by lazy { if (isLive) null else io.github.sherazi5110.cloudstream.WeTrakr.Session(response, playable.season, playable.episode) }
    private fun percent(): Double = if (length > 0) time * 100.0 / length else 0.0

    private var trackersTold = false

    fun save(finished: Boolean = false) {
        if (finished) trakr?.stopped(100.0)
        if (isLive || !started) return
        val len = length.takeIf { it > 0 } ?: return
        // Left before the player got to where it resumes: that place stays (0 was saved, and the title left Continue Watching).
        val pos = if (finished) len else time.takeIf { it > 0 } ?: lastGoodTime.takeIf { it > 0 } ?: startAt
        if (pos < 5_000) return
        // AniList, MyAnimeList, Simkl: once, when it counts as watched.
        if (!trackersTold && pos.toDouble() / len >= Library.WATCHED_AT) {
            trackersTold = true
            io.github.sherazi5110.cloudstream.Trackers.watched(response, playable.season, playable.episode)
        }
        Library.record(WatchEntry(
            api.name, response.url, response.name, response.posterUrl, playable.data,
            if (playables.size > 1) playable.label else null, pos / 1000.0, len / 1000.0, System.currentTimeMillis(),
        ))
    }

    private var released = false

    fun release() {
        if (started) trakr?.stopped(percent())
        released = true
        io.github.sherazi5110.cloudstream.CrashReport.playing(null)
        save()
        // A YouTube video: how far you got goes to your YouTube history (signed in).
        if (api === io.github.sherazi5110.cloudstream.yt.YouTubeApi && started) runCatching {
            io.github.sherazi5110.cloudstream.yt.Yt.savePosition(org.json.JSONObject(playable.data).getString("id"), time / 1000f)
        }
        closeTorrent()
        scope.cancel()
        main.removeCallbacksAndMessages(null)
        videoView?.let { engine.detach(it) }
        videoView = null
        engine.release()
    }
}

/** The engine a playback starts with (the one Auto or Settings will most likely use, so it isn't replaced at once). */
private fun firstEngine(api: MainAPI): PlaybackEngine {
    val source = when (api) {
        is io.github.sherazi5110.cloudstream.LiveApi -> PlayerSource.LIVE
        is io.github.sherazi5110.cloudstream.OfflineApi -> PlayerSource.FILE
        is io.github.sherazi5110.cloudstream.StremioApi -> PlayerSource.STREMIO
        else -> PlayerSource.EXTENSION
    }
    val kind = runCatching { EngineKind.valueOf(Settings.engineFor(source.key)) }.getOrDefault(EngineKind.EXO)
    return runCatching {
        when (kind) {
            EngineKind.EXO -> ExoEngine(App.context)
            EngineKind.VLC -> VlcEngine()
        }
    }.getOrElse { VlcEngine() }
}

/**
 * The one thread that makes libVLC calls which can wait: opening a source (it stops the previous one), seeking,
 * changing tracks, stopping and releasing. In order, so a release always comes after the calls before it.
 */
internal object VlcThread {
    private val executor = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "vlc-player").apply { isDaemon = true } }
    fun run(block: () -> Unit) {
        executor.execute { runCatching(block).onFailure { android.util.Log.w("StreamGoat", "libVLC call failed", it) } }
    }
}
