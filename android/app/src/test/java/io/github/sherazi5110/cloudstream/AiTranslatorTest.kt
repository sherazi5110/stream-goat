package io.github.sherazi5110.cloudstream

import org.junit.Assert.assertEquals
import org.junit.Test

class AiTranslatorTest {
    @Test fun `reads the lines in the shapes models answer with`() {
        assertEquals(listOf("Hola", "Adiós"), AiTranslator.parseLines("""{"lines": ["Hola", "Adiós"]}"""))
        assertEquals(listOf("Hola", "Adiós"), AiTranslator.parseLines("""["Hola", "Adiós"]"""))
        assertEquals(listOf("Hola"), AiTranslator.parseLines("```json\n{\"lines\": [\"Hola\"]}\n```"))
        assertEquals(listOf("Hola"), AiTranslator.parseLines("Here you go: {\"lines\": [\"Hola\"]} Done."))
    }

    @Test(expected = java.io.IOException::class) fun `no lines is an error, not an empty translation`() {
        AiTranslator.parseLines("Sorry, I can't help with that.")
    }
}
