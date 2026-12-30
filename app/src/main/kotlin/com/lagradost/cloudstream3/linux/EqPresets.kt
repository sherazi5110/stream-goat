package com.lagradost.cloudstream3.linux

import uk.co.caprica.vlcj.player.base.Equalizer

/** VLC's equalizer presets (its preamp and ten bands, in dB), kept here so they work with mpv on a computer without VLC. */
object EqPresets {
    private val table = listOf(
        "Flat" to "12 0 0 0 0 0 0 0 0 0 0",
        "Classical" to "12 0 0 0 0 0 0 -7.2 -7.2 -7.2 -9.6",
        "Club" to "6 0 0 8 5.6 5.6 5.6 3.2 0 0 0",
        "Dance" to "5 9.6 7.2 2.4 0 0 -5.6 -7.2 -7.2 0 0",
        "Full bass" to "5 -8 9.6 9.6 5.6 1.6 -4 -8 -10.4 -11.2 -11.2",
        "Full bass and treble" to "4 7.2 5.6 0 -7.2 -4.8 1.6 8 11.2 12 12",
        "Full treble" to "3 -9.6 -9.6 -9.6 -4 2.4 11.2 16 16 16 16.8",
        "Headphones" to "4 4.8 11.2 5.6 -3.2 -2.4 1.6 4.8 9.6 12.8 14.4",
        "Large Hall" to "5 10.4 10.4 5.6 5.6 0 -4.8 -4.8 -4.8 0 0",
        "Live" to "7 -4.8 0 4 5.6 5.6 5.6 4 2.4 2.4 2.4",
        "Party" to "6 7.2 7.2 0 0 0 0 0 0 7.2 7.2",
        "Pop" to "6 -1.6 4.8 7.2 8 5.6 0 -2.4 -2.4 -1.6 -1.6",
        "Reggae" to "8 0 0 0 -5.6 0 6.4 6.4 0 0 0",
        "Rock" to "5 8 4.8 -5.6 -8 -3.2 4 8.8 11.2 11.2 11.2",
        "Ska" to "6 -2.4 -4.8 -4 0 4 5.6 8.8 9.6 11.2 9.6",
        "Soft" to "5 4.8 1.6 0 -2.4 0 4 8 9.6 11.2 12",
        "Soft rock" to "7 4 4 2.4 0 -4 -5.6 -3.2 0 2.4 8.8",
        "Techno" to "5 8 5.6 0 -5.6 -4.8 0 8 9.6 9.6 8.8",
    )
    val names: List<String> = table.map { it.first }

    /** The preset at [i]; null when there's none (off). */
    fun at(i: Int): Equalizer? = table.getOrNull(i)?.second?.split(' ')?.map { it.toFloat() }?.let { v ->
        Equalizer(v.size - 1).apply { setPreamp(v[0]); setAmps(FloatArray(v.size - 1) { k -> v[k + 1] }) }
    }
}
