package io.github.sherazi5110.cloudstream

import org.junit.Assert.assertEquals
import org.junit.Test

/** A key frame's parts, found to rebuild the picture's setup (SPS/PPS) the MP4 writer needs. */
class RemuxTest {
    private fun b(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    @Test fun startCodesSplitAFrame() {
        // 4-byte start code + SPS (type 7), 3-byte start code + PPS (type 8), then a slice (type 5).
        val frame = b(0, 0, 0, 1, 0x67, 0x42, 0x00, 0x1f, 0, 0, 1, 0x68, 0xce, 0x3c, 0x80, 0, 0, 0, 1, 0x65, 0x88, 0x84)
        val units = Remux.nalUnits(frame)
        assertEquals(listOf(7, 8, 5), units.map { it[0].toInt() and 0x1f })
        assertEquals(listOf(0x67, 0x42, 0x00, 0x1f), units[0].map { it.toInt() and 0xff })
        assertEquals(listOf(0x68, 0xce, 0x3c, 0x80), units[1].map { it.toInt() and 0xff })
    }

    @Test fun lengthPrefixedFramesSplitToo() {
        val frame = b(0, 0, 0, 2, 0x67, 0x42, 0, 0, 0, 3, 0x68, 0xce, 0x3c)
        assertEquals(listOf(7, 8), Remux.nalUnits(frame).map { it[0].toInt() and 0x1f })
    }
}
