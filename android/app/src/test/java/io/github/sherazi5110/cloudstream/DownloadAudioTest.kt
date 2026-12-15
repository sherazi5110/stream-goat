package io.github.sherazi5110.cloudstream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DownloadAudioTest {
    private val master = """
        #EXTM3U
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",LANGUAGE="fr",NAME="Français",URI="audio/fr.m3u8"
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",LANGUAGE="en",NAME="English",DEFAULT=YES,URI="audio/en.m3u8"
        #EXT-X-STREAM-INF:BANDWIDTH=2000000,RESOLUTION=1280x720,AUDIO="aud"
        video/720.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=5000000,RESOLUTION=1920x1080,AUDIO="aud"
        video/1080.m3u8
    """.trimIndent()

    @Test fun separateAudioIsFoundForTheChosenPicture() {
        val base = "https://cdn.example/movie/master.m3u8"
        assertEquals("https://cdn.example/movie/audio/en.m3u8", Downloads.audioFor(master, base, "https://cdn.example/movie/video/1080.m3u8"))
    }

    // NetMirror-style: each language in its own group, picked in the download chooser.
    private val multi = """
        #EXTM3U
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a1",LANGUAGE="hin",NAME="Hindi",DEFAULT=YES,URI="a/hin.m3u8"
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a1",LANGUAGE="eng",NAME="English",URI="a/eng.m3u8"
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a2",LANGUAGE="tam",NAME="Tamil",URI="a/tam.m3u8"
        #EXT-X-STREAM-INF:BANDWIDTH=2000000,RESOLUTION=1280x720,AUDIO="a1"
        v/720.m3u8
    """.trimIndent()

    @Test fun everyAudioLanguageIsOffered() {
        val options = Downloads.audioOptionsOf(multi)
        assertEquals(listOf("Hindi", "English", "Tamil"), options.map { it.label })
    }

    @Test fun thePickedAudioIsDownloaded() {
        val base = "https://cdn.example/m/master.m3u8"; val v = "https://cdn.example/m/v/720.m3u8"
        val keys = Downloads.audioOptionsOf(multi).associate { it.label to it.key }
        assertEquals("https://cdn.example/m/a/eng.m3u8", Downloads.audioFor(multi, base, v, keys["English"]))
        // Kept in another group than the picture's: still found.
        assertEquals("https://cdn.example/m/a/tam.m3u8", Downloads.audioFor(multi, base, v, keys["Tamil"]))
        // Nothing picked: the default, as before.
        assertEquals("https://cdn.example/m/a/hin.m3u8", Downloads.audioFor(multi, base, v))
    }

    @Test fun muxedStreamsHaveNoSeparateAudio() {
        val plain = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1,RESOLUTION=640x360\nlow.m3u8\n"
        assertNull(Downloads.audioFor(plain, "https://cdn.example/m.m3u8", "https://cdn.example/low.m3u8"))
    }

    @Test fun pieceDurationsAreRead() {
        val (_, segs) = Downloads.parseMedia("#EXTM3U\n#EXTINF:6.006,\na.ts\n#EXTINF:4.5,\nb.ts\n#EXT-X-ENDLIST\n", "https://cdn.example/v.m3u8")
        assertEquals(listOf(6.006, 4.5), segs.map { it.duration })
    }
}
