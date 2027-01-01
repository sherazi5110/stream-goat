package com.lagradost.cloudstream3.linux

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ExtrasTest {
    private val codes = listOf(Extras.fingerprint("GOAT-TEST-CODE-2345"))

    @Test fun `the code works however it is typed, and nothing else does`() {
        for (c in listOf("GOAT-TEST-CODE-2345", " goat test code 2345 ", "goattestcode2345")) assertTrue(Extras.works(c, codes))
        for (c in listOf("", "GOAT", "GOAT-TEST-CODE-2346", "GOAT-XXXX-XXXX-XXXX", codes[0])) assertFalse(Extras.works(c, codes))
        assertFalse(Extras.works("")); assertFalse(Extras.works("GOAT-TEST-CODE-2345"))
    }
}
