package com.lagradost.cloudstream3.linux

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GeminiApiTest {
    @Test fun bothKindsOfKeyGoToTheirService() {
        assertTrue(GeminiApi.url("gemini-2.5-flash", "AIzaSyExample").startsWith("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:"))
        assertTrue(GeminiApi.url("gemini-2.5-flash", "AQ.Example").startsWith("https://aiplatform.googleapis.com/v1/publishers/google/models/gemini-2.5-flash:"))
    }

    @Test fun modelNamesAsPeopleTypeThem() {
        assertEquals("gemini-2.5-flash", GeminiApi.normalize(" Gemini 2.5 Flash "))
        assertEquals("gemini-2.5-flash", GeminiApi.normalize("models/gemini-2.5-flash"))
    }

    @Test fun aMissingModelIsReplacedByTheNewestPlainFlash() {
        val models = listOf("gemini-2.0-flash", "gemini-2.5-flash", "gemini-2.5-flash-lite", "gemini-2.5-pro", "gemini-3-flash-preview",
            "gemini-2.5-flash-image", "gemini-2.5-flash-preview-tts", "embedding-001")
        assertEquals("gemini-2.5-flash", GeminiApi.pick(models))
        assertEquals("gemini-3-flash-preview", GeminiApi.pick(listOf("gemini-3-flash-preview", "gemini-3-pro-preview")))
        assertEquals(null, GeminiApi.pick(emptyList()))
    }
}
