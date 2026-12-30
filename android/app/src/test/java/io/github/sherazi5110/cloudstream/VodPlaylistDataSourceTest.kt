package io.github.sherazi5110.cloudstream

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSpec
import io.github.sherazi5110.cloudstream.player.VodPlaylistDataSource
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** ExoPlayer reads a film's playlist without an end marker (NetMirror) with one, so it doesn't treat it as live. */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class VodPlaylistDataSourceTest {
    private fun read(bytes: ByteArray): ByteArray {
        val source = VodPlaylistDataSource(ByteArrayDataSource(bytes))
        val length = source.open(DataSpec(Uri.parse("https://example.com/x")))
        val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(7)
        while (true) { val n = source.read(buf, 0, buf.size); if (n == C.RESULT_END_OF_INPUT) break; out.write(buf, 0, n) }
        source.close()
        val result = out.toByteArray()
        if (length != C.LENGTH_UNSET.toLong()) assertEquals(result.size.toLong(), length)
        return result
    }

    private fun playlist(segments: Int, end: Boolean = false) = buildString {
        append("#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:10\n")
        repeat(segments) { append("#EXTINF:10.0,\nhttps://cdn.example.com/seg$it.jpg\n") }
        if (end) append("#EXT-X-ENDLIST\n")
    }

    @Test fun filmGetsItsEnd() {
        val text = String(read(playlist(90).toByteArray()))
        assertTrue(text.contains("#EXT-X-ENDLIST"))
        assertTrue(text.contains("#EXT-X-PLAYLIST-TYPE:VOD"))
        assertTrue(text.contains("seg89.jpg"))
    }

    @Test fun shortOrEndedPlaylistsUntouched() {
        val short = playlist(6)
        assertEquals(short, String(read(short.toByteArray())))
        val ended = playlist(90, end = true)
        assertEquals(ended, String(read(ended.toByteArray())))
    }

    @Test fun mediaPassesThrough() {
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) + ByteArray(5000) { (it % 251).toByte() }
        assertArrayEquals(png, read(png))
        val tiny = byteArrayOf(0x47, 1, 2)
        assertArrayEquals(tiny, read(tiny))
        assertFalse(String(read(png)).contains("ENDLIST"))
    }
}
