package com.lagradost.cloudstream3.linux.ui

import com.lagradost.cloudstream3.linux.Os
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ScrollingTest {
    @Test
    fun `a move arrives exactly where it should, without overshooting`() {
        var at = 0.0
        var frames = 0
        while (at != 500.0) {
            val next = Glide.step(at, 500.0, 1 / 60.0, Glide.WHEEL)
            assertTrue(next > at && next <= 500.0)
            at = next
            assertTrue(++frames < 60, "still moving after a second")
        }
    }

    @Test
    fun `the movement is the same at 60 and 120 frames a second`() {
        val one = Glide.step(0.0, 300.0, 1 / 60.0, Glide.PAD)
        val two = Glide.step(Glide.step(0.0, 300.0, 1 / 120.0, Glide.PAD), 300.0, 1 / 120.0, Glide.PAD)
        assertTrue(abs(one - two) < 0.001, "$one $two")
    }

    @Test
    fun `a trackpad moves the page as far as the fingers`() = assertEquals(1.0, Wheel.gain(true))

    @Test
    fun `a swipe keeps its direction when the fingers drift`() {
        var now = 10_000L
        // Down, with some sideways drift: the page moves, not the row under the pointer.
        assertFalse(Wheel.decide(1.0, 12.0, now))
        repeat(20) { now += 8; assertFalse(Wheel.decide(6.0, 10.0, now)) }
        // After a pause, sideways.
        now += 400
        assertTrue(Wheel.decide(14.0, 2.0, now))
        repeat(20) { now += 8; assertTrue(Wheel.decide(10.0, 6.0, now)) }
    }

    /** On a real Mac (the GitHub builds): a trackpad's event is told from a mouse wheel's by asking AppKit. */
    @Test
    fun `macOS says which events come from a trackpad`() {
        if (!Os.isMac) { println("not a Mac; skipping"); return }
        val objc = NativeLibrary.getInstance("/usr/lib/libobjc.A.dylib")
        val cg = NativeLibrary.getInstance("CoreGraphics")
        NativeLibrary.getInstance("AppKit")
        val send = objc.getFunction("objc_msgSend")
        fun sel(n: String) = objc.getFunction("sel_registerName").invokePointer(arrayOf(n))
        val nsEvent = objc.getFunction("objc_getClass").invokePointer(arrayOf("NSEvent"))
        fun event(units: Int): Pointer? {
            // CGEventCreateScrollWheelEvent2(source, units, wheelCount, wheel1, wheel2, wheel3)
            val e = cg.getFunction("CGEventCreateScrollWheelEvent2").invokePointer(arrayOf(Pointer.NULL, units, 1, 5, 0, 0)) ?: return null
            return send.invokePointer(arrayOf(nsEvent, sel("eventWithCGEvent:"), e))
        }
        val trackpad = event(0)
        val wheel = event(1)
        if (trackpad == null || wheel == null) { println("no event source here; skipping"); return }
        assertEquals(true, MacScroll.precise(trackpad), "pixel events are exact")
        assertEquals(false, MacScroll.precise(wheel), "line events are notches")
    }
}
