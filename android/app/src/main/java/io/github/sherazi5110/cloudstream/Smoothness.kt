package io.github.sherazi5110.cloudstream

import android.app.Activity
import androidx.metrics.performance.JankStats

/**
 * Smoothness report (Settings → App logs): every frame the app draws is counted, and the late ones ("janky": Android
 * missed the screen's refresh) too, with Android's own measure (JankStats). Moving around with the remote gives a
 * number to compare before and after a change, on the device itself.
 */
object Smoothness {
    @Volatile var frames = 0L; private set
    @Volatile var janky = 0L; private set
    @Volatile var since = System.currentTimeMillis(); private set
    private var stats: JankStats? = null

    fun track(activity: Activity) {
        runCatching {
            stats = JankStats.createAndTrack(activity.window) { f ->
                frames++
                if (f.isJank) janky++
            }
        }
    }

    fun reset() { frames = 0; janky = 0; since = System.currentTimeMillis() }

    /** "1 204 frames in 2 min · 3.1% late" */
    fun report(): String {
        val min = (System.currentTimeMillis() - since) / 60_000.0
        val pct = if (frames > 0) janky * 100.0 / frames else 0.0
        return "%,d frames in %.1f min · %d late (%.1f%%)".format(frames, min, janky, pct)
    }
}
