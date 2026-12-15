package io.github.sherazi5110.cloudstream

import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechToTextTest {
    @Test fun `timed lines from Gemini's answer`() {
        val s = SpeechToText.parseSegments("```json\n[{\"start\": 0.5, \"end\": 2, \"text\": \"Hello\"}, {\"start\": 2, \"end\": 4, \"text\": \" \"}]\n```")
        assertEquals(1, s.size); assertEquals(0.5, s[0].start, 0.0); assertEquals("Hello", s[0].text)
    }

    @Test fun `plain text is spread over the piece`() {
        val s = SpeechToText.spread("One two. Three four five six!", 60.0)
        assertEquals(2, s.size); assertEquals(0.0, s[0].start, 0.0); assertEquals(60.0, s[1].end, 0.01)
    }
}
