package io.github.sherazi5110.cloudstream.yt

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.dash.manifest.DashManifest
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.dash.manifest.RangedUri
import androidx.media3.exoplayer.dash.manifest.Representation
import androidx.media3.exoplayer.dash.manifest.SegmentBase
import java.io.InputStream

/**
 * YouTube live DASH, read the way MeeTube (and SmartTube before it) reads it (GPL-3.0, ported from MeeTube's
 * LiveDashManifestParser). YouTube's live manifests count segment times from the start of the stream while their
 * first segment number moves with every refresh, so the stock parser works out a broken live window: the player
 * lost its place at the live edge and kept stopping to load. Here the first manifest is counted from zero and each
 * refresh only adds its new segments at the end, so the window only grows.
 *
 * One parser per stream: it keeps that stream's manifest.
 */
@UnstableApi
class LiveDashParser : DashManifestParser() {
    private var old: DashManifest? = null
    private var oldLast = 0L

    override fun parse(uri: Uri, inputStream: InputStream): DashManifest {
        val manifest = super.parse(uri, inputStream)
        if (!appendable(manifest)) return manifest
        append(manifest)
        return old ?: manifest
    }

    private fun append(fresh: DashManifest) {
        // A young stream (shorter than its rewind window) starts at segment 0: nothing to fix.
        if (firstNum(fresh) == 0L) { old = fresh; oldLast = lastNum(fresh); return }
        val freshLast = lastNum(fresh)
        val kept = old
        if (kept == null) {
            // First manifest of an older stream: kept, counted from zero.
            val period = fresh.getPeriod(0)
            set(period, "startMs", 0L)
            for (set in period.adaptationSets) for (rep in set.representations) {
                val list = get(rep, "segmentBase")
                set(list, "presentationTimeOffset", 0L); set(list, "startNumber", 0L)
            }
            old = fresh; oldLast = freshLast
            return
        }
        val oldPeriod = kept.getPeriod(0); val newPeriod = fresh.getPeriod(0)
        for (i in oldPeriod.adaptationSets.indices) for (j in oldPeriod.adaptationSets[i].representations.indices)
            appendRep(oldPeriod.adaptationSets[i].representations[j], newPeriod.adaptationSets[i].representations[j], freshLast - oldLast)
        oldLast = freshLast
        // media3 drops a manifest no newer than an expiry the stream signalled; the kept one takes the fresh time.
        if (kept.publishTimeMs != fresh.publishTimeMs) set(kept, "publishTimeMs", fresh.publishTimeMs)
    }

    @Suppress("UNCHECKED_CAST")
    private fun appendRep(oldRep: Representation, newRep: Representation, shift: Long) {
        if (shift <= 0) return
        val oldList = get(oldRep, "segmentBase"); val newList = get(newRep, "segmentBase")
        val oldSegs = get(oldList, "mediaSegments") as MutableList<RangedUri>
        val newSegs = get(newList, "mediaSegments") as List<RangedUri>
        // Missed more than a whole manifest (the phone slept): fail, and the stream is opened afresh.
        check(newSegs.size >= shift) { "Live refresh gap wider than the manifest" }
        oldSegs.addAll(newSegs.subList(newSegs.size - shift.toInt(), newSegs.size))
        val timeline = get(oldList, "segmentTimeline") as MutableList<SegmentBase.SegmentTimelineElement>
        if (oldSegs.size != timeline.size) {
            val last = timeline.last()
            val dur = get(last, "duration") as Long; val start = get(last, "startTime") as Long
            for (i in 1..shift) timeline.add(SegmentBase.SegmentTimelineElement(start + dur * i, dur))
        }
    }

    companion object {
        /** Live, one period, every set made of segment lists: the shape YouTube sends. */
        private fun appendable(m: DashManifest): Boolean {
            if (!m.dynamic || m.periodCount == 0) return false
            val sets = m.getPeriod(0).adaptationSets
            return sets.isNotEmpty() && sets.all { s ->
                val rep = s.representations.firstOrNull()
                rep is Representation.MultiSegmentRepresentation && runCatching { get(rep, "segmentBase") }.getOrNull() is SegmentBase.SegmentList
            }
        }

        private fun index(m: DashManifest) = m.getPeriod(0).adaptationSets[0].representations[0].index!!
        private fun firstNum(m: DashManifest) = index(m).firstSegmentNum
        private fun lastNum(m: DashManifest) = index(m).let { it.firstSegmentNum + it.getSegmentCount(C.TIME_UNSET) - 1 }

        private fun field(o: Any, name: String): java.lang.reflect.Field {
            var c: Class<*>? = o.javaClass
            while (c != null) {
                runCatching { return c.getDeclaredField(name).apply { isAccessible = true } }
                c = c.superclass
            }
            throw NoSuchFieldException(name)
        }
        private fun get(o: Any, name: String): Any = field(o, name).get(o)!!
        private fun set(o: Any, name: String, v: Any) = field(o, name).set(o, v)
    }
}
