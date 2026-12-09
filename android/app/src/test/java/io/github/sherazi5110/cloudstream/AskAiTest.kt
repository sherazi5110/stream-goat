package io.github.sherazi5110.cloudstream

import org.junit.Assert.assertEquals
import org.junit.Test

/** Reading the AI's suggestions, also when it wraps them in text or code fences. */
class AskAiTest {
    @Test fun fenced() {
        val text = "Sure! Here you go:\n```json\n[{\"title\":\"Interstellar\",\"year\":2014,\"type\":\"movie\"},{\"title\":\"Dark\",\"year\":\"2017\",\"type\":\"series\"},{\"name\":\"Arrival\"}]\n```"
        val w = AskAi.parse(text)
        assertEquals(listOf("Interstellar", "Dark", "Arrival"), w.map { it.title })
        assertEquals(listOf(2014, 2017, null), w.map { it.year })
        assertEquals(listOf(false, true, null), w.map { it.series })
    }

    @Test fun garbage() = assertEquals(0, AskAi.parse("I can't help with that").size)
}
