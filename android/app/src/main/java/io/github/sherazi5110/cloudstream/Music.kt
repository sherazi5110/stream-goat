// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package io.github.sherazi5110.cloudstream

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.sherazi5110.cloudstream.player.Vlc
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer

/**
 * Music from YouTube (via NewPipe, which the app already uses for YouTube): search songs, play the audio only with
 * the built-in VLC (no video, no ads, little data), a queue made of the search results, and a history.
 */
object Music {
    data class Track(val url: String, val title: String, val artist: String, val thumbnail: String?, val seconds: Long)

    var current by mutableStateOf<Track?>(null)
        private set
    var playing by mutableStateOf(false)
        private set
    var loading by mutableStateOf(false)
        private set
    var position by mutableLongStateOf(0L)
        private set
    var length by mutableLongStateOf(0L)
        private set
    var error by mutableStateOf<String?>(null)
    /** What plays, in order (the current song is in it). Shown as "Up next" in the player. */
    var queue by mutableStateOf<List<Track>>(emptyList())
        private set
    var shuffle by mutableStateOf(false)
    /** 0 = off, 1 = repeat the list, 2 = repeat this song. */
    var repeat by mutableStateOf(0)
    /** YouTube's trending music. */
    var popular by mutableStateOf<List<Track>>(emptyList())
        private set
    /** Songs like the one playing (or the last one played): YouTube's related videos. */
    var suggestions by mutableStateOf<List<Track>>(emptyList())
        private set
    private var suggestionsFor: String? = null

    private fun StreamInfoItem.track() = Track(url, name, uploaderName.orEmpty().removeSuffix(" - Topic"),
        thumbnails.maxByOrNull { it.width }?.url, duration)

    internal fun idIn(url: String) = Regex("(?:v=|youtu\\.be/|/shorts/)([\\w-]{11})").find(url)?.groupValues?.get(1)

    /** The video a song plays from; a chart song's once it was found (when it plays). */
    fun videoId(t: Track): String? = idIn(found[t.url] ?: t.url)

    private fun io.github.sherazi5110.cloudstream.yt.Yt.Item.track() = Track("https://www.youtube.com/watch?v=$videoId", title,
        subtitle.substringBefore('•').trim().removeSuffix(" - Topic"), thumbnail, durationMs / 1000)

    /** YouTube's own music shelves (your mixes and picks when signed in): title and songs. */
    var shelves by mutableStateOf<List<Pair<String, List<Track>>>>(emptyList())
        private set

    /** Music from the YouTube engine (your own when signed in): its shelves, and all their songs as Trending; NewPipe's chart as a fallback. */
    suspend fun loadPopular(): List<Track> = withContext(Dispatchers.IO) {
        runCatching {
            io.github.sherazi5110.cloudstream.yt.Yt.init(App.context)
            val rows = kotlinx.coroutines.withTimeout(25_000) {
                var last = emptyList<io.github.sherazi5110.cloudstream.yt.Yt.Row>()
                // The shelves arrive a few at a time: take what's there after the first ones (or when it ends).
                kotlinx.coroutines.withTimeoutOrNull(8_000) {
                    io.github.sherazi5110.cloudstream.yt.Yt.music().transformWhile { emit(it); it.size < 6 }.collect { last = it }
                }
                last
            }
            val yt = io.github.sherazi5110.cloudstream.yt.Yt
            fun songs(items: List<io.github.sherazi5110.cloudstream.yt.Yt.Item>) =
                items.filter { it.isVideo && !it.live && it.durationMs in 60_000..720_000 }.distinctBy { it.videoId }.map { it.track() }
            val found = rows.map { r -> r.title to songs(r.items) }.filter { it.first.isNotBlank() && it.second.size >= 3 }.toMutableList()
            if (yt.signedIn) {
                // Signed in: your recommendations and what you played on YouTube (song-length videos).
                if (found.isEmpty()) runCatching {
                    kotlinx.coroutines.withTimeoutOrNull(10_000) { var h = emptyList<io.github.sherazi5110.cloudstream.yt.Yt.Row>(); yt.home().collect { h = it }; h }.orEmpty()
                        .map { r -> r.title to songs(r.items) }.filter { it.first.isNotBlank() && it.second.size >= 3 }.take(4).forEach { found += it }
                }
                runCatching { songs(yt.history().items).takeIf { it.size >= 3 }?.let { found.add(0, "From your YouTube history" to it) } }
            }
            shelves = found
            (rows.flatMap { it.items }.filter { it.isVideo && !it.live }.distinctBy { it.videoId }.map { it.track() })
                .ifEmpty { found.flatMap { it.second }.distinctBy { it.url } }
        }.getOrNull()?.takeIf { it.size >= 5 }?.let { popular = it; return@withContext it }
        val yt = ServiceList.YouTube
        val kiosks = yt.kioskList
        val id = kiosks.availableKiosks.firstOrNull { it.contains("music", true) } ?: kiosks.defaultKioskId
        val url = kiosks.getListLinkHandlerFactoryByType(id).fromId(id).url
        org.schabi.newpipe.extractor.kiosk.KioskInfo.getInfo(yt, url).relatedItems.filterIsInstance<StreamInfoItem>()
            .map { it.track() }.also { popular = it }
    }

    /** Suggestions from [track] (the last played song when the tab opens). */
    /** YouTube Music's own Quick picks and Home shelves (yours when signed in to YouTube Music). */
    var ytmQuick by mutableStateOf<List<Track>>(emptyList())
        private set
    var ytmShelves by mutableStateOf<List<io.github.sherazi5110.cloudstream.yt.YtMusic.Shelf>>(emptyList())
        private set

    suspend fun loadYtMusic() {
        val home = runCatching { io.github.sherazi5110.cloudstream.yt.YtMusic.home() }
            .onFailure { android.util.Log.w("music", "YouTube Music home: $it") }.getOrNull() ?: return
        val quick = home.firstOrNull { it.title.contains("quick picks", true) && it.songs.isNotEmpty() } ?:
            // No Quick picks of your own there: songs like your last one (see the Music tab) come first, if you've played any.
            home.firstOrNull { it.songs.size >= 4 }?.takeIf { WebHistory.songs.items.isEmpty() }
        if (quick != null) ytmQuick = quick.songs
        ytmShelves = home.filter { it !== quick }
    }

    /** Signing in or out: suggestions and shelves come again from the new account. */
    fun forgetAccountPicks() { suggestions = emptyList(); suggestionsFor = null; shelves = emptyList(); popular = emptyList(); ytmQuick = emptyList(); ytmShelves = emptyList() }

    suspend fun loadSuggestions(track: Track) = withContext(Dispatchers.IO) {
        if (suggestionsFor == track.url && suggestions.isNotEmpty()) return@withContext
        // YouTube Music's radio first: songs only. The video's ordinary "Up next" (the engine's) mixes in any video.
        idIn(track.url)?.let { id ->
            val radio = runCatching { io.github.sherazi5110.cloudstream.yt.YtMusic.radio(id) }
                .onFailure { android.util.Log.w("music", "YouTube Music radio: $it") }.getOrDefault(emptyList())
            if (radio.isNotEmpty()) { suggestions = radio; suggestionsFor = track.url; return@withContext }
        }
        if (engineSuggestions(track.url)) return@withContext
        val info = StreamInfo.getInfo(ServiceList.YouTube, track.url)
        setSuggestions(track.url, info)
    }

    /** Songs like [url] from the YouTube engine ("Up next" of the video, your own when signed in). */
    private suspend fun engineSuggestions(url: String): Boolean {
        val id = idIn(url) ?: return false
        val related = runCatching { io.github.sherazi5110.cloudstream.yt.Yt.related(id) }.getOrDefault(emptyList())
            .filter { it.videoId != id && it.durationMs / 1000 in 60..900 }.map { it.track() }
        if (related.isEmpty()) return false
        suggestions = related; suggestionsFor = url
        return true
    }

    /** A song's audio from the YouTube engine (deciphered, no ads). [m4a] prefers AAC. */
    private fun engineAudio(url: String, m4a: Boolean): String? {
        val id = idIn(url) ?: return null
        io.github.sherazi5110.cloudstream.yt.Yt.init(App.context)
        val info = io.github.sherazi5110.cloudstream.yt.Yt.service.mediaItemService.getFormatInfo(id) ?: return null
        val audio = info.adaptiveFormats.orEmpty().filter { it.mimeType.orEmpty().startsWith("audio/") && !it.url.isNullOrBlank() }
        fun kbps(f: com.liskovsoft.mediaserviceinterfaces.data.MediaFormat) = (f.bitrate?.toIntOrNull() ?: 0) / 1000
        val fit = if (Settings.musicHighQuality) audio else audio.filter { kbps(it) in 1..170 }.ifEmpty { audio }
        return ((if (m4a) fit.filter { "mp4" in it.mimeType.orEmpty() }.maxByOrNull(::kbps) else null) ?: fit.maxByOrNull(::kbps))?.url
    }

    private fun setSuggestions(from: String, info: StreamInfo) {
        val related = info.relatedItems.filterIsInstance<StreamInfoItem>().filter { it.url != from && it.duration in 60..900 }
        if (related.isNotEmpty()) { suggestions = related.map { it.track() }; suggestionsFor = from }
    }

    private val player: MediaPlayer by lazy {
        MediaPlayer(Vlc.lib).apply {
            setEventListener { e ->
                when (e.type) {
                    MediaPlayer.Event.Playing -> {
                        playing = true; loading = false; MusicService.update(); applySound()
                        if (resumeAt > 0) { val at = resumeAt; resumeAt = 0; runCatching { time = at } }
                    }
                    MediaPlayer.Event.Paused, MediaPlayer.Event.Stopped -> { playing = false; if (current != null) MusicService.update() }
                    MediaPlayer.Event.TimeChanged -> {
                        // Four updates a second at most: VLC sends many more, and each one redrew the lyrics.
                        val t = e.timeChanged
                        if (kotlin.math.abs(t - Music.position) >= 250 || t < Music.position) Music.position = t
                        onTime(t)
                    }
                    MediaPlayer.Event.LengthChanged -> Music.length = e.lengthChanged
                    MediaPlayer.Event.EndReached -> App.scope.launch(Dispatchers.Main) { next() }
                    MediaPlayer.Event.EncounteredError -> {
                        // The engine's address didn't play: once more through NewPipe / Piped before giving up.
                        val t = current
                        when {
                            // YouTube refused the engine's link: fresh links from another client first (as MeeTube does).
                            t != null && freshFor != t.url -> { freshFor = t.url; if (Music.position > 0) resumeAt = Music.position; App.scope.launch {
                                withContext(Dispatchers.IO) { io.github.sherazi5110.cloudstream.yt.Yt.afterRefusedStream(videoId(t)) }
                                start(t) } }
                            t != null && retriedFor != t.url -> { retriedFor = t.url; if (Music.position > 0) resumeAt = Music.position; App.scope.launch { start(t, skipEngine = true) } }
                            else -> { loading = false; playing = false; error = "Couldn't play this song" }
                        }
                    }
                }
            }
        }
    }

    /** The volume last given to the player (fades change it as the song plays). */
    private var lastVolume = -1

    /** Speed, equalizer and volume from Settings → Music, on the song that just started (and when they change). */
    fun applySound() {
        runCatching {
            player.rate = Settings.musicSpeed
            val eq = Settings.musicEq
            player.setEqualizer(if (eq >= 0 && eq < MediaPlayer.Equalizer.getPresetCount()) MediaPlayer.Equalizer.createFromPreset(eq) else null)
            lastVolume = -1; onTime(position)
        }
    }

    /** libVLC's equalizer presets (Flat, Classical, Club, Dance…), for Settings → Music. */
    val equalizerPresets: List<String> get() = presetsForTests ?: runCatching { (0 until MediaPlayer.Equalizer.getPresetCount()).map { MediaPlayer.Equalizer.getPresetName(it) } }.getOrDefault(emptyList())

    /** Tests: libVLC ends the whole process where it can't be loaded. */
    internal var presetsForTests: List<String>? = null

    /** When the sleep timer pauses the music (System.currentTimeMillis()), or 0. */
    var sleepAt by mutableLongStateOf(0L)

    /** Every few hundred ms while playing: the fade in and out, and the sleep timer. */
    private fun onTime(ms: Long) {
        if (sleepAt > 0 && System.currentTimeMillis() >= sleepAt) {
            sleepAt = 0; App.scope.launch(Dispatchers.Main) { pauseForLeaving(); App.toast("Sleep timer: music paused") }
            return
        }
        val fade = Settings.musicFade * 1000f
        val f = if (fade <= 0f) 1f else minOf(1f, ms / fade, if (length > 0) (length - ms) / fade else 1f).coerceIn(0.05f, 1f)
        val volume = (Settings.musicBoost * f).toInt().coerceIn(0, 200)
        if (volume != lastVolume) { lastVolume = volume; runCatching { player.volume = volume } }
    }

    /** YouTube Music songs for [query] (falls back to all of YouTube when Music has nothing). */
    suspend fun search(query: String): List<Track> = withContext(Dispatchers.IO) {
        val yt = ServiceList.YouTube
        fun run(filter: String): List<Track> {
            val handler = yt.searchQHFactory.fromQuery(query, listOf(filter), "")
            return SearchInfo.getInfo(yt, handler).relatedItems.filterIsInstance<StreamInfoItem>().map { s ->
                Track(s.url, s.name, s.uploaderName.orEmpty().removeSuffix(" - Topic"), s.thumbnails.maxByOrNull { it.width }?.url, s.duration)
            }
        }
        runCatching { run(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS) }.getOrNull()?.takeIf { it.isNotEmpty() }
            ?: run(YoutubeSearchQueryHandlerFactory.VIDEOS)
    }

    /** Chart songs already found on YouTube (their "ytsearch:" address → the video). */
    private val found = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** Public Piped servers: they fetch from YouTube themselves, for when YouTube blocks this connection ("not a bot"). */
    private val piped = listOf("https://pipedapi.kavin.rocks", "https://pipedapi.adminforge.de", "https://api.piped.private.coffee",
        "https://pipedapi.r4fo.com", "https://pipedapi.leptons.xyz")

    /**
     * The address of a song's audio: from YouTube directly (NewPipe), or, when YouTube refuses this connection, from
     * a Piped server. [m4a] prefers AAC (for downloads, which play everywhere). Also loads the song's suggestions.
     */
    suspend fun audioUrl(link: String, m4a: Boolean = false, skipEngine: Boolean = false): String = withContext(Dispatchers.IO) {
        // A chart song ("ytsearch:name artist"): the first YouTube Music result for it.
        val url = if (link.startsWith("ytsearch:")) found[link] ?: search(link.removePrefix("ytsearch:")).firstOrNull()?.url?.also { found[link] = it }
            ?: error("Couldn't find this song on YouTube") else link
        // The YouTube engine first (signed in or not), then NewPipe, then public Piped servers.
        if (!skipEngine) runCatching { engineAudio(url, m4a) }.getOrNull()?.let { audio ->
            App.scope.launch { runCatching { engineSuggestions(url) } }
            return@withContext audio
        }
        val direct = runCatching {
            val info = StreamInfo.getInfo(ServiceList.YouTube, url)
            runCatching { setSuggestions(url, info) }
            val streams = info.audioStreams
            // Settings → Music → Quality: High is the best there is; Normal the best up to 160 kbps (less data).
            val fit = if (Settings.musicHighQuality) streams else streams.filter { it.averageBitrate in 1..160 }.ifEmpty { streams }
            ((if (m4a) fit.filter { it.format?.suffix == "m4a" }.maxByOrNull { it.averageBitrate } else null)
                ?: fit.maxByOrNull { it.averageBitrate })?.content ?: error("No audio for this song")
        }
        direct.getOrNull()?.let { return@withContext it }
        val id = Regex("(?:v=|youtu\\.be/|/shorts/)([\\w-]{11})").find(url)?.groupValues?.get(1) ?: throw direct.exceptionOrNull()!!
        for (base in piped) {
            val found = runCatching {
                val text = com.lagradost.cloudstream3.app.get("$base/streams/$id", timeout = 10).text
                val o = org.json.JSONObject(text)
                val a = o.getJSONArray("audioStreams")
                val list = (0 until a.length()).map { a.getJSONObject(it) }.filter { it.optString("url").startsWith("http") }
                val best = (if (m4a) list.filter { "mp4" in it.optString("mimeType") }.maxByOrNull { it.optInt("bitrate") } else null)
                    ?: list.maxByOrNull { it.optInt("bitrate") }
                best?.getString("url")
            }.getOrNull()
            if (found != null) return@withContext found
        }
        throw direct.exceptionOrNull() ?: IllegalStateException("No audio for this song")
    }

    /** Plays [track]; the rest of [list] after it plays next. */
    fun play(track: Track, list: List<Track> = listOf(track)) {
        // One thing at a time: a YouTube video playing waits.
        runCatching { io.github.sherazi5110.cloudstream.ui.YtSession.pause() }
        queue = list
        current = track; loading = true; error = null; position = 0; length = track.seconds * 1000
        WebHistory.songs.add(HistoryStore.Entry(track.url, track.title, track.artist, track.thumbnail))
        // A downloaded song plays from the app's storage (no internet needed).
        MusicLibrary.localFile(track.url)?.let { f ->
            runCatching {
                player.stop()
                val m = Media(Vlc.lib, Uri.fromFile(f)).apply { addOption(":no-video") }
                player.media = m; m.release(); player.play()
            }.onFailure { loading = false; error = "Couldn't play \"${track.title}\"" }
            App.scope.launch { runCatching { loadSuggestions(track) } }
            return
        }
        retriedFor = null; freshFor = null
        App.scope.launch { start(track) }
    }

    /** The song the player retried without the YouTube engine (once per song). */
    private var retriedFor: String? = null
    private var freshFor: String? = null

    private suspend fun start(track: Track, skipEngine: Boolean = false) {
        run {
            val result = runCatching { audioUrl(track.url, skipEngine = skipEngine) }
            if (current != track) return
            val audio = result.getOrNull()
            if (audio == null) {
                loading = false
                error = "Couldn't play \"${track.title}\": " + (result.exceptionOrNull()?.message?.substringBefore('\n')?.take(120) ?: "no audio")
                return
            }
            withContext(Dispatchers.Main) {
                runCatching {
                    player.stop()
                    val m = Media(Vlc.lib, Uri.parse(audio)).apply {
                        addOption(":no-video")
                        // YouTube's servers expect the same browser the engine asked as.
                        addOption(":http-user-agent=" + io.github.sherazi5110.cloudstream.yt.YouTubeApi.MEDIA_USER_AGENT)
                    }
                    player.media = m
                    m.release()      // the player keeps its own reference
                    player.play()
                }.onFailure { loading = false; error = "Couldn't play \"${track.title}\"" }
            }
        }
    }

    /** Puts [track] right after the current song. */
    fun playNext(track: Track) {
        if (current == null) { play(track); return }
        val i = queue.indexOf(current)
        queue = queue.filterNot { it.url == track.url }.toMutableList().apply { add((queue.indexOf(current) + 1).coerceIn(0, size), track) }
        App.toast("Plays next: ${track.title}")
    }

    fun toggle() {
        when {
            player.isPlaying -> { player.pause(); savePlace() }
            current != null && (player.media == null || resumeAt > 0 && !loading && player.length <= 0) -> current?.let { play(it, queue.ifEmpty { listOf(it) }) }
            current != null -> { runCatching { io.github.sherazi5110.cloudstream.ui.YtSession.pause() }; player.play() }
        }
    }

    /** Where to start the song that's ready to continue (ms), after it loads. */
    private var resumeAt = 0L
    private val placePrefs get() = App.context.getSharedPreferences("music_place", 0)

    /** Remembers the song and the place in it, for Continue next time. */
    fun savePlace() {
        val t = current ?: return
        placePrefs.edit().putString("url", t.url).putString("title", t.title).putString("artist", t.artist).putString("art", t.thumbnail)
            .putLong("seconds", t.seconds).putLong("position", position).apply()
    }

    /** A saved number, whichever kind of number it was saved as (a settings copy from another device can change it). */
    private fun android.content.SharedPreferences.number(key: String): Long = (all[key] as? Number)?.toLong() ?: 0L

    /** Opening Music with nothing playing: the last song, ready to continue where it stopped (not playing yet). */
    fun restoreLast() {
        if (current != null) return
        val p = placePrefs
        val url = p.getString("url", null) ?: WebHistory.songs.items.firstOrNull()?.id ?: return
        val t = if (p.getString("url", null) != null) Track(url, p.getString("title", "").orEmpty(), p.getString("artist", "").orEmpty(), p.getString("art", null), p.number("seconds"))
            else WebHistory.songs.items.first().let { Track(it.id, it.title, it.subtitle, it.image, 0) }
        queue = listOf(t); current = t; playing = false; loading = false
        position = p.number("position"); length = t.seconds * 1000
        resumeAt = position
    }
    fun seekTo(ms: Long) { runCatching { player.time = ms } }
    /** The next song in the list; at the end, carries on with a suggestion (like YouTube Music's autoplay). */
    /** Songs after the current one. */
    val upNext: List<Track> get() = queue.drop(queue.indexOf(current) + 1)

    fun addToQueue(track: Track) {
        if (current == null) { play(track); return }
        queue = queue.filterNot { it.url == track.url || false } .let { q -> if (current in q) q + track else listOfNotNull(current) + q + track }
        App.toast("Added to queue")
    }

    /** Plays [track], then songs like it (YouTube's mix for it). */
    fun startMix(track: Track) {
        play(track)
        App.scope.launch {
            runCatching { loadSuggestions(track) }
            if (current?.url == track.url) queue = listOf(track) + suggestions.filter { it.url != track.url }
        }
    }

    fun next() {
        // Repeat this song: a finished song can't be moved back to the start, so it starts again.
        if (repeat == 2 && current != null) { runCatching { player.stop(); player.play() }.onFailure { play(current!!, queue) }; return }
        val i = queue.indexOf(current)
        if (shuffle && queue.size > 1) { queue.filter { it != current }.randomOrNull()?.let { play(it, queue); return } }
        queue.getOrNull(i + 1)?.let { play(it, queue); return }
        if (repeat == 1 && queue.isNotEmpty()) { play(queue.first(), queue); return }
        // Autoplay off (Settings → Music): the music stops at the end of the queue.
        if (!Settings.musicAutoplay) { playing = false; return }
        val more = suggestions.filter { s -> queue.none { it.url == s.url } }
        more.firstOrNull()?.let { play(it, queue + more) } ?: run { playing = false }
    }
    fun previous() { val i = queue.indexOf(current); if (position > 3000 || i <= 0) seekTo(0) else play(queue[i - 1], queue) }
    fun stop() { savePlace(); player.stop(); current = null; playing = false; MusicService.update() }

    /** Screenshot tests: a song playing and YouTube Music's Home, without the internet. */
    internal fun showForTests(now: Track?, list: List<Track>, at: Long, quick: List<Track>, shelves: List<io.github.sherazi5110.cloudstream.yt.YtMusic.Shelf>, on: Boolean = now != null) {
        current = now; queue = list; position = at; length = (now?.seconds ?: 0) * 1000; playing = on
        ytmQuick = quick; ytmShelves = shelves
    }

    /** Leaving Music (background play off): pauses and keeps the song, to continue when you come back. */
    fun pauseForLeaving() { runCatching { if (player.isPlaying) player.pause() }; savePlace(); MusicService.update() }
    /** Videos take over the sound: music pauses when a video starts. */
    fun pauseForVideo() { if (playing) runCatching { player.pause() } }
}
