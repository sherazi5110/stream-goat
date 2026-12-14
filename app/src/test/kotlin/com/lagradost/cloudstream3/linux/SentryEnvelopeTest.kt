package com.lagradost.cloudstream3.linux

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Test builds' developer logs: where they go and what's sent. */
class SentryEnvelopeTest {
    @Test fun dsnGivesEndpointAndKey() {
        val d = SentryEnvelope.parse("https://abc123@o42.ingest.us.sentry.io/4507")!!
        assertEquals("abc123", d.key)
        assertEquals("https://o42.ingest.us.sentry.io/api/4507/envelope/", d.endpoint)
        assertNull(SentryEnvelope.parse(""))
    }

    @Test fun envelopeHasEventAndAttachments() {
        val d = SentryEnvelope.parse("https://k@h.example/1")!!
        val e = SentryEnvelope.event("0".repeat(32), "Boom", "error", "streamgoat@1", "test-build", mapOf("os" to "Linux"), emptyMap(), null)
        val lines = String(SentryEnvelope.envelope(d, e, listOf(SentryEnvelope.Attachment("log.txt", "text/plain", "a\nb".toByteArray())))).split("\n")
        assertTrue(lines[1].contains("\"type\":\"event\""))
        assertTrue(lines[3].contains("\"length\":3"))
        assertEquals("a", lines[4])
    }

    @Test fun addressesLoseTheirKeys() {
        assertEquals("GET https://cdn.example/v.m3u8?… failed", DevLog.redact("GET https://cdn.example/v.m3u8?token=abc&x=1 failed"))
    }
}
