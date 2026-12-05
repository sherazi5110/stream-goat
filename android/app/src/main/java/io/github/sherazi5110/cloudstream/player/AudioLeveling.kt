package io.github.sherazi5110.cloudstream.player

import android.media.audiofx.DynamicsProcessing
import android.os.Build

/**
 * "Even out loud and quiet sounds": a compressor that turns loud parts (music, explosions) down and, with make-up
 * gain, quiet parts (voices) up. VLC has its own; ExoPlayer gets Android's DynamicsProcessing (Android 9+) on its
 * audio session. [strength]: 1 light, 2 medium, 3 strong.
 */
object AudioLeveling {
    /** VLC compressor: threshold (dB), ratio, make-up gain (dB). */
    fun vlc(strength: Int): Triple<Int, Int, Int> = when (strength) {
        1 -> Triple(-18, 2, 5)
        3 -> Triple(-30, 8, 13)
        else -> Triple(-24, 4, 9)
    }

    /** Attaches a compressor and limiter to [session]; null when the device can't (before Android 9, or refused). */
    fun attach(session: Int, strength: Int): Any? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        return runCatching {
            val (threshold, ratio, gain) = vlc(strength)
            val channels = 2
            val config = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, channels,
                false, 0, true, 1, false, 0, true,
            ).build()
            val dp = DynamicsProcessing(0, session, config)
            for (ch in 0 until channels) {
                dp.setMbcBandAllChannelsTo(0, DynamicsProcessing.MbcBand(true, 20000f, 10f, 200f, ratio.toFloat(), threshold.toFloat(),
                    6f, -90f, 1f, 0f, gain.toFloat()))
                dp.setLimiterAllChannelsTo(DynamicsProcessing.Limiter(true, true, 0, 1f, 60f, 10f, -2f, 0f))
            }
            dp.enabled = true
            dp
        }.getOrNull()
    }

    fun release(effect: Any?) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) runCatching { (effect as? DynamicsProcessing)?.let { it.enabled = false; it.release() } }
    }
}
