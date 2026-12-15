package io.github.sherazi5110.cloudstream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Test builds' developer logs: where they go and what's sent. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
class SentryEnvelopeTest {
    @Test fun `the DSN gives the endpoint and the public key`() {
        val d = SentryEnvelope.parse("https://abc123@o42.ingest.us.sentry.io/4507")!!
        assertEquals("abc123", d.key)
        assertEquals("https://o42.ingest.us.sentry.io/api/4507/envelope/", d.endpoint)
        assertNull(SentryEnvelope.parse(""))
        assertNull(SentryEnvelope.parse("not a dsn"))
    }

    @Test fun `an envelope has the header, the event and each attachment with its length`() {
        val d = SentryEnvelope.parse("https://k@h.example/1")!!
        val e = SentryEnvelope.event("0".repeat(32), "Boom", "error", "streamgoat@1", "test-build", mapOf("device" to "X"), emptyMap(), listOf("a"))
        val text = String(SentryEnvelope.envelope(d, e, listOf(SentryEnvelope.Attachment("log.txt", "text/plain", "line1\nline2".toByteArray()))))
        val lines = text.split("\n")
        assertTrue(lines[0].contains("\"event_id\":\"" + "0".repeat(32)))
        assertTrue(lines[1].contains("\"type\":\"event\""))
        assertTrue(lines[2].contains("\"formatted\":\"Boom\""))
        assertTrue(lines[3].contains("\"length\":11") && lines[3].contains("log.txt"))
        assertEquals("line1", lines[4])
    }

    @Test fun `addresses lose their keys`() {
        assertEquals("GET https://cdn.example/v.m3u8?… failed", DevLog.redact("GET https://cdn.example/v.m3u8?token=abc&x=1 failed"))
    }
}
