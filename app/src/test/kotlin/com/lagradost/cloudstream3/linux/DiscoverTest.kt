package com.lagradost.cloudstream3.linux

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Discover without a TMDB key: IMDb's charts from Cinemeta's catalogue. */
class DiscoverTest {
    @Test fun `cinemeta titles`() {
        val t = Discover.parseCinemeta("""{"metas":[{"id":"tt1160419","name":"Dune","poster":"https://p/dune.jpg","releaseInfo":"2021","imdbRating":"8.0","description":"Desert."},
            {"id":"tt2788316","name":"Shogun","releaseInfo":"2024-"},{"id":"tt0","name":""}]}""", series = false)
        assertEquals(listOf("Dune", "Shogun"), t.map { it.name })
        assertEquals(2021, t[0].year)
        assertEquals("https://images.metahub.space/poster/medium/tt2788316/img", t[1].posterUrl)
        assertEquals("discover:tt1160419", t[0].url)
    }
}
