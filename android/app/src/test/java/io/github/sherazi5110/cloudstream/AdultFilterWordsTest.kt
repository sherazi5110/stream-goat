package io.github.sherazi5110.cloudstream

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Adult content off: adult catalogs and titles are caught, ordinary ones are not. */
class AdultFilterWordsTest {
    @Test fun sections() {
        listOf("Hentai", "Adult Anime", "18+ Movies", "Uncensored", "Ecchi", "After Dark", "R18").forEach { assertTrue(it, AdultTitles.adultSection(it)) }
        listOf("Trending", "Anime", "Midnight Mass", "Horror", "Action & Adventure", "Top 10 Movies", "Java Tutorials", "Kids").forEach { assertFalse(it, AdultTitles.adultSection(it)) }
    }

    @Test fun titles() {
        listOf("Some Show (Uncensored)", "Ecchi Academy", "エロ漫画先生 外伝", "无码 合集").forEach { assertTrue(it, AdultTitles.explicit(it)) }
        listOf("Spirited Away", "The Java Heist", "Attack on Titan", "xXx", "Love, Death & Robots").forEach { assertFalse(it, AdultTitles.explicit(it)) }
        assertTrue(AdultTitles.adultTag("Ecchi") && AdultTitles.adultTag("Hentai"))
        assertFalse(AdultTitles.adultTag("Romance"))
    }
}
