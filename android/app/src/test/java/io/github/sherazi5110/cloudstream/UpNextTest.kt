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

    @Test fun `moves past the furthest watched episode (a season marked watched)`() {
        assertEquals("Sub|5", UpNext.nextAfter(list, "Sub|2") { it.data == "Sub|4" }?.data)
        assertEquals(null, UpNext.nextAfter(list, "Sub|2") { it.data == "Sub|5" })
    }

    @Test fun `found again by season and episode when the address changed`() {
        assertEquals("Sub|3", UpNext.nextAfter(list, "old-address", "S1 E2") { false }?.data)
    }

    @Test fun `nothing when the next episode isn't out yet`() {
        assertEquals(null, UpNext.nextAfter(list, "Sub|2", unreleased = setOf("Sub|3")) { false })
    }

    @Test fun `one show across extensions`() {
        assertEquals(UpNext.showKey("All of Us Are Dead"), UpNext.showKey("All Of Us Are Dead (2022)"))
    }

    @org.junit.Test fun sameShowWithOrWithoutYear() {
        org.junit.Assert.assertEquals(UpNext.showKey("Dark Matter"), UpNext.showKey("Dark Matter 2024"))
        org.junit.Assert.assertEquals(UpNext.showKey("Dark Matter"), UpNext.showKey("Dark Matter (2024)"))
        org.junit.Assert.assertEquals("1923", UpNext.showKey("1923"))
    }
}
