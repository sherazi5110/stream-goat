package com.lagradost.cloudstream3.linux

import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.Test

/** Settings → Player → Language, quality and subtitles: which track and source your languages pick. */
class PreferredTest {
    private val hiEn = Preferred.languages("hi, en")
    private fun pick(vararg tracks: String, l: List<String> = hiEn) = Preferred.pick(tracks.toList(), l) { it }
    private fun place(name: String, l: List<String> = hiEn) = Preferred.place(name, Preferred.tags(name), l)

    @Test fun `codes and names are the same language, once`() = assertEquals(listOf("Hindi", "English"), Preferred.languages("hi,Hindi, en,,eng".replace(",eng", "")))

    @Test fun `the first language wins wherever it is in the file, then the second`() {
        assertEquals("Hindi · 5.1", pick("English · 5.1", "Hindi · 5.1"))
        assertEquals("Track 2 - [hin]", pick("Track 1 - [eng]", "Track 2 - [hin]"))
        assertEquals("English", pick("Tamil", "English", "Telugu"))
        assertEquals("fre", pick("eng", "fre", l = Preferred.languages("fr")))
        assertEquals(null, pick("Tamil", "Telugu"))
    }

    @Test fun `a short code is a word, not letters inside another language's name`() {
        assertFalse(Preferred.speaks("Chinese", "hi")); assertFalse(Preferred.speaks("French", "en")); assertFalse(Preferred.speaks("Armenian", "en"))
        assertTrue(Preferred.speaks("[hi] stereo", "hi")); assertTrue(Preferred.speaks("हिन्दी", "hi")); assertTrue(Preferred.speaks("Bengali", "bn"))
    }

    @Test fun `sources - first language, second, maybe, doesn't say, another one`() {
        val order = listOf("Server Hindi 720p", "Dual audio [Hindi + English]", "FastServer English 1080p", "Multi audio 1080p", "Server 4K", "Server Tamil 4K")
        assertEquals(listOf(0, 0, 1, 2, 3, 4), order.map { place(it) })
        assertEquals(0, place("Server Tamil", emptyList()), "nothing chosen: no order")
        assertEquals(1, place("Film 1080p \uD83C\uDDEC\uD83C\uDDE7 / \uD83C\uDDEE\uD83C\uDDF9")) // flags: English, Italian
    }

    @Test fun `quality comes from the name when the extension doesn't know it`() {
        assertEquals(2160, Preferred.height("Film 4K HDR", 0)); assertEquals(1080, Preferred.height("Film 1080p", 400)); assertEquals(720, Preferred.height("Film 1080p", 720)); assertEquals(0, Preferred.height("Film", -1))
    }

    private fun ranked(audio: String, quality: Int, vararg links: Pair<String, Int>): List<String> {
        val before = Settings.audioLanguage to Settings.preferredQuality
        try {
            Settings.audioLanguage = audio; Settings.preferredQuality = quality
            return Engine.rank(kotlinx.coroutines.runBlocking { links.map { (n, q) -> com.lagradost.cloudstream3.utils.newExtractorLink("S", n, "https://example.com/$n") { this.quality = q } } }).map { it.name }
        } finally { Settings.audioLanguage = before.first; Settings.preferredQuality = before.second }
    }

    @Test fun `your language first, and in it your quality`() {
        val all = arrayOf("A English" to 1080, "B Hindi" to 2160, "C Hindi" to 720, "D Hindi" to 1080, "E" to 1080, "F Tamil" to 1080, "G English" to 2160)
        assertEquals(listOf("D Hindi", "C Hindi", "B Hindi", "A English", "G English", "E", "F Tamil"), ranked("hi,en", 1080, *all))
        assertEquals(listOf("B Hindi", "D Hindi", "C Hindi", "G English", "A English", "E", "F Tamil"), ranked("hi,en", 2160, *all))
        assertEquals(listOf("B Hindi", "G English"), ranked("", 0, *all).take(2), "no language: only the quality")
    }
}
