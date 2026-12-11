package io.github.sherazi5110.cloudstream

import org.junit.Assert.assertEquals
import org.junit.Test

/** How the device's video files become shows (seasons, episodes) and films. */
class LocalLibraryTest {
    private fun v(name: String, folder: String = "/storage/emulated/0/Movies") = LocalLibrary.Video("content://$name", name, folder, 3_000_000, 1, 0)

    @Test fun grouping() {
        val t = LocalLibrary.group(listOf(
            v("The.Office.S02E03.720p.WEB-DL.mkv"), v("The Office S02E01.mp4"), v("the_office_s01e05.mkv"),
            v("Dark 1x02.mkv"),
            v("Episode 4.mp4", "/storage/emulated/0/TV/Breaking Bad/Season 2"),
            v("Inception.2010.1080p.BluRay.x264.mkv"),
        ))
        val office = t.first { it.name == "The Office" }
        assertEquals(listOf(1 to 5, 2 to 1, 2 to 3), office.episodes.map { it.season to it.episode })
        assertEquals(listOf(1 to 2), t.first { it.name == "Dark" }.episodes.map { it.season to it.episode })
        assertEquals(listOf(2 to 4), t.first { it.name == "Breaking Bad" }.episodes.map { it.season to it.episode })
        val film = t.first { !it.series }
        assertEquals("Inception", film.name)
        assertEquals(2010, film.year)
    }

    @Test fun clean() {
        assertEquals("Inception", LocalLibrary.clean("Inception.1080p.BluRay.x264.mkv"))
        assertEquals("The Office", LocalLibrary.clean("The.Office.mkv"))
    }
}
