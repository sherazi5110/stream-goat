// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package io.github.sherazi5110.cloudstream.ui

import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.SportsGolf
import androidx.compose.material.icons.filled.SportsMotorsports
import androidx.compose.material.icons.filled.SportsBaseball
import androidx.compose.material.icons.filled.SportsMma
import androidx.compose.material.icons.filled.SportsHockey
import androidx.compose.material.icons.filled.SportsTennis
import androidx.compose.material.icons.filled.SportsFootball
import androidx.compose.material.icons.filled.SportsBasketball
import androidx.compose.material.icons.filled.SportsCricket
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.EmojiEvents
import io.github.sherazi5110.cloudstream.SportsAlerts
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.verticalScroll
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyListScope
import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stadium
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.sherazi5110.cloudstream.App
import io.github.sherazi5110.cloudstream.I18n
import io.github.sherazi5110.cloudstream.Sports
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus

/** The leagues and teams you follow (kept on this device): their matches come first in the Sports tab. */
internal object SportsFavourites {
    private val prefs get() = App.context.getSharedPreferences("sports_favourites", 0)
    var leagues by mutableStateOf(runCatching { prefs.getStringSet("leagues", null)?.toSet() }.getOrNull() ?: emptySet())
        private set
    var teams by mutableStateOf(runCatching { prefs.getStringSet("teams", null)?.toSet() }.getOrNull() ?: emptySet())
        private set
    fun isLeague(id: String) = id in leagues
    fun isTeam(name: String) = name in teams
    fun toggleLeague(id: String, name: String) {
        leagues = if (id in leagues) leagues - id else leagues + id
        runCatching { prefs.edit().putStringSet("leagues", leagues).apply() }
        App.toast(if (id in leagues) "Following $name" else "Stopped following $name")
    }
    fun toggleTeam(side: Sports.Side) {
        val name = side.name
        // Its crest and colour too, for the days it doesn't play.
        runCatching { prefs.edit().putString("team|$name", org.json.JSONObject().put("short", side.short).put("logo", side.logo ?: "").put("color", side.color ?: "").toString()).apply() }
        teams = if (name in teams) teams - name else teams + name
        runCatching { prefs.edit().putStringSet("teams", teams).apply() }
        App.toast(if (name in teams) "Following $name" else "Stopped following $name")
    }
    /** A followed team as its match has it, else as it was kept. */
    fun side(name: String, m: Sports.Match?): Sports.Side = m?.sides?.firstOrNull { it.name == name }
        ?: runCatching { org.json.JSONObject(prefs.getString("team|$name", "{}")!!) }.getOrNull().let { o -> Sports.Side(name, o?.optString("short").orEmpty().ifBlank { name.take(3) }, o?.optString("logo")?.ifBlank { null }, null, false, color = o?.optString("color")?.ifBlank { null }) }
    /** Screenshot tests: followed leagues and teams without saving them. */
    internal fun setForTests(l: Set<String>, t: Set<String>) { leagues = l; teams = t }
}

/** The key a league is followed by: ESPN's id when known, else its name. */
private val Sports.Match.leagueKey get() = leagueId ?: league

/** The Sports tab's pages. */
internal enum class SportsPage(val label: String) { MATCHES("Matches"), TEAMS("My teams"), TABLES("Tables"), CLIPS("Highlights"), NEWS("News") }

private fun today() = java.time.LocalDate.now(java.time.ZoneId.systemDefault())
private val Sports.Match.day get() = java.time.Instant.ofEpochMilli(start).atZone(java.time.ZoneId.systemDefault()).toLocalDate()

private object SportsState {
    var matches by mutableStateOf<List<Sports.Match>>(emptyList())
    var loadedAt = 0L
    var loading by mutableStateOf(false)
    var failed by mutableStateOf(false)
    var page by mutableStateOf(SportsPage.MATCHES)
    /** The day shown, and what came for the days asked for (today's come with [matches]). */
    var day by mutableStateOf(today())
    val days = androidx.compose.runtime.mutableStateMapOf<java.time.LocalDate, List<Sports.Match>>()
    var dayLoading by mutableStateOf<java.time.LocalDate?>(null)
    var filter by mutableStateOf("All")
    /** One league picked: only its matches show. */
    var league by mutableStateOf<Pair<String, String>?>(null)   // key to name
    /** What's typed in the search box: leagues, teams and their matches. */
    var query by mutableStateOf("")
    var searching by mutableStateOf(false)
    var browsing by mutableStateOf(false)
    /** No scores until you look (a replay you haven't seen). */
    var hideScores by mutableStateOf(runCatching { App.context.getSharedPreferences("sports_favourites", 0).getBoolean("hide", false) }.getOrDefault(false))
        private set
    val news = mutableStateListOf<Sports.News>()
    var newsFor: String? = null
    var newsAt = 0L
    var newsLoading by mutableStateOf(false)
    /** The match picked: beside the list on wide screens, on a page of its own on a phone ([opened]). */
    var picked by mutableStateOf<Sports.Match?>(null)
    var opened by mutableStateOf(false)
    /** The finished match whose highlights are open. */
    var clip by mutableStateOf<Sports.Match?>(null)
    var reading by mutableStateOf<Pair<String, String>?>(null)   // title to address
    /** The league whose table shows: key, name, sport. */
    var table by mutableStateOf<Triple<String, String, String>?>(null)
    val tables = androidx.compose.runtime.mutableStateMapOf<String, Result<List<Sports.Table>>>()
    val pages = androidx.compose.runtime.mutableStateMapOf<String, Sports.Page>()

    fun hide(on: Boolean) { hideScores = on; runCatching { App.context.getSharedPreferences("sports_favourites", 0).edit().putBoolean("hide", on).apply() } }

    /** Every match known, each once: what's fresh first. */
    val known: List<Sports.Match> get() = (matches + days.values.flatten()).distinctBy { it.id }
    /** [m] as it is now. */
    fun now(m: Sports.Match) = matches.firstOrNull { it.id == m.id } ?: m

    fun open(m: Sports.Match) { picked = m; opened = true; clip = null; searching = false; query = ""; page = SportsPage.MATCHES }

    suspend fun refresh() {
        loading = true
        val got = runCatching { Sports.matches() }
        got.onSuccess { if (it.isNotEmpty() || matches.isEmpty()) matches = it; loadedAt = System.currentTimeMillis(); failed = false
            runCatching { SportsAlerts.follow(it, SportsFavourites.teams) } }
            .onFailure { failed = matches.isEmpty() }
        loading = false
    }

    /** A day other than today, once (today's matches come every half minute). */
    suspend fun loadDay(d: java.time.LocalDate) {
        if (d == today() || d in days || sportsOffline) return
        dayLoading = d
        try { runCatching { Sports.matches(d) }.onSuccess { if (days.size > 8) days.clear(); days[d] = it } } finally { if (dayLoading == d) dayLoading = null }
    }

    suspend fun loadNews(force: Boolean = false) {
        val f = filter
        if (!force && newsFor == f && System.currentTimeMillis() - newsAt < 15 * 60_000L && news.isNotEmpty() || sportsOffline) return
        newsLoading = true
        val got = runCatching { Sports.news(f.takeIf { it != "All" }) }.getOrDefault(emptyList())
        if (filter == f) { news.clear(); news.addAll(got); newsFor = f; newsAt = System.currentTimeMillis() }
        newsLoading = false
    }

    /** Back, one step; false when there's nothing of the tab's own to close. */
    fun back(wide: Boolean): Boolean = when {
        clip != null -> { clip = null; true }
        opened && !wide -> { opened = false; true }
        searching || query.isNotEmpty() -> { searching = false; query = ""; true }
        page != SportsPage.MATCHES -> { page = SportsPage.MATCHES; true }
        else -> false
    }
}

/** Picture and remote tests: nothing is asked from the internet. */
internal var sportsOffline = false

/** Sports: live scores for every sport, the teams you follow, tables, highlights and news. */
@Composable
fun SportsScreen() {
    val s = SportsState
    val scope = rememberCoroutineScope()
    // Scores refresh every 30 seconds while the tab is open.
    // Only while the app is on screen (it kept fetching some fifty feeds every 30 s in the background).
    val life = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(Unit) {
        life.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            while (true) {
                if (System.currentTimeMillis() - s.loadedAt > 25_000L) s.refresh()
                delay(if (io.github.sherazi5110.cloudstream.Memory.saver) 60_000L else 30_000L)
            }
        }
    }
    LaunchedEffect(s.day) { s.loadDay(s.day) }
    val wide = isWide
    LaunchedEffect(s.filter, s.page) { if (s.page == SportsPage.NEWS || !wide && s.page == SportsPage.MATCHES) s.loadNews() }
    androidx.activity.compose.BackHandler(s.clip != null || s.opened && !wide || s.searching || s.query.isNotEmpty() || s.page != SportsPage.MATCHES) { s.back(wide) }

    val clip = s.clip
    val picked = s.picked
    if (wide) Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        if (clip != null) ClipPage(s.now(clip))
        else { WideSportsTop(scope); if (s.query.isNotBlank()) SearchPage() else SportsBody(scope) }
    } else when {
        clip != null -> ClipPage(s.now(clip))
        s.opened && picked != null -> PhoneMatch(s.now(picked))
        else -> PhonePage(s.page to s.searching, header = { PhoneSportsHead(scope) }) { if (s.query.isNotBlank()) SearchPage() else SportsBody(scope) }
    }
    if (s.browsing) LeaguesDialog(s.known) { s.browsing = false }
    s.reading?.let { (title, url) -> ReaderDialog(title, url) { s.reading = null } }
}

@Composable
private fun SportsBody(scope: kotlinx.coroutines.CoroutineScope) = when (SportsState.page) {
    SportsPage.MATCHES -> MatchesPage(scope)
    SportsPage.TEAMS -> TeamsPage()
    SportsPage.TABLES -> TablesPage()
    SportsPage.CLIPS -> ClipsPage()
    SportsPage.NEWS -> NewsPage()
}

/** The pages this profile sees: a child's has no YouTube, so no highlights. News is under the matches on a phone. */
@Composable
private fun sportsPages() = SportsPage.entries.filter { (it != SportsPage.CLIPS || !ProfileUi.current.kids) && (it != SportsPage.NEWS || isWide) }

// ---------------------------------------------------------------- the top

/** Each sport's gradient (football the orange-red of the reference). */
private fun sportColors(group: String): List<Color> = when (group) {
    "Football" -> listOf(Color(0xFFC2410C), Color(0xFF7C2D12))
    "Cricket" -> listOf(Color(0xFF15803D), Color(0xFF0F5C4E))
    "Basketball" -> listOf(Color(0xFFB45309), Color(0xFF713F12))
    "American football" -> listOf(Color(0xFF6D28D9), Color(0xFF3B1785))
    "Tennis" -> listOf(Color(0xFF4D7C0F), Color(0xFF24520F))
    "Ice hockey" -> listOf(Color(0xFF0E7490), Color(0xFF1E40AF))
    "MMA" -> listOf(Color(0xFFB91C1C), Color(0xFF5F1414))
    "F1" -> listOf(Color(0xFFBE123C), Color(0xFF3B0A17))
    "Baseball" -> listOf(Color(0xFF1D4ED8), Color(0xFF1E3A8A))
    "Golf" -> listOf(Color(0xFF047857), Color(0xFF064E3B))
    else -> listOf(Color(0xFF2F62D9), Color(0xFF1E3A8A))
}

private fun sportIcon(group: String) = when (group) {
    "All" -> Icons.Filled.EmojiEvents; "Football" -> Icons.Filled.SportsSoccer; "Cricket" -> Icons.Filled.SportsCricket; "Basketball" -> Icons.Filled.SportsBasketball
    "American football" -> Icons.Filled.SportsFootball; "Tennis" -> Icons.Filled.SportsTennis; "Ice hockey" -> Icons.Filled.SportsHockey; "MMA" -> Icons.Filled.SportsMma
    "Baseball" -> Icons.Filled.SportsBaseball; "F1" -> Icons.Filled.SportsMotorsports; "Golf" -> Icons.Filled.SportsGolf; else -> Icons.Filled.Stadium
}

private val LiveRed = Color(0xFFD92D3A)
private val LiveText = Color(0xFFFF7A83)

/** A sport: its icon on its colour, and how many of its matches are on now. */
@Composable
private fun SportChip(group: String, live: Int, on: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Row(Modifier.height(46.dp).card(shape, focusScale = 1.04f, onClick = onClick).background(if (on) Palette.chosen else if (isWide) Palette.pane(0.6f) else Palette.surface, shape).padding(start = 7.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(32.dp).background(sportColors(group)[0], CircleShape), contentAlignment = Alignment.Center) { Icon(sportIcon(group), null, Color.White, Modifier.size(19.dp)) }
        Text(group, style = MaterialTheme.typography.labelLarge, color = if (on) Palette.onChosen else Palette.text, maxLines = 1)
        if (live > 0) Text("$live", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.background(LiveRed, shape).padding(horizontal = 7.dp, vertical = 1.dp))
    }
}

private fun LazyListScope.sportChips(live: Map<String, Int>) {
    val s = SportsState
    items(listOf("All") + Sports.groups, key = { "sport|$it" }) { g -> SportChip(g, if (g == "All") live.values.sum() else live[g] ?: 0, g == s.filter) { s.filter = g; s.league = null } }
}

@Composable
private fun liveCounts(): Map<String, Int> = remember(SportsState.matches) { SportsState.matches.filter { it.live }.groupingBy { it.group }.eachCount() }

/** The picked sport's leagues, to see only one. */
@Composable
private fun LeagueChips(edge: androidx.compose.ui.unit.Dp) {
    val s = SportsState
    val favs = SportsFavourites.leagues
    val list = remember(s.matches, s.days[s.day], s.day, s.filter, favs, s.league) {
        val here = if (s.filter == "All") emptyList() else dayMatches().filter { it.group == s.filter }.map { it.leagueKey to it.league }.distinctBy { it.first }.sortedBy { it.first !in favs }
        (listOfNotNull(s.league).filter { p -> here.none { it.first == p.first } } + here)
    }
    if (list.isEmpty() || list.size == 1 && s.league == null) return
    LazyRow(contentPadding = PaddingValues(horizontal = edge), horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 10.dp)) {
        item { Chip("All leagues", s.league == null, compact = true) { s.league = null } }
        items(list, key = { "lc|" + it.first }) { (id, name) -> Chip(name, s.league?.first == id, compact = true, icon = if (id in favs) Icons.Filled.Star else null) { s.league = if (s.league?.first == id) null else id to name } }
    }
}

/** The phone's top: Live TV and Sports side by side, the pages in a pill, the sports as chips. */
@Composable
private fun PhoneSportsHead(scope: kotlinx.coroutines.CoroutineScope) {
    val s = SportsState
    var more by remember { mutableStateOf(false) }
    if (s.searching) { PhoneSearchRow(s.query, { s.query = it }, "Search leagues and teams", { s.searching = false; s.query = "" }); return }
    PhoneTitles(BarSpot.LIVE) {
        HeadButton(PhoneIcons.Search, "Search leagues and teams") { s.searching = true }
        Box {
            HeadButton(PhoneIcons.More, "More") { more = true }
            androidx.compose.material3.DropdownMenu(more, { more = false }) {
                @Composable fun item(label: String, enabled: Boolean = true, act: () -> Unit) = androidx.compose.material3.DropdownMenuItem(text = { Text(label) }, enabled = enabled, onClick = { more = false; act() })
                item(if (s.hideScores) "Show scores" else "Hide scores") { s.hide(!s.hideScores) }
                item("All leagues") { s.browsing = true }
                item(if (s.loading) "Updating…" else "Refresh scores and news", !s.loading) { scope.launch { s.days.clear(); s.tables.clear(); s.refresh(); s.loadDay(s.day); s.loadNews(force = true) } }
            }
        }
    }
    val pages = sportsPages()
    PhoneTabs(pages.map { it.label }, pages.indexOf(s.page)) { s.page = pages[it] }
    if (s.page == SportsPage.MATCHES || s.page == SportsPage.CLIPS) {
        val live = liveCounts()
        LazyRow(contentPadding = PaddingValues(horizontal = phoneEdge), horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)) { sportChips(live) }
    }
}

/** A page's sections on a phone, in one pill over the whole width. */
@Composable
private fun PhoneTabs(labels: List<String>, selected: Int, modifier: Modifier = Modifier, onPick: (Int) -> Unit) = CappedText {
    val shape = RoundedCornerShape(50)
    Row(modifier.fillMaxWidth().padding(horizontal = if (isWide) 0.dp else phoneEdge).height(50.dp).background(if (isWide) Palette.pane(0.6f) else Palette.surface, shape).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
        labels.forEachIndexed { i, label ->
            val on = i == selected
            Box(Modifier.weight(I18n.tr(label).length + 4f).fillMaxSize().card(shape, focusScale = 1f) { onPick(i) }.background(if (on) Palette.chosen else Color.Transparent, shape), contentAlignment = Alignment.Center) {
                Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, color = if (on) Palette.onChosen else Palette.text)
            }
        }
    }
}

/** The wide top: the pages and search in one pill, what can be done beside it, the sports under it. */
@Composable
private fun WideSportsTop(scope: kotlinx.coroutines.CoroutineScope) {
    val s = SportsState
    val pages = sportsPages()
    if (s.searching) { Box(Modifier.padding(top = 8.dp, bottom = 6.dp)) { WideSearchBar(s.query, { s.query = it }, "Search leagues and teams", {}, { s.searching = false; s.query = "" }) }; return }
    val live = liveCounts()
    val sports = s.page == SportsPage.MATCHES || s.page == SportsPage.CLIPS
    val bar: @Composable () -> Unit = { SectionBar("Search leagues and teams", { s.searching = true }, pages.map { it.label to (it == s.page) }) { s.page = pages[it] } }
    fun reload() { scope.launch { s.days.clear(); s.tables.clear(); s.refresh(); s.loadDay(s.day); s.loadNews(force = true) } }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp)) {
        val roomy = maxWidth >= 860.dp
        // A phone on its side: one line for everything.
        val low = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 480
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { item(key = "pages") { bar() }; if (low && sports) sportChips(live) }
                if (roomy) PillButton(if (s.hideScores) "Show scores" else "Hide scores", if (s.hideScores) Icons.Filled.Visibility else Icons.Filled.VisibilityOff, primary = false, compact = true) { s.hide(!s.hideScores) }
                else RoundButton(if (s.hideScores) Icons.Filled.Visibility else Icons.Filled.VisibilityOff, if (s.hideScores) "Show scores" else "Hide scores", size = 46.dp) { s.hide(!s.hideScores) }
                RoundButton(Icons.Filled.Stadium, "All leagues", size = 46.dp) { s.browsing = true }
                RoundButton(Icons.Filled.Refresh, if (s.loading) "Updating…" else "Refresh", size = 46.dp) { if (!s.loading) reload() }
            }
            if (sports && !low) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { sportChips(live) }
        }
    }
}

// ---------------------------------------------------------------- a match, drawn

/** The two teams' colours, deep enough for white text and apart from each other. */
internal fun matchColors(m: Sports.Match): Pair<Color, Color> {
    // Yellow made darker turns olive; amber stays gold.
    fun warm(c: Color) = if (c.red > 0.6f && c.green > 0.55f && c.blue < c.green * 0.7f) Color(0xFFB87A08) else c
    fun of(i: Int) = m.sides.getOrNull(i)?.color?.let { c -> runCatching { Color(0xFF000000 or c.toLong(16)) }.getOrNull() }?.let(::warm) ?: sportColors(m.group)[i]
    fun deep(c: Color): Color { var x = c; repeat(12) { if (x.luminance() > 0.17f) x = androidx.compose.ui.graphics.lerp(x, Color.Black, 0.12f) }; return if (x.luminance() < 0.008f) androidx.compose.ui.graphics.lerp(x, Color.White, 0.14f) else x }
    val a = deep(of(0)); val b = deep(of(1))
    val near = kotlin.math.abs(a.red - b.red) + kotlin.math.abs(a.green - b.green) + kotlin.math.abs(a.blue - b.blue) < 0.28f
    return a to if (!near) b else if (b.luminance() > 0.05f) androidx.compose.ui.graphics.lerp(b, Color.Black, 0.45f) else androidx.compose.ui.graphics.lerp(b, Color.White, 0.16f)
}

/** The teams' two colours, side by side on a slant. */
private fun Modifier.teamColors(m: Sports.Match, shape: androidx.compose.ui.graphics.Shape): Modifier {
    val (a, b) = matchColors(m)
    return this.clip(shape).drawBehind {
        drawRect(a)
        drawPath(androidx.compose.ui.graphics.Path().apply { moveTo(size.width * 0.57f, 0f); lineTo(size.width, 0f); lineTo(size.width, size.height); lineTo(size.width * 0.43f, size.height); close() }, b)
    }
}

private fun Sports.Match.names() = sides.take(2).joinToString(" – ") { it.name }.ifBlank { title }
private fun timeText(t: Long): String = java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT, I18n.locale).format(java.util.Date(t))
/** "Live", "67'", "Final", "5:45 PM". */
private fun Sports.Match.stateText() = when { live -> minute?.let { "$it'" } ?: status.takeUnless { it.isBlank() || it.length > 12 } ?: "Live"; upcoming -> timeText(start); else -> status.ifBlank { "Ended" } }
private fun untilText(t: Long): String? {
    val min = (t - System.currentTimeMillis()) / 60_000
    return when { min < 1 -> null; min < 60 -> "in $min min"; min < 24 * 60 -> "in ${min / 60} h" + (min % 60).let { if (it > 0) " $it min" else "" }; else -> null }
}
private fun Sports.Side.shown(m: Sports.Match) = if (m.upcoming) "" else if (SportsState.hideScores && !score.isNullOrBlank()) "•" else score.orEmpty()

/** The score between the crests, on a dark pill: one line when it fits, a line each for cricket's long ones. */
@Composable
private fun ScorePill(m: Sports.Match, size: androidx.compose.ui.unit.TextUnit, under: String?, modifier: Modifier = Modifier) {
    Column(modifier.background(Color.Black.copy(alpha = 0.62f), RoundedCornerShape(18.dp)).padding(horizontal = 12.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val (a, b) = m.sides.map { it.score.orEmpty() }.let { (it.getOrNull(0) ?: "") to (it.getOrNull(1) ?: "") }
        @Composable fun line(t: String, k: Float = 1f) = Text(t, fontSize = size * k, lineHeight = size * k * 1.15f, fontFamily = InterDisplay, fontWeight = FontWeight.ExtraBold, color = Color.White, maxLines = if (k < 0.6f) 2 else 1, textAlign = TextAlign.Center)
        when {
            m.upcoming -> line(timeText(m.start), 0.75f)
            a.isBlank() && b.isBlank() -> line(if (m.live) "Live" else "–", 0.75f)
            SportsState.hideScores -> line("Hidden", 0.7f)
            a.isBlank() || b.isBlank() -> line(a + b, if (a.length + b.length > 6) 0.5f else 0.9f)
            a.length > 6 || b.length > 6 -> { line(a, 0.48f); line(b, 0.48f) }
            else -> line("$a – $b", if (a.length + b.length > 6) 0.72f else 1f)
        }
        if (!under.isNullOrBlank()) Text(under, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.88f), maxLines = 2, textAlign = TextAlign.Center)
    }
}

@Composable
private fun LiveTag() = Text("Live", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.background(LiveRed, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 3.dp))

/** A live match to swipe to, on a phone. */
@Composable
private fun LiveCard(m: Sports.Match, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(modifier.size(272.dp, 160.dp).card(shape, focusScale = 1f, onClick = onClick).teamColors(m, shape).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(m.league, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.92f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
            LiveTag()
        }
        if (m.sides.size == 2) Row(Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Crest(m.sides[0], 50.dp)
            ScorePill(m, 24.sp, m.minute?.let { "$it'" }, Modifier.weight(1f, fill = false).padding(horizontal = 6.dp))
            Crest(m.sides[1], 50.dp)
        } else Spacer(Modifier.weight(1f))
        Text(m.names(), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A match in a list: when (or that it's live), the teams and their scores. */
@Composable
private fun MatchRow(m: Sports.Match, modifier: Modifier = Modifier, selected: Boolean = false, onFocus: (() -> Unit)? = null, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(modifier.fillMaxWidth().card(shape, focusScale = 1f, onFocus = onFocus, onClick = onClick).background(if (selected) Palette.accent.copy(alpha = 0.26f) else Color.Transparent, shape)
        .padding(horizontal = if (isWide) 12.dp else 0.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(m.stateText(), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
            color = if (m.live) LiveText else if (m.upcoming) Palette.text else Palette.muted, modifier = Modifier.width(66.dp).padding(end = 6.dp))
        val favs = SportsFavourites.teams
        if (m.sides.size == 2) Column(Modifier.weight(1f).padding(start = 6.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            m.sides.forEach { side ->
                val lost = m.finished && !side.winner && m.sides.any { it.winner } && !SportsState.hideScores
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Crest(side, 24.dp)
                    Text((if (side.name in favs) "★ " else "") + side.name, style = MaterialTheme.typography.titleSmall, color = if (lost) Palette.muted else Palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 10.dp))
                    val score = side.shown(m)
                    Text(score, style = if (score.length > 7) MaterialTheme.typography.labelMedium else MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = if (lost) Palette.muted else Palette.text,
                        maxLines = 2, textAlign = TextAlign.End, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 120.dp))
                }
            }
        } else Column(Modifier.weight(1f).padding(start = 6.dp)) {
            Text(m.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!SportsState.hideScores) m.sides.firstOrNull()?.takeIf { !m.upcoming }?.let { Text(listOfNotNull("1. ${it.name}", it.score).joinToString("  "), style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 1) }
        }
    }
}

/** A league's name over its matches; the star follows it. */
@Composable
private fun LeagueTitle(name: String, key: String, modifier: Modifier = Modifier) = Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    FollowStar(SportsFavourites.isLeague(key), "Follow $name") { SportsFavourites.toggleLeague(key, name) }
}

/** Two weeks of days, yesterday's week to next week's; the chosen one on white. */
@Composable
private fun DayStrip(edge: androidx.compose.ui.unit.Dp) {
    val s = SportsState
    val first = remember { today().minusDays(7) }
    val state = androidx.compose.foundation.lazy.rememberLazyListState((java.time.temporal.ChronoUnit.DAYS.between(first, s.day).toInt() - 2).coerceIn(0, 20))
    CappedText { LazyRow(state = state, contentPadding = PaddingValues(horizontal = edge), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        items(22) { i ->
            val d = first.plusDays(i.toLong()); val on = d == s.day; val shape = RoundedCornerShape(16.dp)
            Column(Modifier.width(50.dp).card(shape, focusScale = 1.03f) { s.day = d }.background(if (on) Palette.chosen else Color.Transparent, shape).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (d == today()) "Today" else d.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT_STANDALONE, I18n.locale), style = MaterialTheme.typography.bodySmall, maxLines = 1, softWrap = false, color = if (on) Palette.onChosen else Palette.muted)
                Text("${d.dayOfMonth}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = if (on) Palette.onChosen else Palette.text, maxLines = 1)
            }
        }
    } }
}

// ---------------------------------------------------------------- matches

/** The chosen day's matches, live ones too when it's today (one that began before midnight is still on). */
private fun dayMatches(): List<Sports.Match> {
    val s = SportsState
    return if (s.day == today()) s.matches.filter { it.live || it.day == s.day } else s.days[s.day] ?: s.matches.filter { it.day == s.day }
}

@Composable
private fun MatchesPage(scope: kotlinx.coroutines.CoroutineScope) {
    val s = SportsState
    val favL = SportsFavourites.leagues; val favT = SportsFavourites.teams
    val all = remember(s.matches, s.days[s.day], s.day, s.filter, s.league) { dayMatches().filter { (s.filter == "All" || it.group == s.filter) && (s.league == null || it.leagueKey == s.league!!.first) } }
    fun mine(m: Sports.Match) = m.sides.any { it.name in favT }
    val live = remember(all, favT, favL) { all.filter { it.live }.sortedWith(compareBy({ !mine(it) }, { it.leagueKey !in favL }, { it.start })) }
    val groups = remember(all, favT, favL) { all.filter { !it.live }.sortedBy { it.start }.groupBy { it.leagueKey }.values.sortedWith(compareBy({ l -> l.none(::mine) }, { l -> l.first().leagueKey !in favL })) }
    val wide = isWide
    val edge = if (wide) 0.dp else phoneEdge
    val pane = remember { androidx.compose.ui.focus.FocusRequester() }
    val row = remember { androidx.compose.ui.focus.FocusRequester() }
    val sel = if (wide) s.picked?.let(s::now) ?: live.firstOrNull() ?: groups.firstOrNull()?.firstOrNull() else null

    val list: @Composable (Modifier) -> Unit = { mod ->
        LazyColumn(mod, contentPadding = PaddingValues(top = if (wide) 0.dp else 8.dp, bottom = 24.dp + LocalBottomInset.current)) {
            @Composable fun one(m: Sports.Match) {
                val on = m.id == sel?.id
                // The remote: ↑/↓ show each match beside the list, → (or OK) goes to its buttons. A finger: a tap shows it.
                val keys = if (wide && isTv) Modifier.onPreviewKeyEvent { e -> e.type == KeyEventType.KeyDown && e.key == Key.DirectionRight && runCatching { pane.requestFocus() }.isSuccess } else Modifier
                MatchRow(m, Modifier.padding(horizontal = edge).then(if (on) Modifier.focusRequester(row) else Modifier).then(keys), on, onFocus = if (wide && isTv) ({ s.picked = m }) else null) {
                    if (wide) { s.picked = m; if (isTv) runCatching { pane.requestFocus() } } else s.open(m)
                }
            }
            if (!wide && live.isNotEmpty()) item(key = "live") {
                Column(Modifier.padding(bottom = 14.dp)) {
                    Text("Live now", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = edge, vertical = 8.dp))
                    LazyRow(contentPadding = PaddingValues(horizontal = edge), horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(live.take(30), key = { it.id }) { m -> LiveCard(m) { s.open(m) } } }
                }
            }
            item(key = "days") { Column(Modifier.padding(bottom = 8.dp)) { DayStrip(edge); LeagueChips(edge) } }
            if (wide && live.isNotEmpty()) {
                item(key = "liveTitle") { Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Live now", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text(if (live.size == 1) "1 match" else "${live.size} matches", style = MaterialTheme.typography.bodySmall, color = Palette.muted)
                } }
                items(live, key = { "l|" + it.id }) { m -> one(m) }
            }
            when {
                s.loading && s.matches.isEmpty() || s.dayLoading == s.day && all.isEmpty() -> item(key = "spin") { Spinner(Modifier.fillMaxWidth().height(200.dp)) }
                s.failed && all.isEmpty() -> item(key = "failed") { EmptyState("Couldn't load scores", "Check the internet connection, then try again.", button = "Try again") { scope.launch { s.refresh() } } }
                all.isEmpty() -> item(key = "none") { Text(if (s.filter == "All") "No matches on this day." else "No ${I18n.tr(s.filter)} matches on this day.", color = Palette.muted, modifier = Modifier.padding(horizontal = edge + 8.dp, vertical = 20.dp)) }
            }
            groups.take(80).forEach { l ->
                val key = l.first().leagueKey
                item(key = "g|$key") { LeagueTitle(l.first().league, key, Modifier.padding(start = if (wide) 8.dp else edge, end = if (wide) 4.dp else edge - 8.dp, top = 10.dp)) }
                items(l, key = { "m|" + it.id }) { m -> one(m) }
            }
            if (!wide) newsItems(edge)
        }
    }
    if (!wide) return list(Modifier.fillMaxSize())
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
        list(Modifier.weight(0.62f).widthIn(max = 480.dp).fillMaxSize())
        Column(Modifier.weight(1f).fillMaxSize().verticalScroll(androidx.compose.runtime.key(sel?.id) { rememberScrollState() }).padding(bottom = 24.dp + LocalBottomInset.current)) {
            if (sel != null) MatchDetails(sel, pane) { runCatching { row.requestFocus() } }
        }
    }
}

/** The phone's page for a match. */
@Composable
private fun PhoneMatch(m: Sports.Match) {
    val s = SportsState
    PhonePage(m.id, header = {
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = phoneEdge, top = 10.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PhoneBack { s.opened = false }
            Text(m.league, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            HeadButton(if (s.hideScores) Icons.Filled.Visibility else Icons.Filled.VisibilityOff, if (s.hideScores) "Show scores" else "Hide scores") { s.hide(!s.hideScores) }
        }
    }) { Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = phoneEdge).padding(top = 4.dp, bottom = 24.dp + LocalBottomInset.current)) { MatchDetails(m, null) {} } }
}

/** A match: its colours, crests and score; Watch, highlights or a reminder; then what happened, its numbers, and where it's on. */
@Composable
private fun MatchDetails(m: Sports.Match, first: androidx.compose.ui.focus.FocusRequester?, onLeft: () -> Unit) {
    val s = SportsState
    val context = LocalContext.current
    var part by remember(m.id) { mutableStateOf(0) }
    // Running past matches with the remote asks for none of them; a live one is asked again as its score moves.
    LaunchedEffect(m.id, m.status, m.sides.map { it.score }) { if (!sportsOffline) { delay(350); s.pages[m.id] = Sports.page(m) } }
    val page = s.pages[m.id]
    val shape = RoundedCornerShape(24.dp)
    val big = isWide
    val left = if (isTv) Modifier.onPreviewKeyEvent { e -> (e.type == KeyEventType.KeyDown && e.key == Key.DirectionLeft).also { if (it) onLeft() } } else Modifier
    Box(Modifier.fillMaxWidth().heightIn(min = if (big) 190.dp else 220.dp).teamColors(m, shape).padding(18.dp)) {
        if (big) Text(m.league, style = MaterialTheme.typography.bodyMedium, color = Color.White, maxLines = 1, modifier = Modifier.align(Alignment.TopStart).fillMaxWidth(0.6f), overflow = TextOverflow.Ellipsis)
        if (m.live) Box(Modifier.align(Alignment.TopEnd)) { LiveTag() }
        if (m.sides.size == 2) Row(Modifier.align(Alignment.Center).fillMaxWidth().padding(top = 26.dp), verticalAlignment = Alignment.CenterVertically) {
            @Composable fun side(i: Int) = Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Crest(m.sides[i], if (big) 88.dp else 72.dp)
                Text(m.sides[i].name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
            }
            side(0)
            val under = if (m.upcoming) untilText(m.start) ?: startText(m.start) else m.minute?.let { "$it'" } ?: m.status.takeUnless { it.equals("live", true) }
            ScorePill(m, if (big) 36.sp else 30.sp, under, Modifier.widthIn(max = 190.dp))
            side(1)
        } else Column(Modifier.padding(top = 30.dp)) {
            Text(m.title, style = MaterialTheme.typography.titleLarge, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!s.hideScores) m.sides.take(5).forEachIndexed { i, x -> Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${i + 1}", color = Color.White.copy(alpha = 0.8f), modifier = Modifier.width(24.dp)); Crest(x, 26.dp)
                Text(x.name, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f).padding(start = 10.dp)); Text(x.score.orEmpty(), color = Color.White)
            } }
        }
    }
    // What to do with it. One line that scrolls, so nothing wraps on a small phone.
    val main = if (first != null) Modifier.focusRequester(first) else Modifier
    LazyRow(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        item(key = "main") {
            val kids = ProfileUi.current.kids
            when {
                m.finished && m.sides.size == 2 && !kids -> PillButton("Watch highlights", Icons.Filled.PlayArrow, main.then(left)) { s.clip = m }
                m.upcoming && !isTv -> { val on = m.id in SportsAlerts.set; PillButton(if (on) "Reminder is on" else "Remind me", if (on) Icons.Filled.NotificationsActive else Icons.Filled.NotificationsNone, main.then(left), primary = !on) { remind(context, m) } }
                else -> PillButton(if (m.live) "Watch live" else "Where to watch", Icons.Filled.PlayArrow, main.then(left)) { part = 2 }
            }
        }
        if (m.sides.size == 2) items(m.sides, key = { "f|" + it.name }) { side -> val on = SportsFavourites.isTeam(side.name)
            Chip(if (on) "Following ${side.short.ifBlank { side.name }}" else "Follow ${side.short.ifBlank { side.name }}", on, icon = if (on) Icons.Filled.Star else Icons.Filled.StarBorder) { SportsFavourites.toggleTeam(side) } }
        if (!isTv) item(key = "share") { RoundButton(Icons.Filled.Share, "Share", size = 46.dp) { share(context, m) } }
        m.link?.let { link -> item(key = "center") { RoundButton(Icons.Filled.OpenInBrowser, "Match center", size = 46.dp) { s.reading = "${m.league}: ${m.names()}" to link } } }
    }
    val parts = listOf("Summary", "Stats", "Where to watch")
    Box(left.padding(top = 14.dp)) { Edge { PhoneTabs(parts, part) { part = it } } }
    Column(Modifier.fillMaxWidth().padding(top = 14.dp)) { when (part) {
        0 -> MatchSummary(m, page)
        1 -> MatchStats(m, page)
        else -> WhereToWatch(m, page?.channels ?: listOfNotNull(m.broadcast), left)
    } }
}

/** [PhoneTabs] brings the phone's side margins; inside a page that has them already they're taken back. */
@Composable
private fun Edge(content: @Composable () -> Unit) {
    val e = if (isWide) 0.dp else phoneEdge
    androidx.compose.ui.layout.Layout(content) { ms, c ->
        val x = e.roundToPx(); val p = ms.first().measure(c.copy(minWidth = 0, maxWidth = c.maxWidth + 2 * x))
        layout(c.maxWidth, p.height) { p.place(-x, 0) }
    }
}

@Composable
private fun MatchSummary(m: Sports.Match, page: Sports.Page?) {
    val hide = SportsState.hideScores && !m.upcoming
    if (hide) Text("Scores are hidden, so what happened is too.", style = MaterialTheme.typography.bodyMedium, color = Palette.muted)
    else {
        if (m.group == "Football" && !m.upcoming && page != null) Timeline(if (m.finished) 90 else m.minute ?: 0, page.events, Modifier.padding(bottom = 10.dp))
        m.sides.filter { it.sets.isNotEmpty() }.takeIf { it.size == 2 }?.forEach { side -> Row(Modifier.padding(vertical = 5.dp)) {
            Text(side.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            side.sets.takeLast(8).forEach { Text(it, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.width(34.dp)) }
        } }
        page?.moments?.asReversed()?.forEach { x -> Row(Modifier.padding(vertical = 8.dp)) {
            Text(x.time, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = Palette.accentText, modifier = Modifier.width(if (m.sportPath == "soccer") 64.dp else 92.dp))
            Column(Modifier.weight(1f)) {
                Text(x.text, style = MaterialTheme.typography.bodyMedium, color = Palette.text)
                m.sides.getOrNull(x.side)?.let { Text(it.name, style = MaterialTheme.typography.bodySmall, color = Palette.muted) }
            }
        } }
    }
    // Sports without moments to tell (basketball) show their main numbers here.
    if (!hide && page != null && page.moments.isEmpty() && page.stats.isNotEmpty()) StatRows(page.stats.take(5))
    val facts = buildList {
        add((if (m.upcoming) "Starts " else "Started ") + startText(m.start)); m.location?.let { add(it) }
        if (m.sides.size == 2 && m.title.isNotBlank() && m.title != m.league) add(m.title)
        (page?.channels ?: listOfNotNull(m.broadcast)).takeIf { it.isNotEmpty() }?.let { add("On " + it.take(6).joinToString(", ")) }
        if (!hide) addAll(m.notes.filterNot { it.startsWith("On ") })
    }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp).background(if (isWide) Palette.pane(0.5f) else Palette.surface, RoundedCornerShape(18.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        facts.distinct().forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = Palette.muted) }
    }
}

@Composable
private fun MatchStats(m: Sports.Match, page: Sports.Page?) = when {
    page == null && !sportsOffline -> Spinner(Modifier.fillMaxWidth().height(120.dp))
    SportsState.hideScores && !m.upcoming -> Text("Scores are hidden, so the numbers are too.", style = MaterialTheme.typography.bodyMedium, color = Palette.muted)
    page?.stats.isNullOrEmpty() -> Text(if (m.upcoming) "The numbers come once the match is on." else "No numbers for this match.", style = MaterialTheme.typography.bodyMedium, color = Palette.muted)
    else -> StatRows(page!!.stats)
}

@Composable
private fun StatRows(stats: List<Sports.Stat>) = Column(Modifier.padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) { stats.forEach { st ->
        Column {
            Row {
                Text(st.first, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.width(74.dp))
                Text(st.name, style = MaterialTheme.typography.bodyMedium, color = Palette.muted, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                Text(st.second, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, modifier = Modifier.width(74.dp))
            }
            st.share?.let { f -> PhoneProgress(f, Modifier.padding(top = 6.dp)) }
        }
} }

/** Live TV channels showing [m] (by the channels ESPN names) and the live sports extensions' streams of it: tap one to watch. */
@Composable
private fun WhereToWatch(m: Sports.Match, broadcasts: List<String>, left: Modifier) {
    // The app's own scope (on the main thread), not this page's: leaving the page cancelled the channel while it loaded.
    val scope = App.scope + kotlinx.coroutines.Dispatchers.Main
    val found by androidx.compose.runtime.produceState<io.github.sherazi5110.cloudstream.SportsWatch.Found?>(null, m.id, broadcasts) {
        value = runCatching { io.github.sherazi5110.cloudstream.SportsWatch.find(m, broadcasts) }.getOrDefault(io.github.sherazi5110.cloudstream.SportsWatch.Found(emptyList(), emptyList()))
    }
    if (broadcasts.isNotEmpty()) Text("Showing on: " + broadcasts.joinToString(", "), style = MaterialTheme.typography.bodyMedium, color = Palette.muted, modifier = Modifier.padding(bottom = 8.dp))
    val f = found
    if (f == null) Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Spinner(Modifier.size(22.dp)); Spacer(Modifier.width(12.dp)); Text("Looking in Live TV and your live sports extensions…", color = Palette.muted)
    } else {
        f.channels.forEach { c -> WatchRow(c.name, listOfNotNull("Live TV", c.group, c.country).joinToString(" · "), left) { LivePlayback.play(scope, c, f.channels) } }
        f.streams.forEach { x -> WatchRow(x.item.name, x.api.name, left) { Nav.open(Screen.Details(x.api.name, x.item.url, x.item.name, x.item.posterUrl)) } }
        if (f.channels.isEmpty() && f.streams.isEmpty()) Text("No channel or stream found for this match. Live sports extensions (like Cricify or SKTech) list matches " +
            "shortly before they start; their own settings choose which sources they show.", color = Palette.muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 8.dp))
    }
    if (Tab.LIVE in visibleTabs(listOf(Tab.LIVE))) PillButton("Search Live TV", Icons.Filled.Search, Modifier.padding(top = 10.dp).then(left), primary = false, compact = true) {
        LiveTvSearch.pending = broadcasts.firstOrNull() ?: m.sides.firstOrNull()?.name ?: m.league; Nav.select(Tab.LIVE)
    }
}

/** The bell. Android 13 and newer ask whether the app may notify. */
private fun remind(context: android.content.Context, m: Sports.Match) {
    mayNotify(context)
    App.toast(if (SportsAlerts.toggle(m)) "We'll tell you when it starts" else "Reminder is off")
}

private fun mayNotify(context: android.content.Context) {
    if (android.os.Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
        context.findActivity()?.let { androidx.core.app.ActivityCompat.requestPermissions(it, arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 7) }
}

private fun share(context: android.content.Context, m: Sports.Match) {
    val score = if (m.upcoming || SportsState.hideScores) startText(m.start) else m.sides.take(2).joinToString(" – ") { it.score.orEmpty() }
    val text = listOfNotNull("${m.names()} · ${m.league} · $score", m.link).joinToString("\n")
    runCatching { context.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, text), null).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

// ---------------------------------------------------------------- my teams

@Composable
private fun TeamsPage() {
    val s = SportsState
    val context = LocalContext.current
    val teams = SportsFavourites.teams
    val edge = if (isWide) 2.dp else phoneEdge
    val known = s.known
    val sides = remember(known) { known.filter { it.sides.size == 2 }.flatMap { m -> m.sides.map { it to m } } }
    // A team's match worth telling: on now, else the next, else the last.
    fun matchOf(name: String) = sides.filter { it.first.name == name }.map { it.second }.minByOrNull { if (it.live) 0L else if (it.upcoming) 1L + it.start else Long.MAX_VALUE - it.start }
    // To add: the teams of the leagues you follow first, then those playing now.
    val more = remember(sides, teams, SportsFavourites.leagues) { sides.filter { it.first.name !in teams && it.first.name.isNotBlank() }.sortedBy { (_, m) -> if (m.leagueKey in SportsFavourites.leagues) 0 else if (m.live) 1 else 2 }.distinctBy { it.first.name }.take(18) }
    androidx.compose.foundation.lazy.grid.LazyVerticalGrid(androidx.compose.foundation.lazy.grid.GridCells.Adaptive(if (isWide) 250.dp else 150.dp), Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = edge, end = edge, top = if (isWide) 4.dp else 12.dp, bottom = 24.dp + LocalBottomInset.current), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val full: androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope.() -> androidx.compose.foundation.lazy.grid.GridItemSpan = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }
        if (!isTv) item(key = "tell", span = full) {
            Column(Modifier.background(if (isWide) Palette.pane(0.5f) else Palette.surface, RoundedCornerShape(20.dp)).padding(horizontal = 14.dp, vertical = 4.dp)) {
                SwitchRow("Tell me when their matches start", "A notification for every team you follow.", SportsAlerts.forTeams) { on -> if (on) mayNotify(context); SportsAlerts.forTeams(on, known, teams) }
            }
        }
        if (teams.isEmpty()) item(key = "none", span = full) { Text("Follow your teams to see their matches here first.", style = MaterialTheme.typography.bodyMedium, color = Palette.muted, modifier = Modifier.padding(vertical = 8.dp)) }
        items(teams.sorted(), key = { "t|$it" }) { name ->
            val m = matchOf(name)
            TeamCard(SportsFavourites.side(name, m), m, { if (m != null) s.open(m) else App.toast("No match of theirs in these days") }) { SportsFavourites.toggleTeam(SportsFavourites.side(name, m)) }
        }
        if (more.isNotEmpty()) item(key = "add", span = full) { Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Add teams", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f)); PillButton("Search", Icons.Filled.Search, primary = false, compact = true) { s.searching = true }
        } }
        items(more, key = { "a|" + it.first.name }, span = { if (maxLineSpan <= 2) androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) else androidx.compose.foundation.lazy.grid.GridItemSpan(1) }) { (side, m) ->
            val shape = RoundedCornerShape(50)
            Row(Modifier.fillMaxWidth().card(shape, focusScale = 1.02f) { SportsFavourites.toggleTeam(side) }.background(if (isWide) Palette.pane(0.6f) else Palette.surface, shape).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Crest(side, 40.dp)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(side.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(m.league, style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(Icons.Filled.Add, "Follow", Palette.text, Modifier.padding(end = 10.dp).size(22.dp))
            }
        }
    }
}

/** A team you follow, in its colour: its match now, next or last. */
@Composable
private fun TeamCard(side: Sports.Side, m: Sports.Match?, onOpen: () -> Unit, onUnfollow: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    val colour = matchColors(Sports.Match("", m?.group ?: "", "", "", "", "", 0, null, null, listOf(side), emptyList())).first
    val about = when {
        m == null -> "No match in these days"; m.live -> "Playing now"; m.upcoming -> "Next: " + startText(m.start)
        SportsState.hideScores -> "Last: score hidden"; else -> "Last: " + m.sides.joinToString(" – ") { it.score.orEmpty() } + ", " + m.league
    }
    Box(Modifier.fillMaxWidth().height(180.dp).card(shape, focusScale = 1.02f, onLongClick = onUnfollow, onClick = onOpen).clip(shape).background(if (isWide) Palette.pane(0.7f) else Palette.surface)) {
        Box(Modifier.fillMaxWidth().height(82.dp).background(colour))
        Box(Modifier.padding(start = 16.dp, top = 48.dp)) { Crest(side, 62.dp) }
        Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
            Text(side.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(about, style = MaterialTheme.typography.bodySmall, color = if (m?.live == true) LiveText else Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.align(Alignment.TopEnd).padding(8.dp).size(40.dp).card(CircleShape, onClick = onUnfollow).background(Color.Black.copy(alpha = 0.55f), CircleShape), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Star, "Stop following ${side.name}", Color(0xFFFFC857), Modifier.size(21.dp)) }
    }
}

// ---------------------------------------------------------------- tables

@Composable
private fun TablesPage() {
    val s = SportsState
    val favs = SportsFavourites.leagues
    val edge = if (isWide) 2.dp else phoneEdge
    // Yours first, then those with matches today, then the others the app knows.
    val leagues = remember(s.matches, favs) {
        (s.matches.filter { Sports.hasTable(it.group) && it.sportPath != null && it.leagueId != null }.map { Triple(it.leagueKey, it.league, it.sportPath!!) } + Sports.knownLeagues.filter { Sports.hasTable(it.group) && it.sport != null }.map { Triple(it.id, it.name, it.sport!!) })
            .distinctBy { it.first }.sortedBy { if (it.first in favs) 0 else if (Sports.knownLeagues.any { k -> k.id == it.first }) 1 else 2 }
    }
    val pick = s.table ?: leagues.firstOrNull()
    LaunchedEffect(pick?.first) { pick?.let { (id, _, sport) -> if (s.tables[id]?.isSuccess != true && !sportsOffline) s.tables[id] = runCatching { Sports.tables(sport, id) } } }
    val got = pick?.let { s.tables[it.first] }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = if (isWide) 0.dp else 12.dp, bottom = 24.dp + LocalBottomInset.current)) {
        item(key = "pick") { LazyRow(contentPadding = PaddingValues(horizontal = edge), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(leagues, key = { it.first }) { l -> Chip(l.second, l.first == pick?.first, compact = true, icon = if (l.first in favs) Icons.Filled.Star else null) { s.table = l } }
        } }
        when {
            got == null -> item(key = "spin") { Spinner(Modifier.fillMaxWidth().height(200.dp)) }
            got.getOrNull().isNullOrEmpty() -> item(key = "none") { Text(if (got.isFailure) "Couldn't load the table. Check the internet connection." else "${pick.second} has no table right now.", color = Palette.muted, modifier = Modifier.padding(horizontal = edge + 4.dp, vertical = 20.dp)) }
            else -> got.getOrThrow().forEachIndexed { n, t -> item(key = "table|$n") { TableCard(t, got.getOrThrow().size > 1, Modifier.padding(horizontal = edge).padding(top = 14.dp)) } }
        }
    }
}

@Composable
private fun TableCard(t: Sports.Table, named: Boolean, modifier: Modifier) {
    val narrow = !isWide
    // A phone keeps the columns that decide the order.
    val shown = t.columns.indices.filter { i -> !narrow || t.columns.size <= 5 || t.columns[i] !in setOf("GD", "NRR") }
    val w = if (narrow) 32.dp else 64.dp
    fun wide(i: Int) = if (t.columns[i] in setOf("Record", "NRR", "%", "GB") && narrow) 50.dp else w
    val favs = SportsFavourites.teams
    Column(modifier.fillMaxWidth()) {
        if (named && t.name.isNotBlank()) Text(t.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
        CappedText { Column(Modifier.fillMaxWidth().background(if (narrow) Palette.surface else Palette.pane(0.6f), RoundedCornerShape(20.dp)).padding(vertical = 6.dp)) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                Text("Team", style = MaterialTheme.typography.labelMedium, color = Palette.muted, modifier = Modifier.weight(1f).padding(start = 28.dp))
                shown.forEach { Text(t.columns[it], style = MaterialTheme.typography.labelMedium, color = Palette.muted, textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.width(wide(it))) }
            }
            t.rows.forEach { r -> val mine = r.side.name in favs
                Row(Modifier.fillMaxWidth().card(RoundedCornerShape(14.dp), focusScale = 1f) { SportsFavourites.toggleTeam(r.side); App.toast(if (mine) "Stopped following ${r.side.name}" else "Following ${r.side.name}") }.background(if (mine) Palette.accent.copy(alpha = 0.2f) else Color.Transparent, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${r.rank}", style = MaterialTheme.typography.labelLarge, color = Palette.muted, maxLines = 1, modifier = Modifier.width(28.dp))
                    Crest(r.side, 26.dp)
                    Text((if (mine) "★ " else "") + if (narrow) r.brief else r.side.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 10.dp))
                    shown.forEach { i -> Text(r.values[i], style = MaterialTheme.typography.bodyMedium, fontWeight = if (i == t.columns.lastIndex) FontWeight.Bold else FontWeight.Normal, color = Palette.text, textAlign = TextAlign.End, maxLines = 1, softWrap = false, modifier = Modifier.width(wide(i))) }
                }
            }
        } }
    }
}

// ---------------------------------------------------------------- highlights

@Composable
private fun ClipsPage() {
    val s = SportsState
    val edge = if (isWide) 4.dp else phoneEdge
    val favT = SportsFavourites.teams; val favL = SportsFavourites.leagues
    LaunchedEffect(Unit) { s.loadDay(today().minusDays(1)) }
    val done = remember(s.matches, s.days.size, s.filter, favT, favL) { s.known.filter { it.finished && it.sides.size == 2 && it.start > System.currentTimeMillis() - 14 * 86400_000L && (s.filter == "All" || it.group == s.filter) }
        .sortedWith(compareBy<Sports.Match>({ m -> m.sides.none { it.name in favT } || m.day < today().minusDays(4) }, { it.leagueKey !in favL || it.day < today().minusDays(2) }).thenByDescending { it.start }).take(90) }
    androidx.compose.foundation.lazy.grid.LazyVerticalGrid(androidx.compose.foundation.lazy.grid.GridCells.Adaptive(if (isWide) 260.dp else 300.dp), Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = edge, end = edge, top = if (isWide) 2.dp else 10.dp, bottom = 24.dp + LocalBottomInset.current), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        if (done.isEmpty()) item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) { if (s.loading || s.dayLoading != null) Spinner(Modifier.fillMaxWidth().height(200.dp)) else Text("No finished matches yet.", color = Palette.muted, modifier = Modifier.padding(vertical = 20.dp)) }
        items(done, key = { it.id }) { m ->
            val shape = RoundedCornerShape(22.dp)
            Column {
                Box(Modifier.fillMaxWidth().height(if (isWide) 150.dp else 176.dp).card(shape, focusScale = 1.03f) { s.clip = m }.teamColors(m, shape), contentAlignment = Alignment.Center) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) { Crest(m.sides[0], 62.dp); PlayDot(46.dp); Crest(m.sides[1], 62.dp) }
                }
                Text(m.names(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
                Text(listOfNotNull(m.league, m.sides.joinToString(" – ") { it.score.orEmpty() }.takeIf { !s.hideScores && it.length < 24 }, startText(m.start).takeIf { m.day != today() }).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun PlayDot(size: androidx.compose.ui.unit.Dp) = Box(Modifier.size(size).background(Color.Black.copy(alpha = 0.66f), CircleShape), contentAlignment = Alignment.Center) { Icon(Icons.Filled.PlayArrow, null, Color.White, Modifier.size(size * 0.55f)) }

/** A finished match's highlights: the best video large, the others to pick when it's the wrong one. */
@Composable
private fun ClipPage(m: Sports.Match) {
    val s = SportsState
    val context = LocalContext.current
    val H = io.github.sherazi5110.cloudstream.SportsHighlights
    var again by remember { mutableStateOf(0) }
    var official by remember { mutableStateOf(H.officialOnly) }; var long by remember { mutableStateOf(H.longFirst) }
    val found by androidx.compose.runtime.produceState<Result<List<io.github.sherazi5110.cloudstream.SportsHighlights.Clip>>?>(clipsForTests?.let { Result.success(it) }, m.id, again) { if (clipsForTests == null) { value = null; value = runCatching { H.find(m) } } }
    val list = remember(found, official, long) { found?.getOrNull()?.let { H.chosen(it) }.orEmpty() }
    fun play(c: io.github.sherazi5110.cloudstream.SportsHighlights.Clip) = Nav.open(Screen.YtWatch(c.item))
    val edge = if (isWide) 2.dp else phoneEdge
    val firstFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(found) { if (isTv) { delay(60); runCatching { firstFocus.requestFocus() } } }
    val top: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().then(if (isWide) Modifier.padding(top = 8.dp, bottom = 10.dp) else Modifier.topSafe().padding(start = 8.dp, end = phoneEdge, top = 10.dp, bottom = 8.dp)), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (isWide) { if (!isTv) RoundButton(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Back", size = 46.dp) { s.clip = null } } else PhoneBack { s.clip = null }
            Text("Highlights", style = MaterialTheme.typography.titleLarge, maxLines = 1, modifier = Modifier.weight(1f))
        }
    }
    val best = list.firstOrNull()
    val shape = RoundedCornerShape(24.dp)
    val hero: @Composable () -> Unit = {
        Column {
            Box(Modifier.fillMaxWidth().heightIn(min = 200.dp).then(if (isWide) Modifier.height(260.dp) else Modifier.height(206.dp)).then(if (best != null) Modifier.focusRequester(firstFocus).card(shape, focusScale = 1.01f) { play(best) } else Modifier).teamColors(m, shape), contentAlignment = Alignment.Center) {
                if (best != null && !s.hideScores) NetImage(best.item.thumbnail, Modifier.fillMaxSize(), placeholder = false)
                if (best == null || s.hideScores || best.item.thumbnail == null) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) { m.sides.getOrNull(0)?.let { Crest(it, 72.dp) }; Spacer(Modifier.width(70.dp)); m.sides.getOrNull(1)?.let { Crest(it, 72.dp) } }
                if (best != null) PlayDot(68.dp) else if (found == null) Spinner()
            }
            Text(m.names(), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 12.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(if (best == null) m.league else clipAbout(best), style = MaterialTheme.typography.bodyMedium, color = Palette.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
    val wide = isWide
    LazyColumnPage(top, edge) {
        if (wide) item(key = "both") { Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) { Box(Modifier.weight(1.25f)) { hero() }; Column(Modifier.weight(1f)) { ClipList(m, found, list, ::play, firstFocus) { again++ } } } }
        else { item(key = "hero") { hero() }; item(key = "list") { Column(Modifier.padding(top = 18.dp)) { ClipList(m, found, list, ::play, firstFocus) { again++ } } } }
        item(key = "choose") {
            Column(Modifier.padding(top = 18.dp).background(if (isWide) Palette.pane(0.5f) else Palette.surface, RoundedCornerShape(20.dp)).padding(horizontal = 14.dp, vertical = 8.dp)) {
                SwitchRow("Official videos only", "From the league, the teams and TV channels; no fan uploads.", official) { official = it; H.officialOnly = it }
                SwitchRow("Longer highlights first", "When there is more than one video.", long) { long = it; H.longFirst = it }
            }
        }
    }
}

@Composable
private fun LazyColumnPage(top: @Composable () -> Unit, edge: androidx.compose.ui.unit.Dp, content: LazyListScope.() -> Unit) = Column(Modifier.fillMaxSize()) {
    top(); LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = edge, end = edge, top = 4.dp, bottom = 24.dp + LocalBottomInset.current), content = content)
}

private fun clipAbout(c: io.github.sherazi5110.cloudstream.SportsHighlights.Clip) = listOfNotNull("YouTube", c.item.subtitle.ifBlank { null }).joinToString(" · ")

@Composable
private fun ClipList(m: Sports.Match, found: Result<List<io.github.sherazi5110.cloudstream.SportsHighlights.Clip>>?, list: List<io.github.sherazi5110.cloudstream.SportsHighlights.Clip>,
    play: (io.github.sherazi5110.cloudstream.SportsHighlights.Clip) -> Unit, first: androidx.compose.ui.focus.FocusRequester, again: () -> Unit) {
    val context = LocalContext.current
    when {
        found == null -> Text("Looking on YouTube…", color = Palette.muted)
        list.isEmpty() -> {
            Text(if (found.isFailure) "Couldn't reach YouTube" else if (found.getOrNull().isNullOrEmpty()) "Not out yet" else "No official video yet", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(if (found.isFailure) "Check the internet connection, then try again." else if (found.getOrNull().isNullOrEmpty()) "Highlights often come a few hours after the match. The app looks again each time you open this page." else "Turn off \"Official videos only\" to see what else there is.",
                style = MaterialTheme.typography.bodyMedium, color = Palette.muted, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
            PillButton("Look again", Icons.Filled.Refresh, Modifier.focusRequester(first), compact = true) { io.github.sherazi5110.cloudstream.SportsHighlights.forget(m); again() }
        }
        else -> {
            Text(if (list.size > 1) "More from this match" else "Found on YouTube", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
            list.take(10).forEachIndexed { i, c ->
                val shape = RoundedCornerShape(16.dp)
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).card(shape, focusScale = 1.01f) { play(c) }.background(if (i == 0) Palette.accent.copy(alpha = 0.26f) else if (isWide) Palette.pane(0.6f) else Palette.surface, shape).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        // A title can give the score away.
                        Text(if (SportsState.hideScores) "Highlights ${i + 1}" else c.item.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(listOfNotNull("Official".takeIf { c.official }, c.item.subtitle.ifBlank { null }).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (c.item.durationMs > 0) Text((c.item.durationMs / 1000).let { "%d:%02d".format(it / 60, it % 60) }, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 10.dp))
                }
            }
        }
    }
}

// ---------------------------------------------------------------- news

private fun LazyListScope.newsItems(edge: androidx.compose.ui.unit.Dp) {
    val s = SportsState
    item(key = "newsTitle") { SectionTitle(if (s.filter == "All") "Sports news" else "${I18n.tr(s.filter)} news", Modifier.padding(start = edge, end = edge, top = 22.dp, bottom = 8.dp)) }
    if (s.newsLoading && s.news.isEmpty()) item(key = "newsSpin") { Spinner(Modifier.fillMaxWidth().height(120.dp)) }
    items(s.news, key = { "n|" + it.link }) { n -> NewsRow(n, Modifier.padding(horizontal = edge, vertical = 4.dp)) }
    if (!s.newsLoading && s.news.isEmpty()) item(key = "newsNone") { Text("No news right now.", color = Palette.muted, modifier = Modifier.padding(horizontal = edge)) }
}

@Composable
private fun NewsPage() { val end = 24.dp + LocalBottomInset.current; LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = end)) { newsItems(2.dp) } }

/** What the search finds, in place of the page. */
@Composable
private fun SearchPage() {
    val end = 24.dp + LocalBottomInset.current; val edge = if (isWide) 2.dp else phoneEdge
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = end)) { searchResults(SportsState.query.trim(), SportsState.known, edge) }
}

/** A team's crest in a white circle (its short name when there's no crest). */
@Composable
private fun Crest(side: Sports.Side, size: androidx.compose.ui.unit.Dp) {
    Box(Modifier.size(size).background(Color.White, CircleShape).padding(size * 0.14f), contentAlignment = Alignment.Center) {
        // The short name under the crest: it shows when there's no crest or it doesn't load.
        // A small crest has room for one letter, in its own size whatever the text size.
        val small = size < 30.dp
        val points = size.value * (if (small) 0.5f else 0.26f) / androidx.compose.ui.platform.LocalDensity.current.fontScale
        // Gone once the crest is there: crests are see-through.
        var loaded by remember(side.logo) { mutableStateOf(false) }
        if (!loaded) Text(side.short.ifBlank { side.name }.take(if (small) 1 else 3).uppercase(), fontWeight = FontWeight.Black, color = Color(0xFF1A1A1A), fontSize = points.sp, lineHeight = points.sp, maxLines = 1, softWrap = false)
        if (side.logo != null) NetImage(side.logo, Modifier.fillMaxSize(), contentScale = ContentScale.Fit, placeholder = false, onShown = { loaded = true })
    }
}

/** The match so far: a bar to the minute played, a ⚽ where each goal went in (a red mark for a red card). */
@Composable
private fun Timeline(minute: Int, events: List<Sports.Event>, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxWidth().height(22.dp)) {
        val w = maxWidth
        fun x(min: Int) = w * (min.coerceIn(0, 90) / 90f)
        Box(Modifier.align(Alignment.CenterStart).fillMaxWidth().height(4.dp).background(Color.White.copy(alpha = 0.3f), RoundedCornerShape(2.dp)))
        Box(Modifier.align(Alignment.CenterStart).width(x(minute)).height(4.dp).background(Color.White, RoundedCornerShape(2.dp)))
        events.forEach { e ->
            Text(if (e.goal) "⚽" else "🟥", fontSize = 13.sp, modifier = Modifier.align(Alignment.CenterStart).offset(x = (x(e.minute) - 8.dp).coerceAtLeast(0.dp)))
        }
        if (minute in 1..89) Box(Modifier.align(Alignment.CenterStart).offset(x = (x(minute) - 7.dp).coerceAtLeast(0.dp)).size(14.dp)
            .background(Color.White, CircleShape).border(3.dp, Color.White.copy(alpha = 0.5f), CircleShape))
    }
}

@Composable
private fun NewsRow(n: Sports.News, modifier: Modifier) {
    Row(
        modifier.fillMaxWidth().card(RoundedCornerShape(12.dp), focusScale = 1.02f) { SportsState.reading = n.title to n.link }
            .background(Palette.card, RoundedCornerShape(12.dp)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).background(Palette.surfaceHigh, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
            Text(n.source?.take(1)?.uppercase() ?: "N", fontWeight = FontWeight.Black, color = Palette.accentText)
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(n.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(n.source, agoText(n.time)).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Palette.muted,
                modifier = Modifier.padding(top = 4.dp))
        }
    }
}

/** A news story (or a match center) in a pop-up, with a button to open it in the browser. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun ReaderDialog(title: String, url: String, onClose: () -> Unit) {
    val context = LocalContext.current
    var web by remember { mutableStateOf<WebView?>(null) }
    var loading by remember { mutableStateOf(true) }
    Dialog(onDismissRequest = { if (web?.canGoBack() == true) web?.goBack() else onClose() },
        properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().padding(if (isWide) 28.dp else 8.dp).dialogGlass(RoundedCornerShape(18.dp)).clip(RoundedCornerShape(18.dp))) {
            Row(Modifier.fillMaxWidth().background(Palette.surfaceHigh).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Stadium, null, tint = Palette.accent)
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = 10.dp))
                PillButton("Browser", Icons.Filled.OpenInBrowser, primary = false, compact = true) {
                    com.lagradost.cloudstream3.CloudStreamApp.openBrowser(web?.url ?: url, context.findActivity())
                }
                Spacer(Modifier.width(8.dp))
                PillButton("Close", null, compact = true) { onClose() }
            }
            Box(Modifier.fillMaxSize()) {
                AndroidView(factory = { ctx ->
                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(-1, -1)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.loadWithOverviewMode = true
                        settings.useWideViewPort = true
                        setBackgroundColor(android.graphics.Color.WHITE)
                        webViewClient = object : SafeWebViewClient(onGone = { web = null; App.toast("The page stopped (the device ran low on memory)"); onClose() }) {
                            override fun onPageFinished(view: WebView?, u: String?) { loading = false }
                            // Links to apps (intent:, market:) aren't web pages: stay on the story.
                            override fun shouldOverrideUrlLoading(view: WebView, request: android.webkit.WebResourceRequest) =
                                request.url.scheme !in setOf("http", "https")
                        }
                        loadUrl(url)
                        web = this
                    }
                }, onRelease = { it.stopLoading(); it.destroy() }, modifier = Modifier.fillMaxSize())
                if (loading) Spinner(Modifier.align(Alignment.Center))
            }
        }
    }
}

@Composable
private fun Icon(icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String?, tint: Color, modifier: Modifier = Modifier) =
    androidx.compose.material3.Icon(icon, desc, tint = tint, modifier = modifier)

private fun startText(t: Long): String {
    if (t <= 0) return ""
    val zone = java.time.ZoneId.systemDefault()
    val d = java.time.Instant.ofEpochMilli(t).atZone(zone)
    val today = java.time.LocalDate.now(zone)
    val time = java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(t))
    return when (d.toLocalDate()) {
        today -> time
        today.plusDays(1) -> "Tomorrow $time"
        today.minusDays(1) -> "Yesterday $time"
        else -> d.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", I18n.locale)) + " $time"
    }
}

private fun agoText(t: Long): String? {
    if (t <= 0) return null
    val min = (System.currentTimeMillis() - t) / 60_000
    return when {
        min < 1 -> "just now"
        min < 60 -> "$min min ago"
        min < 24 * 60 -> "${min / 60} h ago"
        else -> "${min / (24 * 60)} d ago"
    }
}

@Composable
private fun WatchRow(title: String, subtitle: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(modifier.fillMaxWidth().padding(vertical = 3.dp).card(RoundedCornerShape(14.dp), focusScale = 1.01f) { onClick() }
        .background(Palette.surfaceHigh, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.PlayArrow, null, tint = Palette.accent, modifier = Modifier.size(20.dp))
        Column(Modifier.padding(start = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 1)
        }
    }
}

/** A league's name: from today's matches, else the tab's list of leagues. */
private fun leagueName(key: String, matches: List<Sports.Match>): String =
    matches.firstOrNull { it.leagueKey == key }?.league ?: Sports.knownLeagues.firstOrNull { it.id == key }?.name ?: key

/** ☆ / ★: follow or stop following. */
@Composable
private fun FollowStar(on: Boolean, label: String, onClick: () -> Unit) {
    androidx.compose.material3.Icon(if (on) Icons.Filled.Star else Icons.Filled.StarBorder, label, tint = if (on) Palette.accentText else Palette.muted,
        modifier = Modifier.size(40.dp).card(CircleShape, onClick = onClick).padding(8.dp))
}

/** What the search finds: leagues (to follow or open), teams (to follow) and their matches. */
private fun LazyListScope.searchResults(q: String, matches: List<Sports.Match>, edge: androidx.compose.ui.unit.Dp) {
    val leagues = (matches.map { Sports.League(it.leagueKey, it.league, it.group) } + Sports.knownLeagues).distinctBy { it.id }
        .filter { it.name.contains(q, true) || it.group.contains(q, true) }.sortedBy { !it.name.startsWith(q, true) }.take(20)
    val teams = matches.flatMap { m -> m.sides.map { it to m } }.filter { (side, _) -> side.name.contains(q, true) || side.short.equals(q, true) }
        .distinctBy { it.first.name }.take(20)
    val found = matches.filter { m -> m.league.contains(q, true) || m.sides.any { it.name.contains(q, true) || it.short.equals(q, true) } }
        .sortedWith(compareBy<Sports.Match>({ if (it.live) 0 else if (it.upcoming) 1 else 2 }, { it.start }))
    if (leagues.isEmpty() && teams.isEmpty()) {
        item(key = "nothing") { Text("No league or team called \"$q\" today.", color = Palette.muted, modifier = Modifier.padding(horizontal = edge, vertical = 16.dp)) }
        return
    }
    if (leagues.isNotEmpty()) {
        item(key = "sl") { SectionTitle("Leagues", Modifier.padding(start = edge, end = edge, top = 12.dp)) }
        items(leagues, key = { "sl|" + it.id }) { l ->
            ResultRow(l.name, l.group + (matches.count { it.leagueKey == l.id }.takeIf { it > 0 }?.let { " · $it matches" } ?: ""),
                SportsFavourites.isLeague(l.id), Modifier.padding(horizontal = edge), onStar = { SportsFavourites.toggleLeague(l.id, l.name) }) {
                pickLeague(l)
            }
        }
    }
    if (teams.isNotEmpty()) {
        item(key = "st") { SectionTitle("Teams", Modifier.padding(start = edge, end = edge, top = 16.dp)) }
        items(teams, key = { "st|" + it.first.name }) { (side, m) ->
            ResultRow(side.name, m.league, SportsFavourites.isTeam(side.name), Modifier.padding(horizontal = edge), crest = side,
                onStar = { SportsFavourites.toggleTeam(side) }) { SportsState.open(m) }
        }
    }
    if (found.isNotEmpty()) {
        item(key = "sm") { SectionTitle("Matches", Modifier.padding(start = edge, end = edge, top = 16.dp)) }
        found.groupBy { it.league }.entries.take(20).forEach { (league, list) ->
            item(key = "sm|$league") { Text(league, style = MaterialTheme.typography.labelLarge, color = Palette.muted, modifier = Modifier.padding(start = edge, end = edge, top = 8.dp)) }
            items(list, key = { "smm|" + it.id }) { m -> MatchRow(m, Modifier.padding(horizontal = edge)) { SportsState.open(m) } }
        }
    }
}

@Composable
private fun ResultRow(title: String, subtitle: String, starred: Boolean, modifier: Modifier, crest: Sports.Side? = null, onStar: () -> Unit, onClick: () -> Unit) {
    ActionRow(onClick = onClick, modifier = modifier.fillMaxWidth().padding(vertical = 3.dp), shape = RoundedCornerShape(16.dp),
        background = Palette.pane(0.55f), padding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        actions = { FollowStar(starred, if (starred) "Stop following" else "Follow", onStar) }) {
        if (crest != null) { Crest(crest, 34.dp); Spacer(Modifier.width(12.dp)) }
        else Box(Modifier.size(34.dp).background(Palette.accent.copy(alpha = 0.18f), CircleShape), contentAlignment = Alignment.Center) {
            androidx.compose.material3.Icon(Icons.Filled.Stadium, null, tint = Palette.accent, modifier = Modifier.size(18.dp))
        }.also { Spacer(Modifier.width(12.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = Palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Every league, by sport, to follow (★) or open. */
@Composable
private fun LeaguesDialog(matches: List<Sports.Match>, onClose: () -> Unit) {
    val all = (Sports.knownLeagues + matches.map { Sports.League(it.leagueKey, it.league, it.group) }).distinctBy { it.id }
    SimpleDialog("All leagues", onClose, confirm = "Done", onConfirm = onClose) {
        Text("★ a league to follow it: its matches come first, and it gets a chip to show only its matches.", style = MaterialTheme.typography.bodySmall,
            color = Palette.muted, modifier = Modifier.padding(bottom = 8.dp))
        Sports.groups.forEach { g ->
            val list = all.filter { it.group == g }.sortedBy { it.name }
            if (list.isEmpty()) return@forEach
            Text(g, style = MaterialTheme.typography.titleSmall, color = Palette.accentText, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
            list.forEach { l ->
                ResultRow(l.name, matches.count { it.leagueKey == l.id }.let { if (it > 0) "$it matches today" else "No matches today" },
                    SportsFavourites.isLeague(l.id), Modifier, onStar = { SportsFavourites.toggleLeague(l.id, l.name) }) {
                    pickLeague(l); onClose()
                }
            }
        }
    }
}

/** A league from the search or the list: its matches today, or its table when it has none. */
private fun pickLeague(l: Sports.League) {
    val s = SportsState
    s.query = ""; s.searching = false; s.filter = "All"; s.league = l.id to l.name; s.picked = null; s.opened = false; s.page = SportsPage.MATCHES
    if (s.matches.none { it.leagueKey == l.id } && Sports.hasTable(l.group) && l.sport != null) { s.league = null; s.table = Triple(l.id, l.name, l.sport); s.page = SportsPage.TABLES }
}

/** Screenshot and remote tests: these matches without the internet. */
internal fun sportsForTests(matches: List<Sports.Match>, query: String = "", page: SportsPage = SportsPage.MATCHES, open: Sports.Match? = null, details: Sports.Page? = null, clip: Sports.Match? = null, table: List<Sports.Table>? = null) {
    val s = SportsState
    sportsOffline = true
    s.matches = matches; s.loadedAt = Long.MAX_VALUE / 2; s.newsFor = "All"; s.newsAt = Long.MAX_VALUE / 2
    s.query = query; s.searching = query.isNotEmpty(); s.page = page; s.picked = open; s.opened = open != null; s.clip = clip
    s.day = today(); s.filter = "All"; s.league = null; s.table = null; s.hide(false)
    if (open != null && details != null) s.pages[open.id] = details
    if (table != null) { s.table = Triple("eng.1", "Premier League", "soccer"); s.tables["eng.1"] = Result.success(table) }
}
internal var clipsForTests: List<io.github.sherazi5110.cloudstream.SportsHighlights.Clip>? = null
internal val sportsPickedForTests get() = SportsState.picked
