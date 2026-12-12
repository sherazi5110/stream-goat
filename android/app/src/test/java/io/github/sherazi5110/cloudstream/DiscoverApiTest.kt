package io.github.sherazi5110.cloudstream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which Discover and list titles open their own page (they have an IMDb or TMDB id). */
class DiscoverApiTest {
    @Test fun opens() {
        listOf("discover:tt0903747", "discover:tv:1396", "discover:movie:27205", "list:tt1190634").forEach { assertTrue(it, DiscoverApi.canOpen(it)) }
        listOf("list:Some Show", "discover:", "https://example.com/tt123").forEach { assertFalse(it, DiscoverApi.canOpen(it)) }
    }

    @Test fun imdb() = kotlinx.coroutines.runBlocking {
        assertEquals("tt0903747" to null, DiscoverApi.imdbOf("discover:tt0903747"))
        assertEquals("tt1190634" to null, DiscoverApi.imdbOf("list:tt1190634"))
    }
}
