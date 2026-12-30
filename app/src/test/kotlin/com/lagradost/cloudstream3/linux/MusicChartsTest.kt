package com.lagradost.cloudstream3.linux

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Music's charts: Apple's and Deezer's lists become songs found on YouTube by name when played. */
class MusicChartsTest {
    @Test fun `Apple Music's chart feed`() {
        val t = MusicCharts.parseApple("""{"feed":{"title":"Top Songs","results":[
            {"artistName":"Atif Aslam","name":"Tere Sang Yaara","artworkUrl100":"https://is1.mzstatic.com/a/100x100bb.jpg"},
            {"artistName":"x","name":""}]}}""")
        assertEquals(1, t.size)
        assertEquals("ytsearch:Tere Sang Yaara Atif Aslam", t[0].url)
        assertEquals("Atif Aslam", t[0].artist)
        assertEquals("https://is1.mzstatic.com/a/400x400bb.jpg", t[0].thumbnail)
    }

    @Test fun `Deezer's chart and playlists`() {
        val t = MusicCharts.parseDeezerTracks("""{"data":[{"title":"Pasoori","artist":{"name":"Ali Sethi"},"album":{"cover_big":"https://e-cdns/x.jpg"}}],"total":1}""")
        assertEquals(listOf("Pasoori"), t.map { it.title })
        assertEquals("ytsearch:Pasoori Ali Sethi", t[0].url)
    }

    @Test fun `a language's playlist must say the language`() {
        val lists = listOf(org.json.JSONObject("""{"title":"Top Latino","nb_tracks":100}"""), org.json.JSONObject("""{"title":"Top Urdu Songs","nb_tracks":40}"""))
        assertEquals("Top Urdu Songs", MusicCharts.pickPlaylist(lists, "Urdu")?.optString("title"))
        assertEquals(null, MusicCharts.pickPlaylist(lists.take(1), "Urdu"))
    }
}
