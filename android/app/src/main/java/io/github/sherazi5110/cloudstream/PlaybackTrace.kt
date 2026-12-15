package io.github.sherazi5110.cloudstream

import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * What the players did lately, to find why something went wrong: which stream was tried, every stop to load (how
 * long, how much was buffered), errors with their code, cause and the server's answer, quality changes, dropped
 * frames, the live window, and each recovery step. Kept in memory only (the last 400 lines); it goes into "Report a
 * glitch" and the test builds' developer logs, with addresses cut to their host and secrets blanked.
 */
object PlaybackTrace {
    private val lines = ArrayDeque<String>()
    private val time = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    /** One line from [who] ("yt", "player", "podcast"). Safe from any thread. */
    fun note(who: String, text: String) {
        synchronized(lines) {
            lines.addLast("${time.format(Date())} [$who] ${GlitchReport.redact(text).take(300)}")
            while (lines.size > 400) lines.removeFirst()
        }
    }

    /** The last [count] lines, oldest first. */
    fun tail(count: Int = 400): String = synchronized(lines) { lines.toList().takeLast(count).joinToString("\n") }

    /** An address as host and the start of its path: enough to tell which server, never its signed query. */
    fun where(url: String?): String = runCatching {
        val u = android.net.Uri.parse(url ?: return "?")
        if (u.scheme == "file" || u.scheme == "data") return u.scheme + ":"
        (u.host ?: "?") + (u.path ?: "").take(40)
    }.getOrDefault("?")

    /** The error, its causes, and (for a refused address) the server's code and host. */
    fun describe(e: Throwable): String = buildString {
        if (e is PlaybackException) append(e.errorCodeName).append(": ")
        var c: Throwable? = e; var depth = 0
        while (c != null && depth < 5) {
            if (depth > 0) append(" ← ")
            append(c.javaClass.simpleName).append(c.message?.let { " " + it.take(120) }.orEmpty())
            if (c is HttpDataSource.InvalidResponseCodeException) append(" [HTTP ${c.responseCode} from ${where(c.dataSpec.uri.toString())}]")
            else if (c is HttpDataSource.HttpDataSourceException) append(" [at ${where(c.dataSpec.uri.toString())}]")
            c = c.cause; depth++
        }
    }

    /** Follows [player] and notes what matters as it happens. */
    @OptIn(UnstableApi::class)
    fun follow(who: String, player: ExoPlayer) {
        player.addAnalyticsListener(object : AnalyticsListener {
            private var bufferingSince = 0L
            private var lastBandwidth = 0L
            private var lastLive = 0L

            override fun onPlaybackStateChanged(t: AnalyticsListener.EventTime, state: Int) {
                val now = System.currentTimeMillis()
                when (state) {
                    Player.STATE_BUFFERING -> { bufferingSince = now; note(who, "loading at ${sec(t.currentPlaybackPositionMs)} (buffered ${sec(player.totalBufferedDuration)} ahead)") }
                    Player.STATE_READY -> {
                        if (bufferingSince > 0) note(who, "ready after ${now - bufferingSince} ms at ${sec(t.currentPlaybackPositionMs)}")
                        bufferingSince = 0
                    }
                    Player.STATE_ENDED -> note(who, "ended")
                    Player.STATE_IDLE -> note(who, "idle")
                }
            }

            override fun onPlayerError(t: AnalyticsListener.EventTime, error: PlaybackException) =
                note(who, "ERROR at ${sec(t.currentPlaybackPositionMs)}: ${describe(error)}")

            override fun onLoadError(t: AnalyticsListener.EventTime, load: LoadEventInfo, data: MediaLoadData, error: java.io.IOException, wasCanceled: Boolean) {
                val code = (error as? HttpDataSource.InvalidResponseCodeException)?.responseCode
                note(who, "load failed (${kind(data.dataType)}${code?.let { ", HTTP $it" }.orEmpty()}) ${where(load.uri.toString())}: ${error.javaClass.simpleName} ${error.message?.take(80).orEmpty()}")
            }

            override fun onDownstreamFormatChanged(t: AnalyticsListener.EventTime, data: MediaLoadData) {
                val f = data.trackFormat ?: return
                if (f.height > 0) note(who, "video ${f.height}p ${f.bitrate.takeIf { it > 0 }?.let { "${it / 1000} kbps " }.orEmpty()}${f.codecs.orEmpty()}")
                else if (f.sampleMimeType?.startsWith("audio") == true) note(who, "audio ${f.bitrate.takeIf { it > 0 }?.let { "${it / 1000} kbps " }.orEmpty()}${f.codecs.orEmpty()} ${f.language.orEmpty()}")
            }

            override fun onDroppedVideoFrames(t: AnalyticsListener.EventTime, dropped: Int, elapsedMs: Long) {
                if (dropped >= 10) note(who, "dropped $dropped frames in ${elapsedMs} ms")
            }

            override fun onBandwidthEstimate(t: AnalyticsListener.EventTime, totalLoadTimeMs: Int, totalBytesLoaded: Long, bitrateEstimate: Long) {
                // Only big changes (halved or doubled): the connection got slower or faster.
                if (lastBandwidth == 0L || bitrateEstimate < lastBandwidth / 2 || bitrateEstimate > lastBandwidth * 2) {
                    note(who, "connection ~${bitrateEstimate / 1000} kbps"); lastBandwidth = bitrateEstimate
                }
            }

            override fun onTimelineChanged(t: AnalyticsListener.EventTime, reason: Int) {
                if (t.timeline.isEmpty) return
                val w = t.timeline.getWindow(0, Timeline.Window())
                if (!w.isLive) return
                // Live: the window when it starts, then every 30 s at most (each manifest refresh would flood it).
                val now = System.currentTimeMillis()
                if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED || now - lastLive > 30_000) {
                    lastLive = now
                    note(who, "live window ${sec(w.durationMs)}, at ${sec(player.currentPosition)}, ${sec(player.currentLiveOffset)} behind live")
                }
            }

            override fun onPositionDiscontinuity(t: AnalyticsListener.EventTime, old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK || reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT)
                    note(who, "seek ${sec(old.positionMs)} → ${sec(new.positionMs)}")
            }
        })
    }

    private fun kind(type: Int) = when (type) {
        androidx.media3.common.C.DATA_TYPE_MANIFEST -> "manifest"
        androidx.media3.common.C.DATA_TYPE_MEDIA -> "media"
        androidx.media3.common.C.DATA_TYPE_MEDIA_INITIALIZATION -> "init"
        else -> "data $type"
    }

    private fun sec(ms: Long): String = if (ms == androidx.media3.common.C.TIME_UNSET || ms < 0) "?" else "%.1fs".format(Locale.US, ms / 1000f)
}
