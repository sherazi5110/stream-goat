package com.lagradost.cloudstream3.linux

import com.lagradost.cloudstream3.linux.yt.YtCaptions
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/** YouTube's automatic captions repeat every line; the player shows each once. */
class YtCaptionsTest {
    private val rolling = """
WEBVTT
Kind: captions
Language: en

00:00:00.160 --> 00:00:02.389 align:start position:0%
 
hello<00:00:00.480><c> and</c><00:00:00.800><c> welcome</c>

00:00:02.389 --> 00:00:02.399 align:start position:0%
hello and welcome
 

00:00:02.399 --> 00:00:04.630 align:start position:0%
hello and welcome
to<00:00:02.560><c> the</c><00:00:02.800><c> show</c>

00:00:04.630 --> 00:00:04.640 align:start position:0%
to the show
 

00:00:04.640 --> 00:00:06.000 align:start position:0%
to the show
today
""".trimStart()

    @Test fun `each spoken line comes once`() {
        assertEquals("""
WEBVTT

00:00:00.160 --> 00:00:02.399
hello and welcome

00:00:02.399 --> 00:00:04.640
to the show

00:00:04.640 --> 00:00:06.000
today

""".trimStart(), YtCaptions.clean(rolling))
    }

    @Test fun `written captions stay as they are`() {
        val text = "WEBVTT\n\n00:00:01.000 --> 00:00:03.000\n- Hello\n- Hello\n"
        assertEquals(text, YtCaptions.clean(text))
    }
}
