package io.github.sherazi5110.cloudstream

import io.github.sherazi5110.cloudstream.ui.SearchMemory
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchMemoryTest {
    @Test fun comingBackKeepsTheSameResultsAndPlace() {
        SearchMemory.forget()
        val first = SearchMemory.of("avatar ", null)
        first.answered += "Ext"; first.finished = true
        val back = SearchMemory.of("avatar", null)
        assertSame(first, back)
        assertTrue(back.finished)
        assertSame(first.row("Ext"), back.row("Ext"))
    }

    @Test fun aNewQueryOrSubmitSearchesAgain() {
        SearchMemory.forget()
        val a = SearchMemory.of("avatar", null)
        assertNotSame(a, SearchMemory.of("dune", null))
        val b = SearchMemory.of("dune", null)
        SearchMemory.forget()
        assertNotSame(b, SearchMemory.of("dune", null))
        assertNotSame(SearchMemory.of("dune", null), SearchMemory.of("dune", "OneExtension"))
    }
}
