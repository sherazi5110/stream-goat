package io.github.sherazi5110.cloudstream.ui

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

/** What the Sports tab shows; kept while the app runs, so coming back to the tab is instant. */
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
    fun toggleTeam(name: String) {
        teams = if (name in teams) teams - name else teams + name
        runCatching { prefs.edit().putStringSet("teams", teams).apply() }
        App.toast(if (name in teams) "Following $name" else "Stopped following $name")
    }
    /** Screenshot tests: followed leagues and teams without saving them. */
    internal fun setForTests(l: Set<String>, t: Set<String>) { leagues = l; teams = t }
}

/** The key a league is followed by: ESPN's id when known, else its name. */
private val Sports.Match.leagueKey get() = leagueId ?: league

private object SportsState {
    var matches by mutableStateOf<List<Sports.Match>>(emptyList())
    var loadedAt = 0L
    var loading by mutableStateOf(false)
    var failed by mutableStateOf(false)
    var filter by mutableStateOf("All")
    /** One league picked (from your leagues or a search): only its matches show. */
    var league by mutableStateOf<Pair<String, String>?>(null)   // key to name
    /** What's typed in the search box: leagues, teams and their matches. */
    var query by mutableStateOf("")
    var browsing by mutableStateOf(false)
    val news = mutableStateListOf<Sports.News>()
    var newsFor: String? = null
    var newsAt = 0L
    var newsLoading by mutableStateOf(false)
    /** The match or story open in a pop-up. */
    var openMatch by mutableStateOf<Sports.Match?>(null)
    /** The match whose channels are being picked (Watch live on its card). */
    var watching by mutableStateOf<Sports.Match?>(null)
    var reading by mutableStateOf<Pair<String, String>?>(null)   // title to address

    suspend fun refresh() {
        loading = true
        val got = runCatching { Sports.matches() }
        got.onSuccess { if (it.isNotEmpty() || matches.isEmpty()) matches = it; loadedAt = System.currentTimeMillis(); failed = false }
            .onFailure { failed = matches.isEmpty() }
        loading = false
    }

    suspend fun loadNews(force: Boolean = false) {
        val f = filter
        if (!force && newsFor == f && System.currentTimeMillis() - newsAt < 15 * 60_000L && news.isNotEmpty()) return
        newsLoading = true
        val got = runCatching { Sports.news(f.takeIf { it != "All" }) }.getOrDefault(emptyList())
        if (filter == f) { news.clear(); news.addAll(got); newsFor = f; newsAt = System.currentTimeMillis() }
        newsLoading = false
    }
}


/** Sports: live scores for every sport (banner, live now, coming up, results) and sports news. */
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
    LaunchedEffect(s.filter) { s.loadNews() }

    val favLeagues = SportsFavourites.leagues
    val favTeams = SportsFavourites.teams
    // Remembered: typing in the search box recomposes the screen, and these went through every match each time.
    val all = remember(s.matches, s.filter, s.league) { s.matches.filter { (s.filter == "All" || it.group == s.filter) && (s.league == null || it.leagueKey == s.league!!.first) } }
    val live = remember(all) { all.filter { it.live }.sortedBy { it.start } }
    val upcoming = remember(all) { val now = System.currentTimeMillis(); all.filter { it.upcoming && it.start > now - 3 * 3600_000L }.sortedBy { it.start } }
    val results = remember(all) { all.filter { it.finished }.sortedByDescending { it.start } }
    val phone = !isWide
    val edge = if (isWide) 28.dp else phoneEdge
    // Phones: a card takes the page's width, with the next one peeking in.
    val cardWidth = if (isWide) 420.dp else minOf(420.dp, androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp - edge * 2 - 16.dp)
    val zone = java.time.ZoneId.systemDefault()
    // The schedule's day (the week strip), today at first.
    var day by remember { mutableStateOf(java.time.LocalDate.now(zone)) }
    val dayMatches = remember(all, day) { all.filter { java.time.Instant.ofEpochMilli(it.start).atZone(zone).toLocalDate() == day }.sortedBy { it.start } }

    var searching by remember { mutableStateOf(s.query.isNotEmpty()) }
    if (phone) androidx.activity.compose.BackHandler(searching) { searching = false; s.query = "" }
    val page: @Composable () -> Unit = { LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = if (phone) 6.dp else 0.dp, bottom = 24.dp + LocalBottomInset.current)) {
        if (!phone) item(key = "top") {
            Column(Modifier.fillMaxWidth().topSafe().padding(top = 10.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = edge), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Let's get started", style = MaterialTheme.typography.bodyMedium)
                        Text("CHOOSE THE GAME", fontFamily = InterDisplay, fontWeight = FontWeight.ExtraBold, fontSize = if (isWide) 34.sp else 28.sp,
                            lineHeight = if (isWide) 40.sp else 32.sp, letterSpacing = (-0.5).sp)
                    }
                    if (s.loading) Text("Updating…", style = MaterialTheme.typography.labelMedium, color = Palette.muted)
                    else PillButton("Refresh", Icons.Filled.Refresh, primary = false, compact = true) { scope.launch { s.refresh(); s.loadNews(force = true) } }
                }
                LazyRow(contentPadding = PaddingValues(horizontal = edge, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(listOf("All") + Sports.groups) { g ->
                        val count = if (g == "All") s.matches.count { it.live } else s.matches.count { it.live && it.group == g }
                        SportCard(g, count, g == s.filter) { s.filter = g; s.league = null }
                    }
                }
                // Search leagues and teams; All leagues lists every one, to follow.
                Row(Modifier.fillMaxWidth().padding(horizontal = edge), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    androidx.compose.material3.OutlinedTextField(s.query, { s.query = it }, singleLine = true,
                        placeholder = { Text("Search leagues and teams", maxLines = 1) },
                        leadingIcon = { androidx.compose.material3.Icon(Icons.Filled.Search, null) },
                        trailingIcon = if (s.query.isNotEmpty()) ({ IconAction(Icons.Filled.Close, "Clear") { s.query = "" } }) else null,
                        shape = RoundedCornerShape(50),
                        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(unfocusedContainerColor = Palette.pane(0.6f), focusedContainerColor = Palette.surface,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.12f), focusedBorderColor = Palette.accent),
                        modifier = Modifier.weight(1f).widthIn(max = 640.dp).tvKeyboard().dpadLeaves())
                    if (isWide) PillButton("All leagues", Icons.Filled.Stadium, primary = false, compact = true) { s.browsing = true }
                    else RoundButton(Icons.Filled.Stadium, "All leagues", size = 48.dp) { s.browsing = true }
                }
                // Your leagues (and the one picked): tap to see only its matches.
                val picked = s.league
                val chips = (favLeagues.map { id -> id to leagueName(id, s.matches) } + listOfNotNull(picked)).distinctBy { it.first }
                if (chips.isNotEmpty()) LazyRow(contentPadding = PaddingValues(horizontal = edge, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { Chip("All leagues", picked == null, compact = true) { s.league = null } }
                    items(chips, key = { "lc|" + it.first }) { (id, name) ->
                        Chip((if (id in favLeagues) "★ " else "") + name, picked?.first == id, compact = true) { s.league = if (picked?.first == id) null else id to name }
                    }
                }
            }
        }
        if (s.query.isNotBlank()) {
            searchResults(s.query.trim(), s.matches, edge)
            return@LazyColumn
        }
        // Your teams: their live, next and last matches first.
        val teamMatches = all.filter { m -> m.sides.any { it.name in favTeams } }
            .sortedWith(compareBy<Sports.Match>({ if (it.live) 0 else if (it.upcoming) 1 else 2 }, { if (it.finished) -it.start else it.start }))
        if (teamMatches.isNotEmpty()) item(key = "teams") {
            Column {
                SectionTitle("Your teams", Modifier.padding(horizontal = edge, vertical = 4.dp))
                LazyRow(contentPadding = PaddingValues(horizontal = edge, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(teamMatches.take(20), key = { "t|" + it.id }) { m -> ScoreCard(m, Modifier.width(cardWidth)) { s.openMatch = m } }
                }
            }
        }
        item(key = "live") {
            val featured = live.ifEmpty { upcoming.take(6) }.take(10)
            when {
                featured.isNotEmpty() -> Column {
                    SectionTitle(if (live.isNotEmpty()) "Live now (${live.size})" else "Coming up", Modifier.padding(horizontal = edge, vertical = 4.dp))
                    LazyRow(contentPadding = PaddingValues(horizontal = edge, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(featured, key = { it.id }) { m -> ScoreCard(m, Modifier.width(cardWidth)) { s.openMatch = m } }
                    }
                }
                s.loading && s.matches.isEmpty() -> Spinner(Modifier.fillMaxWidth().height(220.dp))
                s.failed -> EmptyState("Couldn't load scores", "Check the internet connection, then try again.", button = "Try again") { scope.launch { s.refresh() } }
                else -> EmptyState("Nothing on right now", "No ${if (s.filter == "All") "" else s.filter + " "}matches today.")
            }
        }
        item(key = "schedule") {
            Column(Modifier.padding(horizontal = edge, vertical = 14.dp)) {
                WeekStrip(day) { day = it }
                if (dayMatches.isEmpty()) Text("No matches on this day.", color = Palette.muted, modifier = Modifier.padding(top = 14.dp))
            }
        }
        // The day's matches, a list per league: the leagues you follow first.
        dayMatches.groupBy { it.league }.entries.sortedBy { (_, list) -> if (list.first().leagueKey in favLeagues || list.any { m -> m.sides.any { it.name in favTeams } }) 0 else 1 }
            .take(60).forEach { (league, list) ->
                item(key = "league|$league") { LeagueList(league, list, Modifier.padding(horizontal = edge, vertical = 6.dp)) }
            }
        if (results.isNotEmpty() && dayMatches.none { it.finished }) item(key = "res") {
            Column(Modifier.padding(top = 18.dp)) {
                SectionTitle("Results (${results.size})", Modifier.padding(horizontal = edge))
                LazyRow(contentPadding = PaddingValues(horizontal = edge, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(results.take(40), key = { "r|" + it.id }) { m -> ScoreCard(m, Modifier.width(cardWidth)) { s.openMatch = m } }
                }
            }
        }
        item(key = "newsTitle") {
            SectionTitle(if (s.filter == "All") "Sports news" else "${s.filter} news", Modifier.padding(start = edge, end = edge, top = 22.dp, bottom = 8.dp))
        }
        if (s.newsLoading && s.news.isEmpty()) item(key = "newsSpin") { Spinner(Modifier.fillMaxWidth().height(120.dp)) }
        items(s.news, key = { "n|" + it.link }) { n -> NewsRow(n, Modifier.padding(horizontal = edge, vertical = 4.dp)) }
        if (!s.newsLoading && s.news.isEmpty()) item(key = "newsNone") {
            Text("No news right now.", color = Palette.muted, modifier = Modifier.padding(horizontal = edge))
        }
    } }
    if (phone) PhonePage(searching, header = { PhoneSportsHead(searching, { searching = it }, scope) }) { page() } else page()
    s.watching?.let { m -> WatchDialog(m, listOfNotNull(m.broadcast), onClose = { s.watching = null }, onDone = { s.watching = null }) }

    s.openMatch?.let { m -> MatchDialog(m) { s.openMatch = null } }
    if (s.browsing) LeaguesDialog(s.matches) { s.browsing = false }
    s.reading?.let { (title, url) -> ReaderDialog(title, url) { s.reading = null } }
}

// ---------------------------------------------------------------- the game

/** Each sport's gradient (football the orange-red of the reference). */
private fun sportColors(group: String): List<Color> = when (group) {
    "Football" -> listOf(Color(0xFFFF7A1A), Color(0xFFE3261B))
    "Cricket" -> listOf(Color(0xFF22C55E), Color(0xFF0F766E))
    "Basketball" -> listOf(Color(0xFFF59E0B), Color(0xFFB45309))
    "American football" -> listOf(Color(0xFF8B5CF6), Color(0xFF4C1D95))
    "Tennis" -> listOf(Color(0xFFA3E635), Color(0xFF15803D))
    "Ice hockey" -> listOf(Color(0xFF38BDF8), Color(0xFF1D4ED8))
    "MMA" -> listOf(Color(0xFFEF4444), Color(0xFF7F1D1D))
    "F1" -> listOf(Color(0xFFDC2626), Color(0xFF111111))
    "Baseball" -> listOf(Color(0xFF3B82F6), Color(0xFF1E3A8A))
    "Golf" -> listOf(Color(0xFF10B981), Color(0xFF065F46))
    else -> listOf(Palette.accent, Palette.accent2)
}

private val sportEmoji = mapOf("All" to "🏟️", "Football" to "⚽", "Cricket" to "🏏", "Basketball" to "🏀", "American football" to "🏈", "Tennis" to "🎾",
    "Ice hockey" to "🏒", "MMA" to "🥊", "Baseball" to "⚾", "F1" to "🏎️", "Golf" to "⛳")

/** The phone's Sports: title, TV · Sports, the sports and your leagues as chips. */
@Composable
private fun PhoneSportsHead(searching: Boolean, onSearching: (Boolean) -> Unit, scope: kotlinx.coroutines.CoroutineScope) {
    val s = SportsState
    var more by remember { mutableStateOf(false) }
    if (searching) PhoneSearchRow(s.query, { s.query = it }, "Search leagues and teams", { onSearching(false); s.query = "" })
    else PhoneTitle(BarSpot.LIVE.title) {
        HeadButton(PhoneIcons.Search, "Search leagues and teams") { onSearching(true) }
        Box {
            HeadButton(PhoneIcons.More, "More") { more = true }
            androidx.compose.material3.DropdownMenu(more, { more = false }) {
                androidx.compose.material3.DropdownMenuItem(text = { Text("All leagues") }, onClick = { more = false; s.browsing = true })
                androidx.compose.material3.DropdownMenuItem(text = { Text(if (s.loading) "Updating…" else "Refresh scores and news") }, enabled = !s.loading,
                    onClick = { more = false; scope.launch { s.refresh(); s.loadNews(force = true) } })
            }
        }
    }
    PairSegments(BarSpot.LIVE)
    val live = remember(s.matches) { s.matches.filter { it.live }.groupingBy { it.group }.eachCount() }
    PhoneChips(Modifier.padding(top = 12.dp, bottom = 4.dp)) {
        (listOf("All") + Sports.groups).forEach { g ->
            val n = if (g == "All") 0 else live[g] ?: 0
            Chip(if (n > 0) "${I18n.tr(g)} · $n" else g, g == s.filter, compact = true) { s.filter = g; s.league = null }
        }
    }
    // Your leagues (and the one picked): tap to see only its matches.
    val picked = s.league
    val favs = SportsFavourites.leagues
    val chips = (favs.map { id -> id to leagueName(id, s.matches) } + listOfNotNull(picked)).distinctBy { it.first }
    if (chips.isNotEmpty()) PhoneChips(Modifier.padding(vertical = 4.dp)) {
        Chip("All leagues", picked == null, compact = true) { s.league = null }
        chips.forEach { (id, name) -> Chip(name, picked?.first == id, compact = true, icon = if (id in favs) Icons.Filled.Star else null) { s.league = if (picked?.first == id) null else id to name } }
    }
}

/** A match on a phone: the league and when, the crests and score, and Watch live while it's on. */
@Composable
private fun PhoneScoreCard(m: Sports.Match, modifier: Modifier, events: List<Sports.Event>, onClick: (() -> Unit)?) {
    val shape = RoundedCornerShape(24.dp)
    // The sport's colour, deep enough for white text.
    val bg = androidx.compose.ui.graphics.lerp(sportColors(m.group).last(), Color(0xFF0A0E18), 0.42f)
    Column(modifier.then(if (onClick != null) Modifier.card(shape, focusScale = 1f, onClick = onClick) else Modifier).background(bg, shape).padding(18.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(m.league, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.82f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
            val badge = if (m.live) "● Live" else if (m.upcoming) startText(m.start) else m.status
            if (badge.isNotBlank()) Text(badge, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1,
                modifier = Modifier.background(if (m.live) Color(0xFFD92D3A) else Color.White.copy(alpha = 0.16f), RoundedCornerShape(8.dp)).padding(horizontal = 9.dp, vertical = 5.dp))
        }
        if (m.sides.size == 2) Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.Top) {
            @Composable
            fun side(i: Int) = Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Crest(m.sides[i], 60.dp)
                Text(m.sides[i].name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
            }
            side(0)
            Column(Modifier.weight(1.35f).heightIn(min = 60.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                BigScore(m, Modifier)
                val under = if (!m.live) null else m.minute?.let { "$it'" } ?: m.status.takeUnless { it.isBlank() || it.equals("live", true) }
                under?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.82f), maxLines = 2, textAlign = TextAlign.Center) }
            }
            side(1)
        } else Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            if (m.sides.isEmpty()) Text(m.title, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            m.sides.take(3).forEachIndexed { i, side ->
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}", color = Color.White.copy(alpha = 0.7f), modifier = Modifier.width(22.dp))
                    Crest(side, 26.dp)
                    Text(side.name, fontWeight = FontWeight.SemiBold, color = Color.White, modifier = Modifier.padding(start = 8.dp).weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    side.score?.let { Text(it, color = Color.White) }
                }
            }
        }
        if ((m.live || m.finished) && m.group == "Football") Timeline(if (m.finished) 90 else m.minute ?: 0, events, Modifier.padding(top = 14.dp))
        if (m.live && onClick != null) PillButton("Watch live", Icons.Filled.PlayArrow, Modifier.fillMaxWidth().padding(top = 14.dp)) { SportsState.watching = m }
    }
}

/** "Choose the game": a big gradient card per sport, with how many are live. */
@Composable
private fun SportCard(group: String, live: Int, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Box(Modifier.size(if (isWide) 190.dp else 150.dp, if (isWide) 112.dp else 92.dp).card(shape, focusScale = 1.06f, onClick = onClick)
        .clip(shape).background(Brush.linearGradient(sportColors(group)), shape).grain()
        .then(if (selected) Modifier.border(3.dp, Color.White, shape) else Modifier)) {
        Text(sportEmoji[group] ?: "🏟️", fontSize = if (isWide) 44.sp else 36.sp, modifier = Modifier.align(Alignment.TopEnd).padding(10.dp))
        if (live > 0) LivePill("$live live", Modifier.align(Alignment.TopStart).padding(10.dp), small = true)
        Text(I18n.tr(group).uppercase(), fontFamily = InterDisplay, fontWeight = FontWeight.ExtraBold, fontSize = if (isWide) 20.sp else 17.sp, color = Color.White,
            lineHeight = 20.sp, maxLines = 2, modifier = Modifier.align(Alignment.BottomStart).padding(12.dp))
    }
}

/** "((•)) Live 67'" */
@Composable
private fun LivePill(text: String, modifier: Modifier = Modifier, small: Boolean = false) {
    Row(modifier.background(Color.White.copy(alpha = 0.22f), RoundedCornerShape(50)).border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(50))
        .padding(horizontal = if (small) 8.dp else 14.dp, vertical = if (small) 3.dp else 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("((•))", fontSize = if (small) 9.sp else 12.sp, fontWeight = FontWeight.Black, color = Color.White)
        Text(text, fontSize = if (small) 11.sp else 14.sp, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.padding(start = 6.dp))
    }
}

/** A team's crest in a white circle (its short name when there's no crest). */
@Composable
private fun Crest(side: Sports.Side, size: androidx.compose.ui.unit.Dp) {
    Box(Modifier.size(size).background(Color.White, CircleShape).padding(size * 0.14f), contentAlignment = Alignment.Center) {
        // The short name under the crest: it shows when there's no crest or it doesn't load.
        // A small crest has room for one letter, in its own size whatever the text size.
        val small = size < 30.dp
        val points = size.value * (if (small) 0.5f else 0.26f) / androidx.compose.ui.platform.LocalDensity.current.fontScale
        Text(side.short.ifBlank { side.name }.take(if (small) 1 else 3).uppercase(), fontWeight = FontWeight.Black, color = Color(0xFF1A1A1A), fontSize = points.sp, lineHeight = points.sp, maxLines = 1, softWrap = false)
        if (side.logo != null) NetImage(side.logo, Modifier.fillMaxSize(), contentScale = ContentScale.Fit, placeholder = false)
    }
}

/**
 * A match as the reference draws it: the sport's gradient, the live pill on top, crests in white circles with the
 * names under them and a huge "1:2" between; a timeline while it's live (football).
 */
@Composable
private fun ScoreCard(m: Sports.Match, modifier: Modifier, events: List<Sports.Event> = emptyList(), onClick: (() -> Unit)? = null) {
    if (!isWide) return PhoneScoreCard(m, modifier, events, onClick)
    val shape = RoundedCornerShape(28.dp)
    Column(modifier.then(if (onClick != null) Modifier.card(shape, focusScale = 1.03f, onClick = onClick) else Modifier)
        .clip(shape).background(Brush.linearGradient(sportColors(m.group)), shape).grain().padding(horizontal = 18.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        when {
            // Cricket's status is just "Live": it was shown twice ("Live Live").
            m.live -> LivePill((m.minute?.let { "$it'" } ?: m.status.takeUnless { it.isBlank() || it.equals("live", true) })?.let { "Live $it" } ?: "Live")
            m.upcoming -> LivePill(startText(m.start))
            else -> Text(m.status, fontWeight = FontWeight.Bold, color = Color.White)
        }
        Text(m.league, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.85f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp))
        if (m.sides.size == 2) {
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Crest(m.sides[0], 58.dp)
                    Text(m.sides[0].name, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                }
                BigScore(m, Modifier.weight(1.2f))
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Crest(m.sides[1], 58.dp)
                    Text(m.sides[1].name, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                }
            }
        } else Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            m.sides.take(3).forEachIndexed { i, side ->
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}", color = Color.White.copy(alpha = 0.7f), modifier = Modifier.width(22.dp))
                    Crest(side, 26.dp)
                    Text(side.name, fontWeight = FontWeight.SemiBold, color = Color.White, modifier = Modifier.padding(start = 8.dp).weight(1f), maxLines = 1)
                    side.score?.let { Text(it, color = Color.White) }
                }
            }
        }
        if ((m.live || m.finished) && m.group == "Football") Timeline(if (m.finished) 90 else m.minute ?: 0, events, Modifier.padding(top = 14.dp))
    }
}

@Composable
private fun BigScore(m: Sports.Match, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        if (m.upcoming) Text("VS", fontFamily = InterDisplay, fontWeight = FontWeight.ExtraBold, fontSize = 34.sp, color = Color.White)
        else {
            val a = m.sides[0].score.orEmpty(); val b = m.sides[1].score.orEmpty()
            // Cricket and tennis scores are long ("265 & 75/1 (22 ov)", "6-3 3-6 1-1"): one line each.
            if (a.length > 4 || b.length > 4) {
                Text(a, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.Center)
                Text(b, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 2.dp))
            } else {
                // Longer scores ("10:2", basketball's "112:104") wrapped onto two lines at full size: smaller, on one line.
                val score = if (isWide) "$a:$b" else "$a–$b"
                val scale = when { score.length <= 3 -> 1f; score.length <= 5 -> 0.75f; else -> 0.5f }
                Text(score, fontFamily = InterDisplay, fontWeight = FontWeight.ExtraBold, fontSize = ((if (isWide) 64f else 40f) * (if (isWide) scale else scale.coerceAtLeast(0.68f) + if (score.length in 4..5) 0.15f else 0f)).sp,
                    letterSpacing = (if (isWide) -3f * scale else -1f).sp, color = Color.White, maxLines = 1, softWrap = false)
            }
        }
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

/** The match schedule's week: ‹ Month Year ›, then the days with today (or the chosen day) circled. */
@Composable
private fun WeekStrip(day: java.time.LocalDate, onPick: (java.time.LocalDate) -> Unit) {
    if (!isWide) return PhoneWeek(day, onPick)
    val start = day.minusDays((day.dayOfWeek.value % 7).toLong())   // the week from Sunday
    val shape = RoundedCornerShape(26.dp)
    Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Palette.surface, androidx.compose.ui.graphics.lerp(Palette.surface, Palette.accent, 0.12f))), shape)
        .border(1.dp, Palette.outline.copy(alpha = 0.6f), shape).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RoundButton(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Last week", size = 40.dp) { onPick(day.minusWeeks(1)) }
            Text(day.format(java.time.format.DateTimeFormatter.ofPattern("LLLL yyyy", I18n.locale)), style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            RoundButton(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next week", size = 40.dp) { onPick(day.plusWeeks(1)) }
        }
        Text("MATCH SCHEDULE", fontFamily = InterDisplay, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        Row(Modifier.fillMaxWidth().padding(top = 10.dp)) {
            (0 until 7).forEach { i ->
                val d = start.plusDays(i.toLong())
                val on = d == day
                Column(Modifier.weight(1f).card(RoundedCornerShape(50), focusScale = 1.08f) { onPick(d) }
                    .then(if (on) Modifier.background(Color.White, RoundedCornerShape(50)) else Modifier).padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(d.dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW_STANDALONE, I18n.locale),
                        style = MaterialTheme.typography.labelMedium, color = if (on) Color(0xFF1A1A1A) else Palette.muted)
                    Text("${d.dayOfMonth}", style = MaterialTheme.typography.titleMedium, color = if (on) Color(0xFF1A1A1A) else Palette.text)
                }
            }
        }
    }
}

/** The phone's schedule: the month, ‹ › for other weeks, and the days with the chosen one on white. */
@Composable
private fun PhoneWeek(day: java.time.LocalDate, onPick: (java.time.LocalDate) -> Unit) {
    val start = day.minusDays((day.dayOfWeek.value - 1).toLong())
    Column(Modifier.fillMaxWidth()) {
        PhoneHeading("Schedule") {
            IconAction(PhoneIcons.Back, "Last week", tint = Palette.muted) { onPick(day.minusWeeks(1)) }
            Text(day.format(java.time.format.DateTimeFormatter.ofPattern(if (smallPhone) "LLL yyyy" else "LLLL yyyy", I18n.locale)), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
            IconAction(PhoneIcons.Next, "Next week", tint = Palette.muted) { onPick(day.plusWeeks(1)) }
        }
        CappedText { Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            (0 until 7).forEach { i ->
                val d = start.plusDays(i.toLong())
                val on = d == day
                val shape = RoundedCornerShape(16.dp)
                Column(Modifier.weight(1f).card(shape, focusScale = 1f) { onPick(d) }.background(if (on) Palette.chosen else Color.Transparent, shape).padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(d.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT_STANDALONE, I18n.locale), style = MaterialTheme.typography.bodySmall, maxLines = 1, softWrap = false,
                        color = if (on) Palette.onChosen else Palette.muted)
                    Text("${d.dayOfMonth}", style = MaterialTheme.typography.titleLarge, color = if (on) Palette.onChosen else Palette.text, maxLines = 1, softWrap = false)
                }
            }
        } }
    }
}

/** A league's matches on a phone: the time (or the score), the teams; the star follows the league. */
@Composable
private fun PhoneLeague(league: String, list: List<Sports.Match>, modifier: Modifier) {
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(league, style = MaterialTheme.typography.labelLarge, color = Palette.muted, modifier = Modifier.weight(1f))
            val key = list.first().leagueKey
            FollowStar(SportsFavourites.isLeague(key), "Follow $league") { SportsFavourites.toggleLeague(key, league) }
        }
        val favs = SportsFavourites.teams
        list.forEach { m ->
            Row(Modifier.fillMaxWidth().card(RoundedCornerShape(14.dp), focusScale = 1f) { SportsState.openMatch = m }.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.widthIn(min = 62.dp).padding(end = 12.dp)) {
                    Text(java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT, I18n.locale).format(java.util.Date(m.start)), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                    if (m.live) Text(m.minute?.let { "Live $it'" } ?: "Live", style = MaterialTheme.typography.labelMedium, color = Color(0xFFFF6B78), maxLines = 1)
                    else if (m.finished) Text(if (m.sides.size == 2) "Ended" else m.status, style = MaterialTheme.typography.labelMedium, color = Palette.muted, maxLines = 1)
                }
                if (m.sides.size == 2) Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    m.sides.forEach { side ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Crest(side, 22.dp)
                            Text((if (side.name in favs) "★ " else "") + side.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
                            if (!m.upcoming) Text(side.score.orEmpty(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                } else Text(m.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            }
        }
    }
}

/** A league's matches on the chosen day: crest vs crest, then the time (or the score). */
@Composable
private fun LeagueList(league: String, list: List<Sports.Match>, modifier: Modifier) {
    if (!isWide) return PhoneLeague(league, list, modifier)
    val shape = RoundedCornerShape(22.dp)
    Column(modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(androidx.compose.ui.graphics.lerp(Palette.surface, sportColors(list.first().group)[1], 0.22f), Palette.surface)), shape)
        .padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 2.dp)) {
            Text(league, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            val key = list.first().leagueKey
            FollowStar(SportsFavourites.isLeague(key), "Follow $league") { SportsFavourites.toggleLeague(key, league) }
        }
        list.forEach { m ->
            Row(Modifier.fillMaxWidth().card(RoundedCornerShape(14.dp), focusScale = 1.02f) { SportsState.openMatch = m }.padding(vertical = 8.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (m.sides.size >= 2) {
                    Crest(m.sides[0], 34.dp)
                    Text("vs", style = MaterialTheme.typography.labelSmall, color = Palette.muted, modifier = Modifier.padding(horizontal = 8.dp))
                    Crest(m.sides[1], 34.dp)
                    val favs = SportsFavourites.teams
                    // A phone: a name a line (on one line only the first team could be read).
                    if (!isWide) Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        m.sides.take(2).forEach { Text((if (it.name in favs) "★ " else "") + it.name, style = MaterialTheme.typography.bodyMedium, color = Palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    } else Text(m.sides.take(2).joinToString("  ·  ") { (if (it.name in favs) "★ " else "") + it.name }, style = MaterialTheme.typography.bodyMedium, color = Palette.text, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 12.dp))
                } else Text(m.title, style = MaterialTheme.typography.bodyMedium, color = Palette.text, maxLines = 1, modifier = Modifier.weight(1f))
                val right = when {
                    // A phone: the red minute alone, so the names keep their room.
                    m.live -> m.minute?.let { if (isWide) "LIVE $it'" else "$it'" } ?: "LIVE"
                    m.finished && m.sides.size == 2 -> "${m.sides[0].score.orEmpty()} : ${m.sides[1].score.orEmpty()}"
                    m.finished -> m.status
                    else -> java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(m.start))
                }
                Text(right, fontWeight = FontWeight.Bold, color = if (m.live) Palette.live else Palette.text, maxLines = 1, modifier = Modifier.padding(start = 10.dp))
            }
        }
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

// ---------------------------------------------------------------- pop-ups

/** The match: its big score card with the goals on the timeline, the goals, and Watch on Live TV. */
@Composable
private fun MatchDialog(m: Sports.Match, onClose: () -> Unit) {
    val events by androidx.compose.runtime.produceState<List<Sports.Event>>(emptyList(), m.eventId) { value = Sports.events(m) }
    val channels by androidx.compose.runtime.produceState<List<String>>(listOfNotNull(m.broadcast), m.eventId) { value = Sports.channels(m) }
    var watching by remember { mutableStateOf(false) }
    if (watching) { WatchDialog(m, channels, onClose = { watching = false }, onDone = onClose); return }
    SimpleDialog(m.league, onClose, confirm = if (m.link != null) "Match center" else null, onConfirm = {
        onClose(); m.link?.let { SportsState.reading = "${m.league}: ${m.title}" to it }
    }, extra = {
        PillButton("Watch", Icons.Filled.LiveTv, primary = false, compact = true) { watching = true }
    }) {
        Text(m.title, style = MaterialTheme.typography.bodyMedium, color = Palette.muted)
        Row(Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            m.sides.filter { it.name.isNotBlank() }.take(2).forEach { side ->
                val on = SportsFavourites.isTeam(side.name)
                Chip(if (on) "★ Following ${side.short.ifBlank { side.name }}" else "☆ Follow ${side.name}", on, compact = true) { SportsFavourites.toggleTeam(side.name) }
            }
            if (m.leagueKey.isNotBlank()) {
                val on = SportsFavourites.isLeague(m.leagueKey)
                Chip(if (on) "★ ${m.league}" else "☆ Follow ${m.league}", on, compact = true) { SportsFavourites.toggleLeague(m.leagueKey, m.league) }
            }
        }
        Spacer(Modifier.height(12.dp))
        ScoreCard(m, Modifier.fillMaxWidth(), events)
        events.forEach { e ->
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${e.minute}'", fontWeight = FontWeight.Bold, modifier = Modifier.width(44.dp))
                Text(if (e.goal) "⚽" else "🟥")
                Text(e.text, style = MaterialTheme.typography.bodyMedium, color = Palette.text, modifier = Modifier.padding(start = 8.dp))
            }
        }
        m.sides.filter { it.sets.isNotEmpty() }.forEach { side ->
            Text("${side.name}: ${side.sets.joinToString("  ")}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp))
        }
        Text(if (m.upcoming) "Starts " + startText(m.start) else "Started " + startText(m.start), style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 10.dp))
        m.location?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Palette.muted, modifier = Modifier.padding(top = 4.dp)) }
        if (channels.isNotEmpty()) Text("On " + channels.joinToString(", "), style = MaterialTheme.typography.bodySmall, color = Palette.muted, modifier = Modifier.padding(top = 4.dp))
        m.notes.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = Palette.muted, modifier = Modifier.padding(top = 4.dp)) }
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
private fun Icon(icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String?, tint: Color) =
    androidx.compose.material3.Icon(icon, desc, tint = tint)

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

/** The cards with [matches] (screenshot tests): sport cards, a live score card, the week and a league list. */
@Composable
internal fun SportsShowcase(matches: List<Sports.Match>, events: List<Sports.Event>) {
    Column(Modifier.background(Palette.background).padding(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SportCard("Football", 3, true) {}
            SportCard("Cricket", 1, false) {}
        }
        ScoreCard(matches.first(), Modifier.fillMaxWidth(), events)
        WeekStrip(java.time.LocalDate.of(2026, 3, 13)) {}
        LeagueList(matches.first().league, matches, Modifier)
    }
}

/**
 * Where to watch [m]: the Live TV channels showing it (by the channels ESPN names) and the live sports extensions'
 * streams of it (by the teams' names). Tap one to watch.
 */
@Composable
private fun WatchDialog(m: Sports.Match, broadcasts: List<String>, onClose: () -> Unit, onDone: () -> Unit) {
    // The app's own scope (on the main thread), not this pop-up's: picking a channel closes the pop-up, which cancelled
    // the channel while it loaded ("was cancelled").
    val scope = io.github.sherazi5110.cloudstream.App.scope + kotlinx.coroutines.Dispatchers.Main
    val found by androidx.compose.runtime.produceState<io.github.sherazi5110.cloudstream.SportsWatch.Found?>(null, m.id) {
        value = runCatching { io.github.sherazi5110.cloudstream.SportsWatch.find(m, broadcasts) }
            .getOrDefault(io.github.sherazi5110.cloudstream.SportsWatch.Found(emptyList(), emptyList()))
    }
    SimpleDialog("Watch ${m.sides.joinToString(" vs ") { it.name }.ifBlank { m.title }}", onClose, extra = {
        PillButton("Search Live TV", androidx.compose.material.icons.Icons.Filled.Search, primary = false, compact = true) {
            onDone(); LiveTvSearch.pending = broadcasts.firstOrNull() ?: m.sides.firstOrNull()?.name ?: m.league; Nav.select(Tab.LIVE)
        }
    }) {
        if (broadcasts.isNotEmpty()) Text("Showing on: " + broadcasts.joinToString(", "), style = MaterialTheme.typography.bodyMedium, color = Palette.muted)
        val f = found
        if (f == null) {
            Row(Modifier.padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Spinner(Modifier.size(22.dp)); Spacer(Modifier.width(12.dp))
                Text("Looking in Live TV and your live sports extensions…", color = Palette.muted)
            }
            return@SimpleDialog
        }
        if (f.channels.isEmpty() && f.streams.isEmpty()) {
            Text("No channel or stream found for this match. Live sports extensions (like Cricify or SKTech) list matches " +
                "shortly before they start; their own settings choose which sources they show.",
                color = Palette.muted, modifier = Modifier.padding(vertical = 12.dp))
            return@SimpleDialog
        }
        androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 380.dp).padding(top = 8.dp)) {
            if (f.channels.isNotEmpty()) item { Text("LIVE TV", style = MaterialTheme.typography.labelMedium, color = Palette.muted, modifier = Modifier.padding(vertical = 6.dp)) }
            items(f.channels.size) { i ->
                val c = f.channels[i]
                WatchRow(c.name, listOfNotNull(c.group, c.country).joinToString(" · ")) { onDone(); LivePlayback.play(scope, c, f.channels) }
            }
            if (f.streams.isNotEmpty()) item { Text("EXTENSIONS", style = MaterialTheme.typography.labelMedium, color = Palette.muted, modifier = Modifier.padding(top = 10.dp, bottom = 6.dp)) }
            items(f.streams.size) { i ->
                val s = f.streams[i]
                WatchRow(s.item.name, s.api.name) { onDone(); Nav.open(Screen.Details(s.api.name, s.item.url, s.item.name, s.item.posterUrl)) }
            }
        }
    }
}

@Composable
private fun WatchRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).card(RoundedCornerShape(10.dp)) { onClick() }
        .background(Palette.surfaceHigh, RoundedCornerShape(10.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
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
                SportsState.league = l.id to l.name; SportsState.filter = "All"; SportsState.query = ""
            }
        }
    }
    if (teams.isNotEmpty()) {
        item(key = "st") { SectionTitle("Teams", Modifier.padding(start = edge, end = edge, top = 16.dp)) }
        items(teams, key = { "st|" + it.first.name }) { (side, m) ->
            ResultRow(side.name, m.league, SportsFavourites.isTeam(side.name), Modifier.padding(horizontal = edge), crest = side,
                onStar = { SportsFavourites.toggleTeam(side.name) }) { SportsState.openMatch = m }
        }
    }
    if (found.isNotEmpty()) {
        item(key = "sm") { SectionTitle("Matches", Modifier.padding(start = edge, end = edge, top = 16.dp)) }
        found.groupBy { it.league }.entries.take(20).forEach { (league, list) ->
            item(key = "sm|$league") { LeagueList(league, list, Modifier.padding(horizontal = edge, vertical = 6.dp)) }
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
                    SportsState.league = l.id to l.name; SportsState.filter = "All"; onClose()
                }
            }
        }
    }
}

/** Screenshot tests: today's matches without loading them. */
internal fun sportsForTests(matches: List<Sports.Match>, query: String = "") {
    SportsState.matches = matches; SportsState.loadedAt = Long.MAX_VALUE / 2
    SportsState.newsFor = "All"; SportsState.newsAt = Long.MAX_VALUE / 2; SportsState.query = query
}
