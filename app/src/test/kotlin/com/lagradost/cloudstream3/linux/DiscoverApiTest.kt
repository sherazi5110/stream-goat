package com.lagradost.cloudstream3.linux

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Which Discover and list titles open their own page (they have an IMDb or TMDB id). */
class DiscoverApiTest {
    @Test fun opens() {
        listOf("discover:tt0903747", "discover:tv:1396", "discover:movie:27205", "list:tt1190634").forEach { assertTrue(DiscoverApi.canOpen(it), it) }
        listOf("list:Some Show", "discover:", "https://example.com/tt123").forEach { assertFalse(DiscoverApi.canOpen(it), it) }
    }

    @Test fun imdb() = kotlinx.coroutines.runBlocking {
        assertEquals("tt0903747" to null, DiscoverApi.imdbOf("discover:tt0903747"))
        assertEquals("tt1190634" to null, DiscoverApi.imdbOf("list:tt1190634"))
    }
}
