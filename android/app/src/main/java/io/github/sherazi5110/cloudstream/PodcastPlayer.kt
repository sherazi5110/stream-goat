// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package io.github.sherazi5110.cloudstream

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.lagradost.cloudstream3.app
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request

/**
 * The podcast episode playing, and its live subtitles: the audio just ahead of where you are goes, a minute at a time,
 * to speech to text on your own API key (Settings → Metadata & integrations), then, if you picked a language, to the
 * translator. The lines show above the player as they're spoken.
 */
object PodcastPlayer {
    data class Cue(val start: Long, val end: Long, val text: String)

    var show by mutableStateOf<Podcasts.Show?>(null)
        private set
    var episode by mutableStateOf<Podcasts.Episode?>(null)
        private set
    var playing by mutableStateOf(false)
        private set
    var loading by mutableStateOf(false)
        private set
    var position by mutableLongStateOf(0L)
        private set
    var duration by mutableLongStateOf(0L)
        private set
    var speed by mutableFloatStateOf(1f)
    var error by mutableStateOf<String?>(null)
    /** Trim silence: quiet gaps are skipped. */
    var trimSilence by mutableStateOf(false)
        private set
    /** Sleep: the time the episode pauses (ms since epoch), -1 at the end of the episode, 0 off. */
    var sleepAt by mutableLongStateOf(0L)
        private set
    private val saved = mutableStateOf(Podcasts.saved())
    /** Episodes saved to play next, in order; kept when the app closes. */
    var queue: List<Pair<Podcasts.Show, Podcasts.Episode>>
        get() = saved.value
        private set(list) { if (list == saved.value) return; saved.value = list; Podcasts.keepSaved(list) }

    fun enqueue(s: Podcasts.Show, e: Podcasts.Episode) {
        if (queue.none { it.second.guid == e.guid }) queue = queue + (s to e)
    }
    fun dequeue(e: Podcasts.Episode) { queue = queue.filter { it.second.guid != e.guid } }

    fun trimSilence(on: Boolean) { trimSilence = on; created?.skipSilenceEnabled = on }

    /** Off → 15 min → 30 min → end of episode → off. */
    fun cycleSleep() {
        sleepAt = when {
            sleepAt == 0L -> System.currentTimeMillis() + 15 * 60_000
            sleepAt > 0 && sleepAt - System.currentTimeMillis() <= 15 * 60_000 -> System.currentTimeMillis() + 30 * 60_000
            sleepAt > 0 -> -1L
            else -> 0L
        }
    }

    // ---------- live subtitles
    var subtitlesOn by mutableStateOf(false)
        private set
    /** Translate the lines into this language (a code); null shows them as spoken. */
    var subtitleLanguage by mutableStateOf<String?>(null)
        private set
    var cues by mutableStateOf<List<Cue>>(emptyList())
        private set
    /** What the subtitles are doing ("Listening…", a problem), shown when there's no line. */
    var subtitleStatus by mutableStateOf<String?>(null)
        private set
    private var coveredFrom = 0L
    private var coveredUntil = 0L
    private var working = false
    private var retryAt = 0L
    private var contentLength = -1L

    private var created: ExoPlayer? = null
    private val player: ExoPlayer get() = created ?: build().also { created = it }
    private var ticker: Job? = null
    private var lastSave = 0L

    private fun build(): ExoPlayer {
        val ctx = App.context
        val http = DefaultHttpDataSource.Factory().setUserAgent("Mozilla/5.0 (Linux; Android 14) StreamGoat").setAllowCrossProtocolRedirects(true)
        return ExoPlayer.Builder(ctx).setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(ctx, http)))
            // It played on over phone calls and other apps' sound (no audio focus), kept playing out loud when
            // headphones were unplugged, and could stall with the screen off (no wake lock for the stream).
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build().apply {
            PlaybackTrace.follow("podcast", this)
            addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    playing = isPlaying
                    if (isPlaying) { error = null; Music.pauseForVideo(); io.github.sherazi5110.cloudstream.ui.YtSession.pause() } else save()
                }
                override fun onPlaybackStateChanged(state: Int) {
                    loading = state == Player.STATE_BUFFERING
                    if (state == Player.STATE_ENDED) {
                        save()
                        // Sleep at the end of the episode: stop here. Otherwise the next saved episode plays.
                        if (sleepAt == -1L) { sleepAt = 0; return }
                        episode?.let(::dequeue); queue.firstOrNull()?.let { (s, e) -> play(s, e) }
                    }
                }
                override fun onPlayerError(e: androidx.media3.common.PlaybackException) { error = "Couldn't play this episode (${e.errorCodeName})" }
                override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
                    // A jump outside the lines made so far: they start again from there.
                    if (reason == Player.DISCONTINUITY_REASON_SEEK && (new.positionMs < coveredFrom || new.positionMs > coveredUntil + 5_000)) {
                        coveredFrom = new.positionMs; coveredUntil = new.positionMs
                    }
                }
            })
        }
    }

    fun play(s: Podcasts.Show, e: Podcasts.Episode) {
        if (episode?.guid == e.guid) { player.play(); return }
        save()
        PlaybackTrace.note("podcast", "play ${s.title.take(40)}: ${e.title.take(60)} ${PlaybackTrace.where(e.audioUrl)}")
        show = s; episode = e; error = null; cues = emptyList(); subtitleStatus = null
        contentLength = -1; retryAt = 0
        val start = Podcasts.positionOf(e).takeIf { e.durationSec <= 0 || it < e.durationSec * 1000 * 0.95 } ?: 0L
        coveredFrom = start; coveredUntil = start
        player.setMediaItem(MediaItem.fromUri(e.audioUrl), start)
        player.setPlaybackSpeed(speed)
        player.skipSilenceEnabled = trimSilence
        dequeue(e)
        player.prepare(); player.play()
        if (ticker?.isActive != true) ticker = App.scope.launch(Dispatchers.Main) {
            while (true) {
                created?.let { p ->
                    position = p.currentPosition; duration = p.duration.coerceAtLeast(0)
                    if (p.isPlaying && System.currentTimeMillis() - lastSave > 10_000) save()
                    if (subtitlesOn && p.isPlaying) feedSubtitles()
                    if (sleepAt > 0 && System.currentTimeMillis() >= sleepAt) { sleepAt = 0; p.pause() }
                }
                delay(400)
            }
        }
    }

    fun toggle() { val p = created ?: return; if (p.isPlaying) p.pause() else p.play() }
    fun pause() { created?.takeIf { it.isPlaying }?.pause() }
    fun seekTo(ms: Long) { created?.seekTo(ms.coerceAtLeast(0)) }
    fun skip(by: Long) { created?.let { it.seekTo((it.currentPosition + by).coerceIn(0, it.duration.coerceAtLeast(0).takeIf { d -> d > 0 } ?: Long.MAX_VALUE)) } }
    fun setRate(r: Float) { speed = r; created?.setPlaybackSpeed(r) }

    fun close() {
        save()
        ticker?.cancel(); ticker = null
        created?.let { it.stop(); it.clearMediaItems() }
        if (Memory.saver) { created?.release(); created = null }
        show = null; episode = null; playing = false; cues = emptyList(); subtitlesOn = false
    }

    private fun save() {
        val s = show ?: return; val e = episode ?: return; val p = created ?: return
        if (p.currentPosition <= 0) return
        lastSave = System.currentTimeMillis()
        Podcasts.saveProgress(s, e, p.currentPosition, p.duration.coerceAtLeast(e.durationSec * 1000))
    }

    // ---------------------------------------------------------------- live subtitles

    /** Live subtitles on or off; [language] translates them (null: as spoken). */
    fun setSubtitles(on: Boolean, language: String? = subtitleLanguage) {
        val changed = language != subtitleLanguage
        subtitlesOn = on; subtitleLanguage = language
        if (changed || !on) { cues = emptyList(); coveredFrom = position; coveredUntil = position }
        subtitleStatus = when {
            !on -> null
            !SpeechToText.ready -> "Live subtitles need a speech-to-text service: Settings → Metadata & integrations → AI"
            !isMp3() -> "Live subtitles work with MP3 episodes; this one is another format"
            else -> "Listening…"
        }
    }

    private fun isMp3(): Boolean {
        val e = episode ?: return false
        return e.mime?.contains("mpeg") == true || e.audioUrl.substringBefore('?').endsWith(".mp3", true) || e.mime.isNullOrBlank()
    }

    /** The cue at [at] ms, or null. */
    fun cueAt(at: Long): Int = cues.indexOfLast { it.start <= at && at < it.end + 1500 }

    /** Keeps lines ready ~25 s ahead: the next minute of audio is fetched, transcribed and, if asked, translated. */
    private fun feedSubtitles() {
        if (working || !SpeechToText.ready || !isMp3() || System.currentTimeMillis() < retryAt) return
        val e = episode ?: return
        val pos = position
        if (pos < coveredFrom || pos > coveredUntil + 5_000) { coveredFrom = pos; coveredUntil = pos }
        if (coveredUntil - pos > 25_000) return
        val dur = duration.takeIf { it > 0 } ?: e.durationSec * 1000
        if (dur <= 0 || coveredUntil >= dur) return
        val from = coveredUntil
        val to = minOf(from + 60_000, dur)
        val lang = subtitleLanguage
        working = true
        App.scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    if (contentLength <= 0) contentLength = lengthOf(e.audioUrl)
                    if (contentLength <= 0) throw java.io.IOException("The episode's host doesn't say its size")
                    val a = contentLength * from / dur; val b = contentLength * to / dur
                    val bytes = range(e.audioUrl, a, b)
                    val mime = if (SpeechToText.provider == SpeechToText.Provider.GEMINI) "audio/mp3" else "audio/mpeg"
                    val segs = SpeechToText.transcribe(bytes, mime)
                    val texts = segs.map { it.text }
                    val shown = if (lang != null && texts.isNotEmpty()) SubtitleTranslator.translateTexts(texts, lang) else texts
                    segs.zip(shown) { s, t -> Cue(from + (s.start * 1000).toLong(), from + (s.end * 1000).toLong(), t) }
                }
            }
            withContext(Dispatchers.Main) {
                working = false
                if (episode?.guid != e.guid || lang != subtitleLanguage) return@withContext
                result.onSuccess { new ->
                    cues = (cues.filter { it.end < from || it.start >= to } + new).sortedBy { it.start }.takeLast(400)
                    coveredUntil = to; subtitleStatus = null
                }.onFailure {
                    subtitleStatus = it.message ?: "Couldn't make subtitles"
                    retryAt = System.currentTimeMillis() + 30_000
                }
            }
        }
    }

    private fun lengthOf(url: String): Long {
        val req = Request.Builder().url(url).head().header("User-Agent", "Mozilla/5.0 (Linux; Android 14) StreamGoat").build()
        val head = runCatching { app.baseClient.newCall(req).execute().use { it.header("Content-Length")?.toLongOrNull() } }.getOrNull()
        if (head != null && head > 0) return head
        // Hosts that don't answer HEAD: the total from a one-byte range.
        val r = Request.Builder().url(url).header("Range", "bytes=0-0").header("User-Agent", "Mozilla/5.0 (Linux; Android 14) StreamGoat").build()
        return app.baseClient.newCall(r).execute().use { it.header("Content-Range")?.substringAfter('/')?.toLongOrNull() ?: -1 }
    }

    private fun range(url: String, from: Long, to: Long): ByteArray {
        val req = Request.Builder().url(url).header("Range", "bytes=$from-$to").header("User-Agent", "Mozilla/5.0 (Linux; Android 14) StreamGoat").build()
        app.baseClient.newCall(req).execute().use { r ->
            if (r.code != 206 && r.code != 200) throw java.io.IOException("The episode's host refused (HTTP ${r.code})")
            if (r.code == 200) throw java.io.IOException("The episode's host doesn't allow reading part of the file")
            return r.body.bytes()
        }
    }
}
