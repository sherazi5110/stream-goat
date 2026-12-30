package io.github.sherazi5110.cloudstream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PingTest {
    @Test fun webPagesAreNotVideos() {
        assertTrue(Ping.isWebPage("<!DOCTYPE html><html>"))
        assertTrue(Ping.isWebPage("\uFEFF\r\n  <html lang=\"en\">"))
        assertFalse(Ping.isWebPage("#EXTM3U\n#EXT-X-VERSION:3"))
        assertFalse(Ping.isWebPage("<?xml version=\"1.0\"?><MPD>"))
        assertFalse(Ping.isWebPage("\u0000\u0000\u0000 ftypisom"))
        assertFalse(Ping.isWebPage(""))
    }

    @Test fun brokenStreamsAreNotShownAsFast() {
        val page = Ping.Answered(20, Ping.NOT_VIDEO)
        assertTrue(Ping.failed(page))
        assertEquals("Not a video", Ping.label(page, strict = true))
        assertTrue(Ping.failed(Ping.Answered(20, 403)))
        assertEquals("Error 403", Ping.label(Ping.Answered(20, 403), strict = true))
        assertFalse(Ping.failed(Ping.Answered(20, 206)))
        assertFalse(Ping.failed(Ping.Answered(20, 416)))
    }
}
