package io.github.sherazi5110.cloudstream

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer

/**
 * Rebuilds a downloaded video as an ordinary MP4 with an index, with Android's own tools (no re-encoding):
 *  - stream pieces joined end to end (MPEG-TS or fragmented MP4) seek properly afterwards: before, VLC went back to
 *    the start on a seek and ExoPlayer played in jumps;
 *  - a separate audio track (sources that keep the sound apart from the picture) goes into the same file.
 * Returns false when Android can't (an unusual codec): the caller then keeps what it has.
 */
object Remux {
    /** [progress] gets 0..1 as the samples are copied. The result is checked before it's called a success. */
    fun mux(video: File, audio: File?, out: File, progress: ((Float) -> Unit)? = null): Boolean {
        val extractors = mutableListOf<MediaExtractor>()
        var muxer: MediaMuxer? = null
        var started = false
        return try {
            val v = MediaExtractor().apply { setDataSource(video.path) }.also { extractors += it }
            val a = audio?.takeIf { it.isFile && it.length() > 0 }?.let { f -> runCatching { MediaExtractor().apply { setDataSource(f.path) } }.getOrNull() }
                ?.also { extractors += it }
            val aTrack = a?.let { ex -> (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/") } }
            val m = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4).also { muxer = it }
            // (extractor, its track) → the muxer's track
            val plan = HashMap<Pair<MediaExtractor, Int>, Int>()
            var hasVideo = false
            for (t in 0 until v.trackCount) {
                val fmt = v.getTrackFormat(t)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                val take = mime.startsWith("video/") || (mime.startsWith("audio/") && aTrack == null)
                if (!take) continue
                v.selectTrack(t)
                plan[v to t] = m.addTrack(fmt)
                if (mime.startsWith("video/")) hasVideo = true
            }
            if (a != null && aTrack != null) {
                a.selectTrack(aTrack)
                plan[a to aTrack] = m.addTrack(a.getTrackFormat(aTrack))
            }
            if (!hasVideo) return false
            m.start(); started = true
            val buf = ByteBuffer.allocateDirect(8 * 1024 * 1024)
            val info = MediaCodec.BufferInfo()
            // Pieces joined end to end can restart their clock; keep each track's time going forward.
            val shift = HashMap<Int, Long>()
            val last = HashMap<Int, Long>()
            val totalBytes = (video.length() + (audio?.length() ?: 0L)).coerceAtLeast(1L)
            var copied = 0L
            var shown = -1
            var lastTime = 0L
            val active = extractors.filter { ex -> plan.keys.any { it.first === ex } }.toMutableList()
            // Samples in time order across both files, so the muxer can interleave them without holding them all.
            while (active.isNotEmpty()) {
                val ex = active.minBy { it.sampleTime.takeIf { t -> t >= 0 } ?: Long.MAX_VALUE }
                val track = ex.sampleTrackIndex
                if (track < 0) { active.remove(ex); continue }
                val dst = plan[ex to track]
                if (dst != null) {
                    buf.clear()
                    val size = ex.readSampleData(buf, 0)
                    if (size < 0) { active.remove(ex); continue }
                    var time = ex.sampleTime + (shift[dst] ?: 0L)
                    val prev = last[dst]
                    if (prev != null && time < prev - 2_000_000) {   // a jump back of more than 2 s: a new piece's clock
                        shift[dst] = (shift[dst] ?: 0L) + (prev - time) + 40_000
                        time = prev + 40_000
                    }
                    last[dst] = maxOf(prev ?: time, time)
                    val key = (ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0
                    info.set(0, size, time.coerceAtLeast(0), if (key) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                    m.writeSampleData(dst, buf, info)
                    lastTime = maxOf(lastTime, time)
                    copied += size
                    val pct = (copied * 100 / totalBytes).toInt().coerceAtMost(99)
                    if (pct != shown) { shown = pct; progress?.invoke(pct / 100f) }
                }
                if (!ex.advance()) active.remove(ex)
            }
            m.stop(); started = false
            m.release(); muxer = null
            if (!playable(out, lastTime)) { android.util.Log.w("remux", "The rebuilt ${video.name} didn't pass the check"); out.delete(); return false }
            true
        } catch (t: Throwable) {
            android.util.Log.w("remux", "Couldn't rebuild ${video.name}: $t")
            out.delete()
            false
        } finally {
            runCatching { if (started) muxer?.stop() }
            runCatching { muxer?.release() }
            extractors.forEach { runCatching { it.release() } }
        }
    }

    /** The rebuilt file opens, has a picture and lasts about as long as what was copied into it. */
    private fun playable(file: File, lastTimeUs: Long): Boolean = runCatching {
        if (file.length() < 1024) return false
        val ex = MediaExtractor().apply { setDataSource(file.path) }
        try {
            val formats = (0 until ex.trackCount).map { ex.getTrackFormat(it) }
            if (formats.none { it.getString(MediaFormat.KEY_MIME).orEmpty().startsWith("video/") }) return false
            val duration = formats.maxOfOrNull { if (it.containsKey(MediaFormat.KEY_DURATION)) it.getLong(MediaFormat.KEY_DURATION) else 0L } ?: 0L
            duration >= lastTimeUs * 9 / 10
        } finally { ex.release() }
    }.getOrDefault(false)
}
