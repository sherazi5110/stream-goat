package io.github.sherazi5110.cloudstream.ui

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

/** Text on the accent can always be read: black on light accents (Goat Gold), white on dark ones. */
class ThemeTest {
    private val black = Color(0xFF14181A)

    @Test fun `text on each ready-made accent`() {
        fun hex(s: String) = Color(java.lang.Long.parseLong(s.removePrefix("#"), 16) or 0xFF000000)
        assertEquals(black, onColor(hex("#ffcf33")))           // Goat Gold
        assertEquals(Color.White, onColor(hex("#e8194f")))     // Crimson
        assertEquals(Color.White, onColor(hex("#3b82f6")))     // Ocean
        assertEquals(Color.White, onColor(hex("#8b5cf6")))     // Violet
        assertEquals(black, onColor(Color.White))
    }
}
