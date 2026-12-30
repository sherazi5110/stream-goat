package com.lagradost.cloudstream3.linux

import com.lagradost.cloudstream3.linux.yt.UpNextFilters
import com.lagradost.cloudstream3.linux.yt.UpNextFilters.Video
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** YouTube sends Up next's rows unnamed: its filters are worked out from the videos. */
class UpNextFiltersTest {
    private val videos = listOf(
        Video("A", "Blender • 23M views • 2 days ago", false, 0),
        Video("A", "Blender • 1M views • 3 years ago", false, 40),
        Video("B", "Other • 5K • 2w ago", false, 0),
        Video("C", "News • 286 watching", true, 0),
        Video("D", "More News • 58 watching", true, 0),
        Video("E", "Old • 9M views • 8 months ago", false, 100),
    )

    @Test fun `the channel, what you started, what's new and live`() {
        val f = UpNextFilters.of(videos, "Blender", "A").toMap()
        assertEquals(listOf("From Blender", "Continue watching", "New to you", "Recently uploaded", "Live"), f.keys.toList())
        assertEquals(listOf(0, 1), f["From Blender"])
        assertEquals(listOf(1), f["Continue watching"])
        assertEquals(listOf(0, 2), f["New to you"])
        assertEquals(listOf(0, 2), f["Recently uploaded"])
        assertEquals(listOf(3, 4), f["Live"])
    }

    @Test fun `a filter with one video or with all of them isn't offered`() {
        assertEquals(emptyList<Any>(), UpNextFilters.of(videos.take(1), "Blender", "A"))
        assertEquals(emptyList<Any>(), UpNextFilters.of(videos.take(2).map { Video("A", "Blender • 3 years ago", false, 0) }, "Blender", "A"))
        // The channel by its name when the video doesn't say its id.
        val named = listOf(Video(null, "Blender • 1K", false, 0), Video(null, "Blender • 2K", false, 0), Video(null, "Someone • 2K", false, 0))
        assertEquals(listOf("From Blender" to listOf(0, 1)), UpNextFilters.of(named, "Blender", "A"))
    }

    @Test fun `ages as YouTube writes them`() {
        val young = listOf("4K • 34 min ago", "1K • 5h ago", "2M views • 11d ago", "x • 1 month ago", "x • Streamed 3 weeks ago")
        val old = listOf("x • 2 months ago", "x • 12y ago", "x • 5 weeks ago", "Blender • 23M", "")
        assertEquals(young, (young + old).filter(UpNextFilters::recent))
    }
}
