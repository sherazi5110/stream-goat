package io.github.sherazi5110.cloudstream

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Subtitle auto-load: OpenSubtitles' language codes match the languages chosen in Settings. */
class SubtitleLanguageTest {
    @Test fun `Balkan languages match OpenSubtitles' codes`() {
        assertTrue(OnlineSubtitles.matches("scc", "sr"))
        assertTrue(OnlineSubtitles.matches("srp", "sr"))
        assertTrue(OnlineSubtitles.matches("hrv", "hr"))
        assertTrue(OnlineSubtitles.matches("bos", "bs"))
        assertTrue(OnlineSubtitles.matches("mac", "mk"))
        assertTrue(OnlineSubtitles.matches("mkd", "mk"))
        assertTrue(OnlineSubtitles.matches("eng", "en"))
        assertFalse(OnlineSubtitles.matches("hrv", "sr"))
        assertFalse(OnlineSubtitles.matches("eng", "hr"))
    }
}
