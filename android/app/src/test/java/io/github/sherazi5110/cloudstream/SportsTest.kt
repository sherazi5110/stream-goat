package io.github.sherazi5110.cloudstream

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/** Sports: the match clock and the goals for the timeline, from ESPN's feeds. */
class SportsTest {
    @Test fun `the match minute`() {
        assertEquals(67, Sports.minuteOf("67'"))
        assertEquals(45, Sports.minuteOf("45'+2'"))
        assertEquals(12, Sports.minuteOf("720"))
        assertEquals(null, Sports.minuteOf(""))
    }

    @Test fun `goals and red cards for the timeline, on the right side`() {
        val json = JSONObject("""{"keyEvents":[
            {"type":{"text":"Goal"},"scoringPlay":true,"clock":{"displayValue":"23'"},"team":{"displayName":"Barcelona"},
             "participants":[{"athlete":{"displayName":"Lewandowski"}}]},
            {"type":{"text":"Yellow Card"},"clock":{"displayValue":"30'"},"team":{"displayName":"Real Madrid"}},
            {"type":{"text":"Red Card"},"clock":{"displayValue":"71'"},"team":{"displayName":"Real Madrid"}}
        ]}""")
        val e = Sports.parseEvents(json, listOf("Real Madrid", "Barcelona"))
        assertEquals(2, e.size)
        assertEquals(Sports.Event(23, 1, "Lewandowski · Barcelona", true), e[0])
        assertEquals(71, e[1].minute); assertEquals(0, e[1].side); assertEquals(false, e[1].goal)
    }

    private fun match(sport: String, league: String, a: String, b: String, start: Long = 0) = Sports.Match("1", "", "League", "$b at $a", "post", "FT", start, null, null,
        listOf(Sports.Side(a, a.take(3), null, "2", true), Sports.Side(b, b.take(3), null, "1", false)), emptyList(), eventId = "77", sportPath = sport, leagueId = league)

    @Test fun `each sport's match page is asked at its own league`() {
        assertEquals("https://site.web.api.espn.com/apis/site/v2/sports/soccer/all/summary?event=77", Sports.pageUrl(match("soccer", "eng.1", "A", "B")))
        assertEquals("https://site.web.api.espn.com/apis/site/v2/sports/basketball/nba/summary?event=77", Sports.pageUrl(match("basketball", "nba", "A", "B")))
    }

    @Test fun `a match page's numbers come in the match's order, and only hockey's goals of its plays`() {
        val page = Sports.parsePage(JSONObject("""{"boxscore":{"teams":[
            {"team":{"id":"2","displayName":"Penguins"},"statistics":[{"name":"shotsTotal","displayValue":"25"},{"name":"other","displayValue":"1"}]},
            {"team":{"id":"1","displayName":"Senators"},"statistics":[{"name":"shotsTotal","displayValue":"75"}]}]},
            "plays":[{"text":"Hit"},{"text":"Giroux Goal","scoringPlay":true,"period":{"displayValue":"1st"},"clock":{"displayValue":"12:13"},"team":{"id":"1"}}],
            "broadcasts":[{"media":{"shortName":"ESPN+"}},{"station":"Sportsnet"}]}"""), match("hockey", "nhl", "Senators", "Penguins"))
        assertEquals(listOf(Sports.Stat("Shots", "75", "25", 0.75f)), page.stats)
        assertEquals(listOf(Sports.Moment("1st 12:13", "Giroux Goal", 0)), page.moments)
        assertEquals(listOf("ESPN+", "Sportsnet"), page.channels)
        // Missing parts and nulls are no trouble.
        assertEquals(Sports.Page(), Sports.parsePage(JSONObject("""{"broadcasts":null,"boxscore":{}}"""), match("cricket", "8044", "A", "B")))
    }

    @Test fun `a league's table, in order, with the columns that matter`() {
        fun row(n: String, vararg s: Pair<String, String>) = """{"team":{"displayName":"$n","shortDisplayName":"${n.take(3)}","logos":[null]},"stats":[${s.joinToString(",") { """{"name":"${it.first}","displayValue":"${it.second}","value":${it.second.toFloatOrNull() ?: 0},"abbreviation":"${if (it.first == "points") "P" else ""}"}""" }}]}"""
        fun table(vararg r: String) = Sports.parseTables(JSONObject("""{"name":"All","children":[{"name":"East","standings":{"entries":[${r.joinToString(",")}]}}]}""")).single()
        val football = table(row("Second", "rank" to "2", "gamesPlayed" to "18", "wins" to "10", "ties" to "5", "losses" to "3", "points" to "35"), row("First", "rank" to "1", "gamesPlayed" to "18", "wins" to "12", "ties" to "5", "losses" to "1", "points" to "41"))
        assertEquals(listOf("P", "W", "D", "L", "Pts"), football.columns)
        assertEquals(listOf("First", "Second"), football.rows.map { it.side.name }); assertEquals(listOf("18", "12", "5", "1", "41"), football.rows[0].values); assertEquals("Fir", football.rows[0].brief)
        val college = table(row("Georgia", "playoffSeed" to "1", "wins" to "12", "overall" to "12-1"))
        assertEquals(listOf("Record"), college.columns); assertEquals(listOf("12-1"), college.rows[0].values)
        assertEquals(listOf("Pts"), table(row("Mercedes", "rank" to "1", "points" to "736")).columns)
        assertEquals(emptyList<Sports.Table>(), Sports.parseTables(JSONObject("""{"children":[]}""")))
    }

    @Test fun `a day here takes New York's days`() {
        val d = java.time.LocalDate.of(2027, 1, 2)
        assertEquals(listOf(d.minusDays(1), d), Sports.espnDays(d, java.time.ZoneId.of("Asia/Karachi")))
        assertEquals(listOf(d), Sports.espnDays(d, java.time.ZoneId.of("America/New_York")))
    }

    @Test fun `highlights - only this match's, official first`() {
        val now = 100L * 86400_000; val m = match("soccer", "eng.1", "Arsenal", "Chelsea", now - 86400_000)
        fun rate(title: String, channel: String = "A fan", about: String = "5 hours ago", s: Long = 600) = SportsHighlights.rate(title, channel, about, s, m, now)
        assertEquals(true, rate("Arsenal v Chelsea | Highlights", "Sky Sports Premier League")!!.first)
        assertEquals(false, rate("Arsenal vs Chelsea 2-1 extended highlights")!!.first)
        for (bad in listOf("Arsenal vs Chelsea prediction & highlights", "Arsenal vs Chelsea eFootball highlights", "Arsenal vs Liverpool highlights", "Arsenal vs Chelsea press talk")) assertEquals(bad, null, rate(bad))
        assertEquals("an older meeting", null, rate("Arsenal vs Chelsea highlights", about = "2 years ago"))
        assertEquals("a whole match", null, rate("Arsenal vs Chelsea highlights", s = 7200))
        assertEquals(true, rate("Arsenal vs Chelsea highlights", "Sky Sports")!!.second > rate("Arsenal vs Chelsea highlights")!!.second)
    }
}
