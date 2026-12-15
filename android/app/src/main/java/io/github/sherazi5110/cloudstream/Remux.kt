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
    /** Why the last [mux] failed, in words (null after a success). */
    @Volatile var lastError: String? = null
        private set

    /** [progress] gets 0..1 as the samples are copied. The result is checked before it's called a success. */
    fun mux(video: File, audio: File?, out: File, progress: ((Float) -> Unit)? = null): Boolean {
        val extractors = mutableListOf<MediaExtractor>()
        var muxer: MediaMuxer? = null
        var started = false
        lastError = null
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
                // HLS pieces carry the picture's setup (SPS/PPS) inside the frames; Android's reader then leaves it out
                // and the MP4 writer stops with "Missing codec specific data". Rebuilt from the first key frame.
                plan[v to t] = m.addTrack(if (mime.startsWith("video/")) withSetup(fmt, video, t) else fmt)
                if (mime.startsWith("video/")) hasVideo = true
            }
            if (a != null && aTrack != null) {
                a.selectTrack(aTrack)
                plan[a to aTrack] = m.addTrack(a.getTrackFormat(aTrack))
            }
            if (!hasVideo) { lastError = "no picture found in the file"; return false }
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
            if (!playable(out, lastTime)) {
                android.util.Log.w("remux", "The rebuilt ${video.name} didn't pass the check"); out.delete()
                lastError = "the new file didn't pass the check (shorter than the video)"; return false
            }
            true
        } catch (t: Throwable) {
            android.util.Log.w("remux", "Couldn't rebuild ${video.name}: $t")
            PlaybackTrace.note("convert", "couldn't rebuild ${video.name}: ${PlaybackTrace.describe(t)}")
            lastError = t.message?.take(120) ?: t.javaClass.simpleName
            out.delete()
            false
        } finally {
            runCatching { if (started) muxer?.stop() }
            runCatching { muxer?.release() }
            extractors.forEach { runCatching { it.release() } }
        }
    }

    /** [fmt] with the picture's setup data (csd-0/csd-1), taken from the first key frame when the reader left it out. */
    private fun withSetup(fmt: MediaFormat, file: File, track: Int): MediaFormat {
        val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
        val avc = mime == MediaFormat.MIMETYPE_VIDEO_AVC; val hevc = mime == MediaFormat.MIMETYPE_VIDEO_HEVC
        if (!avc && !hevc) return fmt
        fun size(k: String) = if (fmt.containsKey(k)) fmt.getByteBuffer(k)?.remaining() ?: 0 else 0
        if (size("csd-0") >= 8 && (hevc || size("csd-1") >= 4)) return fmt
        val frame = firstKeyFrame(file, track) ?: return fmt
        val units = nalUnits(frame)
        fun type(u: ByteArray) = if (avc) u[0].toInt() and 0x1f else (u[0].toInt() shr 1) and 0x3f
        val start = byteArrayOf(0, 0, 0, 1)
        if (avc) {
            val sps = units.firstOrNull { type(it) == 7 } ?: return fmt
            val pps = units.firstOrNull { type(it) == 8 } ?: return fmt
            fmt.setByteBuffer("csd-0", ByteBuffer.wrap(start + sps))
            fmt.setByteBuffer("csd-1", ByteBuffer.wrap(start + pps))
        } else {
            val setup = listOf(32, 33, 34).map { t -> units.firstOrNull { type(it) == t } ?: return fmt }
            fmt.setByteBuffer("csd-0", ByteBuffer.wrap(setup.fold(ByteArray(0)) { acc, u -> acc + start + u }))
        }
        PlaybackTrace.note("convert", "rebuilt the missing ${if (avc) "H.264" else "H.265"} setup from the first key frame")
        return fmt
    }

    private fun firstKeyFrame(file: File, track: Int): ByteArray? = runCatching {
        val ex = MediaExtractor().apply { setDataSource(file.path); selectTrack(track) }
        try {
            val buf = ByteBuffer.allocateDirect(8 * 1024 * 1024)
            repeat(600) {
                val n = ex.readSampleData(buf, 0)
                if (n < 0) return null
                if ((ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0 || it == 0) {
                    val bytes = ByteArray(n); buf.position(0); buf.get(bytes, 0, n)
                    if (nalUnits(bytes).size > 1 || it > 0) return bytes
                }
                if (!ex.advance()) return null
            }
            null
        } finally { ex.release() }
    }.getOrNull()

    /** The NAL units of a frame: split at 00 00 01 start codes, or (no start code) read as 4-byte lengths. */
    internal fun nalUnits(b: ByteArray): List<ByteArray> {
        val starts = mutableListOf<Int>()
        var i = 0
        while (i + 2 < b.size) {
            if (b[i] == 0.toByte() && b[i + 1] == 0.toByte() && b[i + 2] == 1.toByte()) { starts += i + 3; i += 3 } else i++
        }
        if (starts.isNotEmpty()) return starts.mapIndexed { k, s ->
            var end = if (k + 1 < starts.size) starts[k + 1] - 3 else b.size
            while (end > s && b[end - 1] == 0.toByte()) end--   // a 4-byte start code's leading zero
            b.copyOfRange(s, end)
        }.filter { it.isNotEmpty() }
        val out = mutableListOf<ByteArray>(); var p = 0
        while (p + 4 <= b.size) {
            val len = ((b[p].toInt() and 0xff) shl 24) or ((b[p + 1].toInt() and 0xff) shl 16) or ((b[p + 2].toInt() and 0xff) shl 8) or (b[p + 3].toInt() and 0xff)
            if (len <= 0 || p + 4 + len > b.size) break
            out += b.copyOfRange(p + 4, p + 4 + len); p += 4 + len
        }
        return out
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
