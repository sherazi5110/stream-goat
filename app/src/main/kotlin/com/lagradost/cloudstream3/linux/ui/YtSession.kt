// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package com.lagradost.cloudstream3.linux.ui

import com.lagradost.cloudstream3.linux.HlsVariants
import com.lagradost.cloudstream3.linux.KeepAwake
import com.lagradost.cloudstream3.linux.Platform
import com.lagradost.cloudstream3.linux.Settings
import com.lagradost.cloudstream3.linux.StreamProxy
import com.lagradost.cloudstream3.linux.SubtitleTranslator
import com.lagradost.cloudstream3.linux.yt.Yt
import com.lagradost.cloudstream3.linux.yt.YtCaptions
import com.lagradost.cloudstream3.linux.yt.YtStreams
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemMetadata
import javafx.scene.layout.StackPane
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The YouTube video playing, kept while you move around the app: the watch page shows it, and away from it the small
 * floating player does. One video at a time; a film, a song or another video pauses it. Everything here runs on the UI
 * thread; [watch] tells about changes, [ticks] about the time.
 */
object YtSession {
    /** A caption track; [file] when it's here already (a translation). */
    class Caption(val name: String, val language: String?, val url: String?, val auto: Boolean, var file: File? = null)

    var item: Yt.Item? = null
        private set
    var meta: MediaItemMetadata? = null
        private set
    /** Up next, the channel and Subscribe couldn't be loaded (after three tries): the watch page offers Retry. */
    var metaFailed = false
        private set
    var error: String? = null
        private set
    var playing = false
        private set
    /** Loading (or no stream yet): the circle shows only then. */
    var loading = true
        private set
    var position = 0L
        private set
    var duration = 0L
        private set
    var speed = 1f
        private set
    var audioOnly = false
        private set
    /** The quality asked for (0: automatic) and the ones there are. */
    var quality = 0
        private set
    var qualities: List<Pair<Int, String>> = emptyList()
        private set
    /** The height playing (0: not known yet), as the badge and the Quality menu show it. */
    var height = 0
        private set
    var captions: List<Caption> = emptyList()
        private set
    var caption: Caption? = null
        private set
    var languages: List<YtStreams.Audio> = emptyList()
        private set
    var language: String? = null
        private set
    /** "Urdu (40%)" while captions are being translated, else null. */
    var translating: String? = null
        private set
    val live: Boolean get() = item?.live == true || meta?.isLive == true || streams?.live == true

    /** The picture: one node, moved between the watch page, the small player and full screen. */
    val screen = StackPane()
    private var engine: PlayerEngine? = null

    private val watchers = LinkedHashSet<() -> Unit>()
    private val clocks = LinkedHashSet<() -> Unit>()
    fun watch(f: () -> Unit): AutoCloseable { watchers += f; return AutoCloseable { watchers -= f } }
    fun ticks(f: () -> Unit): AutoCloseable { clocks += f; return AutoCloseable { clocks -= f } }
    private fun changed() = watchers.toList().forEach { runCatching(it).onFailure { e -> android.util.Log.w("yt", "screen: $e") } }

    // Every way to play the video, tried in turn when one doesn't work (then NewPipe's).
    private sealed interface Way {
        /** The picture and the sound in files of their own: every quality YouTube has. */
        data object Parts : Way
        class Whole(val stream: YtStreams.Whole) : Way
    }
    private var streams: YtStreams? = null
    private var ways: List<Way> = emptyList()
    private var way = 0
    private var triedBackup = false
    private var freshTries = 0
    private var recoveredAt = 0L
    private var netTries = 0
    /** Goes up with every opened stream: what an earlier one still says is dropped. */
    private var turn = 0
    private var started = false
    /** A stream was handed to the player (not while fresh links are asked for): only then its errors count. */
    private var opened = false
    private var openedAt = 0L
    private var seekAt = 0L
    private var seekTo = -1L
    /** A jump made while the stream was still opening: done once it plays. */
    private var jump: Long? = null
    /** Automatic quality steps down when the connection can't keep up. */
    private var autoCap = AUTO
    private val waits = ArrayDeque<Long>()
    private var master: HlsVariants.Master? = null
    private var load: Job? = null

    private const val AUTO = 1080
    /** Where a video's streams and details come from (tests: a pretend YouTube). */
    internal var find: suspend (String) -> YtStreams = { YtStreams.find(it) }
    internal var details: (Yt.Item) -> MediaItemMetadata? = { v ->
        Yt.init()
        val s = Yt.service.mediaItemService
        // In a mix or playlist: the video's page with the list, so Up next (and autoplay) follow it.
        v.playlistId?.let { pid -> runCatching { s.getMetadata(v.videoId, pid, v.raw.playlistIndex.coerceAtLeast(0), v.raw.params) }.getOrNull() }
            ?: runCatching { s.getMetadata(v.videoId) }.getOrNull()
    }
    internal val player: PlayerEngine? get() = engine

    /** Plays [v] (nothing happens when it's already the one playing). */
    fun open(v: Yt.Item) {
        val id = v.videoId ?: return
        if (item?.videoId == id) { if (!playing && error == null) engine?.play(); return }
        saveHistory()
        trace("open ${v.title.take(60)} ($id)${if (v.live) " LIVE" else ""}")
        turn++; opened = false
        engine?.stop()
        item = v; meta = null; metaFailed = false; error = null; captions = emptyList(); caption = null; audioOnly = false; translating = null
        streams = null; ways = emptyList(); way = 0; triedBackup = false; freshTries = 0; recoveredAt = 0; netTries = 0
        hold = false; loading = true; playing = false; position = 0; duration = v.durationMs.coerceAtLeast(0); height = 0; qualities = emptyList()
        languages = emptyList(); language = null; master = null; waits.clear(); autoCap = AUTO
        quality = Settings.ytQuality; speed = Settings.ytSpeed
        load?.cancel()
        load = ui.launch {
            launch { load(v, 0, first = true) }
            launch { loadMeta(id) }
        }
        changed()
    }

    /** The video's details (Up next, channel, Subscribe): YouTube sometimes doesn't answer at once, so it's tried three times. */
    private suspend fun loadMeta(id: String) {
        metaFailed = false
        repeat(3) { attempt ->
            val v = item ?: return
            val m = withContext(Dispatchers.IO) { runCatching { details(v) }.getOrNull() }
            if (item?.videoId != id) return
            if (m != null) { meta = m; changed(); return }
            delay(1500L * (attempt + 1))
        }
        if (item?.videoId == id) { metaFailed = true; changed() }
    }

    fun retryMeta() { val id = item?.videoId ?: return; metaFailed = false; changed(); ui.launch { loadMeta(id) } }

    /**
     * Fresh links for [v], played from [at]. YouTube sometimes answers nothing for a moment: asked again up to four
     * times, each time from another YouTube client, before "Couldn't play" shows.
     */
    private suspend fun load(v: Yt.Item, at: Long, first: Boolean) {
        val id = v.videoId ?: return
        var last: Throwable? = null
        for (attempt in 0 until 4) {
            if (attempt > 0) { withContext(Dispatchers.IO) { Yt.afterRefusedStream(id) }; delay(1500L * attempt) }
            if (item?.videoId != id) return
            val asked = System.currentTimeMillis()
            val found = runCatching { find(id) }.onFailure { if (it is CancellationException) throw it; last = it }.getOrNull()
            trace("links, try ${attempt + 1}, ${System.currentTimeMillis() - asked} ms: " + (found?.let { "${it.heights} + ${it.whole.map { w -> w.name }}" } ?: "none (${last?.message})"))
            if (item?.videoId != id) return
            if (found == null) continue
            use(found, first)
            start(at)
            return
        }
        if (item?.videoId == id && !playing) { error = last?.message ?: "YouTube sent nothing for this video"; loading = false; changed() }
    }

    private fun use(found: YtStreams, first: Boolean) {
        error = null
        streams = found
        ways = (if (found.videos.isNotEmpty()) listOf(Way.Parts) else emptyList()) + found.whole.map { Way.Whole(it) }
        way = 0; triedBackup = false
        languages = found.languages
        if (first || captions.isEmpty()) {
            captions = found.captions.map { Caption(it.name, it.language, it.url, it.auto) }
            if (first) caption = if (Settings.ytCaptions) defaultCaption() else null
        }
    }

    /** Opens the stream it's at, from [at] (a live one: at the live point). */
    private fun start(at: Long) {
        val w = ways.getOrNull(way) ?: return
        val mine = ++turn
        started = false; openedAt = System.currentTimeMillis(); seekAt = openedAt; seekTo = -1; jump = null; loading = true
        val player = runCatching { ready() }.getOrElse { error = it.message; loading = false; changed(); return }
        // A link YouTube won't serve (any more): said by the proxy, as mpv only drops a sound file that doesn't open.
        val refused = { code: Int -> javafx.application.Platform.runLater { if (mine == turn) refused(code) } }
        val headers = mapOf("User-Agent" to YtStreams.USER_AGENT)
        val from = at.takeIf { it > 1000 && !live }
        val s = streams ?: return
        master = null
        val options = if (player.kind == EngineKind.MPV) (if (live) listOf(LIVE_BACK) else emptyList()) else listOf(":network-caching=${if (live) 6000 else 1500}")
        val ok = when (w) {
            is Way.Parts -> {
                val sound = s.audio(language)
                val picture = s.video(cap())
                qualities = s.heights.map { h -> h to (s.video(h)?.label ?: "${h}p") }
                height = if (audioOnly) 0 else picture?.height ?: 0
                trace("play ${picture?.label} ${picture?.codec} + ${sound?.language ?: "sound"} from ${at / 1000}s with ${player.kind.label}")
                fun pieces(url: String) = StreamProxy.pieces(url, headers, refused, if (player.kind == EngineKind.VLC) YtStreams.lengthOf(url).takeIf { it > 0 } ?: duration else 0)
                val a = sound?.let { pieces(it.url) }
                val p = picture?.let { pieces(it.url) }
                if (audioOnly && a != null) player.open(a, options, from) else p != null && player.open(p, options, from, listOfNotNull(a))
            }
            is Way.Whole -> {
                trace("play ${w.stream.name} from ${at / 1000}s with ${player.kind.label}")
                if (w.stream.hls) {
                    val url = StreamProxy.wrap(w.stream.url, headers) { m ->
                        // Live starts at 720p at most (it can still be picked higher): live pieces must arrive in real time.
                        val v = HlsVariants.pick(m, if (quality == 0 && live) minOf(cap(), 720) else cap())
                        javafx.application.Platform.runLater { if (mine == turn) { master = m; qualities = m.variants.mapNotNull { x -> x.height?.let { it to x.label } }; height = v.height ?: 0; changed() } }
                        v
                    }
                    player.open(url.substringBeforeLast('/') + "/playlist.m3u8", options, from)
                } else {
                    qualities = emptyList(); height = w.stream.height
                    // The live DASH address isn't a file: the player reads it itself.
                    val url = if (live) StreamProxy.wrap(w.stream.url, headers) else StreamProxy.pieces(w.stream.url, headers, refused)
                    player.open(url, options, from).also { if (audioOnly) player.setPicture(false) }
                }
            }
        }
        opened = true
        if (!ok) failed("the player couldn't start")
        changed()
    }

    /** The highest picture wanted: yours, or what automatic is at. */
    private fun cap() = if (quality > 0) quality else autoCap

    private fun ready(): PlayerEngine {
        val kind = Engines.preferred()
        engine?.let { if (it.kind == kind) return it }
        val old = engine
        val view = VideoView()
        val made = Engines.make(kind, view, Events())
        screen.children.setAll(view)
        engine = made
        old?.let { Engines.release(it) }
        return made
    }

    private class Events : EngineEvents {
        private fun fx(block: () -> Unit) = javafx.application.Platform.runLater { if (item != null) block() }
        override fun playing() = fx {
            KeepAwake.on()
            if (!started) {
                started = true
                trace("first picture ${System.currentTimeMillis() - openedAt} ms after opening")
                engine?.setRate(speed); applyVolume(); showCaption()
                jump?.let { jump = null; seek(it) }
            }
            if (hold) { hold = false; engine?.pause(); KeepAwake.off(); playing = false; loading = false; error = null; changed(); return@fx }
            playing = true; loading = false; error = null; netTries = 0
            others.forEach { it() }
            changed()
        }
        override fun paused() = fx { if (!playing) return@fx; KeepAwake.off(); playing = false; changed() }
        override fun buffering(cache: Float) = fx {
            val now = cache < 100f
            if (now == loading) return@fx
            loading = now
            if (now && started) slow()
            changed()
        }
        override fun timeChanged(ms: Long) = fx {
            if (!started || !opened) return@fx
            // Right after a jump the player still tells where it was.
            if (seekTo >= 0) { if (kotlin.math.abs(ms - seekTo) > 5_000 && System.currentTimeMillis() - seekAt < 5_000) return@fx; seekTo = -1 }
            position = ms
            if (loading) { loading = false; changed() }
            clocks.toList().forEach { it() }
        }
        override fun lengthChanged(ms: Long) = fx { if (ms > 0 && !live) { duration = ms; clocks.toList().forEach { it() } } }
        override fun seekableChanged(seekable: Boolean) = Unit
        override fun streamAdded(audio: Boolean) = Unit
        override fun finished() = fx { ended() }
        override fun error() = fx { if (opened) failed("the player couldn't play it") }
    }

    /** Other players (Music): told when a video starts, so they stop. */
    val others = ArrayList<() -> Unit>()

    /** Automatic quality: loading three times in two minutes (not just after a seek) means less picture for this connection. */
    private fun slow() {
        val now = System.currentTimeMillis()
        if (quality != 0 || audioOnly || now - seekAt < 8_000) return
        waits.addLast(now); while (waits.first() < now - 120_000) waits.removeFirst()
        if (waits.size < 3) return
        val lower = qualities.map { it.first }.filter { it < height }.maxOrNull() ?: return
        if (lower < 240) return
        trace("loading too often at ${height}p: ${lower}p")
        waits.clear(); autoCap = lower
        start(position)
    }

    private fun ended() {
        if (!started || !opened || (engine?.ended() == false && System.currentTimeMillis() - openedAt < 5000)) return
        // The end of what arrived, not of the video (the connection dropped): on from there.
        if (live || (duration > 0 && position < duration - 15_000)) { lost(); return }
        KeepAwake.off()
        playing = false; position = duration
        changed()
        clocks.toList().forEach { it() }
        // The next video, like YouTube's autoplay (the watch page follows it).
        if (Settings.ytAutoplay) next()?.let { n -> onNext?.invoke(n) ?: open(n) }
    }

    /** The watch page showing: it moves on with the video (null when it isn't open). */
    var onNext: ((Yt.Item) -> Unit)? = null

    fun next(): Yt.Item? = (meta?.nextVideo?.let(Yt::item) ?: meta?.suggestions?.firstOrNull()?.mediaItems?.firstOrNull()?.let(Yt::item))
        ?.takeIf { it.isVideo && !it.shorts }

    /** The connection dropped: the same stream again from the same spot after a moment (five times), then fresh links. */
    private fun lost() {
        val id = item?.videoId ?: return
        val mine = turn
        loading = true; changed()
        if (netTries < 5) {
            netTries++
            trace("connection lost: same stream again in ${2 * netTries} s (try $netTries of 5)")
            ui.launch { delay(2000L * netTries); if (mine == turn && item?.videoId == id) start(position) }
        } else { netTries = 0; again() }
    }

    private fun again() {
        val v = item ?: return
        val at = position
        turn++; opened = false
        load?.cancel()
        load = ui.launch { load(v, at, first = false) }
    }

    /**
     * YouTube refused the link (403): routine. Fresh links from another client, twice, before anything else. Its
     * one-minute wall serves 60 s and refuses the rest: each new wall gets its tries.
     */
    private fun refused(code: Int) {
        val id = item?.videoId ?: return
        val at = position
        if (at - recoveredAt > 60_000) freshTries = 0
        if (freshTries >= 2) { failed("HTTP $code"); return }
        freshTries++; recoveredAt = at
        trace("refused ($code) at ${at / 1000}s: fresh links from another client (try $freshTries of 2)")
        val mine = ++turn
        opened = false
        loading = true; changed()
        ui.launch {
            withContext(Dispatchers.IO) { Yt.afterRefusedStream(id) }
            val found = runCatching { find(id) }.getOrNull()
            if (mine != turn || item?.videoId != id) return@launch
            if (found == null) { failed("HTTP $code"); return@launch }
            use(found, first = false)
            start(at)
        }
    }

    /** This stream doesn't play: the next one, then NewPipe's, then a message with Retry. */
    private fun failed(why: String) {
        val id = item?.videoId ?: return
        val at = position
        trace("stream failed ($why): " + if (way + 1 < ways.size) "next stream" else if (!triedBackup) "NewPipe's streams" else "giving up")
        if (way + 1 < ways.size) { way++; start(at); return }
        val mine = ++turn
        fun giveUp() { error = "Couldn't play this video ($why)"; loading = false; playing = false; KeepAwake.off(); changed() }
        if (triedBackup) { giveUp(); return }
        triedBackup = true
        opened = false; loading = true; changed()
        ui.launch {
            val more = runCatching { YtStreams.backup(id) }.getOrNull()
            if (mine != turn || item?.videoId != id) return@launch
            if (more == null) { giveUp(); return@launch }
            ways = ways + more.whole.map { Way.Whole(it) }
            if (streams == null) streams = more
            way = ways.size - more.whole.size
            start(at)
        }
    }

    /** Retry under "Couldn't play": fresh links, from where the video stopped (and Up next again if it's missing). */
    fun retry() {
        if (item == null) return
        error = null; loading = true; netTries = 0; freshTries = 0
        changed()
        again()
        if (meta == null) retryMeta()
    }

    // ---------- the controls ----------

    fun toggle() { hold = false; val p = engine ?: return; if (error != null) { retry(); return }; if (playing) p.pause() else if (p.ended()) { seek(0); p.play() } else p.play() }
    /** Another video, a film or a song started: this one waits. */
    fun pause() { if (item != null && error == null && (!opened || !started)) hold = true else if (playing) engine?.pause() }
    /** Paused while it was still opening: it stops at its first picture. */
    private var hold = false
    fun seek(ms: Long) {
        val to = ms.coerceAtLeast(0).let { if (duration > 0) it.coerceAtMost(duration) else it }
        if (live && !started) return
        seekAt = System.currentTimeMillis(); seekTo = to
        position = to
        if (started) engine?.setTime(to) else jump = to
        clocks.toList().forEach { it() }
    }
    fun skip(by: Long) = seek(position + by)
    fun changeSpeed(s: Float) { speed = s; engine?.setRate(s); changed() }
    fun changeQuality(h: Int) {
        if (h == quality) return
        quality = h
        if (h == 0) autoCap = AUTO
        if (audioOnly) audioOnly = false
        if (streams != null) start(position) else changed()
    }
    fun changeAudioOnly(on: Boolean) {
        if (on == audioOnly) return
        audioOnly = on
        if (ways.getOrNull(way) is Way.Parts) start(position) else { engine?.setPicture(!on); changed() }
    }
    fun changeLanguage(l: String?) { language = l; if (ways.getOrNull(way) is Way.Parts) start(position) else changed() }
    fun applyVolume() { engine?.setVolume(Settings.playerVolume); engine?.setMute(muted) }
    var muted = false
        private set
    fun changeVolume(percent: Int) { Settings.playerVolume = percent.coerceIn(0, 200); muted = false; applyVolume(); changed() }
    fun toggleMute() { muted = !muted; applyVolume(); changed() }

    // ---------- captions ----------

    fun defaultCaption(): Caption? {
        if (captions.isEmpty()) return null
        fun of(code: String) = captions.filter { it.language?.substringBefore('-').equals(code, true) }.minByOrNull { if (it.auto) 1 else 0 }
        return Settings.subtitleLanguage.takeIf { it.isNotBlank() }?.let(::of) ?: of(java.util.Locale.getDefault().language) ?: of("en") ?: captions.first()
    }

    /** Shows [c] (null: off). */
    fun pickCaption(c: Caption?) {
        caption = c
        changed()
        if (started) showCaption()
    }

    private fun showCaption() {
        val c = caption
        if (c == null) { engine?.setSubtitleTrack(-1); return }
        val mine = turn
        ui.launch {
            val file = runCatching { fileOf(c) }.getOrElse {
                if (it is CancellationException) throw it
                trace("captions: ${it.message}")
                if (caption === c) { caption = null; changed(); Toasts.show("Captions aren't available for this video") }
                return@launch
            }
            if (mine == turn && caption === c) engine?.addSubtitle(file, true)
        }
    }

    private suspend fun fileOf(c: Caption): File = c.file ?: withContext(Dispatchers.IO) {
        val dir = File(Platform.context.getCacheDir(), "subtitles").apply { mkdirs() }
        val r = com.lagradost.cloudstream3.app.get(c.url!!, headers = mapOf("User-Agent" to YtStreams.USER_AGENT), timeout = 20)
        if (!r.isSuccessful) throw java.io.IOException("the captions couldn't be downloaded (HTTP ${r.code})")
        File(dir, "yt-${c.url.hashCode().toUInt()}.vtt").apply { writeText(YtCaptions.clean(r.text)) }.also { c.file = it }
    }

    /** The captions shown (or the default ones) translated into [lang], as in the film player; added to the captions and shown. */
    fun translateCaptions(lang: String) {
        val from = caption ?: defaultCaption() ?: run { Toasts.show("This video has no captions to translate"); return }
        if (translating != null) return
        val name = SubtitleTranslator.languageName(lang)
        val id = item?.videoId
        translating = name; changed()
        Toasts.show(if (com.lagradost.cloudstream3.linux.AiTranslator.ready) "Translating captions to $name with AI…" else "Translating captions to $name…")
        ui.launch {
            runCatching {
                val dir = File(Platform.context.getCacheDir(), "subtitles")
                val out = SubtitleTranslator.translateFile(fileOf(from), lang, dir) { p -> ui.launch { if (translating != null && item?.videoId == id) { translating = "$name ($p%)"; changed() } } }
                // Another video started meanwhile: its captions stay as they are.
                if (item?.videoId != id) return@launch
                val made = Caption("${from.name} → $name", lang, null, false, out)
                captions = captions + made
                pickCaption(made)
                Toasts.show("Captions: $name")
            }.onFailure { if (it is CancellationException) throw it; Toasts.show("Couldn't translate the captions: ${it.message ?: it}") }
            if (item?.videoId == id) { translating = null; changed() }
        }
    }

    // ---------- leaving ----------

    private fun saveHistory() { val id = item?.videoId ?: return; if (position > 0) Yt.savePosition(id, position / 1000f) }

    /** Stops the video and closes the small player; the player itself is let go too. */
    fun close() {
        if (item == null) return
        saveHistory()
        KeepAwake.off()
        turn++
        load?.cancel()
        engine?.let { Engines.release(it) }
        engine = null
        screen.children.clear()
        item = null; meta = null; streams = null; playing = false; error = null; position = 0; duration = 0
        changed()
    }

    /** The app is closing: how far you watched goes to your YouTube history first (a second and a half at most). */
    fun quitForExit() { val id = item?.videoId ?: return; if (position > 0) Yt.savePosition(id, position / 1000f)?.join(1500) }

    private fun trace(text: String) = android.util.Log.i("yt", text)
    /** mpv: start a live stream six pieces back (it starts three back), so a piece that comes late doesn't stop it. */
    private const val LIVE_BACK = "mpv:demuxer-lavf-o=live_start_index=-6"
}
