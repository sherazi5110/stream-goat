// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package io.github.sherazi5110.cloudstream.ui

import androidx.compose.material.icons.filled.Check
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.ui.draw.alpha
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.allowHardware
import androidx.compose.foundation.layout.fillMaxHeight
import io.github.sherazi5110.cloudstream.App
import io.github.sherazi5110.cloudstream.ChannelLogos
import io.github.sherazi5110.cloudstream.Engine
import io.github.sherazi5110.cloudstream.LiveApi
import io.github.sherazi5110.cloudstream.LiveTv
import io.github.sherazi5110.cloudstream.StremioAddons
import io.github.sherazi5110.cloudstream.StremioApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

object LivePlayback {
    /** Opens a channel in the player; [list] lets CH+ / CH− move through the channels shown. */
    fun play(scope: CoroutineScope, c: LiveTv.Channel, list: List<LiveTv.Channel>, replace: Boolean = false, chooseSource: Boolean = false) {
        LiveTv.watched(c)
        // A YouTube, Twitch or Dailymotion channel: plays in that service's own embed player, inside the app.
        if (LiveTv.webEmbed(c) != null) {
            val screen = Screen.WebPlayer(c, list)
            if (replace) Nav.replace(screen) else Nav.open(screen)
            return
        }
        // Anything else that's a web page: that service's app (or the browser) can open it.
        LiveTv.webPage(c)?.let { service ->
            val opened = runCatching {
                App.context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(c.url))
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            }.isSuccess
            App.toast(if (opened) "Opening ${c.name} on $service" else "${c.name} is a $service channel: install the $service app or a browser to watch it")
            return
        }
        scope.launch {
            runCatching {
                val (api, r) = if (c.source.startsWith("stremio:")) {
                    val addon = StremioAddons.all().first { "stremio:" + it.manifest.id == c.source }
                    val api = StremioApi(addon)
                    api to (Engine.load(api, c.url) ?: error("The add-on returned nothing for ${c.name}"))
                } else LiveApi to LiveApi.load(kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { LiveApi.data(c) })!!
                val playable = Engine.playables(r).firstOrNull() ?: error("Nothing to play")
                val screen = Screen.Player(api, r, playable, chooseSource = chooseSource, channels = list, channel = c)
                if (replace) Nav.replace(screen) else Nav.open(screen)
            }.onFailure { App.toast("Couldn't play ${c.name}: ${it.message ?: it}") }
        }
    }

    /** CH+ / CH−: the channel [step] places away in the list, wrapping around. */
    fun neighbour(list: List<LiveTv.Channel>, current: LiveTv.Channel, step: Int): LiveTv.Channel? {
        if (list.isEmpty()) return null
        val i = list.indexOfFirst { it.key == current.key }.coerceAtLeast(0)
        return list[(i + step).mod(list.size)]
    }
}

/** The channel's logo (playlist, else iptv-org), over its initials so a missing logo still looks right. */
@Composable
fun ChannelLogo(c: LiveTv.Channel, size: androidx.compose.ui.unit.Dp) {
    val logo = rememberLogo(c)
    val hue = (c.name.hashCode() and 0xffffff).let { Color(0xFF000000 or it.toLong()).copy(alpha = 1f) }
    Box(Modifier.size(size).background(hue.copy(red = hue.red * 0.6f, green = hue.green * 0.6f, blue = hue.blue * 0.6f), RoundedCornerShape(size * 0.2f)),
        contentAlignment = Alignment.Center) {
        Text(c.name.filter { it.isLetterOrDigit() }.take(3).uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.28f / androidx.compose.ui.platform.LocalDensity.current.fontScale).sp)
        if (logo != null) LogoImage(logo, c.name, Modifier.fillMaxSize(), RoundedCornerShape(size * 0.2f), size * 0.12f)
    }
}

@Composable
private fun rememberLogo(c: LiveTv.Channel): String? =
    produceState(c.logo, c.key) { value = runCatching { ChannelLogos.candidates(c).firstOrNull() }.getOrNull() ?: c.logo }.value

/**
 * A logo on a background that shows it: light behind a dark logo (Bloomberg's black letters vanished on the dark
 * tile), dark behind a white one. Decided from the picture's own pixels, once per logo.
 */
@Composable
private fun LogoImage(url: String, name: String, modifier: Modifier, shape: androidx.compose.ui.graphics.Shape, pad: androidx.compose.ui.unit.Dp) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var dark by remember(url) { mutableStateOf(LogoTone.known[url]) }
    // Decoded at most 192 px: some lists point at logos thousands of pixels wide, and scrolling a long channel list
    // ran the app out of memory (#122).
    val request = remember(url) { coil3.request.ImageRequest.Builder(ctx).data(url).allowHardware(false).size(192, 192).build() }
    val bg = when (dark) { true -> Color(0xFFEFEFEF); false -> Color(0xFF1C1C1C); null -> Color.Transparent }
    AsyncImage(request, name, contentScale = ContentScale.Fit,
        onSuccess = { st -> if (dark == null) dark = LogoTone.isDark(url, st.result.image) },
        modifier = modifier.background(bg, shape).padding(pad))
}

/** Whether a logo is mostly dark (needs a light background); remembered per address. */
internal object LogoTone {
    val known = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

    fun isDark(url: String, image: coil3.Image): Boolean = known.getOrPut(url) {
        runCatching {
            val bmp = (image as? coil3.BitmapImage)?.bitmap ?: return@runCatching false
            // Scaled straight down (a full-size copy first doubled the memory of every logo).
            val small = android.graphics.Bitmap.createScaledBitmap(bmp, 24, 24, true)
            val px = IntArray(24 * 24).also { small.getPixels(it, 0, 24, 0, 0, 24, 24) }
            if (small !== bmp) small.recycle()
            darkPixels(px)
        }.getOrDefault(false)
    }

    /** Mostly dark over its visible pixels (a transparent background doesn't count); an opaque picture keeps the dark tile. */
    fun darkPixels(argb: IntArray): Boolean {
        var seen = 0; var light = 0.0; var opaqueAll = true
        for (p in argb) {
            val a = (p ushr 24) and 0xff
            if (a < 200) { opaqueAll = false; if (a < 60) continue }
            val l = (0.2126 * ((p shr 16) and 0xff) + 0.7152 * ((p shr 8) and 0xff) + 0.0722 * (p and 0xff)) / 255
            light += l; seen++
        }
        // A full picture (a photo or a logo on its own background) already shows; only see-through logos need help.
        if (opaqueAll || seen == 0) return false
        return light / seen < 0.42
    }
}

@Composable
private fun LiveBadge(modifier: Modifier = Modifier, label: String = "LIVE") {
    Row(modifier.background(Palette.live, RoundedCornerShape(5.dp)).padding(horizontal = 6.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(6.dp).background(Color.White, RoundedCornerShape(3.dp)))
        Text(label, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.padding(start = 4.dp))
    }
}

/** "Region-locked": the playlist says the channel only plays in its own country. */
@Composable
private fun RegionBadge(modifier: Modifier = Modifier) {
    Text("Region-locked", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White,
        modifier = modifier.background(Color(0xCC111111), RoundedCornerShape(5.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
}

private fun progressOf(p: LiveTv.Programme, now: Long) = ((now - p.start).toFloat() / (p.stop - p.start).coerceAtLeast(1)).coerceIn(0f, 1f)

/** The phone's Live page when it has no channels to list yet: its title and TV · Sports stay, so Sports is a tap away. */
@Composable
private fun LiveFrame(content: @Composable () -> Unit) {
    if (isWide) content()
    else PhonePage("none", header = { PhoneTitles(BarSpot.LIVE) }) { Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = LocalBottomInset.current), contentAlignment = Alignment.TopCenter) { content() } }
}

@Composable
fun LiveTvScreen() {
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) { val off = LiveTv.onChange { version++ }; onDispose { off() } }
    // Back from a channel: the list loaded before shows at once (it used to load again, with a spinner).
    var channels by remember { mutableStateOf(shownChannels?.takeIf { it.first == io.github.sherazi5110.cloudstream.Settings.liveSource }?.second) }
    var guideVersion by remember { mutableIntStateOf(0) }
    var force by remember { mutableStateOf(false) }
    // One source or all of them, as on Windows/Linux ("All sources ▾").
    // Kept in the settings: coming back from a channel (or the app) is on the same source, not "All sources" again.
    var sourceId by remember { mutableStateOf(io.github.sherazi5110.cloudstream.Settings.liveSource) }
    LaunchedEffect(sourceId) { io.github.sherazi5110.cloudstream.Settings.liveSource = sourceId }
    var pickingSource by remember { mutableStateOf(false) }
    LaunchedEffect(version, force, sourceId) {
        if (sourceId != null && LiveTv.sources().none { it.id == sourceId && it.enabled }) sourceId = null
        val loaded = LiveTv.channels(sourceId, force = force)
        // The same channels again: keep the list (and with it the guide's order) as it is.
        if (channels?.map { it.key } != loaded.map { it.key } || force) channels = loaded
        shownChannels = sourceId to (channels ?: loaded)
        force = false
        runCatching { LiveTv.loadGuides() }
        guideVersion++
    }
    // Now/next move on by themselves.
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = System.currentTimeMillis() } }

    val all = channels
    when {
        LiveTv.sources().isEmpty() -> LiveFrame { Box(Modifier.pageFill(), contentAlignment = Alignment.Center) {
            EmptyState("Live TV", "Add an M3U playlist, an Xtream Codes login or a Stremio TV add-on in Settings → Live TV.",
                button = "Add a source") { ProfileUi.guarded { if (isWideNow) Nav.select(Tab.MORE) else Nav.open(Screen.SettingsPage(Section.LIVETV.name)) } }
        } }
        all == null -> LiveFrame { Spinner(Modifier.pageFill()) }
        // Nothing came back and there's no connection: say so (the channel lists are kept once loaded).
        all.isEmpty() && !App.online() -> LiveFrame { Box(Modifier.pageFill(), contentAlignment = Alignment.Center) {
            OfflineState { force = true; version++ }
        } }
        // Online, but no source sent any channel (each one's failure is only logged): say so, with Try again and the
        // sources, instead of an empty "0 channels" list.
        all.isEmpty() -> LiveFrame { Box(Modifier.pageFill(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                EmptyState("No channels", "Your Live TV sources sent no channels, none is turned on, or this profile's settings hide them all. " +
                    "Check the sources and the internet connection, then try again.",
                    button = "Try again") { force = true; version++ }
                PillButton("Sources", null, primary = false, compact = true) { pickingSource = true }
            }
        } }
        else -> LiveContent(remember(all, version) { LiveTv.hidden().let { h -> if (h.isEmpty()) all else all.filter { it.key !in h } } }, now, guideVersion, scope, LiveTv.sources().firstOrNull { it.id == sourceId }?.name ?: "All sources",
            onSources = { pickingSource = true }) { force = true; version++ }
    }
    if (pickingSource) SimpleDialog("Live TV sources", { pickingSource = false }) {
        @Composable
        fun row(title: String, sub: String?, on: Boolean, onClick: () -> Unit) {
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).card(RoundedCornerShape(12.dp)) { onClick(); pickingSource = false }
                .background(if (on) Palette.accent.copy(alpha = 0.25f) else Palette.surfaceHigh, RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                sub?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Palette.muted) }
            }
        }
        row("All sources", null, sourceId == null) { sourceId = null }
        LiveTv.sources().filter { it.enabled }.forEach { s -> row(s.name, s.kind.label, s.id == sourceId) { sourceId = s.id } }
        val hiddenCount = remember(version) { LiveTv.hidden().size }
        if (hiddenCount > 0) row("Show $hiddenCount hidden channel${if (hiddenCount == 1) "" else "s"} again", null, false) { LiveTv.unhideAll() }
        row("Refresh channels and guide", null, false) { force = true; version++ }
        row("Live TV sources…", null, false) { ProfileUi.guarded { if (isWideNow) Nav.select(Tab.MORE) else Nav.open(Screen.SettingsPage(Section.LIVETV.name)) } }
    }
}

/** The whole page; on phones as tall as it needs, in a page that scrolls. */
@Composable
private fun Modifier.pageFill(): Modifier = if (isWide) fillMaxSize() else fillMaxWidth().heightIn(min = 280.dp)

private var isWideNow = false

/** A search to open Live TV with (Sports: the match's TV channel). */
object LiveTvSearch { var pending = "" }

/** The channels last shown, for their source: Live TV opens on them at once when coming back. */
private var shownChannels: Pair<String?, List<LiveTv.Channel>>? = null

@Composable
private fun LiveContent(all: List<LiveTv.Channel>, now: Long, guideVersion: Int, scope: CoroutineScope, sourceName: String, onSources: () -> Unit, onRefresh: () -> Unit) {
    val wide = isWide
    isWideNow = wide
    // The three panes beside each other: TVs and tablets. A phone on its side is wide too, but too narrow and short for
    // them (they were cut off): it gets the phone's list, with the channel's panel from the bottom.
    val docked = isTv || (wide && androidx.compose.ui.platform.LocalConfiguration.current.smallestScreenWidthDp >= 600)
    var favVersion by remember { mutableIntStateOf(0) }
    // Also again with a new list: favourites saved under a channel's old key are matched to its key now (LiveTv.keys).
    val favourites = remember(favVersion, all) { LiveTv.favourites() }
    // Holding a channel down (or a long OK on the remote) opens its menu: favourites, hide.
    var menuFor by remember { mutableStateOf<LiveTv.Channel?>(null) }
    fun holdFavourite(c: LiveTv.Channel) { menuFor = c }
    menuFor?.let { c ->
        ChannelMenu(c, c.key in favourites, onClose = { menuFor = null },
            onFavourite = {
                val adding = c.key !in favourites
                LiveTv.toggleFavourite(c); favVersion++
                App.toast(if (adding) "★ ${c.name} added to favourites" else "${c.name} removed from favourites")
            },
            onHide = { LiveTv.hide(c); App.toast("${c.name} hidden: Sources ▾ shows hidden channels again") }) {
            item("▶  Watch") { LivePlayback.play(scope, c, all) }
        }
    }
    val recentKeys = remember(favVersion, all) { LiveTv.recent() }
    // A channel in several groups ("Animation;Kids") is under each of them.
    val groups = remember(all) { all.flatMap { c -> c.groups.ifEmpty { listOf("Other") } }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key } }
    var filter by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("All") }
    // Sports' "Watch on Live TV" opens here searching for the match's channel.
    var query by remember { mutableStateOf(LiveTvSearch.pending.also { LiveTvSearch.pending = "" }) }
    // "Check channels": which answer (public lists always have dead links), and hiding the ones that don't.
    var healthVersion by remember { mutableIntStateOf(0) }
    var checking by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var checkJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var checkTotal by remember { mutableIntStateOf(0) }
    var hideDead by remember { mutableStateOf(LiveTv.hideNotWorking) }
    val notWorking = remember(all, healthVersion) { all.count { LiveTv.health(it)?.ok == false } }
    // Region-locked channels (iptv-org's "[Geo-blocked]", Free-TV's Ⓖ) play only in their own country: hidden unless
    // they're from the viewer's.
    var hideLocked by remember { mutableStateOf(LiveTv.hideRegionLocked) }
    val home = remember { LiveTv.homeCountry }
    val lockedCount = remember(all) { all.count { LiveTv.lockedOut(it) } }
    // Lists from many countries (iptv-org's whole list): pick one; the viewer's own first.
    val countries = remember(all) {
        all.mapNotNull { it.country?.uppercase() }.groupingBy { it }.eachCount().entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.key == home }.thenByDescending { it.value }).map { it.key to it.value }
    }
    // The country picked last stays picked (playing a channel and coming back, or restarting the app); until one is
    // picked, the whole list (starting on your own country showed 12 channels of a 2,000-channel playlist).
    val saved = io.github.sherazi5110.cloudstream.Settings.liveCountry
    var country by remember(all) { mutableStateOf(when {
        saved == "ALL" -> null
        saved != null && countries.any { it.first.equals(saved, true) } -> saved
        else -> null
    }) }
    fun pickCountry(code: String?) { country = code; io.github.sherazi5110.cloudstream.Settings.liveCountry = code ?: "ALL" }
    var countryMenu by remember { mutableStateOf(false) }
    // The automatic check: the channels in view that weren't checked in the last day, quietly in the background;
    // the ones with broken links then drop out ("Hide not working" is on by default).
    LaunchedEffect(all, country, hideLocked) {
        if (!LiveTv.autoCheck || checkJob?.isActive == true) return@LaunchedEffect
        kotlinx.coroutines.delay(1500)
        val todo = all.filter { c -> (!hideLocked || !LiveTv.lockedOut(c)) && (country == null || c.country.equals(country, true)) && LiveTv.stale(c) }
        if (todo.isEmpty()) return@LaunchedEffect
        checkTotal = todo.size
        checkJob = scope.launch {
            checking = 0 to 0
            runCatching { LiveTv.check(todo) { done, working -> scope.launch { checking = done to working } } }
            checking = null
            healthVersion++
        }
    }
    val shown = remember(all, filter, query, favVersion, hideDead, healthVersion, hideLocked, country) {
        all.filter { c ->
            (!hideDead || LiveTv.health(c)?.ok != false) &&
            (!hideLocked || !LiveTv.lockedOut(c)) &&
            (country == null || c.country.equals(country, ignoreCase = true)) &&
            when (filter) { "All" -> true; "★ Favourites" -> c.key in favourites; else -> filter in c.groups.ifEmpty { listOf("Other") } } &&
                (query.isBlank() || c.name.contains(query.trim(), ignoreCase = true) ||
                    // Phones: programmes too ("news" finds the channels showing news now).
                    !wide && LiveTv.nowNext(c, now).first?.title?.contains(query.trim(), ignoreCase = true) == true)
        }
    }
    val recent = remember(all, recentKeys) { recentKeys.mapNotNull { k -> all.firstOrNull { it.key == k } } }
    var selected by remember { mutableStateOf<LiveTv.Channel?>(null) }
    val banner = selected ?: recent.firstOrNull() ?: shown.firstOrNull()
    val edge = if (wide) 40.dp else phoneEdge
    // The country the list shows (your own at first): in the channel list too, where it was missing and the
    // list looked like it held only your country's channels.
    val countryPicker: @Composable () -> Unit = {
        Box {
                        Chip("🌍 " + (country?.let { LiveTv.countryName(it) } ?: "All countries") + " ▾", country != null, compact = true) { countryMenu = true }
                        androidx.compose.material3.DropdownMenu(countryMenu, { countryMenu = false }, Modifier.heightIn(max = 420.dp)) {
                            androidx.compose.material3.DropdownMenuItem(text = { Text("All countries (${all.size})") }, onClick = { pickCountry(null); countryMenu = false })
                            countries.forEach { (code, n) ->
                                androidx.compose.material3.DropdownMenuItem(
                                    text = { Text(LiveTv.countryName(code) + " ($n)" + if (code == home) " · your country" else "") },
                                    onClick = { pickCountry(code); countryMenu = false })
                            }
                        }
                    }
    }
    val glass = RoundedCornerShape(50)
    fun Modifier.glassPill() = this.background(Palette.pane(0.72f), glass).border(1.dp, Color.White.copy(alpha = 0.11f), glass)
    val verified = remember(all, healthVersion) { all.count { LiveTv.health(it)?.ok == true } }
    fun startCheck() {
        if (checkJob?.isActive == true) return
        // The channels showing (one country of a big list checks in minutes).
        val list = shown
        checkTotal = list.size
        checkJob = scope.launch {
            checking = 0 to 0
            val ok = runCatching { LiveTv.check(list) { done, working -> scope.launch { checking = done to working } } }.getOrNull()
            checking = null
            healthVersion++
            if (ok != null) App.toast("$ok of ${list.size} channels work" + if (ok < list.size) ". \"Hide not working\" leaves the others out." else "")
        }
    }
    val searchBox: @Composable (Modifier) -> Unit = { m ->
                OutlinedTextField(query, { query = it }, singleLine = true, placeholder = { Text(if (wide) "Search live channels" else "Search") },
                    leadingIcon = { Icon(Icons.Filled.Search, null) }, shape = glass,
                    colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = Palette.pane(0.72f), focusedContainerColor = Palette.surface,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.11f), focusedBorderColor = Palette.accent),
                    modifier = m.dpadLeaves().tvKeyboard())
    }
    // The playlist and the checker as glass pills (the Live TV design).
    val sourcePill: @Composable (Modifier) -> Unit = { m ->
                Row(m.widthIn(max = if (wide) 220.dp else 190.dp).card(glass) { onSources() }.glassPill().padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).background(Color(0xFF34D399), androidx.compose.foundation.shape.CircleShape))
                    Text("$sourceName ▾", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 8.dp))
                }
    }
    val checker: @Composable () -> Unit = {
                val run = checking
                Row(Modifier.glassPill().padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).background(if (run != null) Color(0xFFFBBF24) else Color(0xFF34D399), androidx.compose.foundation.shape.CircleShape))
                    if (wide) Text(if (run != null) "Checking… ${run.first} / $checkTotal" else "$verified of ${all.size} verified",
                        style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp))
                    Text(if (run != null) "Stop" else "Scan", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(start = 8.dp).card(glass) {
                            if (run != null) { checkJob?.cancel(); checking = null; healthVersion++ } else startCheck()
                        }.background(Color.White.copy(alpha = 0.10f), glass).padding(horizontal = 12.dp, vertical = 6.dp))
                }
    }
    val toolbar: @Composable () -> Unit = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // Phones: the source's name shrinks (…) so Refresh still fits on a narrow phone (it was pushed off at
                // 320–360 dp); with room, as before: the pills on the left, Refresh on the right.
                if (wide) {
                    sourcePill(Modifier)
                    searchBox(Modifier.weight(1f).widthIn(max = 520.dp))
                    checker()
                } else Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    sourcePill(Modifier.weight(1f, fill = false))
                    checker()
                }
                if (wide) IconAction(Icons.Filled.SettingsRemote, "Remote and mouse guide") { RemoteHelp.show = true }
                IconAction(Icons.Filled.Refresh, "Refresh") { onRefresh() }
                if (wide) IconAction(Icons.Filled.Settings, "Live TV sources") {
                    ProfileUi.guarded { if (wide) Nav.select(Tab.MORE) else Nav.open(Screen.SettingsPage(Section.LIVETV.name)) }
                }
            }
    if (!wide) searchBox(Modifier.fillMaxWidth())
    } }

    // withGroups: the category chips (the channel list and guide have them down the side instead).
    val chipRowOf: @Composable (Boolean) -> Unit = { withGroups -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            checking?.let { (done, working) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Checking channels… $done of $checkTotal · $working work", style = MaterialTheme.typography.labelLarge, color = Palette.accentText)
                    Text("Stop", style = MaterialTheme.typography.labelMedium, modifier = Modifier.card(RoundedCornerShape(50)) { checkJob?.cancel(); checking = null; healthVersion++ }
                        .background(Palette.surfaceHigh, RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 6.dp))
                }
            }
            // The channel list and guide: no filter row (countries are down the side; the hide settings stay as set).
            if (withGroups) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                if (countries.size >= 2) item { countryPicker() }
                if (lockedCount > 0) item {
                    Chip(if (hideLocked) "✓ Hiding $lockedCount region-locked" else "Show $lockedCount region-locked", hideLocked, compact = true) {
                        hideLocked = !hideLocked; LiveTv.hideRegionLocked = hideLocked
                    }
                }
                if (notWorking > 0 || hideDead) item {
                    Chip(if (hideDead) "✓ Hiding $notWorking not working" else "Hide $notWorking not working", hideDead, compact = true) {
                        hideDead = !hideDead; LiveTv.hideNotWorking = hideDead
                    }
                }
                val chips = if (withGroups) listOf("All", "★ Favourites") + groups else emptyList()
                items(chips) { g ->
                    val on = g == filter
                    val count = when (g) { "All" -> all.size; "★ Favourites" -> favourites.size; else -> null }
                    Chip(listOfNotNull(g, count?.toString()).joinToString(" "), on, compact = true) { filter = g }
                }
            }
    } }
    val chipRow: @Composable () -> Unit = { chipRowOf(true) }

    // ---- the phone's page: Live TV and Sports side by side, chips, and a line while channels are being checked ----
    var searching by remember { mutableStateOf(query.isNotEmpty()) }
    var more by remember { mutableStateOf(false) }
    if (!wide) BackHandler(searching) { searching = false; query = "" }
    val phoneHead: @Composable androidx.compose.foundation.layout.ColumnScope.(List<String>) -> Unit = { names ->
        if (searching) PhoneSearchRow(query, { query = it }, "Channels and programmes", { searching = false; query = "" })
        else PhoneTitles(BarSpot.LIVE) {
            HeadButton(PhoneIcons.Search, "Search channels") { searching = true }
            Box {
                HeadButton(PhoneIcons.More, "More") { more = true }
                androidx.compose.material3.DropdownMenu(more, { more = false }) {
                    @Composable
                    fun entry(text: String, on: Boolean? = null, action: () -> Unit) = androidx.compose.material3.DropdownMenuItem(text = { Text(text) },
                        trailingIcon = if (on == true) ({ Icon(Icons.Filled.Check, "On", tint = Palette.accentText) }) else null, onClick = { more = false; action() })
                    entry("Source: $sourceName") { onSources() }
                    entry("Refresh channels") { onRefresh() }
                    if (checking == null) entry("Check which channels work") { startCheck() }
                    entry("Hide not working" + if (notWorking > 0) " ($notWorking)" else "", hideDead) { hideDead = !hideDead; LiveTv.hideNotWorking = hideDead }
                    if (lockedCount > 0) entry("Hide region-locked ($lockedCount)", hideLocked) { hideLocked = !hideLocked; LiveTv.hideRegionLocked = hideLocked }
                    entry("Live TV settings") { ProfileUi.guarded { Nav.open(Screen.SettingsPage(Section.LIVETV.name)) } }
                }
            }
        }
        LazyRow(Modifier.padding(top = 12.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(horizontal = phoneEdge)) {
            if (countries.size >= 2) item(key = "|country") { countryPicker() }
            items(names, key = { it }) { g -> Chip(g.removePrefix("★ "), g == filter, compact = true, icon = if (g.startsWith("★ ")) Icons.Filled.Star else null) { filter = g } }
        }
        checking?.let { (done, working) ->
            Row(Modifier.padding(horizontal = phoneEdge, vertical = 8.dp).fillMaxWidth().background(Palette.surface, RoundedCornerShape(16.dp)).padding(start = 16.dp, top = 6.dp, bottom = 6.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                    Text("Checked $done of $checkTotal channels · $working work", style = MaterialTheme.typography.bodyMedium, color = Palette.text, maxLines = 2)
                    PhoneProgress(done.toFloat() / checkTotal.coerceAtLeast(1), Modifier.padding(top = 8.dp))
                }
                Text("Stop", style = MaterialTheme.typography.labelLarge, color = Palette.accentText, modifier = Modifier.padding(start = 8.dp).card(RoundedCornerShape(50), focusScale = 1f) { checkJob?.cancel(); checking = null; healthVersion++ }
                    .padding(horizontal = 14.dp, vertical = 12.dp))
            }
        }
    }

    // On now, Starting soon and Tonight: programmes from the guide on the channels showing.
    // TVs and tablets: the compact channel list (categories · channels · preview), unless Cards is picked in Settings.
    // The channel list (filters · channels · channel panel; on phones the list with a panel from the bottom), unless
    // Cards is picked in Settings.
    if (io.github.sherazi5110.cloudstream.Settings.liveLayout != "cards") {
        val numbers = remember(all) { all.withIndex().associate { (i, c) -> c.key to (c.number.takeIf { it > 0 } ?: (i + 1)) } }
        val filters = remember(groups, favourites) { listOf("All") + (if (favourites.isNotEmpty()) listOf("★ Favourites") else emptyList()) + groups }
            .let { all -> remember(all) { all.distinct() } } // a playlist with its own group called "All" closed the app
        // The counts beside the filters are of the country showing, so they match the list.
        val merged = remember(all, country) { LiveTv.mergeSame(all.filter { country == null || it.country.equals(country, true) }) }
        val counts = remember(merged, favourites) {
            merged.flatMap { c -> c.groups.ifEmpty { listOf("Other") } }.groupingBy { it }.eachCount() +
                mapOf("All" to merged.size, "★ Favourites" to merged.count { it.key in favourites })
        }
        // Only the categories with channels in the country showing (Italy's 431 under Australia showed none).
        val shownFilters = remember(filters, counts, filter) { filters.filter { it == "All" || it == filter || (counts[it] ?: 0) > 0 } }
        // CH+ / CH− step through the list as shown (one row per channel): with the unmerged list they went to another
        // copy of the same channel.
        val listed = remember(shown) { LiveTv.mergeSame(shown) }
        if (!wide) {
            PhonePage(searching, header = { phoneHead(listOf("All", "★ Favourites") + shownFilters.filter { it != "All" && it != "★ Favourites" }) }) {
                PhoneLiveList(when {
                    query.isNotBlank() -> "Channels and programmes"
                    filter != "All" -> filter.removePrefix("★ ")
                    country != null -> LiveTv.countryName(country!!)
                    else -> "All channels"
                }, listed, favourites, { numbers[it.key] ?: 0 }, now, guideVersion, onPlay = { c -> LivePlayback.play(scope, c, listed) }, onMenu = { c -> holdFavourite(c) },
                    onFavourite = { c -> val adding = c.key !in favourites; LiveTv.toggleFavourite(c); favVersion++
                        App.toast(if (adding) "★ ${c.name} added to favourites" else "${c.name} removed from favourites") })
            }
            return
        }
        LiveChannelList(listed, shownFilters, counts, filter, { filter = it }, favourites, { numbers[it.key] ?: 0 }, now, guideVersion, { toolbar() }, countryPicker = if (countries.size >= 2) countryPicker else null,
            onPlay = { c -> LivePlayback.play(scope, c, listed) }, onMenu = { c -> holdFavourite(c) },
            onFavourite = { c -> val adding = c.key !in favourites; LiveTv.toggleFavourite(c); favVersion++
                App.toast(if (adding) "★ ${c.name} added to favourites" else "${c.name} removed from favourites") }, phone = !docked)
        return
    }
    val listings = remember(shown, now, guideVersion) { LiveListings.of(shown, now) }

    val cards: @Composable () -> Unit = { LazyVerticalGrid(
        if (wide) GridCells.Adaptive(220.dp) else GridCells.Adaptive(160.dp),
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = edge, end = edge, bottom = 32.dp + LocalBottomInset.current),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            banner?.let { c -> LiveBanner(c, all.indexOf(c) + 1, now, guideVersion, c.key in favourites, wide,
                onWatch = { LivePlayback.play(scope, c, shown.ifEmpty { all }) },
                onFavourite = { LiveTv.toggleFavourite(c); favVersion++ }) }
        }
        if (wide) item(span = { GridItemSpan(maxLineSpan) }) { toolbar() }
        if (wide) item(span = { GridItemSpan(maxLineSpan) }) { chipRow() }
        if (filter == "All" && query.isBlank()) listings.forEach { (title, items) ->
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    SectionTitle(title, Modifier.padding(top = 8.dp))
                    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                        uniqueItems(items, key = { "$title|${it.first.key}|${it.second.start}" }) { (c, p) ->
                            ProgrammeCard(c, p, now, Modifier.width(if (wide) 260.dp else 200.dp)) { LivePlayback.play(scope, c, shown) }
                        }
                    }
                }
            }
        }
        if (recent.isNotEmpty() && filter == "All" && query.isBlank()) {
            item(span = { GridItemSpan(maxLineSpan) }) { SectionTitle("Recently watched", Modifier.padding(top = 8.dp)) }
            uniqueItems(recent.take(if (wide) 5 else 4), key = { "recent|" + it.key }) { c ->
                ChannelCard(c, now, guideVersion + healthVersion, onFocus = { selected = c }, onLongClick = { holdFavourite(c) }) { LivePlayback.play(scope, c, all) }
            }
            item(span = { GridItemSpan(maxLineSpan) }) { SectionTitle(if (filter == "All") "All channels" else filter, Modifier.padding(top = 8.dp)) }
        }
        uniqueItems(shown, key = { it.key }) { c ->
            ChannelCard(c, now, guideVersion + healthVersion, onFocus = { selected = c }, onLongClick = { holdFavourite(c) }) { LivePlayback.play(scope, c, shown) }
        }
        if (shown.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
            EmptyState("No channels", if (query.isNotBlank()) "Nothing matches \"$query\"." else "This list is empty.", Modifier.fillMaxWidth())
        }
    } }
    if (wide) cards() else PhonePage(searching, header = { phoneHead(listOf("All", "★ Favourites") + groups) }) { cards() }
}

@Composable
private fun LiveBanner(c: LiveTv.Channel, number: Int, now: Long, guideVersion: Int, favourite: Boolean, wide: Boolean, onWatch: () -> Unit, onFavourite: () -> Unit) {
    val (cur, next) = remember(c, now, guideVersion) { LiveTv.nowNext(c, now) }
    val time = remember { DateFormat.getTimeInstance(DateFormat.SHORT) }
    Column(Modifier.fillMaxWidth().topSafe().padding(top = 20.dp, bottom = 8.dp)
        .background(Brush.horizontalGradient(listOf(Palette.accent.copy(alpha = 0.10f), Color.Transparent)), RoundedCornerShape(16.dp)).padding(if (wide) 8.dp else 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LiveBadge(label = LiveTv.webPage(c)?.let { "LIVE · ${it.uppercase()}" } ?: "LIVE")
            Text(listOfNotNull("Channel $number", c.groupLabel, "Region-locked".takeIf { c.regionLocked }).joinToString(" · "), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 10.dp))
        }
        Row(Modifier.padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            ChannelLogo(c, if (wide) 92.dp else 64.dp)
            Text(c.name, style = if (wide) MaterialTheme.typography.displayLarge else MaterialTheme.typography.displayMedium, maxLines = 2,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 18.dp))
        }
        if (cur != null) {
            val left = ((cur.stop - now) / 60_000).coerceAtLeast(0)
            Text("Now: ${cur.title}   ${time.format(Date(cur.start))} – ${time.format(Date(cur.stop))} · $left min left", style = MaterialTheme.typography.titleSmall)
            ProgressLine(progressOf(cur, now), Modifier.widthIn(max = 460.dp).padding(vertical = 8.dp))
            next?.let { Text("Next: ${it.title} · ${time.format(Date(it.start))}", style = MaterialTheme.typography.bodyMedium) }
        } else Text("No guide for this channel", style = MaterialTheme.typography.bodyMedium)
        Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PillButton("Watch live", Icons.Filled.PlayArrow, compact = !wide) { onWatch() }
            PillButton(if (favourite) "Favourite" else "Add to favourites", if (favourite) Icons.Filled.Star else Icons.Filled.StarBorder, primary = false, compact = !wide) { onFavourite() }
        }
    }
}

@Composable
private fun ChannelCard(c: LiveTv.Channel, now: Long, guideVersion: Int, onFocus: () -> Unit, onLongClick: () -> Unit, onClick: () -> Unit) {
    val cur = remember(c, now, guideVersion) { LiveTv.nowNext(c, now).first }
    val health = remember(c, guideVersion) { LiveTv.health(c) }
    val dead = health?.ok == false
    Column(Modifier.fillMaxWidth().alpha(if (dead) 0.5f else 1f).card(RoundedCornerShape(12.dp), onFocus = onFocus, onLongClick = onLongClick, selectFirst = true, onClick = onClick)
        .background(Palette.surface, RoundedCornerShape(12.dp))) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 8f).background(Brush.linearGradient(listOf(Palette.surfaceHigh, Palette.accent.copy(alpha = 0.18f)))),
            contentAlignment = Alignment.Center) {
            CardLogo(c, Modifier.fillMaxWidth(0.62f).fillMaxHeight(0.62f))
            LiveBadge(Modifier.align(Alignment.TopStart).padding(8.dp), LiveTv.webPage(c)?.let { "LIVE · ${it.uppercase()}" } ?: "LIVE")
            if (c.regionLocked) RegionBadge(Modifier.align(Alignment.BottomStart).padding(8.dp))
        }
        Column(Modifier.padding(10.dp)) {
            Text(c.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (dead) "Not working: ${health?.why ?: "no answer"}" else cur?.let { "Now: ${it.title}" } ?: (c.groupLabel ?: " "),
                style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (dead) Palette.muted else Color.Unspecified)
            if (cur != null) ProgressLine(progressOf(cur, now), Modifier.padding(top = 6.dp))
        }
    }
}

/**
 * A channel's menu (hold it down, or the remote's Menu key): favourites, hide, and [more] entries. A long OK opens it,
 * so letting go of that OK doesn't pick the first entry (freshOkOnly).
 */
@Composable
fun ChannelMenu(c: LiveTv.Channel, favourite: Boolean, onClose: () -> Unit, onFavourite: () -> Unit, onHide: () -> Unit,
                more: @Composable ChannelMenuScope.() -> Unit = {}) {
    SimpleDialog(c.name, onClose) {
        Column(Modifier.freshOkOnly()) {
            val scope = ChannelMenuScope(onClose)
            scope.item(if (favourite) "★  Remove from favourites" else "☆  Add to favourites", onFavourite)
            scope.item("⊘  Hide channel", onHide)
            scope.more()
        }
    }
}

class ChannelMenuScope(private val close: () -> Unit) {
    @Composable
    fun item(label: String, action: () -> Unit) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
            .card(RoundedCornerShape(10.dp)) { close(); action() }.background(Palette.surfaceHigh, RoundedCornerShape(10.dp))
            .padding(horizontal = 14.dp, vertical = 11.dp))
    }
}

/** A card's logo: as large as the card allows, else the channel's initials. */
@Composable
private fun CardLogo(c: LiveTv.Channel, modifier: Modifier) {
    val logo = rememberLogo(c)
    if (logo != null) LogoImage(logo, c.name, modifier, RoundedCornerShape(10.dp), 8.dp)
    else Text(c.name.filter { it.isLetterOrDigit() }.take(4).uppercase(), color = Color.White, fontWeight = FontWeight.Black, fontSize = 26.sp)
}

/** The guide's rows: what's on now, what starts in the next hour, and this evening (19:00 to midnight). */
internal object LiveListings {
    fun of(channels: List<LiveTv.Channel>, now: Long, max: Int = 20): List<Pair<String, List<Pair<LiveTv.Channel, LiveTv.Programme>>>> {
        if (!LiveTv.hasGuide()) return emptyList()
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = now }
        val evening = (cal.clone() as java.util.Calendar).apply { set(java.util.Calendar.HOUR_OF_DAY, 19); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0) }.timeInMillis
        val midnight = (cal.clone() as java.util.Calendar).apply { add(java.util.Calendar.DAY_OF_YEAR, 1); set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0) }.timeInMillis
        val onNow = mutableListOf<Pair<LiveTv.Channel, LiveTv.Programme>>()
        val soon = mutableListOf<Pair<LiveTv.Channel, LiveTv.Programme>>()
        val tonight = mutableListOf<Pair<LiveTv.Channel, LiveTv.Programme>>()
        for (c in channels) {
            if (onNow.size >= max && soon.size >= max && tonight.size >= max) break
            val progs = LiveTv.programmes(c, now, midnight)
            progs.firstOrNull { now in it.start until it.stop }?.let { if (onNow.size < max) onNow += c to it }
            progs.firstOrNull { it.start > now && it.start <= now + 3600_000L }?.let { if (soon.size < max) soon += c to it }
            progs.firstOrNull { it.start >= maxOf(evening, now + 3600_000L) && it.start < midnight }?.let { if (tonight.size < max) tonight += c to it }
        }
        return listOf("On now" to onNow, "Starting soon" to soon.sortedBy { it.second.start }, "Tonight" to tonight.sortedBy { it.second.start })
            .filter { it.second.isNotEmpty() }
    }
}

/** One programme in the On now / Starting soon / Tonight rows: its title, the channel and the time. */
@Composable
private fun ProgrammeCard(c: LiveTv.Channel, p: LiveTv.Programme, now: Long, modifier: Modifier, onClick: () -> Unit) {
    val time = remember { DateFormat.getTimeInstance(DateFormat.SHORT) }
    val live = now in p.start until p.stop
    Column(modifier.card(RoundedCornerShape(12.dp), selectFirst = true, onClick = onClick).background(Palette.surface, RoundedCornerShape(12.dp)).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChannelLogo(c, 30.dp)
            Text(c.name, style = MaterialTheme.typography.labelMedium, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(p.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        Text(if (live) "Now · ${((p.stop - now) / 60_000).coerceAtLeast(1)} min left" else time.format(Date(p.start)) + " – " + time.format(Date(p.stop)),
            style = MaterialTheme.typography.bodySmall, color = Palette.muted)
        if (live) ProgressLine(progressOf(p, now), Modifier.padding(top = 6.dp))
    }
}
