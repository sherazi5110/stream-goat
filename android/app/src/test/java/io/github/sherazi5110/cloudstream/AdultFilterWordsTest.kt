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

/** Titles from the TV screenshots (adult anime with ordinary-looking names) and ordinary ones next to them. */
class AdultAnimeTitlesTest {
    @Test fun `romanised Japanese titles get checked, others don't`() {
        listOf("Yuugao", "Tonari no Kanojo", "Anehame: Ore no Hatsukoi ga Jisshi ni Natta Hi", "Reika wa Karei na Boku no Joou The Animation",
            "Natsuzuma", "Kyou wa Yubiwa wo Hazusu kara").forEach { assertTrue(it, AdultTitles.romaji(it)) }
        listOf("Savage River", "The K2", "Bloom", "Giligilis", "Duang Jai Pisut", "Summer Holidays", "A Dog's Way Home",
            "Mr. Hiiragi's Homeroom", "Dinosaur World").forEach { assertFalse(it, AdultTitles.romaji(it)) }
    }

    @Test fun `adult words in romaji are caught`() {
        assertTrue(AdultTitles.explicit("Kanochi x Netorare Kazoku The Animation"))
        assertTrue(AdultTitles.explicit("Oshikake! Bakunyuu Gal Harem Seikatsu"))
        assertFalse(AdultTitles.explicit("Jujutsu Kaisen 0"))
        assertFalse(AdultTitles.explicit("Kimi no Na wa"))
    }

    @Test fun `a MyAnimeList answer marks the matching adult entry only`() {
        val answer = org.json.JSONObject("""{"data":[
            {"title":"Yuugao","rating":"Rx - Hentai","genres":[{"name":"Hentai"}],"title_synonyms":[]},
            {"title":"Spirited Away","rating":"PG - Children","genres":[{"name":"Adventure"}]}]}""")
        org.junit.Assert.assertNotNull(Metadata.malAdultMatch(answer, "Yuugao"))
        org.junit.Assert.assertNull(Metadata.malAdultMatch(answer, "Spirited Away"))
        org.junit.Assert.assertNull(Metadata.malAdultMatch(answer, "Savage River"))
    }
}

class TmdbAdultTest {
    @Test fun `an adult TMDB entry with the same name marks the title`() {
        val answer = org.json.JSONObject("""{"results":[
            {"name":"Natsuzuma","original_name":"夏妻","adult":true,"media_type":"tv"},
            {"title":"A Pale View of Hills","adult":false,"media_type":"movie"}]}""")
        assertTrue(Metadata.tmdbAdultMatch(answer, "Natsuzuma"))
        assertFalse(Metadata.tmdbAdultMatch(answer, "A Pale View of Hills"))
        assertFalse(Metadata.tmdbAdultMatch(answer, "Natsuzuma Two"))
    }
}
