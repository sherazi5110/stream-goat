package io.github.sherazi5110.cloudstream

import org.junit.Assert.assertEquals
import org.junit.Test

class SportsWatchTest {
    private val teams = listOf(SportsWatch.teamWords("New Orleans Pelicans", "NO"), SportsWatch.teamWords("Los Angeles Lakers", "LAL"))

    @Test fun `an event named by the teams is found`() {
        assertEquals(2, SportsWatch.score("Pelicans vs Lakers", teams))
        assertEquals(2, SportsWatch.score("🏀 NBA: New Orleans Pelicans v Los Angeles Lakers", teams))
        assertEquals(1, SportsWatch.score("Lakers Live", teams))
        assertEquals(0, SportsWatch.score("Celtics vs Knicks", teams))
    }

    @Test fun `common words don't match everything`() {
        val utd = listOf(SportsWatch.teamWords("Manchester United", "MUN"))
        assertEquals(0, SportsWatch.score("Newcastle United vs Leeds", utd))
        assertEquals(1, SportsWatch.score("Man United vs Chelsea".replace("Man ", "Manchester "), utd))
    }
}
