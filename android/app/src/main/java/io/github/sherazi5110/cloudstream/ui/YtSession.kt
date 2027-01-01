// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package io.github.sherazi5110.cloudstream.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemMetadata
import io.github.sherazi5110.cloudstream.App
import io.github.sherazi5110.cloudstream.yt.Yt
import io.github.sherazi5110.cloudstream.yt.YouTubeApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The YouTube video playing, kept while you move around the app: the watch page shows it, and away from it the mini
 * player does (a bar on phones, a floating video on tablets and TVs). One video at a time; a song or another video
 * pauses it.
 */
object YtSession {
    var item by mutableStateOf<Yt.Item?>(null)
        private set
    var meta by mutableStateOf<MediaItemMetadata?>(null)
        private set
    var error by mutableStateOf<String?>(null)
    var subtitles by mutableStateOf<List<SubtitleFile>>(emptyList())
        private set
    var subChoice by mutableStateOf<Int?>(null)
    var playing by mutableStateOf(false)
        private set
    /** Loading (the player's buffering, or no stream yet): the circle shows only then. */
    var loading by mutableStateOf(true)
        private set
    var position by mutableLongStateOf(0L)
        private set
    var duration by mutableLongStateOf(0L)
        private set
    var speed by mutableFloatStateOf(1f)
    var audioOnly by mutableStateOf(false)
    var height by mutableStateOf(0)
        private set
    var width by mutableStateOf(0)
        private set

    // Every stream for the video, tried in turn when one doesn't play (then NewPipe's).
    private val links = mutableStateListOf<ExtractorLink>()
    private var linkIndex = 0
    private var triedBackup = false
    private var freshTries = 0
    /** Where the last recovery picked up: a refusal a minute past it is a new wall, with its own tries. */
    private var recoveredAt = 0L
    private var loadJob: Job? = null
    private var ticker: Job? = null
    // Live: when the stream keeps stopping to load, the next stream for it is tried (DASH, then HLS, then NewPipe's).
    private var liveLink = false
    private var playedOnce = false
    private var bufferingSince = 0L
    private val stalls = ArrayDeque<Long>()
    /** The last seek (yours or the live stall's): loading right after one is expected, not a stall. */
    private var lastSeekAt = 0L

    private var created: ExoPlayer? = null
    private var data: DefaultDataSource.Factory? = null
    val player: ExoPlayer get() = created ?: build().also { created = it }

    private fun build(): ExoPlayer {
        val ctx = App.context
        val http = DefaultHttpDataSource.Factory().setUserAgent(YouTubeApi.MEDIA_USER_AGENT).setAllowCrossProtocolRedirects(true)
        // 30 s already played stays in memory, so stepping back (by hand or after a live stall) plays at once.
        // MeeTube's buffer: starts once half a second is in (stock waited a full second), resumes after 1.5 s (was 2),
        // keeps 50–75 s ahead, and the time targets win over the memory cap.
        // Capped by memory (as the main player): on a 1 GB TV 75 s of 1080p ahead plus 30 s behind is more than the
        // app's whole heap. Saver keeps 15–30 s ahead and nothing behind.
        val saver = io.github.sherazi5110.cloudstream.Memory.saver
        val heapMb = (Runtime.getRuntime().maxMemory() shr 20).toInt()
        val capMb = io.github.sherazi5110.cloudstream.Memory.bufferMb.coerceAtMost((heapMb / 4).coerceAtLeast(24))
        val load = androidx.media3.exoplayer.DefaultLoadControl.Builder()
            .setBufferDurationsMs(if (saver) 15_000 else 50_000, if (saver) 30_000 else 75_000, 500, 1_500)
            .setBackBuffer(if (saver) 0 else 30_000, true)
            .setTargetBufferBytes(capMb * 1024 * 1024)
            .setPrioritizeTimeOverSizeThresholds(false).build()
        data = DefaultDataSource.Factory(ctx, http)
        return ExoPlayer.Builder(ctx).setMediaSourceFactory(DefaultMediaSourceFactory(data!!))
            .setLoadControl(load).build().apply {
            io.github.sherazi5110.cloudstream.PlaybackTrace.follow("yt", this)
            playWhenReady = true
            addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    playing = isPlaying
                    if (isPlaying) { playedOnce = true; netTries = 0 }
                    // Playing after all (another stream, or a fresh link): an earlier "couldn't play" is no longer true.
                    if (isPlaying) error = null
                    if (isPlaying) { io.github.sherazi5110.cloudstream.Music.pauseForVideo(); io.github.sherazi5110.cloudstream.PodcastPlayer.pause() }
                }
                override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) { height = videoSize.height; width = videoSize.width }
                override fun onRenderedFirstFrame() {
                    if (!firstFrameNoted && openedAt > 0) { firstFrameNoted = true; trace("first picture ${System.currentTimeMillis() - openedAt} ms after opening") }
                }
                override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
                    if (reason == Player.DISCONTINUITY_REASON_SEEK) lastSeekAt = System.currentTimeMillis()
                }
                override fun onPlaybackStateChanged(state: Int) {
                    bufferingSince = if (state == Player.STATE_BUFFERING) System.currentTimeMillis() else 0L
                    loading = state == Player.STATE_BUFFERING || state == Player.STATE_IDLE
                    // The end: the next video, like YouTube's autoplay (the watch page follows it).
                    if (state == Player.STATE_ENDED && io.github.sherazi5110.cloudstream.Settings.ytAutoplay) next()?.let { n ->
                        open(n)
                        if (Nav.top is Screen.YtWatch) Nav.replace(Screen.YtWatch(n))
                    }
                }
                override fun onPlayerError(e: androidx.media3.common.PlaybackException) = recover(e)
            })
        }
    }

    private fun next(): Yt.Item? = (meta?.nextVideo?.let(Yt::item) ?: meta?.suggestions?.firstOrNull()?.mediaItems?.firstOrNull()?.let(Yt::item))
        ?.takeIf { it.isVideo && !it.shorts }

    /** Plays [v] (nothing happens when it's already the one playing). */
    fun open(v: Yt.Item) {
        val id = v.videoId ?: return
        if (item?.videoId == id) { if (!player.isPlaying && error == null) player.play(); return }
        saveHistory()
        trace("open ${v.title.take(60)} ($id)${if (v.live) " LIVE" else ""}")
        openedAt = System.currentTimeMillis(); firstFrameNoted = false
        item = v; meta = null; error = null; subtitles = emptyList(); subChoice = null; audioOnly = false
        links.clear(); linkIndex = 0; triedBackup = false; freshTries = 0; recoveredAt = 0; netTries = 0
        player.stop(); player.clearMediaItems()
        // Settings → YouTube: the quality for this connection (Wi-Fi or mobile data) and the speed.
        val cap = if (metered()) io.github.sherazi5110.cloudstream.Settings.ytQualityData else io.github.sherazi5110.cloudstream.Settings.ytQualityWifi
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().clearOverrides().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false)
            .setMaxVideoSize(Int.MAX_VALUE, if (cap > 0) cap else Int.MAX_VALUE).build()
        speed = io.github.sherazi5110.cloudstream.Settings.ytSpeed; player.setPlaybackSpeed(speed)
        loadJob?.cancel()
        loadJob = App.scope.launch {
            launch { load(v, 0, first = true) }
            launch { loadMeta(id) }
        }
        if (ticker?.isActive != true) ticker = App.scope.launch(Dispatchers.Main) {
            while (true) {
                created?.let { position = it.currentPosition; duration = it.duration.coerceAtLeast(0) }
                // Live stuck loading for 5 s (and not just after a seek, which loads anyway): 10 s back, where the stream is
                // already there (what works by hand). Before, it stepped back every 2.5 s while loading, which threw away
                // what was loading and kept the circle spinning. Four stalls in three minutes: the next stream for it.
                val now = System.currentTimeMillis()
                if (liveLink && playedOnce && bufferingSince > 0 && now - bufferingSince > 5_000 && now - lastSeekAt > 8_000) {
                    stalls.addLast(now); while (stalls.first() < now - 180_000) stalls.removeFirst()
                    if (stalls.size >= 4) liveStalled() else created?.let { trace("live stuck loading 5 s: 10 s back"); lastSeekAt = now; it.seekTo((it.currentPosition - 10_000).coerceAtLeast(0)) }
                }
                delay(500)
            }
        }
    }

    /** On mobile data (or another connection that's charged by use). */
    private fun metered(): Boolean = runCatching {
        (App.context.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager).isActiveNetworkMetered
    }.getOrDefault(false)

    /** Up next, the channel and Subscribe couldn't be loaded (after three tries): the watch page offers Retry. */
    var metaFailed by mutableStateOf(false)
        private set

    /** The video's details (Up next, channel, Subscribe): YouTube sometimes doesn't answer at once, so it's tried three times. */
    private suspend fun loadMeta(id: String) {
        metaFailed = false
        repeat(3) { attempt ->
            // In a mix or playlist: the video's page with the list, so Up next (and autoplay) follow it, as in MeeTube.
            val v = item
            val m = withContext(Dispatchers.IO) {
                v?.playlistId?.let { pid -> runCatching { Yt.service.mediaItemService.getMetadata(id, pid, v.raw.playlistIndex.coerceAtLeast(0), v.raw.params) }.getOrNull() }
                    ?: runCatching { Yt.service.mediaItemService.getMetadata(id) }.getOrNull()
            }
            if (item?.videoId != id) return
            if (m != null) { meta = m; return }
            delay(1500L * (attempt + 1))
        }
        if (item?.videoId == id) metaFailed = true
    }

    fun retryMeta() { val id = item?.videoId ?: return; App.scope.launch(Dispatchers.Main) { loadMeta(id) } }

    /**
     * Fresh links for [v], played from [at]. YouTube sometimes answers nothing for a moment (as MeeTube sees it too):
     * asked again up to four times, each time from another YouTube client, before "Couldn't play" shows.
     */
    private suspend fun load(v: Yt.Item, at: Long, first: Boolean) {
        val id = v.videoId ?: return
        var last: Throwable? = null
        for (attempt in 0 until 4) {
            if (attempt > 0) { withContext(Dispatchers.IO) { Yt.afterRefusedStream(id) }; delay(1500L * attempt) }
            if (item?.videoId != id) return
            val found = mutableListOf<ExtractorLink>(); val subs = mutableListOf<SubtitleFile>()
            val asked = System.currentTimeMillis()
            val r = runCatching { YouTubeApi.loadLinks(YouTubeApi.data(v), false, { subs += it }, { found += it }) }
            trace("YouTube answered in ${System.currentTimeMillis() - asked} ms")
            r.exceptionOrNull()?.let { if (it is kotlinx.coroutines.CancellationException) throw it; last = it }
            trace("links, try ${attempt + 1}: " + if (found.isEmpty()) "none (${last?.let(io.github.sherazi5110.cloudstream.PlaybackTrace::describe) ?: "empty answer"})"
                else found.joinToString { it.name })
            if (found.isEmpty()) continue
            withContext(Dispatchers.Main) {
                if (item?.videoId != id) return@withContext
                error = null
                if (first || subtitles.isEmpty()) subtitles = subs
                links.clear(); links += found; linkIndex = 0; triedBackup = false
                if (first) subChoice = if (io.github.sherazi5110.cloudstream.Settings.ytCaptions) defaultSubtitle() else null
                start(found.first(), subChoice?.let { listOfNotNull(subtitles.getOrNull(it)) }.orEmpty(), at)
            }
            return
        }
        withContext(Dispatchers.Main) {
            if (item?.videoId == id && !playing) error = last?.message ?: "YouTube sent nothing for this video"
        }
    }

    /** Retry under "Couldn't play": fresh links, from where the video stopped (and Up next again if it's missing). */
    fun retry() {
        val v = item ?: return
        error = null; loading = true; netTries = 0; freshTries = 0
        val at = resumeAt()
        loadJob?.cancel()
        loadJob = App.scope.launch { load(v, at, first = false) }
        if (meta == null) retryMeta()
    }

    /** Where the video got to (a live video: the live point). */
    private fun resumeAt(): Long = if (liveLink) 0L else maxOf(created?.currentPosition ?: 0L, position)

    private var netTries = 0

    /** Stops the video and closes the mini player. */
    fun close() {
        saveHistory()
        loadJob?.cancel(); ticker?.cancel(); ticker = null
        created?.let { it.stop(); it.clearMediaItems() }
        // Saver (1–2 GB): the player is let go, with its buffer and decoder; the next video makes a new one.
        if (io.github.sherazi5110.cloudstream.Memory.saver) { created?.release(); created = null }
        item = null; meta = null; playing = false
    }

    /** The remote's fast-forward / rewind in the pill: [by] ms on, or back. */
    fun skip(by: Long) { created?.let { p -> p.seekTo((p.currentPosition + by).coerceAtLeast(0).let { t -> if (p.duration > 0) t.coerceAtMost(p.duration) else t }) } }

    /** Another video or a song started: this one waits. */
    fun pause() { created?.takeIf { it.isPlaying }?.pause() }

    fun toggle() { val p = created ?: return; if (p.isPlaying) p.pause() else p.play() }

    private fun saveHistory() {
        val id = item?.videoId ?: return
        val at = created?.currentPosition ?: 0
        if (at > 0) Yt.savePosition(id, at / 1000f)
    }

    /** "Urdu (40%)" while captions are being translated, else null. */
    var translating by mutableStateOf<String?>(null)
        private set

    /**
     * The captions shown (or the default ones) translated into [lang]: with the AI service set up in Settings when there
     * is one, else Google Translate, as in the video player. The translation is added to the captions and shown.
     */
    fun translateCaptions(lang: String) {
        val from = (subChoice ?: defaultSubtitle())?.let { subtitles.getOrNull(it) } ?: run { App.toast("This video has no captions to translate"); return }
        if (translating != null) return
        val name = io.github.sherazi5110.cloudstream.SubtitleTranslator.languageName(lang)
        translating = name
        val video = item?.videoId
        App.toast(if (io.github.sherazi5110.cloudstream.AiTranslator.ready) "Translating captions to $name with AI…" else "Translating captions to $name…")
        App.scope.launch {
            try {
                val dir = java.io.File(App.context.cacheDir, "subtitles").apply { mkdirs() }
                val src = java.io.File(dir, "yt-${from.url.hashCode().toUInt()}.vtt")
                if (!src.isFile || src.length() == 0L) withContext(Dispatchers.IO) {
                    val r = com.lagradost.cloudstream3.app.get(from.url, timeout = 20)
                    if (!r.isSuccessful) throw java.io.IOException("the captions couldn't be downloaded (HTTP ${r.code})")
                    src.writeBytes(r.body.bytes())
                }
                val out = io.github.sherazi5110.cloudstream.SubtitleTranslator.translateFile(src, lang, dir) { p ->
                    App.scope.launch(Dispatchers.Main) { if (translating != null) translating = "$name ($p%)" }
                }
                withContext(Dispatchers.Main) {
                    // Another video started meanwhile: its captions stay as they are.
                    if (item?.videoId != video) return@withContext
                    subtitles = subtitles + SubtitleFile("${from.lang} → $name", android.net.Uri.fromFile(out).toString())
                    pickSubtitle(subtitles.lastIndex)
                    val aiError = io.github.sherazi5110.cloudstream.SubtitleTranslator.lastAiError
                    App.toast(if (aiError != null && io.github.sherazi5110.cloudstream.AiTranslator.ready) "Captions: $name. Some lines used Google Translate: $aiError" else "Captions: $name")
                }
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                App.toast("Couldn't translate the captions: ${t.message ?: t}")
            } finally { withContext(Dispatchers.Main + kotlinx.coroutines.NonCancellable) { translating = null } }
        }
    }

    /** Captions: [choice] is the subtitle's place in [subtitles]; null turns them off. */
    fun pickSubtitle(choice: Int?) {
        if (links.isEmpty()) return
        subChoice = choice
        start(links[linkIndex], choice?.let { listOfNotNull(subtitles.getOrNull(it)) }.orEmpty(), player.currentPosition)
    }

    fun defaultSubtitle(): Int? {
        if (subtitles.isEmpty()) return null
        val lang = java.util.Locale.getDefault().displayLanguage
        return subtitles.indexOfFirst { it.lang.contains(lang, true) }.takeIf { it >= 0 }
            ?: subtitles.indexOfFirst { it.lang.contains("English", true) }.takeIf { it >= 0 } ?: 0
    }

    private fun trace(text: String) = io.github.sherazi5110.cloudstream.PlaybackTrace.note("yt", text)
    /** When the video was opened, to see where a slow start spends its time (asking YouTube, or loading). */
    private var openedAt = 0L
    private var firstFrameNoted = false

    private fun recover(e: androidx.media3.common.PlaybackException) {
        val at = player.currentPosition
        val id = item?.videoId ?: return
        // Live fell too far behind: back to the live point.
        if (e.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
            player.seekToDefaultPosition(); player.prepare(); return
        }
        if (subChoice != null) {
            // The captions failed, not the video: carry on without them.
            subChoice = null
            links.getOrNull(linkIndex)?.let { start(it, emptyList(), at) } ?: run { error = "Couldn't play: ${e.errorCodeName}" }
            App.toast("Captions aren't available for this video")
            return
        }
        // The connection dropped or timed out: the same stream again from the same spot after a moment, as MeeTube does,
        // instead of switching streams (five times; after that fresh links).
        val net = e.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
            e.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
        if (net && netTries < 5) {
            netTries++
            trace("connection lost: same stream again in ${2 * netTries} s (try $netTries of 5)")
            App.scope.launch(Dispatchers.Main) {
                delay(2000L * netTries)
                if (item?.videoId != id) return@launch
                player.prepare(); player.play()
            }
            return
        }
        if (net) { netTries = 0; val v = item ?: return; loadJob?.cancel(); loadJob = App.scope.launch { load(v, at, first = false) }; return }
        // YouTube refused the link (403): routine. Fresh links from another client, twice, before anything else.
        val refused = (e.cause as? androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException)?.responseCode == 403
        // YouTube's one-minute wall serves 60 s and refuses the rest: each new wall gets its tries.
        if (refused && at - recoveredAt > 60_000) freshTries = 0
        if (refused && freshTries < 2) {
            freshTries++; recoveredAt = at
            trace("refused (403): fresh links from another client (try $freshTries of 2)")
            val v = item ?: return
            App.scope.launch {
                withContext(Dispatchers.IO) { Yt.afterRefusedStream(id) }
                val found = mutableListOf<ExtractorLink>()
                runCatching { YouTubeApi.loadLinks(YouTubeApi.data(v), false, {}, { found += it }) }
                withContext(Dispatchers.Main) {
                    if (item?.videoId != id) return@withContext
                    if (found.isEmpty()) { recoverNext(e, at, id); return@withContext }
                    links.clear(); links += found; linkIndex = 0
                    start(found.first(), emptyList(), at)
                }
            }
            return
        }
        recoverNext(e, at, id)
    }

    /** The live stream keeps stopping: its next stream (HLS after DASH, then NewPipe's), as YouTube's own app would. */
    private fun liveStalled() {
        trace("live kept stopping (4 times in 3 min): next stream")
        stalls.clear(); bufferingSince = 0L
        val id = item?.videoId ?: return
        if (linkIndex + 1 < links.size) { linkIndex++; start(links[linkIndex], emptyList(), 0); return }
        if (triedBackup) return
        triedBackup = true
        App.scope.launch {
            val more = runCatching { YouTubeApi.fallbackLinks(id) }.getOrDefault(emptyList()).filter { it.type == ExtractorLinkType.M3U8 }
            withContext(Dispatchers.Main) {
                if (item?.videoId != id || more.isEmpty()) return@withContext
                links += more; linkIndex = links.size - more.size; start(links[linkIndex], emptyList(), 0)
            }
        }
    }

    private fun recoverNext(e: androidx.media3.common.PlaybackException, at: Long, id: String) {
        trace("stream failed (${e.errorCodeName}): " + if (linkIndex + 1 < links.size) "next stream" else if (!triedBackup) "NewPipe's streams" else "giving up")
        if (linkIndex + 1 < links.size) { linkIndex++; start(links[linkIndex], emptyList(), at); return }
        if (!triedBackup) {
            triedBackup = true
            App.scope.launch {
                val more = runCatching { YouTubeApi.fallbackLinks(id) }.getOrDefault(emptyList())
                withContext(Dispatchers.Main) {
                    if (item?.videoId != id) return@withContext
                    if (more.isEmpty()) { error = "Couldn't play: ${e.errorCodeName}"; return@withContext }
                    links += more; linkIndex = links.size - more.size; start(links[linkIndex], emptyList(), at)
                }
            }
            return
        }
        error = "Couldn't play: ${e.errorCodeName}"
    }

    /** Plays [link] (DASH, HLS or a file); captions only when [subs] has one, marked to show. */
    private fun start(link: ExtractorLink, subs: List<SubtitleFile>, at: Long) {
        val mime = when (link.type) { ExtractorLinkType.DASH -> MimeTypes.APPLICATION_MPD; ExtractorLinkType.M3U8 -> MimeTypes.APPLICATION_M3U8; else -> null }
        val subConfigs = subs.mapIndexed { i, s ->
            MediaItem.SubtitleConfiguration.Builder(android.net.Uri.parse(s.url)).setMimeType(if (s.url.endsWith(".srt")) MimeTypes.APPLICATION_SUBRIP else MimeTypes.TEXT_VTT).setLabel(s.lang).setId("yt$i")
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT or C.SELECTION_FLAG_FORCED).build()
        }
        // Live: play 30 s behind the live edge at normal speed. Right at the edge each 2-second piece arrived just in time,
        // so the video stopped to load every couple of seconds.
        val live = MediaItem.LiveConfiguration.Builder().setTargetOffsetMs(30_000).setMinOffsetMs(15_000)
            .setMinPlaybackSpeed(1f).setMaxPlaybackSpeed(1f).build()
        liveLink = item?.live == true || link.name.startsWith("YouTube live") || "NewPipe HLS" in link.name
        playedOnce = false; stalls.clear(); bufferingSince = 0L; lastSeekAt = System.currentTimeMillis()
        val liveDash = liveLink && link.type == ExtractorLinkType.DASH && link.url.startsWith("http")
        trace("play ${link.name} (${link.type}) ${io.github.sherazi5110.cloudstream.PlaybackTrace.where(link.url)} from ${at / 1000}s${if (liveLink) ", live" else ""}${if (subs.isNotEmpty()) ", captions" else ""}")
        if (liveDash) {
            // YouTube live DASH: read with MeeTube's live parser (the stock one works out a broken live window, so the
            // player kept losing the live edge and stopping to load), and played where the manifest says, as MeeTube does.
            val factory = player.let { data } ?: return
            player.setMediaSource(androidx.media3.exoplayer.dash.DashMediaSource.Factory(
                androidx.media3.exoplayer.dash.DefaultDashChunkSource.Factory(factory), factory)
                .setManifestParser(io.github.sherazi5110.cloudstream.yt.LiveDashParser())
                .createMediaSource(MediaItem.Builder().setUri(link.url).setMimeType(MimeTypes.APPLICATION_MPD).build()))
        } else player.setMediaItem(MediaItem.Builder().setUri(link.url).apply { mime?.let(::setMimeType) }.setSubtitleConfigurations(subConfigs)
            .setLiveConfiguration(live).build(), if (liveLink) C.TIME_UNSET else at)
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, subs.isEmpty())
            .setPreferredTextLanguage(null)
            // Live starts at 720p at most (it can still be picked higher in Quality): live pieces must arrive in real time.
            .apply { if (liveLink) setMaxVideoSize(Int.MAX_VALUE, minOf(player.trackSelectionParameters.maxVideoHeight, 720)) }.build()
        player.prepare()
        player.play()
    }
}
