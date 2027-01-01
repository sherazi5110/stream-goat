// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package com.lagradost.cloudstream3.linux

import com.lagradost.cloudstream3.linux.ui.EngineEvents
import com.lagradost.cloudstream3.linux.ui.EngineKind
import com.lagradost.cloudstream3.linux.ui.Engines
import com.lagradost.cloudstream3.linux.ui.PlayerEngine
import com.lagradost.cloudstream3.linux.ui.VideoView
import com.lagradost.cloudstream3.linux.ui.YtSession
import com.lagradost.cloudstream3.linux.ui.ui
import com.lagradost.cloudstream3.linux.yt.Yt
import com.lagradost.cloudstream3.linux.yt.YtMusic
import com.lagradost.cloudstream3.linux.yt.YtStreams
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem

/**
 * Music from YouTube, as in the Android app: songs found on YouTube Music, played as sound only (no picture, no ads,
 * little data), a queue, songs like the one playing, and your place kept. Everything here runs on the UI thread;
 * [watch] tells about changes, [ticks] about the time.
 */
object Music {
    data class Track(val url: String, val title: String, val artist: String, val thumbnail: String?, val seconds: Long)

    var current: Track? = null
        private set
    var playing = false
        private set
    var loading = false
        private set
    var position = 0L
        private set
    var length = 0L
        private set
    var error: String? = null
        private set
    /** What plays, in order (the current song is in it). Shown as "Up next" in the player. */
    var queue: List<Track> = emptyList()
        private set
    var shuffle = false
        private set
    /** 0 = off, 1 = repeat the list, 2 = repeat this song. */
    var repeat = 0
        private set
    /** Music on YouTube now. */
    var popular: List<Track> = emptyList()
        private set
    /** Songs like the one playing (or the last one played). */
    var suggestions: List<Track> = emptyList()
        private set
    private var suggestionsFor: String? = null
    /** YouTube's own music shelves (your mixes and picks when signed in): title and songs. */
    var shelves: List<Pair<String, List<Track>>> = emptyList()
        private set
    /** YouTube Music's own Quick picks and Home shelves (yours when signed in). */
    var ytmQuick: List<Track> = emptyList()
        private set
    var ytmShelves: List<YtMusic.Shelf> = emptyList()
        private set

    private val watchers = LinkedHashSet<() -> Unit>()
    private val clocks = LinkedHashSet<() -> Unit>()
    fun watch(f: () -> Unit): AutoCloseable { watchers += f; return AutoCloseable { watchers -= f } }
    fun ticks(f: () -> Unit): AutoCloseable { clocks += f; return AutoCloseable { clocks -= f } }
    internal fun changed() = watchers.toList().forEach { runCatching(it).onFailure { e -> android.util.Log.w("music", "screen: $e") } }
    private fun ticked() = clocks.toList().forEach { runCatching(it) }

    init {
        // One thing at a time: a YouTube video that starts pauses the song.
        YtSession.others += { pauseForVideo() }
    }

    // ---------- finding songs ----------

    private fun StreamInfoItem.track() = Track(url, name, uploaderName.orEmpty().removeSuffix(" - Topic"), thumbnails.maxByOrNull { it.width }?.url, duration)

    private fun Yt.Item.track() = Track("https://www.youtube.com/watch?v=$videoId", title, subtitle.substringBefore('•').trim().removeSuffix(" - Topic"), thumbnail, durationMs / 1000)

    internal fun idIn(url: String) = Regex("(?:v=|youtu\\.be/|/shorts/)([\\w-]{11})").find(url)?.groupValues?.get(1)

    /** Chart songs already found on YouTube (their "ytsearch:" address → the video). */
    private val found = java.util.concurrent.ConcurrentHashMap<String, String>()
    /** The song's video, when it's known already. */
    fun videoId(t: Track): String? = idIn(found[t.url] ?: t.url)

    /** Music from the YouTube engine (your own when signed in): its shelves, and all their songs as Trending; NewPipe's chart as a fallback. */
    suspend fun loadPopular() {
        val (songs, rows) = withContext(Dispatchers.IO) {
            runCatching {
                Yt.init()
                val rows = withTimeout(25_000) {
                    var last = emptyList<Yt.Row>()
                    // The shelves arrive a few at a time: take what's there after the first ones (or when it ends).
                    withTimeoutOrNull(8_000) { Yt.music().transformWhile { emit(it); it.size < 6 }.collect { last = it } }
                    last
                }
                fun songs(items: List<Yt.Item>) = items.filter { it.isVideo && !it.live && it.durationMs in 60_000..720_000 }.distinctBy { it.videoId }.map { it.track() }
                val lists = rows.map { r -> r.title to songs(r.items) }.filter { it.first.isNotBlank() && it.second.size >= 3 }.toMutableList()
                if (Yt.signedIn) {
                    // Signed in: your recommendations and what you played on YouTube (song-length videos).
                    if (lists.isEmpty()) runCatching {
                        withTimeoutOrNull(10_000) { var h = emptyList<Yt.Row>(); Yt.home().collect { h = it }; h }.orEmpty()
                            .map { r -> r.title to songs(r.items) }.filter { it.first.isNotBlank() && it.second.size >= 3 }.take(4).forEach { lists += it }
                    }
                    runCatching { songs(Yt.history().items).takeIf { it.size >= 3 }?.let { lists.add(0, "From your YouTube history" to it) } }
                }
                val all = rows.flatMap { it.items }.filter { it.isVideo && !it.live }.distinctBy { it.videoId }.map { it.track() }.ifEmpty { lists.flatMap { it.second }.distinctBy { it.url } }
                all to lists.toList()
            }.getOrNull()?.takeIf { it.first.size >= 5 } ?: run {
                val yt = ServiceList.YouTube
                val kiosks = yt.kioskList
                val id = kiosks.availableKiosks.firstOrNull { it.contains("music", true) } ?: kiosks.defaultKioskId
                val url = kiosks.getListLinkHandlerFactoryByType(id).fromId(id).url
                org.schabi.newpipe.extractor.kiosk.KioskInfo.getInfo(yt, url).relatedItems.filterIsInstance<StreamInfoItem>().map { it.track() } to emptyList()
            }
        }
        popular = songs; shelves = rows
        changed()
    }

    suspend fun loadYtMusic() {
        val home = runCatching { YtMusic.home() }.onFailure { if (it is CancellationException) throw it; android.util.Log.w("music", "YouTube Music home: $it") }.getOrNull() ?: return
        val quick = home.firstOrNull { it.title.contains("quick picks", true) && it.songs.isNotEmpty() } ?:
            // No Quick picks of your own there: songs like your last one come first, if you've played any.
            home.firstOrNull { it.songs.size >= 4 }?.takeIf { MusicLibrary.songs.items.isEmpty() }
        if (quick != null) ytmQuick = quick.songs
        ytmShelves = home.filter { it !== quick }
        changed()
    }

    /** Signing in or out, and Refresh: suggestions and shelves come again. */
    fun forgetAccountPicks() {
        suggestions = emptyList(); suggestionsFor = null; shelves = emptyList(); popular = emptyList(); ytmQuick = emptyList(); ytmShelves = emptyList()
        changed()
    }

    /** Songs like [track] (the last one played when the tab opens). */
    suspend fun loadSuggestions(track: Track) {
        if (suggestionsFor == track.url && suggestions.isNotEmpty()) return
        val id = videoId(track) ?: return
        val songs = withContext(Dispatchers.IO) {
            // YouTube Music's radio first: songs only. The video's ordinary "Up next" (the engine's) mixes in any video.
            runCatching { YtMusic.radio(id) }.onFailure { android.util.Log.w("music", "YouTube Music radio: $it") }.getOrDefault(emptyList()).ifEmpty {
                Yt.related(id).filter { it.videoId != id && it.durationMs / 1000 in 60..900 }.map { it.track() }
            }.ifEmpty {
                runCatching { StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$id") }.getOrNull()?.relatedItems.orEmpty()
                    .filterIsInstance<StreamInfoItem>().filter { idIn(it.url) != id && it.duration in 60..900 }.map { it.track() }
            }
        }
        if (songs.isEmpty()) return
        suggestions = songs; suggestionsFor = track.url
        changed()
    }

    /** YouTube Music songs for [query] (falls back to all of YouTube when Music has nothing). */
    suspend fun search(query: String): List<Track> = withContext(Dispatchers.IO) {
        val yt = ServiceList.YouTube
        fun run(filter: String): List<Track> =
            SearchInfo.getInfo(yt, yt.searchQHFactory.fromQuery(query, listOf(filter), "")).relatedItems.filterIsInstance<StreamInfoItem>().map { it.track() }
        runCatching { run(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS) }.getOrNull()?.takeIf { it.isNotEmpty() }
            ?: runCatching { run(YoutubeSearchQueryHandlerFactory.VIDEOS) }.getOrNull()?.takeIf { it.isNotEmpty() }
            // NewPipe refused: the engine's search.
            ?: withTimeout(20_000) { var last = emptyList<Yt.Row>(); Yt.init(); Yt.search(query).collect { last = it }; last }
                .flatMap { it.items }.filter { it.isVideo && !it.live && it.durationMs in 60_000..1_200_000 }.distinctBy { it.videoId }.map { it.track() }
    }

    // ---------- the sound of a song ----------

    /** Public Piped servers: they fetch from YouTube themselves, for when YouTube blocks this connection ("not a bot"). */
    private val piped = listOf("https://pipedapi.kavin.rocks", "https://pipedapi.adminforge.de", "https://api.piped.private.coffee",
        "https://pipedapi.r4fo.com", "https://pipedapi.leptons.xyz")

    /** Where a video's streams come from, and the words' search (tests: a pretend YouTube). */
    internal var find: suspend (String) -> YtStreams = { YtStreams.find(it) }
    internal var lookUp: suspend (String) -> List<Track> = { search(it) }

    /** The ways to a song's sound, in turn: the engine, the engine again as another YouTube client, NewPipe, then Piped servers. */
    private const val WAYS = 4

    private suspend fun sound(id: String, way: Int): String? = withContext(Dispatchers.IO) {
        when (way) {
            0, 1 -> {
                if (way == 1) Yt.afterRefusedStream(id)
                val s = find(id)
                val original = s.audio() ?: return@withContext null
                pick(s.audios.filter { it.language == original.language }, { it.bitrate / 1000 })?.url
            }
            2 -> pick(StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$id").audioStreams.filter { !it.content.isNullOrBlank() }, { it.averageBitrate.toLong() })?.content
            else -> piped.firstNotNullOfOrNull { base ->
                runCatching {
                    val a = org.json.JSONObject(com.lagradost.cloudstream3.app.get("$base/streams/$id", timeout = 10).text).getJSONArray("audioStreams")
                    pick((0 until a.length()).map { a.getJSONObject(it) }.filter { it.optString("url").startsWith("http") }, { it.optLong("bitrate") / 1000 })?.getString("url")
                }.getOrNull()
            }
        }
    }

    /** Settings → Music → Quality: High is the best there is; Normal the best up to 160 kbps or so (less data). */
    internal fun <T> pick(all: List<T>, kbps: (T) -> Long, best: Boolean = Settings.musicHighQuality): T? =
        (if (best) all else all.filter { kbps(it) in 1..170 }.ifEmpty { listOfNotNull(all.minByOrNull(kbps)) }).maxByOrNull(kbps)

    // ---------- the player ----------

    private var engine: PlayerEngine? = null
    internal val player: PlayerEngine? get() = engine
    /** Goes up with every opened song: what an earlier one still says is dropped. */
    private var turn = 0
    private var way = 0
    private var opened = false
    private var started = false
    private var openedAt = 0L
    private var seekAt = 0L
    private var seekTo = -1L
    private var netTries = 0
    private var job: Job? = null
    /** Where to start the song that's ready to continue (ms). */
    private var resumeAt = 0L

    /** Plays [track]; the rest of [list] after it plays next. */
    fun play(track: Track, list: List<Track> = listOf(track)) = begin(track, list, 0)

    private fun begin(track: Track, list: List<Track>, at: Long) {
        // One thing at a time: a YouTube video playing waits.
        YtSession.pause()
        turn++; job?.cancel(); opened = false; started = false
        engine?.stop()
        queue = if (track in list) list else listOf(track) + list
        current = track; playing = false; loading = true; error = null
        position = at; length = track.seconds * 1000; resumeAt = 0
        way = 0; netTries = 0
        MusicLibrary.played(track)
        android.util.Log.i("music", "play ${track.title.take(60)}")
        load(track, at)
        changed(); ticked()
    }

    private fun load(track: Track, at: Long) {
        val mine = turn
        job = ui.launch {
            var why: String? = null
            // A chart song ("ytsearch:name artist"): the first YouTube Music result for it.
            val id = videoId(track) ?: runCatching { withContext(Dispatchers.IO) { lookUp(track.url.removePrefix("ytsearch:")) } }
                .onFailure { if (it is CancellationException) throw it; why = it.message }.getOrNull()?.firstOrNull()?.let { found[track.url] = it.url; idIn(it.url) }
            if (id == null) { if (mine == turn) giveUp(why ?: "it isn't on YouTube"); return@launch }
            if (way == 0) launch { runCatching { loadSuggestions(track) } }
            while (way < WAYS) {
                val url = runCatching { sound(id, way) }.onFailure { if (it is CancellationException) throw it; why = it.message; android.util.Log.w("music", "way ${way + 1}: ${it.message}") }.getOrNull()
                if (mine != turn) return@launch
                if (url != null) { open(url, at); return@launch }
                way++
            }
            giveUp(why ?: "no sound for this song")
        }
    }

    private fun giveUp(why: String) {
        loading = false; playing = false; opened = false
        error = "Couldn't play “${current?.title}”: ${why.substringBefore('\n').take(120)}"
        changed()
    }

    private fun open(url: String, at: Long) {
        val mine = ++turn
        started = false; openedAt = System.currentTimeMillis(); seekAt = openedAt; seekTo = -1; loading = true
        val p = runCatching { ready() }.getOrElse { giveUp(it.message ?: "the player didn't start"); return }
        val refused = { code: Int -> javafx.application.Platform.runLater { if (mine == turn) failed("HTTP $code") } }
        if (length <= 0) length = YtStreams.lengthOf(url)
        val address = StreamProxy.pieces(url, mapOf("User-Agent" to YtStreams.USER_AGENT), refused, if (p.kind == EngineKind.VLC) length else 0)
        opened = true
        val options = if (p.kind == EngineKind.MPV) listOf("mpv:vid=no") else listOf(":no-video", ":network-caching=1500")
        if (!p.open(address, options, at.takeIf { it > 1000 })) failed("the player couldn't start")
    }

    private fun ready(): PlayerEngine {
        val kind = Engines.preferred()
        engine?.let { if (it.kind == kind) return it }
        val old = engine
        val made = Engines.make(kind, VideoView(), Events())
        engine = made
        old?.let { Engines.release(it) }
        return made
    }

    /** This address doesn't play: the next way, from the same place. */
    private fun failed(why: String) {
        val t = current ?: return
        android.util.Log.w("music", "way ${way + 1} of $WAYS failed ($why)")
        val at = position
        turn++; opened = false; loading = true
        // Playing for a while already: its link ran out, so from the first way again.
        if (started && at > 60_000 && way > 0) way = 0 else way++
        if (way >= WAYS) { giveUp(why); return }
        changed()
        load(t, at)
    }

    private class Events : EngineEvents {
        private fun fx(block: () -> Unit) = javafx.application.Platform.runLater { if (current != null) block() }
        override fun playing() = fx {
            if (!opened) return@fx
            if (!started) {
                started = true
                android.util.Log.i("music", "playing ${System.currentTimeMillis() - openedAt} ms after opening")
                applySound()
            }
            playing = true; loading = false; error = null
            changed()
        }
        override fun paused() = fx { if (!playing) return@fx; playing = false; savePlace(); changed() }
        override fun buffering(cache: Float) = fx {
            val now = cache < 100f
            if (!opened || now == loading) return@fx
            loading = now; changed()
        }
        override fun timeChanged(ms: Long) = fx {
            if (!started || !opened) return@fx
            // Right after a jump the player still tells where it was.
            if (seekTo >= 0) { if (kotlin.math.abs(ms - seekTo) > 5_000 && System.currentTimeMillis() - seekAt < 5_000) return@fx; seekTo = -1 }
            // Ten updates a second at most: mpv sends many more, and each one redraws the lyrics.
            if (kotlin.math.abs(ms - position) < 100 && ms >= position) return@fx
            position = ms
            if (loading) { loading = false; changed() }
            onTime(ms)
            ticked()
        }
        override fun lengthChanged(ms: Long) = fx { if (ms > 0 && opened) { length = ms; ticked() } }
        override fun seekableChanged(seekable: Boolean) = Unit
        override fun streamAdded(audio: Boolean) = Unit
        override fun finished() = fx { ended() }
        override fun error() = fx { if (opened) failed("the player couldn't play it") }
    }

    private fun ended() {
        if (!started || !opened || (engine?.ended() == false && System.currentTimeMillis() - openedAt < 5000)) return
        val t = current ?: return
        // The end of what arrived, not of the song (the connection dropped): on from there.
        if (length > 0 && position < length - 10_000 && netTries < 4) {
            netTries++
            val at = position
            turn++; opened = false; loading = true; changed()
            val mine = turn
            android.util.Log.w("music", "stopped at ${at / 1000} s of ${length / 1000}: on from there (try $netTries of 4)")
            job = ui.launch { delay(1500L * netTries); if (mine == turn) { way = 0; load(t, at) } }
            return
        }
        playing = false; opened = false
        next()
    }

    // ---------- sound settings ----------

    /** The volume last given to the player (fades change it as the song plays). */
    private var lastVolume = -1
    var muted = false
        private set

    /** Speed, equalizer and volume from Settings → Music, on the song that just started (and when they change). */
    fun applySound() {
        val p = engine ?: return
        runCatching { p.setRate(Settings.musicSpeed) }
        runCatching { p.setEqualizer(EqPresets.at(Settings.musicEq)) }
        lastVolume = -1; onTime(position)
    }

    /** The volume of films, YouTube and Music: one slider for the app. */
    fun changeVolume(percent: Int) { Settings.playerVolume = percent.coerceIn(0, 200); muted = false; applySound(); changed() }
    fun toggleMute() { muted = !muted; applySound(); changed() }

    /** When the sleep timer pauses the music (System.currentTimeMillis()), or 0. */
    var sleepAt = 0L

    /** How loud at [ms] of a [length] ms song: the volume, Settings → Music's boost, and the fade at both ends. */
    internal fun loudness(ms: Long, length: Long, volume: Int, boost: Int, fade: Int): Int {
        val span = fade * 1000f
        val f = if (span <= 0f) 1f else minOf(1f, ms / span, if (length > 0) (length - ms) / span else 1f).coerceIn(0.05f, 1f)
        return (volume * boost / 100f * f).toInt().coerceIn(0, 200)
    }

    /** As the song plays: the fade in and out, and the sleep timer. */
    private fun onTime(ms: Long) {
        if (sleepAt > 0 && System.currentTimeMillis() >= sleepAt) {
            sleepAt = 0; pause(); Notices.show("Sleep timer: music paused")
            return
        }
        val volume = if (muted) 0 else loudness(ms, length, Settings.playerVolume, Settings.musicBoost, Settings.musicFade)
        if (volume != lastVolume) { lastVolume = volume; runCatching { engine?.setMute(false); engine?.setVolume(volume) } }
    }

    // ---------- the controls ----------

    fun toggle() {
        val t = current ?: return
        when {
            playing -> pause()
            // Ready to continue from last time, or it didn't play: opened (again) where it was.
            !started || !opened || error != null -> if (!loading || error != null) begin(t, queue.ifEmpty { listOf(t) }, if (error != null) position else resumeAt)
            else -> { YtSession.pause(); engine?.play() }
        }
    }

    /** While it's still opening too: it doesn't start then, and Play goes on from the same place. */
    fun pause() { if (started && opened) { if (playing) engine?.pause() } else if (loading && current != null) stopLoading() }
    /** Videos take over the sound: music pauses when one starts. */
    fun pauseForVideo() = pause()
    private fun stopLoading() { turn++; job?.cancel(); opened = false; loading = false; playing = false; engine?.stop(); resumeAt = position; changed() }

    fun seekTo(ms: Long) {
        val to = ms.coerceAtLeast(0).let { if (length > 0) it.coerceAtMost(length) else it }
        position = to
        if (started && opened) { seekAt = System.currentTimeMillis(); seekTo = to; engine?.setTime(to) } else resumeAt = to
        ticked()
    }

    fun changeShuffle(on: Boolean) { shuffle = on; changed() }
    fun changeRepeat(mode: Int) { repeat = mode; changed() }

    /** Songs after the current one. */
    val upNext: List<Track> get() = queue.drop(queue.indexOf(current) + 1)

    /** Puts [track] right after the current song. */
    fun playNext(track: Track) {
        val now = current ?: run { play(track); return }
        if (track.url == now.url) return
        queue = queue.filterNot { it.url == track.url }.toMutableList().apply { add((indexOf(now) + 1).coerceIn(0, size), track) }
        Notices.show("Plays next: ${track.title}")
        changed()
    }

    fun addToQueue(track: Track) {
        val now = current ?: run { play(track); return }
        if (track.url == now.url) return
        queue = queue.filterNot { it.url == track.url }.let { q -> if (now in q) q + track else listOf(now) + q + track }
        Notices.show("Added to queue")
        changed()
    }

    /** Plays [track], then songs like it (YouTube's mix for it). */
    fun startMix(track: Track) {
        if (current?.url != track.url || !started) play(track)
        ui.launch {
            // A chart song's video is known once it's been looked up.
            var waits = 0
            while (videoId(track) == null && current?.url == track.url && waits++ < 40) delay(250)
            runCatching { loadSuggestions(track) }
            if (current?.url == track.url) { queue = listOf(current!!) + suggestions.filter { it.url != track.url }; changed() }
        }
    }

    /** The next song in the list; at the end, carries on with a suggestion (like YouTube Music's autoplay). */
    fun next() {
        val now = current ?: return
        if (repeat == 2) { begin(now, queue, 0); return }
        skip()
    }

    private fun skip() {
        val i = queue.indexOf(current)
        if (shuffle && queue.size > 1) { queue.filter { it != current }.randomOrNull()?.let { play(it, queue); return } }
        queue.getOrNull(i + 1)?.let { play(it, queue); return }
        if (repeat == 1 && queue.isNotEmpty()) { play(queue.first(), queue); return }
        // Autoplay off (Settings → Music): the music stops at the end of the queue.
        val more = if (Settings.musicAutoplay) suggestions.filter { s -> queue.none { it.url == s.url } } else emptyList()
        more.firstOrNull()?.let { play(it, queue + more); return }
        if (playing) engine?.pause() else { opened = false; resumeAt = 0; position = 0 }
        changed(); ticked()
    }

    fun previous() { val i = queue.indexOf(current); if (position > 3000 || i <= 0) seekTo(0) else play(queue[i - 1], queue) }

    // ---------- your place ----------

    private val place get() = Platform.context.getSharedPreferences("music_place", 0)

    /** Remembers the song and the place in it, for Continue next time. */
    fun savePlace() {
        val t = current ?: return
        place.edit().putString("url", t.url).putString("title", t.title).putString("artist", t.artist).putString("art", t.thumbnail)
            .putLong("seconds", if (length > 0) length / 1000 else t.seconds).putLong("position", position).apply()
    }

    /** Opening Music with nothing playing: the last song, ready to continue where it stopped (not playing yet). */
    fun restoreLast() {
        if (current != null) return
        val p = place
        fun number(key: String) = (p.getAll()[key] as? Number)?.toLong() ?: 0L
        val url = p.getString("url", null)
        val t = if (url != null) Track(url, p.getString("title", null).orEmpty(), p.getString("artist", null).orEmpty(), p.getString("art", null), number("seconds"))
            else MusicLibrary.songs.items.firstOrNull()?.let { Track(it.id, it.title, it.subtitle, it.image, 0) } ?: return
        queue = listOf(t); current = t; playing = false; loading = false; opened = false; started = false
        position = if (url != null) number("position") else 0; length = t.seconds * 1000
        resumeAt = position
        changed(); ticked()
    }

    /** Stops the music and lets the player go. */
    fun stop() {
        savePlace()
        turn++; job?.cancel(); opened = false; started = false
        engine?.let { Engines.release(it) }
        engine = null
        current = null; queue = emptyList(); playing = false; loading = false; error = null; position = 0; length = 0
        changed(); ticked()
    }

    /** Pictures and tests: a song playing and YouTube Music's Home, without the internet. */
    internal fun showForTests(now: Track?, list: List<Track>, at: Long, quick: List<Track>, rows: List<YtMusic.Shelf>) {
        current = now; queue = list; position = at; length = (now?.seconds ?: 0) * 1000; playing = now != null; loading = false
        ytmQuick = quick; ytmShelves = rows
        changed(); ticked()
    }
}
