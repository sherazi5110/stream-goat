package com.lagradost.cloudstream3.linux

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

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

    @Test fun wiki() {
        assertEquals("Lamb", AskAi.wikiTitle("Lamb (2021 film)", false)?.title)
        assertEquals(2021, AskAi.wikiTitle("Lamb (2021 film)", false)?.year)
        assertEquals(true, AskAi.wikiTitle("Dark (TV series)", false)?.series)
        assertEquals("Nanny McPhee", AskAi.wikiTitle("Nanny McPhee", false)?.title)
    }

    @Test fun plot() {
        assertEquals(true, AskAi.describesPlot("a movie in which a goat give birth a baby and family adopt it"))
        assertEquals(false, AskAi.describesPlot("funny space movie"))
    }
}
