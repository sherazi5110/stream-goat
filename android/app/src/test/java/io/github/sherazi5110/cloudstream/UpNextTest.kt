package io.github.sherazi5110.cloudstream

import org.junit.Assert.assertEquals
import org.junit.Test

/** Up next: the episode after the last one watched, in the same dub, skipping ones already watched. */
class UpNextTest {
    private fun ep(n: Int, dub: String? = "Sub") = Playable("E$n", "$dub|$n", 1, n, dub = dub)
    private val list = (1..5).map { ep(it) } + (1..5).map { ep(it, "Dub") }

    @Test fun `the next one in the same dub`() {
        assertEquals("Sub|3", UpNext.nextAfter(list, "Sub|2") { false }?.data)
        assertEquals("Dub|3", UpNext.nextAfter(list, "Dub|2") { false }?.data)
    }

    @Test fun `watched ones are skipped, and nothing after the last`() {
        assertEquals("Sub|5", UpNext.nextAfter(list, "Sub|2") { it.data == "Sub|3" || it.data == "Sub|4" }?.data)
        assertEquals(null, UpNext.nextAfter(list, "Sub|5") { false })
        assertEquals(null, UpNext.nextAfter(list, "gone") { false })
    }
}
