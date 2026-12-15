package io.github.sherazi5110.cloudstream

import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
class PlaybackTraceTest {
    @Test fun addressesKeepOnlyTheHostAndPathStart() {
        val w = PlaybackTrace.where("https://rr3---sn-abc.googlevideo.com/videoplayback?expire=1&sig=SECRET&pot=XYZ")
        assertEquals("rr3---sn-abc.googlevideo.com/videoplayback", w)
        assertFalse("SECRET" in w)
        assertEquals("file:", PlaybackTrace.where("file:///data/x.mpd"))
    }

    @Test fun errorsNameTheServerAnswer() {
        val spec = DataSpec(android.net.Uri.parse("https://rr1.googlevideo.com/videoplayback?sig=abc"))
        val http = HttpDataSource.InvalidResponseCodeException(403, "Forbidden", null, emptyMap(), spec, ByteArray(0))
        val e = PlaybackException("Source error", http, PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS)
        val d = PlaybackTrace.describe(e)
        assertTrue(d, d.startsWith("ERROR_CODE_IO_BAD_HTTP_STATUS"))
        assertTrue(d, "[HTTP 403 from rr1.googlevideo.com/videoplayback]" in d)
        assertFalse(d, "sig=abc" in d)
    }

    @Test fun keepsTheLast400LinesWithSecretsBlanked() {
        repeat(450) { PlaybackTrace.note("t", "line $it token=abc123") }
        val lines = PlaybackTrace.tail().lines()
        assertEquals(400, lines.size)
        assertTrue(lines.last(), lines.last().endsWith("[t] line 449 token=…"))
        assertEquals(3, PlaybackTrace.tail(3).lines().size)
    }
}
