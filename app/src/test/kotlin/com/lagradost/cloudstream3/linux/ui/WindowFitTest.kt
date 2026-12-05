package com.lagradost.cloudstream3.linux.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The window fits on the screen at any display scaling (issue #89). */
class WindowFitTest {
    @Test fun `150 percent on a 1080p TV fits and opens maximised`() {
        val f = WindowFit.of(1280.0, 690.0)
        assertTrue(f.width <= 1280.0 && f.height <= 690.0)
        assertTrue(f.minWidth <= 1280.0 && f.minHeight <= 690.0)
        assertTrue(f.maximized)
    }

    @Test fun `100 percent keeps the usual size`() {
        val f = WindowFit.of(1920.0, 1040.0)
        assertEquals(1366.0, f.width); assertEquals(840.0, f.height)
        assertEquals(980.0, f.minWidth); assertEquals(640.0, f.minHeight)
        assertTrue(!f.maximized)
    }
}
