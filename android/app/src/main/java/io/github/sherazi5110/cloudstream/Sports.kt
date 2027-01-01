// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package io.github.sherazi5110.cloudstream

import com.lagradost.cloudstream3.app
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Live scores for every sport (ESPN's public scoreboard, the one its own apps use: no account or key) and sports
 * news (Google News). Used by the Sports tab.
 */
object Sports {
    /** How an address is read; tests put their own here. */
    internal var read: suspend (String) -> String = { app.get(it, timeout = 15).text }

    /** One feed of ESPN's scoreboard; [group] is the sport it's listed under in the tab. */
    private data class Feed(val group: String, val sport: String, val league: String? = null, val name: String? = null)

    /** A league you can find and follow in the tab (its matches come when it has some). */
    data class League(val id: String, val name: String, val group: String, val sport: String? = null)

    /** Football leagues and cups asked for one by one (ESPN's all-football feed lists only a few big ones). */
    private val football = listOf(
        "eng.1" to "Premier League", "eng.2" to "Championship", "eng.fa" to "FA Cup", "eng.league_cup" to "Carabao Cup",
        "esp.1" to "LaLiga", "esp.copa_del_rey" to "Copa del Rey", "ger.1" to "Bundesliga", "ita.1" to "Serie A", "fra.1" to "Ligue 1",
        "ned.1" to "Eredivisie", "por.1" to "Primeira Liga", "sco.1" to "Scottish Premiership", "bel.1" to "Belgian Pro League",
        "tur.1" to "Süper Lig", "ksa.1" to "Saudi Pro League", "usa.1" to "MLS", "mex.1" to "Liga MX", "bra.1" to "Brasileirão",
        "arg.1" to "Argentine Liga Profesional", "jpn.1" to "J1 League", "aus.1" to "A-League", "ind.1" to "Indian Super League",
        "uefa.champions" to "Champions League", "uefa.europa" to "Europa League", "uefa.europa.conf" to "Conference League",
        "uefa.nations" to "Nations League", "conmebol.libertadores" to "Copa Libertadores", "fifa.world" to "FIFA World Cup",
        "fifa.cwc" to "FIFA Club World Cup", "afc.champions" to "AFC Champions League", "caf.nations" to "Africa Cup of Nations",
        "uefa.euro" to "UEFA Euro", "eng.w.1" to "Women's Super League", "uefa.wchampions" to "Women's Champions League",
    )

    private val feeds = listOf(
        Feed("Football", "soccer"),
    ) + football.map { (id, name) -> Feed("Football", "soccer", id, name) } + listOf(
        Feed("Cricket", "cricket"),
        Feed("Basketball", "basketball", "nba"),
        Feed("American football", "football", "nfl"),
        Feed("American football", "football", "college-football"),
        Feed("Tennis", "tennis"),
        Feed("Ice hockey", "hockey"),
        Feed("MMA", "mma"),
        Feed("Baseball", "baseball"),
        Feed("F1", "racing", "f1"),
        Feed("Golf", "golf", "pga"),
        Feed("Basketball", "basketball", "wnba", "WNBA"),
        Feed("Basketball", "basketball", "mens-college-basketball", "NCAA Men's Basketball"),
        Feed("Ice hockey", "hockey", "nhl", "NHL"),
        Feed("Baseball", "baseball", "mlb", "MLB"),
    )

    private val knownNames by lazy { feeds.filter { it.name != null && it.league != null }.associate { it.league!! to it.name!! } }

    /** Every league the tab knows by name, for search (the ones with matches today are added as they load). */
    val knownLeagues: List<League> = feeds.mapNotNull { f -> f.league?.let { id -> League(id, f.name ?: mapOf("nba" to "NBA", "nfl" to "NFL", "college-football" to "College Football", "f1" to "Formula 1", "pga" to "PGA Tour")[id] ?: id.uppercase(), f.group, f.sport) } }.distinctBy { it.id }

    /** The sports the tab can filter by, in order. */
    val groups: List<String> = feeds.map { it.group }.distinct()

    /** What Google News is searched for, per sport ("All" = its Sports headlines). */
    private val newsQuery = mapOf("Football" to "football soccer", "American football" to "NFL", "Ice hockey" to "NHL hockey",
        "MMA" to "UFC MMA", "F1" to "Formula 1")

    data class Side(
        val name: String,
        val short: String,
        val logo: String?,
        val score: String?,
        val winner: Boolean,
        /** Tennis: games in each set. */
        val sets: List<String> = emptyList(),
        /** The team's colour ("9e0b0f"), when ESPN knows it. */
        val color: String? = null,
    )

    data class Match(
        val id: String,
        val group: String,
        val league: String,
        /** What the match is: "Group B, Major League Tournament at Dambulla", a tournament or the teams. */
        val title: String,
        /** "pre" (not started), "in" (live) or "post" (over). */
        val state: String,
        /** "3:08 - 2nd", "Stumps", "Final", "3rd Set"… */
        val status: String,
        val start: Long,
        val location: String?,
        val link: String?,
        val sides: List<Side>,
        /** Extra lines for the match's page: toss, close of play, broadcast… */
        val notes: List<String>,
        /** The match clock in minutes (football's 67'), for the timeline; null when not running or not known. */
        val minute: Int? = null,
        /** ESPN's event id (for the match's goals and channels). */
        val eventId: String? = null,
        /** The sport's path on ESPN ("soccer"…). */
        val sportPath: String? = null,
        /** The TV channel showing it, when the scores feed says. */
        val broadcast: String? = null,
        /** ESPN's id for the league ("eng.1"), the key a followed league is kept by. */
        val leagueId: String? = null,
    ) {
        val live get() = state == "in"
        val upcoming get() = state == "pre"
        val finished get() = state == "post"
    }

    data class News(val title: String, val source: String?, val link: String, val time: Long)

    /** Every sport's matches (live, coming up and today's results), all feeds at once. */
    suspend fun matches(): List<Match> = load(null)

    /** The matches of one day where you are. ESPN's days are New York's: yours can take from two of them. */
    suspend fun matches(day: java.time.LocalDate, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): List<Match> =
        espnDays(day, zone).flatMap { load(it) }.distinctBy { it.id }.filter { java.time.Instant.ofEpochMilli(it.start).atZone(zone).toLocalDate() == day }

    internal fun espnDays(day: java.time.LocalDate, zone: java.time.ZoneId): List<java.time.LocalDate> {
        val ny = java.time.ZoneId.of("America/New_York")
        return listOf(day.atStartOfDay(zone), day.plusDays(1).atStartOfDay(zone).minusSeconds(1)).map { it.withZoneSameInstant(ny).toLocalDate() }.distinct()
    }

    private suspend fun load(day: java.time.LocalDate?): List<Match> = withContext(Dispatchers.IO) {
        coroutineScope {
            // A few at a time: there are some fifty feeds now.
            val gate = kotlinx.coroutines.sync.Semaphore(8)
            feeds.map { f -> async { gate.withPermit { runCatching { fetch(f, day) }.getOrDefault(emptyList()) } } }.awaitAll().flatten()
                .distinctBy { it.id }
                // One name per league, whichever feed brought the match.
                .map { m -> knownNames[m.leagueId]?.let { n -> if (n != m.league) m.copy(league = n) else m } ?: m }
        }
    }

    private suspend fun fetch(f: Feed, day: java.time.LocalDate?): List<Match> {
        val url = "https://site.web.api.espn.com/apis/v2/scoreboard/header?sport=${f.sport}" +
            (f.league?.let { "&league=$it" } ?: "") + "&lang=en&region=us" +
            (day?.let { "&dates=" + it.format(java.time.format.DateTimeFormatter.BASIC_ISO_DATE) } ?: "")
        val json = JSONObject(read(url))
        val out = ArrayList<Match>()
        val sports = json.optJSONArray("sports") ?: return out
        for (i in 0 until sports.length()) {
            val leagues = sports.getJSONObject(i).optJSONArray("leagues") ?: continue
            for (j in 0 until leagues.length()) {
                val league = leagues.getJSONObject(j)
                val leagueName = f.name ?: league.optString("shortName").ifBlank { league.optString("name") }.ifBlank { league.optString("abbreviation") }
                val leagueId = league.optString("slug").ifBlank { f.league ?: league.optString("abbreviation") }.ifBlank { leagueName }
                val events = league.optJSONArray("events") ?: continue
                for (k in 0 until events.length()) runCatching { out += match(events.getJSONObject(k), f.group, leagueName, f.sport).copy(leagueId = leagueId) }
            }
        }
        return out
    }

    internal fun match(e: JSONObject, group: String, league: String, sport: String? = null): Match {
        val type = e.optJSONObject("fullStatus")?.optJSONObject("type")
        val state = e.optString("status").ifBlank { type?.optString("state").orEmpty() }
        val sides = e.optJSONArray("competitors").objects().sortedBy { if (it.optString("homeAway") == "away") 0 else 1 }
            // Football and cricket name the home side first; the American sports the visitors.
            .let { list -> if (sport == "soccer" || sport == "cricket") list.reversed() else list }
            .let { list -> if (list.size > 2) list.sortedBy { it.optInt("order", 99) } else list }
            .map { c ->
                Side(
                    name = c.optString("displayName").ifBlank { c.optString("name") },
                    short = c.optString("abbreviation").ifBlank { c.optString("shortDisplayName") },
                    // The light-background logo: the crest sits on a white circle ("logoDark" is white, made for dark ones).
                    logo = c.optString("logo").ifBlank { c.optString("logoDark") }.ifBlank { null },
                    score = c.optString("score").ifBlank { null },
                    winner = c.optBoolean("winner"),
                    sets = c.optJSONArray("linescores").objects().map { it.optString("displayValue") },
                    color = listOf(c.optString("color"), c.optString("alternateColor")).map { it.trim().removePrefix("#").lowercase() }
                        .firstOrNull { it.length == 6 && it !in setOf("000000", "ffffff") },
                )
            }
        val status = e.optString("summary").ifBlank { type?.optString("shortDetail").orEmpty() }.ifBlank { type?.optString("description").orEmpty() }
        val notes = buildList {
            type?.optString("detail")?.takeIf { it.isNotBlank() && it != status }?.let { add(it) }
            e.optJSONArray("notes").objects().filter { it.optString("type") in setOf("toss", "closeofplay", "matchdays", "event") || it.optString("type").isBlank() }
                .mapNotNull { it.optString("text").takeIf { t -> t.isNotBlank() } }.takeLast(4).forEach { add(it) }
            e.optString("broadcast").takeIf { it.isNotBlank() }?.let { add("On $it") }
        }
        val title = listOf(e.optString("description"), e.optString("title"), e.optString("name"))
            .firstOrNull { it.isNotBlank() && it.length > 3 } ?: league
        return Match(
            id = e.optString("uid").ifBlank { e.optString("id") } + "|" + e.optString("competitionId"),
            group = group, league = league, title = title, state = state, status = status,
            start = parseTime(e.optString("date")), location = e.optString("location").ifBlank { null },
            link = e.optString("link").ifBlank { null }, sides = sides, notes = notes,
            // A minute only for football: cricket's and others' clocks aren't minutes played ("Live 0'").
            minute = if (state == "in" && sport == "soccer") minuteOf(e.optJSONObject("fullStatus")?.optString("displayClock") ?: e.optString("clock")) else null,
            eventId = e.optString("id").ifBlank { null }, sportPath = sport,
            broadcast = e.optString("broadcast").ifBlank { null },
        )
    }

    /** "67'" → 67, "45'+2'" → 45; a plain number of seconds (some feeds) → minutes. */
    internal fun minuteOf(clock: String?): Int? {
        val c = clock?.trim().orEmpty()
        if (c.isEmpty()) return null
        Regex("^(\\d{1,3})'").find(c)?.let { return it.groupValues[1].toInt() }
        return c.toDoubleOrNull()?.let { (it / 60).toInt() }?.takeIf { it > 0 }
    }

    /** A goal (or a red card) in a match, for its timeline. */
    data class Event(val minute: Int, val side: Int, val text: String, val goal: Boolean)

    /** A moment worth telling: a goal, a card, a touchdown. [time] as its sport counts it ("67'", "2nd 4:03"). */
    data class Moment(val time: String, val text: String, val side: Int)
    /** One line of the match's numbers, for both sides; [share] is the first side's part of it (0–1), when they can be compared. */
    data class Stat(val name: String, val first: String, val second: String, val share: Float?)
    /** What ESPN's page of a match says. */
    data class Page(val events: List<Event> = emptyList(), val moments: List<Moment> = emptyList(), val stats: List<Stat> = emptyList(), val channels: List<String> = emptyList())

    /** The address of ESPN's page for [m]; only football has one for every league together ("all"). */
    internal fun pageUrl(m: Match): String? {
        val id = m.eventId ?: return null
        val sport = m.sportPath ?: return null
        val league = if (sport == "soccer") "all" else m.leagueId ?: return null
        return "https://site.web.api.espn.com/apis/site/v2/sports/$sport/$league/summary?event=$id"
    }

    suspend fun page(m: Match): Page = withContext(Dispatchers.IO) {
        val url = pageUrl(m) ?: return@withContext Page(channels = listOfNotNull(m.broadcast))
        runCatching { parsePage(JSONObject(read(url)), m) }.getOrDefault(Page(channels = listOfNotNull(m.broadcast)))
    }

    internal fun parsePage(json: JSONObject, m: Match): Page {
        val names = m.sides.map { it.name }
        val teams = json.optJSONObject("boxscore")?.optJSONArray("teams").objects()
        fun teamName(o: JSONObject) = o.optJSONObject("team")?.optString("displayName").orEmpty()
        // In the order the match shows them.
        val both = names.map { n -> teams.firstOrNull { teamName(it).equals(n, true) }?.optJSONArray("statistics").objects() }
        val stats = if (both.size != 2) emptyList() else STATS[m.sportPath].orEmpty().mapNotNull { (key, label) ->
            val (x, y) = both.map { list -> list.firstOrNull { it.optString("name") == key }?.optString("displayValue")?.ifBlank { null } }
            if (x == null || y == null) return@mapNotNull null
            val (p, q) = listOf(x, y).map { it.toFloatOrNull() }
            val unit = if (label.startsWith("Possession") && m.sportPath == "soccer" || label.endsWith("%")) "%" else ""
            Stat(label.removeSuffix(" %"), x + unit, y + unit, if (p == null || q == null || p + q <= 0f) null else p / (p + q))
        }
        // Basketball scores a hundred times a game: its plays aren't moments.
        val plays = if (m.sportPath == "basketball") emptyList() else
            json.optJSONArray("keyEvents").objects() + json.optJSONArray("scoringPlays").objects() + json.optJSONArray("plays").objects().filter { it.optBoolean("scoringPlay") }
        val ids = teams.associate { (it.optJSONObject("team")?.optString("id") ?: "") to teamName(it) }
        val moments = plays.filter { it.optBoolean("scoringPlay") || it.optJSONObject("type")?.optString("text").orEmpty().let { t -> t.contains("goal", true) || t.contains("red card", true) } }.mapNotNull { k ->
            val text = k.optString("shortText").ifBlank { k.optString("text") }.ifBlank { return@mapNotNull null }
            val clock = k.optJSONObject("clock")?.optString("displayValue").orEmpty()
            val period = k.optJSONObject("period")
            val time = if (m.sportPath == "soccer") clock else listOf(period?.optString("displayValue")?.ifBlank { null } ?: period?.optInt("number")?.takeIf { it > 0 }?.let { ordinal(it) }, clock).filterNot { it.isNullOrBlank() }.joinToString(" ")
            val team = teamName(k).ifBlank { ids[k.optJSONObject("team")?.optString("id")].orEmpty() }
            Moment(time, text, names.indexOfFirst { it.equals(team, true) })
        }.distinct().takeLast(40)
        val channels = json.optJSONArray("broadcasts").objects().filter { !it.optJSONObject("type")?.optString("shortName").orEmpty().equals("radio", true) }.mapNotNull { b ->
            b.optJSONObject("media")?.optString("shortName")?.ifBlank { null } ?: b.optString("station").ifBlank { null }
        }.distinct().ifEmpty { listOfNotNull(m.broadcast) }
        return Page(if (m.sportPath == "soccer") parseEvents(json, names) else emptyList(), moments, stats, channels)
    }

    private fun ordinal(n: Int) = when (n) { 1 -> "1st"; 2 -> "2nd"; 3 -> "3rd"; else -> "${n}th" }

    /** The numbers worth showing, per sport, of the many ESPN sends. */
    private val STATS = mapOf(
        "soccer" to listOf("possessionPct" to "Possession", "totalShots" to "Shots", "shotsOnTarget" to "Shots on target", "wonCorners" to "Corners", "foulsCommitted" to "Fouls",
            "offsides" to "Offsides", "yellowCards" to "Yellow cards", "redCards" to "Red cards", "saves" to "Saves", "totalPasses" to "Passes"),
        "basketball" to listOf("fieldGoalPct" to "Field goals %", "threePointFieldGoalPct" to "Three pointers %", "freeThrowPct" to "Free throws %", "totalRebounds" to "Rebounds", "assists" to "Assists",
            "steals" to "Steals", "blocks" to "Blocks", "turnovers" to "Turnovers", "pointsInPaint" to "Points in the paint", "largestLead" to "Largest lead"),
        "football" to listOf("totalYards" to "Total yards", "netPassingYards" to "Passing yards", "rushingYards" to "Rushing yards", "firstDowns" to "First downs", "thirdDownEff" to "Third downs",
            "turnovers" to "Turnovers", "possessionTime" to "Possession time"),
        "hockey" to listOf("shotsTotal" to "Shots", "hits" to "Hits", "blockedShots" to "Blocked shots", "powerPlayGoals" to "Power play goals", "powerPlayOpportunities" to "Power plays",
            "faceoffPercent" to "Faceoffs won %", "giveaways" to "Giveaways", "penaltyMinutes" to "Penalty minutes"),
    )

    /** A league's table: a part of it ("Eastern Conference"), its columns and the teams in order. */
    data class Table(val name: String, val columns: List<String>, val rows: List<TableRow>)
    data class TableRow(val rank: Int, val side: Side, val values: List<String>, /** The name as a narrow table has room for it ("Man City"). */ val brief: String = side.name)

    /** The sports whose leagues have tables. */
    fun hasTable(group: String) = group !in setOf("Tennis", "MMA", "Golf")

    suspend fun tables(sport: String, league: String): List<Table> = withContext(Dispatchers.IO) {
        parseTables(JSONObject(read("https://site.web.api.espn.com/apis/v2/sports/$sport/$league/standings")))
    }

    /** Each column's short name, and the names ESPN's feeds use for it. */
    private val COLUMNS = listOf("P" to listOf("gamesPlayed", "matchesPlayed"), "W" to listOf("wins", "matchesWon"), "D" to listOf("ties", "matchesDrawn"), "L" to listOf("losses", "matchesLost"),
        "OTL" to listOf("otLosses"), "GD" to listOf("pointDifferential"), "NRR" to listOf("netrr"), "%" to listOf("winPercent"), "GB" to listOf("gamesBehind"), "Pts" to listOf("points", "championshipPts", "matchPoints"), "Record" to listOf("overall"))

    internal fun parseTables(json: JSONObject): List<Table> {
        val found = ArrayList<Pair<String, List<JSONObject>>>()
        fun walk(o: JSONObject, name: String) {
            o.optJSONObject("standings")?.optJSONArray("entries").objects().takeIf { it.isNotEmpty() }?.let { found += name to it }
            o.optJSONArray("children").objects().forEach { walk(it, it.optString("name").ifBlank { name }) }
        }
        walk(json, json.optString("name"))
        return found.map { (name, entries) ->
            val stats = entries.map { e -> e.optJSONArray("stats").objects().associate { it.optString("name") to it } }
            fun value(i: Int, names: List<String>) = names.firstNotNullOfOrNull { stats[i][it] }
            val hasDraws = stats.any { (value(stats.indexOf(it), listOf("ties", "matchesDrawn"))?.optDouble("value", 0.0) ?: 0.0) > 0 }
            // Points only where a table is kept by points (the NBA's feed has a made-up "points" too), games behind where not.
            val byPoints = stats.any { s -> "championshipPts" in s || "matchPoints" in s || "gamesPlayed" in s && "points" in s && s["points"]?.optString("abbreviation") in setOf("P", "PTS") || "matchesPlayed" in s || "points" in s && "wins" !in s }
            // College leagues send no losses, only "12-1" for the lot.
            val whole = stats.none { "losses" in it || "matchesLost" in it } && stats.any { "wins" in it }
            val columns = COLUMNS.filter { (label, names) ->
                stats.any { s -> names.any { it in s } } && when (label) { "D" -> hasDraws; "W" -> !whole; "Record" -> whole; "Pts" -> byPoints; "%", "GB" -> !byPoints; "GD" -> byPoints; else -> true }
            }
            val order = entries.indices.sortedWith(compareBy<Int> { i -> value(i, listOf("rank", "playoffSeed"))?.optDouble("value")?.takeIf { it > 0 } ?: 999.0 })
            Table(name, columns.map { it.first }, order.mapIndexed { n, i ->
                val t = entries[i].optJSONObject("team") ?: entries[i].optJSONObject("athlete") ?: JSONObject()
                TableRow(n + 1, Side(t.optString("displayName").ifBlank { t.optString("name") }, t.optString("abbreviation"),
                    t.optJSONArray("logos").objects().firstOrNull()?.optString("href")?.ifBlank { null } ?: t.optJSONObject("flag")?.optString("href")?.ifBlank { null }, null, false),
                    columns.map { (_, names) -> value(i, names)?.optString("displayValue")?.ifBlank { "–" } ?: "–" },
                    t.optString("shortDisplayName").ifBlank { t.optString("displayName") })
            })
        }
    }

    internal fun parseEvents(json: JSONObject, sides: List<String>): List<Event> =
        json.optJSONArray("keyEvents").objects().mapNotNull { k ->
            val type = k.optJSONObject("type")?.optString("text").orEmpty()
            val goal = k.optBoolean("scoringPlay") || type.contains("goal", ignoreCase = true)
            val red = type.contains("red card", ignoreCase = true)
            if (!goal && !red) return@mapNotNull null
            val minute = minuteOf(k.optJSONObject("clock")?.optString("displayValue")) ?: return@mapNotNull null
            val team = k.optJSONObject("team")?.optString("displayName").orEmpty()
            val side = sides.indexOfFirst { it.equals(team, ignoreCase = true) }.coerceAtLeast(0)
            val who = k.optJSONArray("participants").objects().firstOrNull()?.optJSONObject("athlete")?.optString("displayName")
            Event(minute, side, listOfNotNull(who, team.ifBlank { null }).joinToString(" · ").ifBlank { type }, goal)
        }

    private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

    private fun parseTime(s: String): Long = runCatching { java.time.OffsetDateTime.parse(s).toInstant().toEpochMilli() }
        .recoverCatching { java.time.OffsetDateTime.parse(s.replace("Z", ":00Z")).toInstant().toEpochMilli() }.getOrDefault(0L)

    /** Sports headlines from Google News, for one sport or all ([group] null). */
    suspend fun news(group: String?): List<News> = withContext(Dispatchers.IO) {
        val region = java.util.Locale.getDefault().country.takeIf { it.length == 2 } ?: "US"
        val lang = java.util.Locale.getDefault().language.ifBlank { "en" }
        val tail = "hl=$lang-$region&gl=$region&ceid=$region:$lang"
        val url = if (group == null) "https://news.google.com/rss/headlines/section/topic/SPORTS?$tail"
            else "https://news.google.com/rss/search?q=" + java.net.URLEncoder.encode((newsQuery[group] ?: group) + " when:2d", "UTF-8") + "&$tail"
        val xml = read(url)
        xml.split("<item>").drop(1).mapNotNull { item ->
            fun tag(name: String) = Regex("<$name[^>]*>(.*?)</$name>", RegexOption.DOT_MATCHES_ALL).find(item)?.groupValues?.get(1)?.let { unescape(it) }
            val source = tag("source")
            val title = tag("title")?.let { t -> source?.let { t.removeSuffix(" - $it") } ?: t } ?: return@mapNotNull null
            val link = tag("link") ?: return@mapNotNull null
            val time = runCatching {
                java.time.ZonedDateTime.parse(tag("pubDate"), java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
            }.getOrDefault(0L)
            News(title, source, link, time)
        }.distinctBy { it.title }.distinctBy { it.link }.take(40)
    }

    private fun unescape(s: String) = s.replace("<![CDATA[", "").replace("]]>", "")
        .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'").replace("&lt;", "<").replace("&gt;", ">").trim()
}
