package io.github.sherazi5110.cloudstream

import org.junit.Assert.assertEquals
import org.junit.Test

/** The app's languages: plain text, templates with names and numbers (in either order), and English when missing. */
class I18nTest {
    private val parsed = I18n.parse(java.io.File("src/main/assets/i18n/ur.json").readText())
    private fun ur(s: String) = I18n.translate(s, parsed.first, parsed.second)

    @Test fun `Urdu`() {
        assertEquals("ہوم", ur("Home"))
        assertEquals("ہیلو، Syed", ur("Hello, Syed"))
        assertEquals("Popular میں نمبر 1", ur("#1 in Popular"))
        // A part that has its own translation is translated too.
        assertEquals("ہوم میں سرفہرست", ur("Top in Home"))
        assertEquals("Something new", ur("Something new"))
    }

    @Test fun `every language file reads, and has the same entries`() {
        val ur = java.io.File("src/main/assets/i18n/ur.json").readText().let { org.json.JSONObject(it).keys().asSequence().toSet() }
        val hi = java.io.File("src/main/assets/i18n/hi.json").readText().let { org.json.JSONObject(it).keys().asSequence().toSet() }
        assertEquals(ur, hi)
    }
}
