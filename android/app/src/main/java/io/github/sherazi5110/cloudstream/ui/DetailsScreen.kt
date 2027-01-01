package io.github.sherazi5110.cloudstream.ui

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.filled.Download
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import kotlinx.coroutines.launch
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lagradost.cloudstream3.AnimeLoadResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.TvSeriesLoadResponse
import io.github.sherazi5110.cloudstream.ContentFilter
import io.github.sherazi5110.cloudstream.Engine
import io.github.sherazi5110.cloudstream.Library
import io.github.sherazi5110.cloudstream.Playable
import io.github.sherazi5110.cloudstream.Titles
import io.github.sherazi5110.cloudstream.Bookmark

@Composable
fun DetailsScreen(screen: Screen.Details) {
    val api = remember(screen) { Engine.provider(screen.apiName) }
    var response by remember(screen) { mutableStateOf(api?.let { Titles.cached(it, screen.url) }) }
    var error by remember(screen) { mutableStateOf<String?>(null) }
    var attempt by remember(screen) { mutableIntStateOf(0) }

    LaunchedEffect(screen, attempt) {
        if (response != null) return@LaunchedEffect
        if (api == null) { error = "The extension ${screen.apiName} isn't installed."; return@LaunchedEffect }
        error = null
        runCatching { Titles.load(api, screen.url) }
            .onSuccess { r -> if (r == null) error = "The extension returned nothing for this title." else response = r }
            .onFailure { error = it.message ?: it.toString() }
    }

    val r = response
    // Adult content off: an anime AniList marks as adult stays hidden here too (its name may look ordinary).
    val adultOnAniList by androidx.compose.runtime.produceState(false, r?.url) {
        val rr = r ?: return@produceState
        if (!ContentFilter.nsfwAllowed && io.github.sherazi5110.cloudstream.Metadata.anilist &&
            rr.type in setOf(com.lagradost.cloudstream3.TvType.Anime, com.lagradost.cloudstream3.TvType.AnimeMovie, com.lagradost.cloudstream3.TvType.OVA))
            value = io.github.sherazi5110.cloudstream.Metadata.adultOnAniList(io.github.sherazi5110.cloudstream.Discover.Title(rr.name, rr.url, rr.type, null, null, null, null))
    }
    when {
        api != null && r != null && (!ContentFilter.allows(r) || adultOnAniList) -> Column { BackBar(""); EmptyState("Hidden", "Adult content is turned off.", Modifier.fillMaxWidth()) }
        api != null && r != null -> Details(api, r)
        error != null -> Column {
            BackBar(screen.name)
            EmptyState("Couldn't load this title", error!!, Modifier.fillMaxWidth(), button = "Try again") { attempt++ }
        }
        else -> Box(Modifier.fillMaxSize()) {
            NetImage(screen.posterUrl, Modifier.fillMaxWidth().height(320.dp))
            Box(Modifier.fillMaxWidth().height(320.dp).background(Brush.verticalGradient(0.3f to Color.Transparent, 1f to Palette.background)))
            // TV: no Back button while it loads. The remote's selection sat on it, so OK pressed twice (once to open the
            // title, once more as it loaded) went straight back out. The selection waits on the page instead, and
            // the remote's Back key still leaves.
            if (!isTv) BackBar("")
            else {
                val hold = remember { FocusRequester() }
                Box(Modifier.fillMaxSize().focusRequester(hold).focusable())
                LaunchedEffect(Unit) { runCatching { hold.requestFocus() } }
            }
            Spinner(Modifier.fillMaxSize())
        }
    }
}

/**
 * The title page, like the Linux app's: the artwork blurred behind everything, the poster next to the
 * title (or its logo), ratings, plot, genres and one row of actions; then cast, episodes and similar titles.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun Details(api: MainAPI, r: LoadResponse) {
    // Re-read progress, bookmarks and watched marks whenever the library changes (e.g. after playing).
    var libraryVersion by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) {
        val off = Library.onChange { libraryVersion++ }
        onDispose { off() }
    }
    val wide = isWide
    val edge = if (wide) 40.dp else 16.dp
    val context = LocalContext.current
    val playables = remember(r) { Engine.playables(r) }
    // Two-way WeTrakr: what was watched in other apps shows as watched here.
    LaunchedEffect(r) { runCatching { io.github.sherazi5110.cloudstream.WeTrakrSync.apply(api.name, r, playables) } }
    val isSeries = r is TvSeriesLoadResponse || r is AnimeLoadResponse
    val dubs = remember(playables) { playables.map { it.dub }.distinct() }
    // Kept when you come back from the player (it went back to the first, and the episode list moved).
    var savedDub by androidx.compose.runtime.saveable.rememberSaveable(r.url) { mutableStateOf(dubs.firstOrNull()) }
    // A saved choice this answer doesn't offer (the page loaded differently) falls back to the first.
    val dub = savedDub.takeIf { it in dubs } ?: dubs.firstOrNull()
    val seasons = remember(playables, dub) { playables.filter { it.dub == dub }.groupBy { it.season } }
    val target = remember(libraryVersion, r) { Playback.resumeTarget(api, r) }
    // Start finding the sources of what Play would start (after a moment on the page), so pressing it starts sooner.
    LaunchedEffect(target?.data) {
        val t = target ?: return@LaunchedEffect
        if (api is io.github.sherazi5110.cloudstream.OfflineApi) return@LaunchedEffect
        // Discover titles search every extension for sources: only when Play is pressed, not on opening the page.
        if (api is io.github.sherazi5110.cloudstream.DiscoverApi) return@LaunchedEffect
        kotlinx.coroutines.delay(1200)
        io.github.sherazi5110.cloudstream.Engine.prefetch(api, t.data)
    }
    // Kept when you play an episode and come back (the player replaces this page meanwhile).
    var savedSeason by androidx.compose.runtime.saveable.rememberSaveable(r.url) { mutableStateOf(target?.season ?: seasons.keys.firstOrNull()) }
    // A season this language doesn't have (the dub has fewer, or Resume is in the other language): its first season,
    // not an empty episode list.
    val season = savedSeason.takeIf { it in seasons.keys } ?: seasons.keys.firstOrNull()
    val seasonEpisodes = seasons[season].orEmpty()
    // A long season (One Piece: 1000+ episodes) in ranges of 50, opening on the one with the episode to play next.
    val ranges = remember(seasonEpisodes) { if (seasonEpisodes.size > EPISODE_RANGE) seasonEpisodes.chunked(EPISODE_RANGE) else emptyList() }
    var range by androidx.compose.runtime.saveable.rememberSaveable(r.url, season, dub) {
        mutableStateOf(ranges.indexOfFirst { part -> part.any { it.data == target?.data } }.coerceAtLeast(0))
    }
    val episodes = if (ranges.isEmpty()) seasonEpisodes else ranges[range.coerceIn(0, ranges.lastIndex)]
    val bookmarked = remember(libraryVersion, r) { Library.isBookmarked(api.name, r.url) }
    val allWatched = remember(libraryVersion, r) { playables.isNotEmpty() && playables.all { Library.isWatched(api.name, it.data) } }
    val playFocus = remember { FocusRequester() }
    // Opening the page selects Play; coming back to it (Back from the player) selects the episode you played instead.
    // Asked again for a moment: right after loading, Play may not be laid out yet, and the selection stayed elsewhere.
    LaunchedEffect(Unit) {
        if (isTv && !FocusKeeper.returning) repeat(4) { i ->
            if (playFocus.took() && i > 0) return@LaunchedEffect
            kotlinx.coroutines.delay(80)
        }
    }
    val meta = io.github.sherazi5110.cloudstream.Metadata
    var matchVersion by remember { mutableIntStateOf(0) }
    var matching by remember { mutableStateOf(false) }
    if (matching) MatchDialog(r, onClose = { matching = false }, onChanged = { matchVersion++ })
    val info = rememberMetadata(r, matchVersion)
    val art = meta.artwork
    val extras = meta.extras
    val backdrop = (if (art) info?.backdrop else null) ?: r.backgroundPosterUrl ?: r.posterUrl
    val plot = r.plot?.takeIf { it.isNotBlank() } ?: info?.overview
    val trailerUrl = r.trailers.firstOrNull()?.extractorUrl ?: info?.trailer?.takeIf { extras }

    val pills: @Composable () -> Unit = {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            info?.tmdbVote?.takeIf { it > 0 }?.let { Pill("%.1f".format(it), label = "TMDB", labelColor = Palette.tmdb) }
            info?.imdbRating?.let { Pill("%.1f".format(it), label = "IMDb", labelColor = Palette.imdb) }
            info?.anilistScore?.let { Pill("%.1f".format(it), label = "AniList", labelColor = Palette.anilist) }
            if (info == null) r.score?.toString(10)?.takeIf { it != "0" }?.let { Pill(it, label = "★", labelColor = Palette.imdb) }
            Tag(r.type.name)
            r.year?.let { Tag("$it") }
            (r.contentRating?.takeIf { it.isNotBlank() } ?: info?.contentRating)?.let { Tag(it) }
            if (isSeries) Tag("${playables.size} episodes")
            else r.duration?.takeIf { it > 0 }?.let { Tag(formatMinutes(it)) }
            if (meta.hasTmdb) Text(if (info?.tmdbId != null) "Wrong match?" else "Find on TMDB", color = Palette.muted,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.card(RoundedCornerShape(6.dp), focusScale = 1.05f) { matching = true }.padding(horizontal = 6.dp, vertical = 3.dp))
        }
    }
    val actions: @Composable () -> Unit = {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (wide) PlayButton(Playback.resumeLabel(api, r, target), Modifier.focusRequester(playFocus)) {
                target?.let { Playback.play(api, r, it) } ?: io.github.sherazi5110.cloudstream.App.toast("Nothing to play yet")
            }
            ActionButton(Icons.AutoMirrored.Filled.List, "Sources") { target?.let { Playback.play(api, r, it, chooseSource = true) } }
            trailerUrl?.let { url ->
                ActionButton(Icons.Filled.PlayCircle, "Trailer") {
                    runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
                }
            }
            playables.singleOrNull()?.takeIf { api !is io.github.sherazi5110.cloudstream.OfflineApi }?.let { only ->
                val dv = DownloadsUi.version()
                val item = remember(dv) { io.github.sherazi5110.cloudstream.Downloads.get(api.name, only.data) }
                var dlMenu by remember { mutableStateOf(false) }
                Box {
                    ActionButton(DownloadsUi.icon(item), DownloadsUi.label(item), tint = if (item?.state == io.github.sherazi5110.cloudstream.Downloads.State.DONE) Palette.watched else Color.White) {
                        if (item == null) DownloadsUi.start(context, api, r, only) else dlMenu = true
                    }
                    DownloadsUi.Menu(dlMenu, item) { dlMenu = false }
                }
            }
            ActionButton(Icons.Filled.Check, if (allWatched) "Watched" else "Mark as watched", tint = if (allWatched) Palette.watched else Color.White) {
                if (allWatched) { Library.markUnwatched(api.name, r.url, playables.map { it.data }); io.github.sherazi5110.cloudstream.WeTrakrSync.unmark(r, playables) }
                else { Library.markWatched(api.name, r.url, r.name, r.posterUrl, playables.map { it.data to it.label }); io.github.sherazi5110.cloudstream.WeTrakrSync.push(r, playables) }
            }
            ActionButton(if (bookmarked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder, if (bookmarked) "In My list" else "Add to My list") {
                Library.toggleBookmark(Bookmark(api.name, r.url, r.name, r.posterUrl, r.type.name, System.currentTimeMillis()))
            }
            // Your own lists (Movies, Anime, With family…): pick which ones this title is in.
            var listsOpen by remember { mutableStateOf(false) }
            ActionButton(Icons.AutoMirrored.Filled.PlaylistAdd, "Lists") { listsOpen = true }
            if (listsOpen) ListsDialog(Bookmark(api.name, r.url, r.name, r.posterUrl, r.type.name, System.currentTimeMillis())) { listsOpen = false }
        }
    }

    // Cast photos stayed grey circles: many extensions list the names only. A name without a photo takes TMDB's photo
    // of that person, and a list with no photos at all gives way to TMDB's cast (with a TMDB key).
    val tmdbCast = info?.cast?.takeIf { extras && it.isNotEmpty() }
    val tmdbPhotos = tmdbCast.orEmpty().filter { it.photo != null }.associate { it.name.trim().lowercase() to it.photo }
    val cast = r.actors?.takeIf { it.isNotEmpty() }?.map { a ->
        // "//host/…" (no https:) never loaded.
        val own = a.actor.image?.trim()?.takeIf { it.isNotBlank() && it != "null" }?.let { if (it.startsWith("//")) "https:$it" else it }
        Triple(a.actor.name, a.roleString ?: a.voiceActor?.name, own ?: tmdbPhotos[a.actor.name.trim().lowercase()])
    }?.takeIf { list -> tmdbCast == null || list.any { it.third != null } }
        ?: tmdbCast?.map { Triple(it.name, it.role, it.photo) }
    val similarShown = r.recommendations.isNullOrEmpty() && extras && !info?.similar.isNullOrEmpty()
    val recsShown = !r.recommendations?.let(ContentFilter::filter).isNullOrEmpty()
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    Box(Modifier.fillMaxSize().pageBackground()) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // Smaller episode cards (more at once), following Settings → Appearance → Poster size.
            val columns = when {
                !wide -> 1
                io.github.sherazi5110.cloudstream.Settings.compactEpisodes -> ((maxWidth - edge * 2) / 205.dp.poster).toInt().coerceIn(3, 8)
                else -> ((maxWidth - edge * 2) / 270.dp).toInt().coerceIn(2, 6)   // the larger cards from before 13.1
            }
            val heroHeight = (maxHeight * 0.8f).coerceIn(380.dp, 760.dp)
            // Where each part starts, for the section chips: hero (0), chips (1), then cast, episodes, more like this.
            var at = 2
            val castAt = if (cast != null) at++ else -1
            val episodesAt = if (isSeries) at.also { at += 1 + (if (wide) episodes.chunked(columns).size else episodes.size) } else -1
            val similarAt = if (similarShown) at++ else -1
            val recsAt = if (recsShown) at++ else -1
            // On TV, lists normally scroll so the focused button sits a third of the way down: here that pushed the
            // poster and title off the top as soon as Play got the focus. This page scrolls only when it must.
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides MinimalScroll) {
            LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = if (io.github.sherazi5110.cloudstream.App.isTv) 96.dp else 32.dp)) {
                item(key = "hero") {
                    // A phone held sideways: as high as the details need under the Back button (they ran over it).
                    val low = lowScreen
                    if (wide) Box(Modifier.fillMaxWidth().then(if (low) Modifier.heightIn(min = maxHeight) else Modifier.height(heroHeight))) {
                        // The artwork fills the top of the page and fades into it, the details over it (as on Home).
                        NetImage(backdrop, Modifier.matchParentSize().artworkFade(
                            listOf(0f to 1f, 0.32f to 0.85f, 0.6f to 0.3f, 0.85f to 0f),
                            listOf(0f to 0.55f, 0.2f to 0f, 0.62f to 0f, 1f to 1f)), r.posterHeaders, alignment = Alignment.TopCenter, placeholder = false)
                        Box(Modifier.matchParentSize().grain())
                        BackRow(api.name, Modifier.align(Alignment.TopStart).padding(horizontal = edge - 4.dp))
                        Column(Modifier.align(Alignment.BottomStart).padding(start = edge + 8.dp, end = edge, top = if (low) topSafeHeight() + 64.dp else 0.dp, bottom = 16.dp).widthIn(max = 820.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            TitleOrLogo(r, if (low) 64.dp else 110.dp, info?.logo?.takeIf { art })
                            pills()
                            plot?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = Palette.text.copy(alpha = 0.8f), maxLines = 3, overflow = TextOverflow.Ellipsis) }
                            r.tags?.takeIf { it.isNotEmpty() }?.let { Genres(it) }
                            actions()
                        }
                    } else Column {
                        // Phone: the artwork on top, then a sheet over it with the title, Play and the actions.
                        Box(Modifier.fillMaxWidth().height(340.dp)) {
                            NetImage(backdrop, Modifier.fillMaxSize(), r.posterHeaders, placeholder = false)
                            Box(Modifier.fillMaxSize().grain().background(Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = 0.45f), 0.3f to Color.Transparent, 0.75f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.5f))))
                            BackRow(api.name, Modifier.align(Alignment.TopStart).padding(horizontal = 12.dp))
                            trailerUrl?.let { url ->
                                Chip("▶  Trailer", false, Modifier.align(Alignment.BottomStart).padding(start = 16.dp, bottom = 42.dp), compact = true) {
                                    runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
                                }
                            }
                        }
                        Column(Modifier.pullUp(28.dp).fillMaxWidth()
                            .background(if (Palette.isGlass) Brush.verticalGradient(listOf(Palette.accent.copy(alpha = 0.16f), Color.Transparent))
                                else Brush.verticalGradient(listOf(androidx.compose.ui.graphics.lerp(Palette.surface, Palette.accent, 0.08f), Palette.background)),
                                RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                            .padding(horizontal = edge, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Box(Modifier.align(Alignment.CenterHorizontally).size(44.dp, 5.dp).background(Color.White.copy(alpha = 0.25f), RoundedCornerShape(3.dp)))
                            TitleOrLogo(r, 64.dp, info?.logo?.takeIf { art })
                            pills()
                            PlayButton(Playback.resumeLabel(api, r, target), Modifier.fillMaxWidth().focusRequester(playFocus)) {
                                target?.let { Playback.play(api, r, it) } ?: io.github.sherazi5110.cloudstream.App.toast("Nothing to play yet")
                            }
                            actions()
                            plot?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = Palette.muted) }
                            r.tags?.takeIf { it.isNotEmpty() }?.let { Genres(it) }
                        }
                    }
                }
                item(key = "sections") {
                    // Jump to a part of the page; Other extensions searches them all for this title.
                    val jumps = listOfNotNull("Episodes" to episodesAt, "Cast" to castAt, "More like this" to maxOf(similarAt, recsAt)).filter { it.second >= 0 }
                    androidx.compose.foundation.lazy.LazyRow(contentPadding = PaddingValues(horizontal = edge, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(jumps.size) { i -> Chip(jumps[i].first, i == 0 && isSeries, compact = true) { scope.launch { listState.animateScrollToItem(jumps[i].second) } } }
                        item { Chip("Other extensions", false, compact = true) { Nav.search(r.name) } }
                    }
                }
                cast?.let { cast ->
                    item(key = "cast") {
                        Column(Modifier.padding(top = 24.dp)) {
                            SectionTitle("Cast", Modifier.padding(horizontal = edge))
                            TvRowScroll { rowState -> LazyRow(state = rowState, contentPadding = PaddingValues(horizontal = edge, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                items(cast.take(30)) { (name, role, photo) ->
                                    // Just to look at: not a button (the remote skips it, a tap does nothing).
                                    Column(Modifier.width(104.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                        // An extension's own photos may need its headers (like its posters); TMDB's don't mind them.
                                        NetImage(photo, Modifier.size(92.dp).clip(CircleShape), headers = r.posterHeaders?.takeIf { photo?.contains("image.tmdb.org") != true })
                                        Text(name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                                        role?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                    }
                                }
                            } }
                        }
                    }
                }
                if (isSeries) {
                    item(key = "episodes-head") {
                        Row(Modifier.padding(start = edge, end = edge, top = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Episodes", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(end = 14.dp))
                            // Several episodes (or whole seasons) at once.
                            if (api !is io.github.sherazi5110.cloudstream.OfflineApi && api !is io.github.sherazi5110.cloudstream.LocalApi && api !is io.github.sherazi5110.cloudstream.LiveApi) {
                                var picking by remember { mutableStateOf(false) }
                                PillButton(if (wide) "Download episodes" else "Download", Icons.Filled.Download, primary = false, compact = true) { picking = true }
                                if (picking) DownloadEpisodesDialog(api, r, playables.filter { it.dub == dub }) { picking = false }
                            }
                        }
                        if (dubs.size > 1) Chips(dubs.map { (it ?: "Default") to null }, dubs.indexOf(dub), edge) { savedDub = dubs[it] }
                        val keys = seasons.keys.toList()
                        if (keys.size > 1 || keys.firstOrNull() != null) Chips(
                            keys.map { k -> (k?.let { "Season $it" } ?: "Episodes") to seasons[k]!!.size }, keys.indexOf(season), edge,
                        ) { savedSeason = keys[it] }
                        if (ranges.isNotEmpty()) Chips(
                            ranges.map { part -> "${part.first().episode ?: ""}–${part.last().episode ?: ""}".let { l -> if (l == "–") "${ranges.indexOf(part) * EPISODE_RANGE + 1}–${ranges.indexOf(part) * EPISODE_RANGE + part.size}" else l } to null },
                            range.coerceIn(0, ranges.lastIndex), edge,
                        ) { range = it }
                    }
                    if (wide) {
                        uniqueItems(episodes.chunked(columns), key = { row -> "eps|${row.first().dub}|${row.first().data}" }) { row ->
                            Row(Modifier.padding(horizontal = edge, vertical = 7.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                row.forEach { ep -> EpisodeCard(api, r, ep, libraryVersion, Modifier.weight(1f)) }
                                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    } else uniqueItems(episodes, key = { "ep|${it.dub}|${it.data}" }) { ep ->
                        EpisodeRow(api, r, ep, libraryVersion)
                    }
                }
                // TMDB's similar titles when the extension has none: they open Search.
                if (r.recommendations.isNullOrEmpty() && extras) info?.similar?.takeIf { it.isNotEmpty() }?.let { similar ->
                    item(key = "similar") {
                        Column(Modifier.padding(top = 24.dp)) {
                            SectionTitle("More like this", Modifier.padding(horizontal = edge))
                            TvRowScroll { rowState -> LazyRow(state = rowState, contentPadding = PaddingValues(horizontal = edge, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                items(similar) { s ->
                                    Column(Modifier.width(if (wide) 140.dp else 108.dp)) {
                                        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).card {
                                            // Its own page (Play searches every extension), like Discover; without a TMDB id, a search.
                                            if (s.tmdbId > 0) openTitle(io.github.sherazi5110.cloudstream.Discover.Title(s.title, "discover:${if (s.tv) "tv" else "movie"}:${s.tmdbId}",
                                                if (s.tv) com.lagradost.cloudstream3.TvType.TvSeries else com.lagradost.cloudstream3.TvType.Movie, s.poster, null, s.year, null))
                                            else { Nav.searchQuery = s.title; Nav.searchSubmitted = s.title; Nav.select(Tab.SEARCH) }
                                        }) {
                                            NetImage(s.poster, Modifier.fillMaxSize())
                                            s.vote?.takeIf { it > 0 }?.let { ScoreBadge("%.1f".format(it), Modifier.align(Alignment.TopStart).padding(6.dp)) }
                                        }
                                        Text(s.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                                    }
                                }
                            } }
                        }
                    }
                }
                r.recommendations?.let(ContentFilter::filter)?.takeIf { it.isNotEmpty() }?.let { recs ->
                    item(key = "recs") {
                        Column(Modifier.padding(top = 24.dp)) {
                            SectionTitle("More like this", Modifier.padding(horizontal = edge))
                            TvRowScroll { rowState -> LazyRow(state = rowState, contentPadding = PaddingValues(horizontal = edge, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                uniqueItems(recs, key = { it.url }) { item -> PosterCard(item, if (wide) 140.dp else 108.dp) { openTitle(item) } }
                            } }
                        }
                    }
                }
            }
            }
        }
    }
}

/** Back, and which extension the title is from (over the artwork). */
@Composable
private fun BackRow(apiName: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().topSafe().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", size = 46.dp) { Nav.back() }
        Spacer(Modifier.weight(1f))
        Text(apiName, style = MaterialTheme.typography.labelMedium, modifier = Modifier
            .background(Palette.bar, RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 6.dp))
    }
}

/** Draws [by] higher than laid out, over what's above (the phone's sheet over the artwork). */
private fun Modifier.pullUp(by: androidx.compose.ui.unit.Dp): Modifier = this.then(Modifier.layout { m, c ->
    val p = m.measure(c)
    val d = by.roundToPx()
    layout(p.width, (p.height - d).coerceAtLeast(0)) { p.place(0, -d) }
})

@Composable
private fun TitleOrLogo(r: LoadResponse, logoHeight: androidx.compose.ui.unit.Dp, metaLogo: String? = null) {
    var logoFailed by remember(r, metaLogo) { mutableStateOf(false) }
    val logo = r.logoUrl ?: metaLogo
    if (logo != null && !logoFailed) coil3.compose.AsyncImage(
        model = logo, contentDescription = r.name, contentScale = androidx.compose.ui.layout.ContentScale.Fit,
        alignment = Alignment.CenterStart, onError = { logoFailed = true },
        modifier = Modifier.height(logoHeight).widthIn(max = 420.dp),
    ) else Text(r.name, style = if (lowScreen) MaterialTheme.typography.displayMedium else if (isWide) MaterialTheme.typography.displayLarge else MaterialTheme.typography.headlineSmall,
        maxLines = 3, overflow = TextOverflow.Ellipsis)
}

/** "TvSeries", "2022", "TV-14"… as small outlined tags. */
@Composable
private fun Tag(text: String) {
    Text(text, style = MaterialTheme.typography.labelSmall, color = Palette.muted, modifier = Modifier
        .background(Color.White.copy(alpha = 0.06f), RoundedCornerShape(6.dp))
        .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(6.dp))
        .padding(horizontal = 8.dp, vertical = 5.dp))
}

@Composable
private fun Genres(tags: List<String>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tags.take(12).forEach { t ->
            Text(t, style = MaterialTheme.typography.labelMedium, color = Palette.muted, modifier = Modifier
                .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(50))
                .padding(horizontal = 12.dp, vertical = 6.dp))
        }
    }
}

/** The white main button: "Play S1E1", "Resume S1 E2 · 11:08". */
@Composable
private fun PlayButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier.widthIn(min = 200.dp).card(shape, focusScale = 1.04f, onClick = onClick)
            .then(if (Palette.phone) Modifier.background(Palette.chosen, shape) else Modifier.background(Palette.accentBrush, shape))
            .padding(horizontal = 24.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        val ink = if (Palette.phone) Palette.onChosen else Palette.onAccent
        Icon(Icons.Filled.PlayArrow, null, tint = ink, modifier = Modifier.size(22.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = ink, modifier = Modifier.padding(start = 8.dp), maxLines = 1)
    }
}

@Composable
private fun ActionButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tint: Color = Color.White, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        Modifier.card(shape, focusScale = 1.04f, onClick = onClick)
            .background(Color.White.copy(alpha = 0.07f), shape).border(1.dp, Color.White.copy(alpha = 0.12f), shape)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 8.dp), maxLines = 1)
    }
}

/** Season (or dub) chips; the selected one is filled, each shows its episode count. */
@Composable
private fun Chips(labels: List<Pair<String, Int?>>, selected: Int, edge: androidx.compose.ui.unit.Dp, onSelect: (Int) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = edge, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(labels.size) { i ->
            val (label, count) = labels[i]
            Chip(label + (count?.let { " · $it" } ?: ""), i == selected, compact = true) { onSelect(i) }
        }
    }
}

/** Episodes per range chip in a long season. */
private const val EPISODE_RANGE = 50

private fun Playable.code(): String = listOfNotNull(season?.let { "S$it" }, episode?.let { "EPISODE $it" }).joinToString(" · ")

/** Wide: an episode card (still, "S1 · EPISODE 1", title, two lines of plot, progress, ✓). */
@Composable
private fun EpisodeCard(api: MainAPI, r: LoadResponse, ep: Playable, libraryVersion: Int, modifier: Modifier) {
    val progress = remember(libraryVersion, ep) { Library.progress(api.name, ep.data) }
    val watched = remember(libraryVersion, ep) { Library.isWatched(api.name, ep.data) }
    var menu by remember { mutableStateOf(false) }
    Box(modifier) {
        Column(Modifier.fillMaxWidth().card(RoundedCornerShape(10.dp), focusScale = 1.04f, onLongClick = { menu = true }, selectFirst = true) { Playback.play(api, r, ep) }
            .background(Palette.card, RoundedCornerShape(10.dp))) {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
                val hide = io.github.sherazi5110.cloudstream.Settings.antiSpoiler && !watched
                if (hide) Box(Modifier.fillMaxSize().background(Palette.surfaceHigh)) else
                NetImage(ep.posterUrl ?: r.backgroundPosterUrl ?: r.posterUrl, Modifier.fillMaxSize(), r.posterHeaders)
                if (watched) Icon(Icons.Filled.CheckCircle, "Watched", tint = Palette.watched, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp))
                val dv = DownloadsUi.version()
                DownloadsUi.Badge(remember(dv, ep) { io.github.sherazi5110.cloudstream.Downloads.get(api.name, ep.data) }, Modifier.align(Alignment.TopStart).padding(8.dp))
                if (progress != null && progress.duration > 0 && !watched) ProgressLine((progress.position / progress.duration).toFloat(), Modifier.align(Alignment.BottomStart))
            }
            Row(Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 4.dp).height(72.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(ep.code(), style = MaterialTheme.typography.labelSmall, color = Palette.accentText)
                    Text(ep.name ?: "Episode ${ep.episode ?: ""}", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
                    ep.description?.takeIf { it.isNotBlank() && !(io.github.sherazi5110.cloudstream.Settings.antiSpoiler && !watched) }?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp)) }
                }
                // Download this episode (every extension; it used to be only in the long-press menu on tablets and TVs).
                if (api !is io.github.sherazi5110.cloudstream.OfflineApi) {
                    val context = androidx.compose.ui.platform.LocalContext.current
                    val dv = DownloadsUi.version()
                    val item = remember(dv, ep) { io.github.sherazi5110.cloudstream.Downloads.get(api.name, ep.data) }
                    var dlMenu by remember { mutableStateOf(false) }
                    Icon(DownloadsUi.icon(item), if (item == null) "Download" else DownloadsUi.label(item),
                        tint = if (item?.state == io.github.sherazi5110.cloudstream.Downloads.State.DONE) Palette.watched else Palette.muted,
                        // Touch taps it; on TV it can't be reached inside the tile, so it only shows the state there
                        // and the remote downloads with a long press of OK (the episode's menu → Download).
                        modifier = Modifier.size(40.dp).focusProperties { canFocus = !isTv }.card(androidx.compose.foundation.shape.CircleShape) {
                            if (item == null) DownloadsUi.start(context, api, r, ep) else dlMenu = true
                        }.padding(9.dp))
                    DownloadsUi.Menu(dlMenu, item) { dlMenu = false }
                }
            }
        }
        EpisodeMenu(menu, api, r, ep, watched) { menu = false }
    }
}

@Composable
private fun EpisodeMenu(open: Boolean, api: MainAPI, r: LoadResponse, ep: Playable, watched: Boolean, onDismiss: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val dv = DownloadsUi.version()
    val item = remember(dv, ep) { io.github.sherazi5110.cloudstream.Downloads.get(api.name, ep.data) }
    var dlMenu by remember { mutableStateOf(false) }
    DownloadsUi.Menu(dlMenu, item) { dlMenu = false }
    DropdownMenu(open, onDismissRequest = onDismiss, modifier = Modifier.freshOkOnly()) {
        if (api !is io.github.sherazi5110.cloudstream.OfflineApi) DropdownMenuItem(text = { Text(if (item == null) "Download" else DownloadsUi.label(item) + "…") },
            leadingIcon = { Icon(DownloadsUi.icon(item), null) },
            onClick = { onDismiss(); if (item == null) DownloadsUi.start(context, api, r, ep) else dlMenu = true })
        if (watched) DropdownMenuItem(text = { Text("Mark as not watched") }, leadingIcon = { Icon(Icons.Filled.Refresh, null) },
            onClick = { onDismiss(); Library.markUnwatched(api.name, r.url, listOf(ep.data)); io.github.sherazi5110.cloudstream.WeTrakrSync.unmark(r, listOf(ep)) })
        else DropdownMenuItem(text = { Text("Mark as watched") }, leadingIcon = { Icon(Icons.Filled.Check, null) },
            onClick = { onDismiss(); Library.markWatched(api.name, r.url, r.name, r.posterUrl, listOf(ep.data to ep.label)); io.github.sherazi5110.cloudstream.WeTrakrSync.push(r, listOf(ep)) })
        DropdownMenuItem(text = { Text("Choose source") }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.List, null) },
            onClick = { onDismiss(); Playback.play(api, r, ep, chooseSource = true) })
    }
}

/** Portrait: one episode per line (still on the left). */
@Composable
private fun EpisodeRow(api: MainAPI, r: LoadResponse, ep: Playable, libraryVersion: Int) {
    val progress = remember(libraryVersion, ep) { Library.progress(api.name, ep.data) }
    val watched = remember(libraryVersion, ep) { Library.isWatched(api.name, ep.data) }
    var menu by remember { mutableStateOf(false) }
    Box {
        // ✓ and the download button sit beside the episode (→ from it), not inside it, where the remote couldn't reach them.
        ActionRow(onClick = { Playback.play(api, r, ep) }, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            padding = PaddingValues(4.dp), onLongClick = { menu = true },
            actions = {
            if (watched) Icon(Icons.Filled.Check, "Watched", tint = Palette.watched, modifier = Modifier.padding(end = 8.dp))
            if (api !is io.github.sherazi5110.cloudstream.OfflineApi) {
                val context = androidx.compose.ui.platform.LocalContext.current
                val dv = DownloadsUi.version()
                val item = remember(dv, ep) { io.github.sherazi5110.cloudstream.Downloads.get(api.name, ep.data) }
                var dlMenu by remember { mutableStateOf(false) }
                Box {
                    if (item == null) Icon(DownloadsUi.icon(null), "Download", tint = Palette.muted,
                        modifier = Modifier.size(40.dp).card(androidx.compose.foundation.shape.CircleShape) { DownloadsUi.start(context, api, r, ep) }.padding(9.dp))
                    else DownloadsUi.Badge(item, Modifier.card(RoundedCornerShape(50)) { dlMenu = true })
                    DownloadsUi.Menu(dlMenu, item) { dlMenu = false }
                }
            }
            }) {
            Box(Modifier.width(132.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp))) {
                NetImage(ep.posterUrl ?: r.backgroundPosterUrl ?: r.posterUrl, Modifier.fillMaxSize(), r.posterHeaders)
                if (progress != null && progress.duration > 0 && !watched) ProgressLine((progress.position / progress.duration).toFloat(), Modifier.align(Alignment.BottomStart))
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(ep.code(), style = MaterialTheme.typography.labelSmall, color = Palette.accentText)
                Text(ep.name ?: "Episode ${ep.episode ?: ""}", style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                val left = progress?.takeIf { !watched && it.duration > 0 && it.position > 30 }?.let { "${((it.duration - it.position) / 60).toInt()}m left" }
                (left ?: ep.description?.takeIf { it.isNotBlank() })?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            }
        }
        EpisodeMenu(menu, api, r, ep, watched) { menu = false }
    }
}

/** Scrolls only as far as needed to show the focused item (no TV "pivot"): the page's top stays visible. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
internal val MinimalScroll = object : androidx.compose.foundation.gestures.BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        // A margin from the edges: TVs and projectors cut a few percent off each side (overscan), which hid half
        // the bottom row. Small moves are ignored, so moving along a row never nudges the page.
        val margin = if (io.github.sherazi5110.cloudstream.App.isTv) containerSize * 0.07f else 0f
        val trailing = offset + size
        val d = when {
            offset >= margin && trailing <= containerSize - margin -> 0f
            offset < margin && trailing > containerSize - margin -> 0f
            offset < margin -> offset - margin
            else -> trailing - (containerSize - margin)
        }
        return if (kotlin.math.abs(d) < 6f) 0f else d
    }
}


/** Download episodes: tick episodes (or a whole season, or all) and download them together. */
@Composable
private fun DownloadEpisodesDialog(api: MainAPI, r: LoadResponse, playables: List<Playable>, onClose: () -> Unit) {
    val dv = DownloadsUi.version()
    val have = remember(dv) { playables.filter { io.github.sherazi5110.cloudstream.Downloads.get(api.name, it.data) != null }.map { it.data }.toSet() }
    val chosen = remember { androidx.compose.runtime.mutableStateListOf<String>() }
    val bySeason = remember(playables) { playables.groupBy { it.season } }
    fun toggle(list: List<Playable>, on: Boolean) {
        list.filter { it.data !in have }.forEach { p -> if (on) { if (p.data !in chosen) chosen += p.data } else chosen -= p.data }
    }
    SimpleDialog("Download episodes", onClose, confirm = if (chosen.isEmpty()) "Download" else "Download ${chosen.size}", onConfirm = {
        val picked = playables.filter { it.data in chosen }
        if (picked.isEmpty()) { io.github.sherazi5110.cloudstream.App.toast("Tick the episodes to download"); return@SimpleDialog }
        // One after another in the queue, at the quality chosen in Settings → Downloads (no question per episode).
        picked.forEach { io.github.sherazi5110.cloudstream.Downloads.start(api, r, it, null) }
        io.github.sherazi5110.cloudstream.App.toast("Downloading ${picked.size} episodes of ${r.name}")
        onClose()
    }) {
        val free = playables.filter { it.data !in have }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val all = free.isNotEmpty() && free.all { it.data in chosen }
            Chip(if (all) "Select none" else "Select all", all, compact = true) { toggle(free, !all) }
        }
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(top = 8.dp)) {
            bySeason.forEach { (season, eps) ->
                val left = eps.filter { it.data !in have }
                val allOn = left.isNotEmpty() && left.all { it.data in chosen }
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(season?.let { "Season $it" } ?: "Episodes", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (left.isNotEmpty()) Chip(if (allOn) "None" else "Whole season", allOn, compact = true) { toggle(eps, !allOn) }
                }
                eps.forEach { p ->
                    val done = p.data in have
                    val on = p.data in chosen
                    Row(Modifier.fillMaxWidth().card(RoundedCornerShape(8.dp), focusScale = 1.02f) {
                        if (!done) { if (on) chosen -= p.data else chosen += p.data }
                    }.padding(vertical = 6.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.Checkbox(checked = on || done, onCheckedChange = null, enabled = !done)
                        Text(p.label + (if (done) " · downloaded" else ""), style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }
}
