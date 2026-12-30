package com.lagradost.cloudstream3.linux

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class AiTranslatorTest {
    @Test fun `reads the lines in the shapes models answer with`() {
        assertEquals(listOf("Hola", "Adiós"), AiTranslator.parseLines("""{"lines": ["Hola", "Adiós"]}"""))
        assertEquals(listOf("Hola", "Adiós"), AiTranslator.parseLines("""["Hola", "Adiós"]"""))
        assertEquals(listOf("Hola"), AiTranslator.parseLines("```json\n{\"lines\": [\"Hola\"]}\n```"))
        assertEquals(listOf("Hola"), AiTranslator.parseLines("Here you go: {\"lines\": [\"Hola\"]} Done."))
    }

    @Test fun `no lines is an error, not an empty translation`() {
        org.junit.jupiter.api.assertThrows<java.io.IOException> { AiTranslator.parseLines("Sorry, I can't help with that.") }
    }
}
