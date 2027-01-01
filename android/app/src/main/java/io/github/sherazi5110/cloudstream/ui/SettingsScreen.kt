// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package io.github.sherazi5110.cloudstream.ui

import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.unit.sp
import androidx.compose.ui.input.key.key
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import io.github.sherazi5110.cloudstream.Music
import androidx.compose.ui.input.key.type

import androidx.compose.ui.input.key.onPreviewKeyEvent

import androidx.compose.ui.layout.boundsInRoot

import androidx.compose.ui.layout.onGloballyPositioned

import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Sync
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.sherazi5110.cloudstream.App
import io.github.sherazi5110.cloudstream.DnsProvider
import io.github.sherazi5110.cloudstream.LiveTv
import io.github.sherazi5110.cloudstream.Metadata
import io.github.sherazi5110.cloudstream.MdbList
import io.github.sherazi5110.cloudstream.Network
import io.github.sherazi5110.cloudstream.PluginManager
import io.github.sherazi5110.cloudstream.Profiles
import io.github.sherazi5110.cloudstream.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Section(val title: String, val text: String, val icon: ImageVector) {
    EXTENSIONS("Extensions", "Repositories, Stremio add-ons", Icons.Filled.Extension),
    PROVIDERS("Providers", "Languages, media types, extension updates, test all", Icons.Filled.Language),
    GENERAL("General", "Downloads, site addresses, GitHub proxy", Icons.Filled.Tune),
    REMOTE("Phone remote", "Control the app from your phone", Icons.Filled.PhoneAndroid),
    BACKUP("Updates and backup", "App updates, back up and restore", Icons.Filled.Backup),
    PROFILES("Profiles", "Who's watching, kids, adult content", Icons.Filled.People),
    APPEARANCE("Appearance", "Theme, accent colour, layout", Icons.Filled.Palette),
    PLAYER("Player", "Sources, quality, subtitles, audio", Icons.Filled.PlayCircle),
    LIVETV("Live TV", "M3U playlists, Xtream Codes, guides", Icons.Filled.LiveTv),
    MUSIC("Music", "Playback, sound, sleep timer and charts", Icons.Filled.MusicNote),
    YOUTUBE("YouTube", "Phone or TV look", Icons.Filled.SmartDisplay),
    WETRAKR("WeTrakr sync", "Mark what you watch on WeTrakr", Icons.Filled.Sync),
    TRACKING("Tracking", "AniList, MyAnimeList, Simkl", Icons.Filled.Sync),
    HIDDEN("Hidden content", "Titles you hid, with Restore", Icons.Filled.VisibilityOff),
    METADATA("Metadata & integrations", "TMDB, IMDb ratings, AniList, debrid, torrents", Icons.Filled.Star),
    NETWORK("Network", "DNS over HTTPS, cookies", Icons.Filled.Public),
    LOGS("App logs", "What the app recorded, to copy or share", Icons.Filled.BugReport),
    ABOUT("About", "Version, donate, Telegram", Icons.Filled.Info),
}

/** What Settings search finds: each setting's name (and words people may type for it) → its section. */
internal val settingsIndex: List<Pair<String, Section>> = listOf(
    Section.PROFILES to "Who's watching|Profiles|Start|Kids|Adult content|PIN|Lock",
    Section.HIDDEN to "Hidden titles|Restore hidden",
    Section.APPEARANCE to "Theme|Themes|Background|Wallpaper|Accent colour|Second colour|Effects|Poster size|App language|Language|Logo|Layout|Text size|Home|Hero slider|Tabs|Memory use|Pictures|Dark mode|Tablet layout",
    Section.PLAYER to "When you press Play|Autoplay|Language, quality and subtitles|Preferred language|Quality on top|Play next episode|Player engine|VLC|ExoPlayer|ExoPlayer add-ons|Buffering|Playback|Skip intro|Skip buttons|Preferred quality|Finding sources|HDR|Wait for sources|Audio language|Subtitles|Subtitle language|Online subtitles|OpenSubtitles|Subtitle style|Subtitle size|Subtitle height|Subtitle colour|Sound|Volume boost|Equalizer|Picture|Rotation|Picture size|Zoom|Fit Fill Stretch",
    Section.LIVETV to "Live TV layout|Add a source|M3U playlist|Xtream Codes|TV guide|EPG|Free channels by country|Live TV options",
    Section.MUSIC to "Charts|Music country|Music languages|Background play|Keep music playing|Music quality|Audio quality|Autoplay|Track transition|Fade|Lyrics animation|Lyrics transition|Playback speed|Music equalizer|Music volume boost|Sleep timer|Music setup",
    Section.YOUTUBE to "YouTube look|Phone or TV look|Quality on Wi-Fi|Quality on mobile data|YouTube playing|YouTube speed|YouTube sign in",
    Section.WETRAKR to "WeTrakr sync|WeTrakr",
    Section.TRACKING to "Tracking|AniList|MyAnimeList|MAL|Simkl|Trakt",
    Section.METADATA to "Debrid service|Cloud library|Prepare links|Torrent results|Only cached|Real-Debrid|TorBox|AllDebrid|Premiumize|Torrents|Torrent streaming|Magnet|AI subtitle translation|Translate subtitles|API key|Live subtitles|Speech to text|MDBList|TMDB|IMDb ratings|Metadata cache|Use metadata",
    Section.NETWORK to "DNS over HTTPS|DNS|Cookies|Cloudflare",
    Section.REMOTE to "Phone remote|Remote|Control from phone|Web remote|QR code",
    Section.LOGS to "App logs|Logs|Copy logs|Share logs|Bug report",
    Section.ABOUT to "About|Version|Source code|Credits|Licence",
    Section.PROVIDERS to "Extension languages|Preferred media|Media types|Extension updates|Test all extensions|Providers",
    Section.GENERAL to "Downloads|Download folder|Connections per download|Network blocks|Site addresses|Clone site|GitHub proxy",
    Section.BACKUP to "App updates|Check for updates|Backup file|Back up|Restore|Google Drive backup|Cloud backup|Sync",
    Section.EXTENSIONS to "Extensions|Repositories|Stremio add-ons|Your websites",
).flatMap { (s, names) -> names.split('|').map { it to s } }

/** Settings search: names that start with or contain every typed word, best first; section names too. */
internal fun searchSettings(query: String): List<Pair<String, Section>> {
    val words = query.lowercase().split(' ').filter { it.isNotBlank() }
    if (words.isEmpty()) return emptyList()
    fun hits(t: String) = words.all { w -> t.lowercase().contains(w) }
    val bySection = Section.entries.filter { hits(it.title + " " + it.text) }.map { it.title to it }
    val byName = settingsIndex.filter { hits(it.first) }.sortedBy { if (it.first.lowercase().startsWith(words[0])) 0 else 1 }
    return (bySection + byName).distinctBy { it.first.lowercase() + it.second }.take(30)
}

/** Settings (the "More" tab on phones): sections in a list; on wide screens the section shows beside it. */
@Composable
fun SettingsScreen() = TvCalmScroll { SettingsScreenContent() }

/**
 * TV: Settings scrolls only when what's selected would leave the screen. Android TV's own rule places every request
 * at a fixed point, and a text box asks twice (the box, then its cursor), so the page bounced while typing.
 */
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun TvCalmScroll(content: @Composable () -> Unit) {
    if (isTv) androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides MinimalScroll) { content() }
    else content()
}

@Composable
private fun SettingsScreenContent() {
    if (!isWide) { PhoneSettings(); return }
    var selected by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(Section.PROFILES) }
    // Back inside a section goes to the section list first (it used to leave Settings for Home at once).
    val selectedRow = remember { androidx.compose.ui.focus.FocusRequester() }
    val (content, list) = backToHeaderPair(selectedRow)
    // TV: opening Settings (the gear at the top) selects the open section in the list on the left; the selection
    // stayed on the gear, and it took several presses to reach the list. Not when Back returns to its own place.
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (isTv && !FocusKeeper.returning) runCatching { kotlinx.coroutines.delay(50); selectedRow.requestFocus() }
    }
    Row(Modifier.fillMaxSize().topSafe()) {
        Column(list.width(300.dp).fillMaxHeight()
            .verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Settings", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(bottom = 12.dp))
            var query by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
            androidx.compose.material3.OutlinedTextField(query, { query = it }, singleLine = true,
                modifier = Modifier.tvKeyboard().remoteStop().fillMaxWidth().padding(bottom = 8.dp),
                placeholder = { Text("Search settings") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = if (query.isNotEmpty()) ({ androidx.compose.material3.IconButton({ query = "" }) { Icon(Icons.Filled.Close, "Clear") } }) else null)
            fun open(s: Section) { if (s == Section.EXTENSIONS) Nav.select(Tab.EXTENSIONS) else selected = s }
            if (query.isNotBlank()) {
                val found = remember(query) { searchSettings(query) }
                if (found.isEmpty()) Text("Nothing in Settings matches \"${query.trim()}\"", style = MaterialTheme.typography.bodyMedium,
                    color = Palette.muted, modifier = Modifier.padding(12.dp))
                found.forEach { (name, s) ->
                    Row(Modifier.fillMaxWidth().card(RoundedCornerShape(10.dp), focusScale = 1.02f) { open(s) }
                        .background(if (s == selected) Palette.accent.copy(alpha = 0.18f) else Color.Transparent, RoundedCornerShape(10.dp)).padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(s.icon, null, tint = Palette.muted)
                        Column(Modifier.weight(1f).padding(start = 14.dp)) {
                            Text(name, style = MaterialTheme.typography.titleMedium)
                            if (name != s.title) Text("in ${s.title}", style = MaterialTheme.typography.bodySmall, color = Palette.muted)
                        }
                    }
                }
            } else Section.entries.forEach { s ->
                val on = s == selected
                Row(
                    Modifier.fillMaxWidth().then(if (on) Modifier.focusRequester(selectedRow) else Modifier).card(RoundedCornerShape(10.dp), focusScale = 1.02f) {
                        open(s)
                    }.background(if (on) Palette.accent.copy(alpha = 0.18f) else Color.Transparent, RoundedCornerShape(10.dp)).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(s.icon, null, tint = if (on) Palette.accent else Palette.muted)
                    Text(s.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).padding(start = 14.dp))
                    if (s == Section.APPEARANCE && !io.github.sherazi5110.cloudstream.Extras.open) Icon(Icons.Filled.Lock, "Locked", tint = Palette.muted, modifier = Modifier.size(18.dp))
                }
            }
        }
        // TV: ↑/↓ move one line at a time inside the section (the usual search skipped lines).
        var area by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
        Column(content.weight(1f).fillMaxHeight()
            .onGloballyPositioned { area = it.boundsInRoot() }
            .onPreviewKeyEvent { e ->
                val k = e.nativeKeyEvent.keyCode
                isTv && e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown &&
                    (k == android.view.KeyEvent.KEYCODE_DPAD_DOWN || k == android.view.KeyEvent.KEYCODE_DPAD_UP) &&
                    area?.let { FocusKeeper.moveLine(k == android.view.KeyEvent.KEYCODE_DPAD_DOWN, it) } == true
            }
            .verticalScroll(rememberScrollState()).padding(24.dp).widthIn(max = 760.dp)) {
            Text(selected.title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(bottom = 12.dp))
            SectionContent(selected)
        }
    }
}

/** The phone's Settings: who's watching, Extensions, and the sections in groups; the field finds any setting by its name. */
@Composable
private fun PhoneSettings() {
    var query by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val edge = phoneEdge
    fun open(s: Section) { if (s == Section.EXTENSIONS) Nav.select(Tab.EXTENSIONS) else Nav.open(Screen.SettingsPage(s.name)) }
    val groups = listOf(
        "Sources" to listOf(Section.PROVIDERS, Section.METADATA),
        "Watching and listening" to listOf(Section.PLAYER, Section.LIVETV, Section.MUSIC, Section.YOUTUBE),
        "Personal" to listOf(Section.PROFILES, Section.APPEARANCE, Section.HIDDEN),
        "Sync and devices" to listOf(Section.WETRAKR, Section.TRACKING, Section.REMOTE),
        "App" to listOf(Section.GENERAL, Section.BACKUP, Section.NETWORK, Section.LOGS, Section.ABOUT),
    )
    // A section added later and left out above still shows.
    val rest = Section.entries - groups.flatMap { it.second }.toSet() - Section.EXTENSIONS
    PhonePage(Unit, header = { PhoneTitle("Settings", back = true) }) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = edge).padding(top = 4.dp, bottom = 20.dp + LocalBottomInset.current)) {
            PhoneField(query, { query = it }, "Search settings")
            if (query.isNotBlank()) {
                val found = remember(query) { searchSettings(query) }
                if (found.isEmpty()) Text("No setting matches. Try another word.", style = MaterialTheme.typography.bodyLarge, color = Palette.muted, modifier = Modifier.padding(vertical = 20.dp))
                else PhoneGroup(Modifier.padding(top = 16.dp)) { found.forEach { (name, s) -> SettingsRow(s.icon, name, if (name != s.title) "in ${s.title}" else s.text) { open(s) } } }
                return@Column
            }
            val me = ProfileUi.current
            Row(Modifier.padding(top = 16.dp).fillMaxWidth().card(RoundedCornerShape(20.dp), focusScale = 1f) { ProfileUi.picker = true }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(me.avatar, 56.dp)
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text(me.name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text("Switch profile", style = MaterialTheme.typography.bodyMedium)
                }
                Icon(PhoneIcons.Next, null, tint = Palette.muted, modifier = Modifier.size(20.dp))
            }
            val version by PluginManager.version.collectAsState()
            val installed = remember(version) { PluginManager.installed().size }
            val repositories = remember(version) { io.github.sherazi5110.cloudstream.RepositoryManager.getRepositories().size }
            val blue = Palette.extensionsCard
            Row(Modifier.padding(top = 14.dp).fillMaxWidth().card(RoundedCornerShape(20.dp), focusScale = 1f) { open(Section.EXTENSIONS) }
                .background(blue, RoundedCornerShape(20.dp)).padding(horizontal = 18.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(PhoneIcons.Extension, null, tint = Color.White, modifier = Modifier.size(28.dp))
                Column(Modifier.weight(1f).padding(start = 16.dp)) {
                    Text("Extensions", style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = Color.White)
                    Text(if (installed == 0 && repositories == 0) "Repositories, Stremio add-ons, Nuvio plugins"
                        else "$installed installed from $repositories ${if (repositories == 1) "repository" else "repositories"}", style = MaterialTheme.typography.bodyMedium, color = Color(0xFFDCE7FF))
                }
                Icon(PhoneIcons.Next, null, tint = Color.White, modifier = Modifier.size(20.dp))
            }
            (groups + listOfNotNull(rest.takeIf { it.isNotEmpty() }?.let { "More" to it })).forEach { (title, sections) ->
                Text(title, style = MaterialTheme.typography.labelLarge, color = Palette.muted, modifier = Modifier.padding(top = 22.dp, bottom = 8.dp, start = 4.dp))
                PhoneGroup { sections.forEach { s -> SettingsRow(s.icon, s.title, s.text, locked = s == Section.APPEARANCE && !io.github.sherazi5110.cloudstream.Extras.open) { open(s) } } }
            }
        }
    }
}

@Composable
private fun SettingsRow(icon: ImageVector, title: String, text: String, locked: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().card(RoundedCornerShape(14.dp), focusScale = 1f, onClick = onClick).padding(horizontal = 16.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Palette.accentText, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(text, style = MaterialTheme.typography.bodySmall)
        }
        Icon(if (locked) Icons.Filled.Lock else PhoneIcons.Next, if (locked) "Locked" else null, tint = Palette.muted, modifier = Modifier.size(18.dp))
    }
}

/** Portrait: one section on its own page. */
@Composable
fun SettingsPageScreen(screen: Screen.SettingsPage) {
    val section = Section.valueOf(screen.section)
    TvCalmScroll { Column(Modifier.fillMaxSize()) {
        BackBar(section.title)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = if (isWide) 16.dp else phoneEdge, vertical = 8.dp).padding(bottom = 16.dp)) { SectionContent(section) }
    } }
}

@Composable
private fun SectionContent(s: Section) {
    when (s) {
        Section.EXTENSIONS -> Unit
        Section.PROFILES -> ProfilesSection()
        Section.HIDDEN -> HiddenTitlesSection()
        Section.APPEARANCE -> if (io.github.sherazi5110.cloudstream.Extras.open) AppearanceSection()
            else { LockedAppearance(); LanguageChoice(); LayoutChoice(); TabsChoice(); MemoryChoice() }
        Section.PLAYER -> PlayerSection()
        Section.LIVETV -> LiveTvSection()
        Section.MUSIC -> MusicSettings()
        Section.YOUTUBE -> YouTubeSettings()
        Section.WETRAKR -> WeTrakrSection()
        Section.TRACKING -> TrackingSection()
        Section.METADATA -> MetadataSection()
        Section.NETWORK -> NetworkSection()
        Section.LOGS -> AppLogsSection()
        Section.ABOUT -> AboutSection()
        Section.PROVIDERS -> ProvidersSection()
        Section.GENERAL -> GeneralSection()
        Section.REMOTE -> PhoneRemoteSection()
        Section.BACKUP -> BackupSection()
    }
}

@Composable
internal fun Heading(text: String) = Text(text, style = MaterialTheme.typography.titleSmall, color = Palette.accentText,
    modifier = Modifier.padding(top = 20.dp, bottom = 8.dp))

@Composable
internal fun Hint(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 4.dp))

// ---------------------------------------------------------------- sections

@Composable
private fun ProfilesSection() {
    var version by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) { val off = Profiles.onChange { version++ }; onDispose { off() } }
    val all = remember(version) { Profiles.all() }
    all.forEach { p ->
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).card(RoundedCornerShape(10.dp), focusScale = 1.02f) { ProfileUi.editing = p }
            .background(Palette.surface, RoundedCornerShape(10.dp)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(p.avatar, 40.dp)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(p.name + if (p.id == ProfileUi.current.id) "  (you)" else "", style = MaterialTheme.typography.titleMedium)
                Text(listOfNotNull("Kids".takeIf { p.kids }, "PIN".takeIf { p.pin != null }).joinToString(" · ").ifBlank { "Grown-up" }, style = MaterialTheme.typography.bodySmall)
            }
            Icon(Icons.Filled.Edit, "Edit", tint = Palette.muted)
        }
    }
    PillButton("Add profile", Icons.Filled.Add, Modifier.padding(top = 8.dp), compact = true) { ProfileUi.creating = true }
    var ask by remember { mutableStateOf(Profiles.askOnStart) }
    Heading("Start")
    SwitchRow("Ask \"Who's watching?\" at start", "Only with more than one profile.", ask) { ask = it; Profiles.askOnStart = it }
    if (!ProfileUi.current.kids) {
        Heading("Adult content")
        var nsfw by remember(version) { mutableStateOf(Settings.showNsfw) }
        var confirm by remember { mutableStateOf(false) }
        SwitchRow("Show adult (NSFW) content", "For ${ProfileUi.current.name} only. Like the official app, adult (NSFW) extensions are hidden until this is on.", nsfw) { on ->
            if (!on) { Settings.showNsfw = false; nsfw = false; PluginManager.bumpVersion() } else confirm = true
        }
        if (confirm) SimpleDialog("Show adult content?", { confirm = false }, confirm = "Turn on", onConfirm = {
            confirm = false
            val enable = { Settings.showNsfw = true; nsfw = true; PluginManager.bumpVersion() }
            if (Profiles.hasParentPin) ProfileUi.pin = ProfileUi.PinRequest("Parent PIN", "Enter the parent PIN to allow adult content.", Profiles::checkParentPin) { enable() }
            else enable()
        }) { Text("Adult extensions and titles will show on Home, in Search and in Extensions for this profile.", style = MaterialTheme.typography.bodyMedium) }
    }
}

/** The app's font: each one is shown in itself. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun FontChoice() {
    val scope = rememberCoroutineScope()
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri: android.net.Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            withContext(Dispatchers.IO) { runCatching { AppFont.add(uri) } }
                .onSuccess { AppFont.useOwn() }.onFailure { App.toast(it.message ?: "Couldn't read that font") }
        }
    }
    fun choose() = runCatching { pick.launch(arrayOf("*/*")) }.onFailure { App.toast("This device has no file chooser") }
    Heading("Font")
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AppFont.Choice.entries.forEach { c ->
            val on = AppFont.choice == c; val empty = c == AppFont.Choice.OWN && AppFont.ownName == null
            val shape = RoundedCornerShape(14.dp)
            Column(Modifier.card(shape) { if (empty) choose() else AppFont.choose(c) }.background(if (on) Palette.accent.copy(alpha = 0.22f) else Palette.surfaceHigh, shape)
                .then(if (on) Modifier.border(2.dp, Palette.accent, shape) else Modifier).width(150.dp).padding(12.dp)) {
                Text(if (empty) "+" else "Aa \u0627\u0628\u062c 12", fontFamily = AppFont.family(c) ?: appOwnFont, fontSize = 20.sp, lineHeight = 28.sp, maxLines = 1, color = Palette.text)
                Text(if (c == AppFont.Choice.OWN) AppFont.ownName ?: "Your own font" else c.label, style = MaterialTheme.typography.labelMedium, fontFamily = appOwnFont, maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
    if (AppFont.ownName != null) Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PillButton("Choose another file", null, primary = false, compact = true) { choose() }
        PillButton("Remove it", null, primary = false, compact = true) { AppFont.removeOwn() }
    }
    Hint("Every font is sized to fit the app, so buttons and lists stay as they are. Your own: a .ttf or .otf file. Letters a font doesn't have come from the device.")
}

@Composable
private fun AppearanceSection() {
    var intro by remember { mutableStateOf(Settings.startupAnimation) }
    SwitchRow("Startup animation", "The short Stream Goat intro when the app opens (tap to skip).", intro) { intro = it; Settings.startupAnimation = it }
    Heading("Poster size")
    var posterSize by remember { mutableStateOf(Settings.posterSize) }
    ChoiceChips(listOf("small", "medium", "large"), { it.replaceFirstChar { c -> c.uppercase() } }, { it == posterSize }) {
        posterSize = it; Settings.posterSize = it; ScaleState.version++
    }
    Hint("Posters and cards on Home, Search, Discover and the other grids. Small fits more on the screen. Medium is the size from before 13.1.")
    var compactEps by remember { mutableStateOf(Settings.compactEpisodes) }
    SwitchRow("Compact episode cards", "Smaller episode cards on TVs and tablets, so more show at once. Off: the larger ones from before.", compactEps) {
        compactEps = it; Settings.compactEpisodes = it }
    if (isTv) {
        var okKeyboard by remember { mutableStateOf(Settings.keyboardOnOk) }
        SwitchRow("Keyboard opens on OK", "The keyboard opens when you press OK on a text box. Off: as soon as a text box is selected (restart the app).", okKeyboard) {
            okKeyboard = it; Settings.keyboardOnOk = it }
        var playIcon by remember { mutableStateOf(Settings.posterPlayIcon) }
        SwitchRow("Play icon on the selected poster", "A ▶ in the middle of the poster the remote is on, as before 13.1.", playIcon) {
            playIcon = it; Settings.posterPlayIcon = it }
    }
    LanguageChoice()
    FontChoice()
    ThemeSettings()
    Heading("Logo")
    // The goat: a rainbow, or the accent colour.
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf(true to "Rainbow", false to "Theme colour").forEach { (rainbow, name) ->
            val on = ThemeState.logoRainbow == rainbow
            Column(Modifier.card(RoundedCornerShape(14.dp)) { ThemeState.changeLogo(rainbow) }
                .background(if (on) Palette.accent.copy(alpha = 0.22f) else Palette.surfaceHigh, RoundedCornerShape(14.dp))
                .then(if (on) Modifier.border(2.dp, Palette.accent, RoundedCornerShape(14.dp)) else Modifier)
                .padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(64.dp).background(Color.Black, RoundedCornerShape(15.dp)), contentAlignment = Alignment.Center) {
                    GoatMark(Modifier.size(46.dp), rainbow = rainbow)
                }
                Text(name, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
    Hint("Each profile has its own look. The start animation and the offline goat follow the logo.")
    LayoutChoice()
    Heading("Home")
    var slider by remember { mutableStateOf(Settings.heroSlider) }
    SwitchRow("Banner turns through the top titles on its own", "Off: it stays put; you can still turn it with ◀ ▶ or a swipe.", slider) { slider = it; Settings.heroSlider = it }
    var spoiler by remember { mutableStateOf(Settings.antiSpoiler) }
    SwitchRow("Anti-spoiler", "Hide pictures and descriptions of episodes you haven't watched.", spoiler) { spoiler = it; Settings.antiSpoiler = it }
    TabsChoice()
    MemoryChoice()
}

/** The language of the app's own words. */
@Composable
private fun LanguageChoice() {
    Heading("Language")
    ChoiceChips(io.github.sherazi5110.cloudstream.I18n.languages.keys.toList(), { io.github.sherazi5110.cloudstream.I18n.languages.getValue(it) },
        { it == Settings.appLanguage }) { io.github.sherazi5110.cloudstream.I18n.change(it) }
    Hint("The app's own words. Titles, plots and extension names come from the extensions.")
}

/** Phone or TV layout, and the text size. */
@Composable
private fun LayoutChoice() {
    Heading("Layout")
    var layout by remember { mutableStateOf(Settings.layout) }
    val auto = if (App.detectTv()) "TV" else "Phone"
    ChoiceChips(listOf("auto", "phone", "tv"), { when (it) { "tv" -> "TV (remote)"; "phone" -> "Phone (touch)"; else -> "Automatic ($auto)" } }, { it == layout }) {
        layout = it; Settings.layout = it
    }
    Hint("Phone/TV changes how the app reacts to touch and the remote; it applies when the app restarts. Landscape screens always get the side rail.")
    Heading("Text size")
    ChoiceChips(listOf(0.85f, 1f, 1.15f, 1.3f), { when (it) { 0.85f -> "Small"; 1f -> "Default"; 1.15f -> "Large"; else -> "Largest" } },
        { it == TextSize.scale }) { TextSize.scale = it; Settings.textScale = it }
}

/** Which tabs show. */
@Composable
private fun TabsChoice() {
    Heading("Tabs")
    var yt by remember { mutableStateOf(io.github.sherazi5110.cloudstream.Settings.showYouTube) }
    SwitchRow("YouTube tab", "YouTube without ads, inside the app. Off hides the tab.", yt) {
        yt = it; io.github.sherazi5110.cloudstream.Settings.showYouTube = it
        if (!it && Nav.tab == Tab.YOUTUBE) Nav.select(Tab.HOME)
    }
    var live by remember { mutableStateOf(io.github.sherazi5110.cloudstream.Settings.showLiveTv) }
    SwitchRow("Live TV tab", "Off hides the tab (your sources and favourites stay).", live) {
        live = it; io.github.sherazi5110.cloudstream.Settings.showLiveTv = it
        if (!it && Nav.tab == Tab.LIVE) Nav.select(Tab.HOME)
    }
    var music by remember { mutableStateOf(io.github.sherazi5110.cloudstream.Settings.showMusic) }
    SwitchRow("Music tab", "Off hides the tab (your playlists and liked songs stay).", music) {
        music = it; io.github.sherazi5110.cloudstream.Settings.showMusic = it
        if (!it && Nav.tab == Tab.MUSIC) Nav.select(Tab.HOME)
    }
    var podcasts by remember { mutableStateOf(io.github.sherazi5110.cloudstream.Settings.showPodcasts) }
    SwitchRow("Podcasts tab", "Off hides the tab (the podcasts you follow stay).", podcasts) {
        podcasts = it; io.github.sherazi5110.cloudstream.Settings.showPodcasts = it
        if (!it && Nav.tab == Tab.PODCASTS) Nav.select(Tab.HOME)
    }
    var sports by remember { mutableStateOf(io.github.sherazi5110.cloudstream.Settings.showSports) }
    SwitchRow("Sports tab", "Off hides the tab (and stops its scores from loading).", sports) {
        sports = it; io.github.sherazi5110.cloudstream.Settings.showSports = it
        if (!it && Nav.tab == Tab.SPORTS) Nav.select(Tab.HOME)
    }
}

/** How much memory the app allows itself. */
@Composable
private fun MemoryChoice() {
    // How much memory the app allows itself: TV sticks and 1–2 GB phones stay smooth on Saver.
    Heading("Memory use")
    var memMode by remember { mutableStateOf(Settings.memoryMode) }
    val mem = io.github.sherazi5110.cloudstream.Memory
    ChoiceChips(listOf("") + io.github.sherazi5110.cloudstream.Memory.Level.entries.map { it.name },
        { if (it.isEmpty()) "Automatic (${mem.automatic.label})" else io.github.sherazi5110.cloudstream.Memory.Level.valueOf(it).label }, { it == memMode }) {
        memMode = it; Settings.memoryMode = it; mem.trim(deep = true)
    }
    Hint(when (mem.level) {
        io.github.sherazi5110.cloudstream.Memory.Level.SAVER -> "Saver (light mode): fewer pictures and titles kept in memory, a small video buffer, extensions load two at a time, no blur, no film grain or focus animation, the banner doesn't slide and loads only the title in front, and Home's background picture changes without a fade. For TV sticks and phones with 1–2 GB."
        io.github.sherazi5110.cloudstream.Memory.Level.BALANCED -> "Balanced: for devices with 3–4 GB."
        io.github.sherazi5110.cloudstream.Memory.Level.PERFORMANCE -> "Performance: keeps more in memory for faster scrolling and going back. For devices with 6 GB or more."
    } + " This device has ${if (mem.deviceMb > 0) "%.1f GB".format(mem.deviceMb / 1024.0) else "unknown"} RAM. Some changes apply after a restart.")
    var usage by remember { mutableStateOf("Stream Goat is using ${mem.usedMb()} MB of ${mem.maxMb()} MB it may use.") }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(usage, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        PillButton("Free memory now", null, primary = false, compact = true) {
            mem.trim(deep = true); System.gc()
            usage = "Stream Goat is using ${mem.usedMb()} MB of ${mem.maxMb()} MB it may use."
        }
    }

    Heading("Pictures")
    var lowRes by remember { mutableStateOf(Settings.lowResImages) }
    ChoiceChips(listOf<Boolean?>(null, true, false), { when (it) { null -> "Automatic"; true -> "Low resolution"; false -> "Full resolution" } }, { it == lowRes }) {
        lowRes = it; Settings.lowResImages = it; io.github.sherazi5110.cloudstream.Images.clearCache()
    }
    Hint("Low resolution loads smaller posters and backdrops and keeps them in less memory: smoother on old or low-memory phones and TVs, and less data." +
        if (io.github.sherazi5110.cloudstream.Images.lowMemoryDevice) " Automatic uses it on this device." else " Automatic uses it only on low-memory devices.")
    var cacheMb by remember { mutableStateOf(Settings.imageCacheMb) }
    Text("Picture cache on storage", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
    ChoiceChips(listOf(0, 100, 250, 500, 1000), { if (it == 0) "None" else if (it >= 1000) "1 GB" else "$it MB" }, { it == cacheMb }) {
        cacheMb = it; Settings.imageCacheMb = it; App.toast("Applies when the app restarts")
    }
    PillButton("Clear picture cache", null, primary = false, compact = true) { io.github.sherazi5110.cloudstream.Images.clearCache(); App.toast("Picture cache cleared") }
}

@Composable
private fun PlayerSection() {
    Heading("When you press Play")
    var playStart by remember { mutableStateOf(Settings.playStart) }
    ChoiceChips(listOf("CHOOSE", "LANGUAGE", "BEST"), { when (it) { "BEST" -> "Start the best source"; "LANGUAGE" -> "Start in my language"; else -> "Let me choose the source" } }, { it == playStart }) {
        playStart = it; Settings.playStart = it
    }
    var audio by remember { mutableStateOf(Settings.audioLanguage) }
    Hint(when (playStart) {
        "BEST" -> "The first source in the order below starts by itself; Sources in the player lists the others."
        "LANGUAGE" -> if (audio.isBlank()) "Choose your language below: until then the sources open." else
            "A source in your language starts by itself. When none says it's in your language, the sources open."
        else -> "The sources open: pick one, or look in your other extensions and add-ons."
    } + " The next episode goes on by itself with the same source.")
    Heading("Language, quality and subtitles")
    PreferredLanguages("Language", audio, "Any") { audio = it; Settings.audioLanguage = it }
    Hint("Sources in your first language are at the top, then your second. In a source with several audio tracks your first language is picked, else your second.")
    var quality by remember { mutableStateOf(Settings.preferredQuality) }
    Text("Quality on top", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 12.dp))
    ChoiceChips(listOf(0, 2160, 1440, 1080, 720, 480), { when (it) { 0 -> "Best"; 2160 -> "4K"; else -> "${it}p" } }, { it == quality }) { quality = it; Settings.preferredQuality = it }
    Hint(if (quality == 0) "The highest quality comes first." else "${if (quality == 2160) "4K" else "${quality}p"} comes first, then lower qualities" + (if (quality == 2160) "." else ", then higher ones."))
    var subStart by remember { mutableStateOf(Settings.subtitleStart) }
    var subs by remember { mutableStateOf(Settings.subtitleLanguage) }
    Text("Subtitles when a video starts", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 12.dp))
    ChoiceChips(listOf("OFF", "LANGUAGE", "VIDEO"), { when (it) { "OFF" -> "Off"; "LANGUAGE" -> "In my language"; else -> "As the video has them" } }, { it == subStart }) {
        subStart = it; Settings.subtitleStart = it
        // Something to begin with: the device's language.
        if (it == "LANGUAGE" && subs.isBlank()) { subs = java.util.Locale.getDefault().language.ifBlank { "en" }; Settings.subtitleLanguage = subs }
    }
    if (subStart == "LANGUAGE") {
        PreferredLanguages("Subtitles", subs, "None") { subs = it; Settings.subtitleLanguage = it }
        var online by remember { mutableStateOf(Settings.subtitleOnline) }
        SwitchRow("Find them online when the source has none", "Searches OpenSubtitles for your languages, in the same order.", online) { online = it; Settings.subtitleOnline = it }
    }
    Hint("What you pick while watching a series is kept for its next episodes.")
    Heading("Player engine")
    Hint("Which player plays each kind of source. ExoPlayer is the official CloudStream app's player (extensions are made for it); " +
        "VLC plays almost anything. If one can't play a source, the other is tried before another source. You can also switch while watching (the player's engine button).")
    var ask by remember { mutableStateOf(Settings.askEngine) }
    SwitchRow("Ask every time", "When a video starts, choose which player plays it.", ask) { ask = it; Settings.askEngine = it }
    io.github.sherazi5110.cloudstream.player.PlayerSource.entries.forEach { src ->
        var pick by remember { mutableStateOf(Settings.engineFor(src.key)) }
        Text(src.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
        ChoiceChips(io.github.sherazi5110.cloudstream.player.EngineKind.entries.map { it.name }, { n ->
            io.github.sherazi5110.cloudstream.player.EngineKind.valueOf(n).label }, { it == pick }) {
            pick = it; Settings.setEngineFor(src.key, it)
        }
    }
    Heading("ExoPlayer add-ons")
    val modes = listOf("AUTO", "ON", "OFF")
    fun modeName(m: String) = when (m) { "AUTO" -> "Auto"; "ON" -> "On"; else -> "Off" }
    var ffv by remember { mutableStateOf(Settings.ffmpegVideo) }
    Text("FFmpeg video decoding", style = MaterialTheme.typography.bodyMedium)
    ChoiceChips(modes, ::modeName, { it == ffv }) { ffv = it; Settings.ffmpegVideo = it }
    Hint(when (ffv) {
        "AUTO" -> "Videos the device can't play itself (MPEG-2, VC-1, DivX/Xvid, HEVC or AV1 on older devices) play through FFmpeg."
        "ON" -> "FFmpeg plays every video (decoded by the processor): for a device whose own decoder glitches. Uses more battery."
        else -> "Only the device's own decoders: videos it can't decode don't play in ExoPlayer (VLC still can)."
    })
    var ass by remember { mutableStateOf(Settings.assSubtitles) }
    Text("Anime subtitles (ASS/SSA, drawn by libass)", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
    ChoiceChips(modes, ::modeName, { it == ass }) { ass = it; Settings.assSubtitles = it }
    Hint(when (ass) {
        "AUTO" -> "Styled subtitles keep their fonts, colours, positions and effects, as in mpv and VLC; drawn at up to 1080p, and without animations on low-memory devices."
        "ON" -> "Styled subtitles keep their fonts, colours, positions and effects, at full resolution with all animations."
        else -> "Styled subtitles show as plain text in your Subtitle style."
    } + " Takes effect from the next video.")
    Heading("Buffering")
    var start by remember { mutableStateOf(Settings.startBufferMs) }
    Text("Load before playing (and after a jump)", style = MaterialTheme.typography.bodyMedium)
    ChoiceChips(listOf(1000, 1500, 3000, 5000, 10000), { if (it < 1500) "1 s (fastest start)" else "${it / 1000.0}".removeSuffix(".0") + " s" }, { it == start }) {
        start = it; Settings.startBufferMs = it
    }
    var ahead by remember { mutableStateOf(Settings.bufferAheadSec) }
    Text("Keep loading ahead", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
    ChoiceChips(listOf(30, 60, 180, 300, 600), { if (it < 60) "$it s" else "${it / 60} min" }, { it == ahead }) {
        ahead = it; Settings.bufferAheadSec = it
    }
    var mem by remember { mutableStateOf(Settings.bufferMemoryMb) }
    Text("Most memory for the buffer", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
    ChoiceChips(listOf(0, 32, 64, 128, 256, 512), { if (it == 0) "Automatic" else "$it MB" }, { it == mem }) {
        mem = it; Settings.bufferMemoryMb = it
    }
    Hint("On slow internet, load more ahead (3 or 5 minutes) and start a little later: the video pauses less. On an old or " +
        "low-memory device keep the memory small; the time ahead is cut to what fits (a 4K stream takes about 3 MB a second). " +
        "If a video keeps stopping to load, the player suggests a lower quality or another source.")
    Heading("Playback")
    var next by remember { mutableStateOf(Settings.autoPlayNext) }
    SwitchRow("Play the next episode automatically", "Counts down from the credits; Cancel stays on this episode", next) { next = it; Settings.autoPlayNext = it }
    var skipBtns by remember { mutableStateOf(Settings.skipButtons) }
    SwitchRow("Skip intro buttons (anime)", "Intro, recap and credits times from AniSkip", skipBtns) { skipBtns = it; Settings.skipButtons = it }
    var autoSkip by remember { mutableStateOf(Settings.autoSkip) }
    SwitchRow("Skip intros automatically (anime)", null, autoSkip) { autoSkip = it; Settings.autoSkip = it }
    Heading("Finding sources")
    var prepare by remember { mutableStateOf(Settings.prepareSources) }
    SwitchRow("Find sources before you press Play", "When a title's page opens, its sources are looked up in the background, so Play starts sooner. Found sources are kept for 20 minutes.", prepare) { prepare = it; Settings.prepareSources = it }
    Heading("HDR")
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val hdrTypes = remember { io.github.sherazi5110.cloudstream.Picture.screenHdrTypes(ctx as? android.app.Activity) }
    var hdr by remember { mutableStateOf(Settings.hdrOutput) }
    ChoiceChips(listOf("AUTO", "ON", "OFF"), { mapOf("AUTO" to "Auto", "ON" to "Always", "OFF" to "Off")[it]!! }, { it == hdr }) { hdr = it; Settings.hdrOutput = it }
    Hint(if (hdrTypes.isEmpty()) "This screen doesn't report HDR support, so HDR video is shown in standard colour." else
        "This screen shows ${hdrTypes.distinct().joinToString(", ")}. Auto: sources marked HDR or Dolby Vision play in HDR (pinch-to-zoom is off for them; the zoom modes still work).")
    Heading("Wait for sources")
    var timeout by remember { mutableStateOf(Settings.sourcesTimeoutSeconds) }
    ChoiceChips(listOf(30, 60, 90, 120), { "$it s" }, { it == timeout }) { timeout = it; Settings.sourcesTimeoutSeconds = it }
    Heading("Sound")
    var level by remember { mutableStateOf(Settings.levelAudio) }
    SwitchRow("Even out loud and quiet sounds", "Quieter music and explosions, clearer voices: good on TVs and at night. Also in the player's Audio menu.", level) {
        level = it; Settings.levelAudio = it
    }
    if (level) {
        var strength by remember { mutableStateOf(Settings.levelStrength) }
        Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1 to "Light", 2 to "Medium", 3 to "Strong").forEach { (v, name) ->
                Chip(name, strength == v) { strength = v; Settings.levelStrength = v }
            }
        }
    }
    Heading("Picture")
    var rotation by remember { mutableStateOf(Settings.playerOrientation) }
    if (!isTv) {
        Text("Rotation", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 4.dp))
        ChoiceChips(listOf("VIDEO", "LANDSCAPE", "PORTRAIT", "AUTO"), { mapOf("VIDEO" to "As the video", "LANDSCAPE" to "Landscape", "PORTRAIT" to "Portrait", "AUTO" to "As the device is held")[it]!! }, { it == rotation }) {
            rotation = it; Settings.playerOrientation = it
        }
    }
    var zoomMode by remember { mutableStateOf(Settings.playerZoom) }
    Text("Picture size", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
    ChoiceChips(io.github.sherazi5110.cloudstream.player.Zoom.entries.map { it.name }, { n -> io.github.sherazi5110.cloudstream.player.Zoom.valueOf(n).label }, { it == zoomMode }) {
        zoomMode = it; Settings.playerZoom = it
    }
    Hint("The player's resize button switches between Fit, Fill and Stretch with one tap.")
    Hint("Debrid services and torrent streaming are in Settings → Metadata & integrations.")
}

/**
 * Settings → Music: playback, sound, timer and the charts, each a row whose value changes with ‹ › (← / → on the
 * remote, or a tap), like a music player's own settings.
 */
@Composable
internal fun MusicSettings() {
    if (isTv) Text("LEFT / RIGHT TO CHANGE", style = MaterialTheme.typography.labelSmall, color = Palette.muted, letterSpacing = 1.5.sp,
        modifier = Modifier.padding(bottom = 4.dp))
    MusicHeading("PLAYBACK")
    var hq by remember { mutableStateOf(Settings.musicHighQuality) }
    StepRow("Audio quality", if (hq) "Best available" else "Up to 160 kbps: less data", listOf(true, false), hq, { if (it) "High" else "Normal" }) {
        hq = it; Settings.musicHighQuality = it
    }
    var auto by remember { mutableStateOf(Settings.musicAutoplay) }
    StepRow("Autoplay", "Starts a radio mix when the queue ends.", listOf(true, false), auto, { if (it) "On" else "Off" }) {
        auto = it; Settings.musicAutoplay = it
    }
    var bg by remember { mutableStateOf(Settings.musicBackground) }
    Box(Modifier.padding(vertical = 4.dp).background(Palette.pane(0.6f), RoundedCornerShape(16.dp)).border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
        .padding(start = 14.dp, end = 12.dp, top = 2.dp, bottom = 2.dp)) {
        SwitchRow("Keep music playing", "Music keeps playing while you use the rest of the app (it always does with the screen off). It pauses when a video starts.", bg) {
            bg = it; Settings.musicBackground = it
        }
    }
    var fade by remember { mutableStateOf(Settings.musicFade) }
    StepRow("Track transition", "A fade softens the join between songs.", listOf(0, 2, 4, 6, 8), fade, { if (it == 0) "Off" else "Fade $it s" }) {
        fade = it; Settings.musicFade = it; Music.applySound()
    }
    MusicHeading("LYRICS")
    var motion by remember { mutableStateOf(Settings.lyricsMotion) }
    StepRow("Lyrics animation", motion.about + " Urdu, Arabic and Persian go from right to left.", io.github.sherazi5110.cloudstream.LyricsMotion.entries, motion, { it.title }) {
        motion = it; Settings.lyricsMotion = it
    }
    LyricsPreview(motion)
    MusicHeading("SOUND")
    var speed by remember { mutableStateOf(Settings.musicSpeed) }
    StepRow("Playback speed", "Lyrics and progress follow the speed.", listOf(0.75f, 0.9f, 1f, 1.1f, 1.25f, 1.5f), speed,
        { (if (it == it.toInt().toFloat()) it.toInt().toString() else it.toString()) + "×" }) {
        speed = it; Settings.musicSpeed = it; Music.applySound()
    }
    val presets = remember { Music.equalizerPresets }
    var eq by remember { mutableStateOf(Settings.musicEq) }
    StepRow("Equalizer", "Applied to the music player.", listOf(-1) + presets.indices, eq, { if (it < 0) "Off" else presets.getOrNull(it) ?: "Off" }) {
        eq = it; Settings.musicEq = it; Music.applySound()
    }
    var boost by remember { mutableStateOf(Settings.musicBoost) }
    StepRow("Volume boost", "Plays music louder than the system volume allows.", listOf(100, 125, 150, 175, 200), boost, { "$it %" }) {
        boost = it; Settings.musicBoost = it; Music.applySound()
    }
    MusicHeading("TIMER")
    val left = Music.sleepAt.takeIf { it > 0 }?.let { ((it - System.currentTimeMillis()) / 60_000 + 1).coerceAtLeast(1) }
    StepRow("Sleep timer", if (left != null) "Pauses in about $left min." else "Pauses the music after the chosen time.",
        listOf(0, 15, 30, 45, 60, 90), listOf(0, 15, 30, 45, 60, 90).minByOrNull { kotlin.math.abs(it - (left ?: 0)) } ?: 0,
        { if (it == 0) "Off" else "$it min" }) {
        Music.sleepAt = if (it == 0) 0 else System.currentTimeMillis() + it * 60_000L
    }
    MusicHeading("CHARTS")
    MusicChoices()
    PillButton("Run the setup again", null, primary = false, compact = true, modifier = Modifier.padding(top = 10.dp)) {
        Settings.musicSetupDone = false; Nav.select(Tab.MUSIC)
    }
}

@Composable
private fun MusicHeading(text: String) = Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Palette.accentText,
    letterSpacing = 1.5.sp, modifier = Modifier.padding(top = 18.dp, bottom = 6.dp))

/** A setting with a few values: its name and what it does, then ‹ value ›. ← / → (or the arrows) change it; OK goes to the next. */
@Composable
internal fun <T> StepRow(title: String, text: String?, values: List<T>, value: T, label: (T) -> String, onChange: (T) -> Unit) {
    val i = values.indexOf(value).coerceAtLeast(0)
    fun step(d: Int) { if (values.isNotEmpty()) onChange(values[(i + d).mod(values.size)]) }
    val shape = RoundedCornerShape(16.dp)
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)
        .onPreviewKeyEvent { e ->
            if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (e.key) {
                // At either end the key goes on, so ← still reaches what's beside the row.
                androidx.compose.ui.input.key.Key.DirectionLeft -> if (i > 0) { onChange(values[i - 1]); true } else false
                androidx.compose.ui.input.key.Key.DirectionRight -> if (i < values.lastIndex) { onChange(values[i + 1]); true } else false
                else -> false
            }
        }
        .card(shape, focusScale = 1.01f) { step(1) }
        .background(Palette.pane(0.6f), shape).border(1.dp, Color.White.copy(alpha = 0.08f), shape)
        .padding(start = 18.dp, end = 10.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            text?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Palette.muted) }
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous", tint = Palette.muted,
            // Mouse and touch only: the row itself takes the remote (a focusable arrow showed no selection).
            modifier = Modifier.size(40.dp).clip(CircleShape).focusProperties { canFocus = false }.clickable { step(-1) }.padding(8.dp))
        Text(label(value), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Palette.accentText, maxLines = 1,
            modifier = Modifier.widthIn(min = 56.dp).background(Palette.accent.copy(alpha = 0.14f), RoundedCornerShape(50))
                .border(1.dp, Palette.accent.copy(alpha = 0.3f), RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 6.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next", tint = Palette.muted,
            modifier = Modifier.size(40.dp).clip(CircleShape).focusProperties { canFocus = false }.clickable { step(1) }.padding(8.dp))
    }
}

/** The country and song languages for Music's charts (Settings → Music, and Music's first-time setup). */
@Composable
internal fun MusicChoices() {
    var country by remember { mutableStateOf(Settings.musicCountry.ifBlank { java.util.Locale.getDefault().country.lowercase() }) }
    var langs by remember { mutableStateOf(Settings.musicLanguages) }
    var picking by remember { mutableStateOf(false) }
    Text("Your country", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 6.dp))
    Box {
        Chip("🌍 " + java.util.Locale("", country.uppercase()).getDisplayCountry(java.util.Locale.ENGLISH).ifBlank { country.uppercase() } + " ▾", true) { picking = true }
        androidx.compose.material3.DropdownMenu(picking, { picking = false }, Modifier.heightIn(max = 420.dp).freshOkOnly()) {
            java.util.Locale.getISOCountries().map { it to java.util.Locale("", it).getDisplayCountry(java.util.Locale.ENGLISH) }.sortedBy { it.second }.forEach { (cc, name) ->
                androidx.compose.material3.DropdownMenuItem(text = { Text(name) }, onClick = {
                    picking = false; country = cc.lowercase(); Settings.musicCountry = country
                })
            }
        }
    }
    Text("Song languages (pick one or more)", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
    ChoiceChips(io.github.sherazi5110.cloudstream.MusicCharts.languages.keys.toList(), { l -> langs.indexOf(l).takeIf { it >= 0 }?.let { "${it + 1}. $l" } ?: l }, { it in langs }) { l ->
        langs = if (l in langs) langs - l else langs + l
        Settings.musicLanguages = langs
    }
    Hint("Music's Home shows the top songs in your country, in each language and worldwide, from free public charts (Apple Music, Deezer). They play from YouTube.")
}

/** Settings → YouTube. */
@Composable
internal fun YouTubeSettings() {
    io.github.sherazi5110.cloudstream.yt.YtHidden.ids.size.takeIf { it > 0 }?.let { n ->
        Heading("Hidden videos")
        PillButton("Show the hidden videos again ($n)", null, primary = false, compact = true) { io.github.sherazi5110.cloudstream.yt.YtHidden.showAgain() }
    }
    var yt by remember { mutableStateOf(Settings.showYouTube) }
    SwitchRow("YouTube tab", "Off hides the tab.", yt) {
        yt = it; Settings.showYouTube = it
        if (!it && Nav.tab == Tab.YOUTUBE) Nav.select(Tab.HOME)
    }
    val qualities = listOf(0, 2160, 1440, 1080, 720, 480, 360, 240)
    val qName: (Int) -> String = { if (it == 0) "Auto" else "${it}p" }
    Heading("Quality on Wi-Fi")
    var wifi by remember { mutableStateOf(Settings.ytQualityWifi) }
    ChoiceChips(qualities, qName, { it == wifi }) { wifi = it; Settings.ytQualityWifi = it }
    Heading("Quality on mobile data")
    var data by remember { mutableStateOf(Settings.ytQualityData) }
    ChoiceChips(qualities, qName, { it == data }) { data = it; Settings.ytQualityData = it }
    Hint("The highest quality videos start at. Auto picks what your connection handles. You can still change it in the player.")
    Heading("Playing")
    var cc by remember { mutableStateOf(Settings.ytCaptions) }
    SwitchRow("Captions", "Turn captions on when a video has them.", cc) { cc = it; Settings.ytCaptions = it }
    var auto by remember { mutableStateOf(Settings.ytAutoplay) }
    SwitchRow("Autoplay", "Play the next video when one ends.", auto) { auto = it; Settings.ytAutoplay = it }
    Heading("Speed")
    var speed by remember { mutableStateOf(Settings.ytSpeed) }
    ChoiceChips(listOf(0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f), { if (it == 1f) "Normal" else "${it}x" }, { it == speed }) { speed = it; Settings.ytSpeed = it }
}

@Composable
private fun LiveTvSection() {
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) { val off = LiveTv.onChange { version++ }; onDispose { off() } }
    val sources = remember(version) { LiveTv.sources() }
    run {
        Heading("Layout")
        var layout by remember { mutableStateOf(Settings.liveLayout) }
        ChoiceChips(listOf("list", "cards"), { if (it == "cards") "Cards" else "Channel list" }, { it == layout || (it == "list" && layout == "guide") }) { layout = it; Settings.liveLayout = it }
        PillButton("Remote and mouse guide", null, primary = false, compact = true, modifier = Modifier.padding(top = 8.dp)) { RemoteHelp.show = true }
        Hint("Channel list: filters, channels, and the selected channel's guide for the next 24 hours. Cards: the channel cards and guide rows.")
    }
    if (sources.isEmpty()) Hint("No sources yet. Add an M3U playlist (with an optional XMLTV guide), an Xtream Codes login, or a Stremio add-on with TV channels.")
    sources.forEach { src ->
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).background(Palette.surface, RoundedCornerShape(10.dp)).padding(10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(src.name, style = MaterialTheme.typography.titleMedium)
                Text("${src.kind.label} · ${src.url}", style = MaterialTheme.typography.bodySmall, maxLines = 1)
            }
            androidx.compose.material3.Switch(src.enabled, onCheckedChange = { LiveTv.setEnabled(src.id, it) },
                colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = Palette.accent))
            IconAction(Icons.Filled.Delete, "Remove") { Confirm.ask("Remove ${src.name}?", "Its channels leave Live TV. You can add it again with its link.", "Remove") { LiveTv.remove(src.id) } }
        }
    }
    Heading("Add a source")
    var kind by remember { mutableStateOf(LiveTv.Kind.M3U) }
    var url by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var epg by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    // A playlist file on the device (downloaded .m3u / .m3u8): copied into the app, so it stays after the original moves.
    val context = androidx.compose.ui.platform.LocalContext.current
    val pickFile = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri: android.net.Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val display = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                        if (c.moveToFirst()) c.getString(0) else null
                    } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "playlist.m3u"
                    val base = display.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9 ._-]"), "_").ifBlank { "playlist" }
                    val dir = java.io.File(context.filesDir, "livetv-files").apply { mkdirs() }
                    val file = java.io.File(dir, "$base.m3u")
                    context.contentResolver.openInputStream(uri)!!.use { input -> file.outputStream().use { input.copyTo(it) } }
                    LiveTv.add(LiveTv.Kind.M3U, file.toURI().toString(), name.ifBlank { base }, epg)
                }
            }
            busy = false
            r.onSuccess { (src, n) -> App.toast("${src.name}: $n channels"); name = ""; epg = ""; version++ }
                .onFailure { App.toast(it.message ?: "Couldn't read that playlist file") }
        }
    }
    ChoiceChips(LiveTv.Kind.entries, { it.label }, { it == kind }) { kind = it }
    OutlinedTextField(url, { url = it }, singleLine = true, modifier = Modifier.tvKeyboard().remoteStop().fillMaxWidth().padding(top = 8.dp), label = {
        Text(when (kind) { LiveTv.Kind.M3U -> "Playlist address (.m3u)"; LiveTv.Kind.XTREAM -> "Server address"; LiveTv.Kind.STREMIO -> "Add-on manifest address" })
    })
    if (kind != LiveTv.Kind.STREMIO) OutlinedTextField(name, { name = it }, singleLine = true, modifier = Modifier.tvKeyboard().remoteStop().fillMaxWidth().padding(top = 8.dp), label = { Text("Name (optional)") })
    if (kind == LiveTv.Kind.M3U) OutlinedTextField(epg, { epg = it }, singleLine = true, modifier = Modifier.tvKeyboard().remoteStop().fillMaxWidth().padding(top = 8.dp), label = { Text("XMLTV guide address (optional)") })
    if (kind == LiveTv.Kind.XTREAM) {
        OutlinedTextField(user, { user = it }, singleLine = true, modifier = Modifier.tvKeyboard().remoteStop().fillMaxWidth().padding(top = 8.dp), label = { Text("Username") })
        OutlinedTextField(pass, { pass = it }, singleLine = true, modifier = Modifier.tvKeyboard().remoteStop().fillMaxWidth().padding(top = 8.dp), label = { Text("Password") },
            visualTransformation = PasswordVisualTransformation())
    }
    androidx.compose.foundation.layout.FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PillButton("Add", Icons.Filled.Add, compact = true) {
            if (url.isBlank() || busy) return@PillButton
            busy = true
            scope.launch {
                val r = withContext(Dispatchers.IO) { runCatching { LiveTv.add(kind, url, name, epg, user, pass) } }
                busy = false
                r.onSuccess { (src, n) -> App.toast("${src.name}: $n channels"); url = ""; name = ""; epg = ""; user = ""; pass = ""; version++ }
                    .onFailure { App.toast(it.message ?: "Couldn't add that source") }
            }
        }
        if (kind == LiveTv.Kind.M3U) PillButton("Choose a file", Icons.Filled.FolderOpen, primary = false, compact = true) {
            if (!busy) runCatching { pickFile.launch(arrayOf("*/*")) }.onFailure { App.toast("No file picker on this device") }
        }
        if (busy) Spinner(Modifier.padding(start = 12.dp).size(28.dp))
    }
    if (kind == LiveTv.Kind.M3U) Hint("Or choose a playlist file (.m3u, .m3u8) saved on this device.")
    // No typing with the remote: scan the QR code with a phone and paste the playlist link there.
    PillButton(if (isWide) "Add from phone (scan a QR code)" else "Add from phone", Icons.Filled.PhoneAndroid, Modifier.padding(top = 10.dp), primary = false, compact = true) {
        Nav.open(Screen.AddFromPhone)
    }
    if (kind == LiveTv.Kind.M3U && LiveTv.isIptvOrgIndex(url)) Hint("That's iptv-org's whole list: 10,000+ channels from every country, and many play only in " +
        "their own country or have stopped. Live TV opens on your country's channels from it, or add just one country below (smaller and quicker).")
    // iptv-org's free channels, one country at a time (its whole list is too big and mostly region-locked elsewhere).
    Heading("Free channels by country")
    var pickCountry by remember { mutableStateOf(LiveTv.homeCountry) }
    var countryMenu by remember { mutableStateOf(false) }
    val allCountries = remember {
        java.util.Locale.getISOCountries().map { it to LiveTv.countryName(it) }.sortedBy { it.second }
    }
    Hint("From iptv-org, the open list of publicly available channels. Region-locked channels from your own country play; dead links can be hidden with Check channels on the Live TV page.")
    androidx.compose.foundation.layout.FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box {
            PillButton(LiveTv.countryName(pickCountry) + " ▾", null, primary = false, compact = true) { countryMenu = true }
            androidx.compose.material3.DropdownMenu(countryMenu, { countryMenu = false }, Modifier.heightIn(max = 420.dp)) {
                (listOf(LiveTv.homeCountry to LiveTv.countryName(LiveTv.homeCountry) + " · your country") + allCountries).forEach { (code, label) ->
                    androidx.compose.material3.DropdownMenuItem(text = { Text(label) }, onClick = { pickCountry = code; countryMenu = false })
                }
            }
        }
        PillButton("Add its channels", Icons.Filled.Add, compact = true) {
            if (busy) return@PillButton
            busy = true
            scope.launch {
                val r = withContext(Dispatchers.IO) { runCatching { LiveTv.add(LiveTv.Kind.M3U, LiveTv.iptvOrgCountryUrl(pickCountry), "${LiveTv.countryName(pickCountry)} (iptv-org)") } }
                busy = false
                r.onSuccess { (src, n) -> App.toast("${src.name}: $n channels"); version++ }
                    .onFailure { App.toast(it.message ?: "Couldn't load that country's channels") }
            }
        }
    }
    Heading("Options")
    var home by remember { mutableStateOf(LiveTv.homeCountry) }
    var homeMenu by remember { mutableStateOf(false) }
    var hideLocked by remember { mutableStateOf(LiveTv.hideRegionLocked) }
    var autoCheck by remember { mutableStateOf(LiveTv.autoCheck) }
    SwitchRow("Check channels automatically", "When Live TV opens, the channels showing are tested in the background (each once a day), " +
        "and ones with broken links are hidden. A channel whose stream works but won't play is reported as a problem in the app instead.", autoCheck) { autoCheck = it; LiveTv.autoCheck = it }
    var hideBroken by remember { mutableStateOf(LiveTv.hideNotWorking) }
    SwitchRow("Hide channels that don't work", "Broken links found by the check, or that failed to play.", hideBroken) { hideBroken = it; LiveTv.hideNotWorking = it }
    SwitchRow("Hide region-locked channels", "Channels marked as playing only in their own country are left out, except ones from " +
        "${LiveTv.countryName(home)}.", hideLocked) { hideLocked = it; LiveTv.hideRegionLocked = it }
    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Your country", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Box {
            PillButton(LiveTv.countryName(home) + " ▾", null, primary = false, compact = true) { homeMenu = true }
            androidx.compose.material3.DropdownMenu(homeMenu, { homeMenu = false }, Modifier.heightIn(max = 420.dp)) {
                allCountries.forEach { (code, label) ->
                    androidx.compose.material3.DropdownMenuItem(text = { Text(label) }, onClick = { home = code; LiveTv.homeCountry = code; homeMenu = false })
                }
            }
        }
    }
    var daily by remember { mutableStateOf(LiveTv.refreshDaily) }
    SwitchRow("Refresh channel lists daily", "Otherwise they're kept until you refresh them on the Live TV page.", daily) { daily = it; LiveTv.refreshDaily = it }
    var kids by remember { mutableStateOf(LiveTv.allowKids) }
    SwitchRow("Live TV in kids profiles", "Only channels in children's groups.", kids) { kids = it; LiveTv.allowKids = it }
    var expired by remember { mutableStateOf(LiveTv.allowExpired) }
    SwitchRow("Play channels with an expired certificate", "Many public channels' servers let their security certificate run out. " +
        "When one fails for that reason it's tried again accepting it, if the certificate is otherwise genuine (right address, " +
        "trusted issuer). Only for Live TV streams.", expired) { expired = it; LiveTv.allowExpired = it }
    var plain by remember { mutableStateOf(LiveTv.retryPlain) }
    SwitchRow("Retry without encryption", "Off by default. When a playlist channel's secure (https) address fails, for example because its " +
        "server's certificate has expired, try the same address over plain http. Never used for Xtream logins. Over plain http someone " +
        "on your network could in theory change what you see.", plain) { plain = it; LiveTv.retryPlain = it }
}

@Composable
private fun MetadataSection() {
    DebridSettings()
    TorrentSettings()
    AiTranslationSettings()
    Heading("MDBList")
    var mdbKey by remember { mutableStateOf(Settings.mdblistKey) }
    androidx.compose.material3.OutlinedTextField(mdbKey, { mdbKey = it.trim(); Settings.mdblistKey = it.trim() }, singleLine = true,
        label = { Text("API key (optional)") }, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
        modifier = Modifier.tvKeyboard().remoteStop().fillMaxWidth())
    Hint("MDBList (mdblist.com) is a free site of movie and show lists (\"Trending this week\", \"Best horror\"…). Each list you add becomes a row on Home. " +
        "Easiest: add your free key (mdblist.com → sign in → Preferences → API key), then Browse lists and tap the ones you want. The key also shows lists you make on the site. Kept on this device only.")
    var links by remember { mutableStateOf(Settings.mdblistLinks.joinToString("\n")) }
    var browsing by remember { mutableStateOf(false) }
    PillButton("Browse lists", null, primary = true, compact = true, modifier = Modifier.padding(top = 4.dp)) { browsing = true }
    if (browsing) MdbBrowse({ browsing = false }) { link ->
        val now = Settings.mdblistLinks.map { it.trim() }.filter { it.isNotEmpty() }
        val next = if (link in now) now - link else now + link
        Settings.mdblistLinks = next; links = next.joinToString("\n")
    }
    // One list at a time: paste its link, Add; each added list has its own delete button.
    var newLink by remember { mutableStateOf("") }
    var linkError by remember { mutableStateOf<String?>(null) }
    fun addLink() {
        val found = Regex("(?:https?://)?(?:www\\.)?mdblist\\.com/lists/[^\\s]+").findAll(newLink).map { it.value.trim().trimEnd('/') }.toList()
        if (found.isEmpty()) { linkError = "That isn't a list link: it looks like https://mdblist.com/lists/user/list-name"; return }
        val now = Settings.mdblistLinks.map { it.trim() }.filter { it.isNotEmpty() }
        val next = now + found.map { if (it.startsWith("http")) it else "https://$it" }.filter { it !in now }
        Settings.mdblistLinks = next; links = next.joinToString("\n"); newLink = ""; linkError = null
    }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.OutlinedTextField(newLink, { newLink = it; linkError = null }, singleLine = true,
            label = { Text("Paste a list's link") }, placeholder = { Text("https://mdblist.com/lists/user/list-name") },
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { addLink() }), modifier = Modifier.tvKeyboard().remoteStop().weight(1f))
        PillButton("Add", Icons.Filled.Add, compact = true, modifier = Modifier.padding(start = 10.dp)) { addLink() }
    }
    linkError?.let { Hint(it) }
    val shownLinks = links.lines().map { it.trim() }.filter { it.isNotEmpty() }
    // Up and down change the order of the rows on Home.
    fun move(from: Int, to: Int) {
        val next = Settings.mdblistLinks.map { it.trim() }.filter { it.isNotEmpty() }.toMutableList()
        if (from !in next.indices || to !in next.indices) return
        next.add(to, next.removeAt(from))
        Settings.mdblistLinks = next; links = next.joinToString("\n")
    }
    shownLinks.forEachIndexed { index, link ->
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(link.substringAfter("/lists/").replace('/', ' ').replace('-', ' '), style = MaterialTheme.typography.bodyLarge,
                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (index > 0) IconAction(Icons.Filled.KeyboardArrowUp, "Move up") { move(index, index - 1) }
            if (index < shownLinks.lastIndex) IconAction(Icons.Filled.KeyboardArrowDown, "Move down") { move(index, index + 1) }
            IconAction(Icons.Filled.Delete, "Remove") {
                Confirm.ask("Remove this list?", "Its row leaves Home. You can add it again with its link.", "Remove") {
                    val next = Settings.mdblistLinks.map { it.trim() }.filter { it.isNotEmpty() && it != link }
                    Settings.mdblistLinks = next; links = next.joinToString("\n")
                }
            }
        }
    }
    Hint("Pick MDBList in Home's extension picker to see your lists, a row each. Opening a title searches all your extensions for it.")
    val checkScope = rememberCoroutineScope()
    var report by remember { mutableStateOf<List<String>?>(null) }
    PillButton("Check lists", null, primary = false, compact = true, modifier = Modifier.padding(top = 8.dp)) {
        report = listOf("Checking…")
        checkScope.launch {
            report = MdbList.check().map { r -> if (r.row != null) "✓ ${r.name}: ${r.row.items.size} titles" else "✗ ${r.name}: ${r.problem}" }
        }
    }
    report?.forEach { Hint(it) }
    val scope = rememberCoroutineScope()
    var key by remember { mutableStateOf(Metadata.tmdbKey) }
    var status by remember { mutableStateOf<String?>(null) }
    Hint("Add your free TMDB key (themoviedb.org → Settings → API) for ratings on posters, wide backdrops and title logos, cast with photos, trailers and similar titles. IMDb ratings (Cinemeta) and AniList scores need no key.")
    OutlinedTextField(key, { key = it.trim(); Metadata.tmdbKey = it.trim() }, singleLine = true, modifier = Modifier.tvKeyboard().remoteStop().fillMaxWidth().padding(top = 8.dp),
        label = { Text("TMDB API key (v3) or read access token (v4)") })
    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        PillButton("Test key", null, primary = false, compact = true) {
            status = "Testing…"
            scope.launch { status = Metadata.testKey(key) ?: "The key works." }
        }
        status?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 12.dp)) }
    }
    Heading("Use")
    var tmdb by remember { mutableStateOf(Metadata.tmdbEnabled) }
    SwitchRow("TMDB", null, tmdb) { tmdb = it; Metadata.tmdbEnabled = it }
    var posters by remember { mutableStateOf(Metadata.posterRatings) }
    SwitchRow("Ratings on posters", null, posters) { posters = it; Metadata.posterRatings = it }
    var art by remember { mutableStateOf(Metadata.artwork) }
    SwitchRow("Backdrops and title logos", null, art) { art = it; Metadata.artwork = it }
    var extras by remember { mutableStateOf(Metadata.extras) }
    SwitchRow("Cast, trailers and similar titles", null, extras) { extras = it; Metadata.extras = it }
    var cinemeta by remember { mutableStateOf(Metadata.cinemeta) }
    SwitchRow("IMDb ratings (Cinemeta)", null, cinemeta) { cinemeta = it; Metadata.cinemeta = it }
    var anilist by remember { mutableStateOf(Metadata.anilist) }
    SwitchRow("AniList scores for anime", null, anilist) { anilist = it; Metadata.anilist = it }
    var lang by remember { mutableStateOf(Metadata.language) }
    OutlinedTextField(lang, { lang = it.trim(); Metadata.language = it.trim() }, singleLine = true, modifier = Modifier.tvKeyboard().remoteStop().fillMaxWidth().padding(top = 8.dp),
        label = { Text("Language, e.g. en-US") })
    Heading("Cache")
    var stats by remember { mutableStateOf(Metadata.cacheStats()) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("${stats.first} entries · ${stats.second / 1024} KB", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        PillButton("Clear", Icons.Filled.Delete, primary = false, compact = true) { Metadata.clearCache(); stats = Metadata.cacheStats() }
    }
}

@Composable
private fun NetworkSection() {
    Heading("DNS over HTTPS")
    var dns by remember { mutableStateOf(Settings.dns) }
    ChoiceChips(DnsProvider.entries, { it.label }, { it == dns }) { dns = it; Settings.dns = it }
    var fallback by remember { mutableStateOf(Settings.dnsFallback) }
    SwitchRow("Fall back to system DNS", "When the resolver is slow or blocked.", fallback) { fallback = it; Settings.dnsFallback = it }
    var unblock by remember { mutableStateOf(io.github.sherazi5110.cloudstream.Settings.autoUnblock) }
    val working = remember(unblock) { io.github.sherazi5110.cloudstream.Unblock.active() }
    SwitchRow("Get past network blocks",
        "When a network (school, office, internet provider) blocks an extension's site by its name, that site alone is " +
            "looked up with a secure DNS, and the app goes back to normal when you change network. Not a VPN: it can't " +
            "get past every kind of block." + (if (unblock && working.isNotEmpty()) " Working around ${working.size} site(s) now." else ""),
        unblock) { unblock = it; io.github.sherazi5110.cloudstream.Settings.autoUnblock = it; if (!it) io.github.sherazi5110.cloudstream.Unblock.reset() }
    Hint("Applies when the app restarts. Helps when your network blocks some sites.")
    Heading("Cookies")
    var cookies by remember { mutableStateOf(Network.cookies.size) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("$cookies cookies stored", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        PillButton("Clear", Icons.Filled.Delete, primary = false, compact = true) { Confirm.ask("Clear cookies?", "Sites and extensions you signed in to will ask you to sign in again.", "Clear") { Network.cookies.clear(); cookies = 0 } }
    }
}

@Composable
private fun AboutSection() {
    val context = LocalContext.current
    val versionName = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: io.github.sherazi5110.cloudstream.BuildConfig.VERSION_NAME }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 12.dp)) {
        Logo(48.dp)
        Column(Modifier.padding(start = 12.dp)) {
            Text("Stream Goat", style = MaterialTheme.typography.headlineSmall)
            Text("Version ${versionName ?: "?"}", style = MaterialTheme.typography.bodySmall)
            Text("Created by Syed Ali Hamza", style = MaterialTheme.typography.bodyMedium, color = Palette.accentText)
        }
    }
    PillButton("Source code on GitHub", null, primary = false, compact = true) {
        com.lagradost.cloudstream3.CloudStreamApp.openBrowser("https://github.com/sherazi5110/stream-goat", context.findActivity())
    }
    PillButton("Join us on Reddit (r/StreamGoatplayer)", null, primary = false, compact = true, modifier = Modifier.padding(top = 8.dp)) {
        com.lagradost.cloudstream3.CloudStreamApp.openBrowser("https://www.reddit.com/r/StreamGoatplayer/", context.findActivity())
    }
    // Scan with a phone (on a TV there's no PayPal or Telegram app); tap or OK opens the link on this device.
    if (isWide) androidx.compose.foundation.layout.FlowRow(Modifier.padding(top = 16.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        QrCard("Donate with PayPal", "Support Stream Goat", PAYPAL_URL, "Donate")
        QrCard("Join us on Telegram", "News, test builds and help", TELEGRAM_URL, "Join")
    } else Row(Modifier.padding(top = 16.dp, bottom = 4.dp).fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        QrCard("Donate with PayPal", "Support Stream Goat", PAYPAL_URL, "Donate", Modifier.weight(1f).fillMaxHeight())
        QrCard("Join us on Telegram", "News, test builds and help", TELEGRAM_URL, "Join", Modifier.weight(1f).fillMaxHeight())
    }
    if (io.github.sherazi5110.cloudstream.Extras.open) Hint("Premium features are unlocked. Thank you for joining!")
    else PillButton("Unlock premium features (free)", Icons.Filled.Lock, primary = false, compact = true, modifier = Modifier.padding(top = 8.dp)) { ExtrasUi.ask() }
    // A problem without a crash: GitHub's new-issue page with the device and version filled in (a QR code on TVs).
    PillButton("Report a glitch or problem", null, primary = false, compact = true, modifier = Modifier.padding(top = 8.dp)) {
        // From Settings there's no screen to picture: the last steps say where it happened.
        io.github.sherazi5110.cloudstream.GlitchReport.draft = io.github.sherazi5110.cloudstream.GlitchReport.Draft(
            "Settings (reported from Settings → About)", io.github.sherazi5110.cloudstream.GlitchReport.steps(), null)
    }
    Hint(if (App.isTv) "Tip: to include a picture of a screen, choose Report a glitch in the profile menu (top right) or the player's top bar."
        else "Tip: to include a picture of a screen, shake the phone there, choose Report a glitch in the profile menu, or tap the bug button in the player.")
    if (!App.isTv) {
        var shake by remember { mutableStateOf(io.github.sherazi5110.cloudstream.Settings.shakeToReport) }
        SwitchRow("Shake to report a glitch", "A firm shake opens Report a glitch with a picture of the screen", shake) {
            shake = it; io.github.sherazi5110.cloudstream.Settings.shakeToReport = it
        }
    }
    Hint("© 2026–2027 Syed Ali Hamza: Stream Goat's own design, interface and code. Built on CloudStream and other free software, © their authors.")
    Hint("GPL-3.0. Extensions and their content come from third parties; this app hosts nothing.")
}

internal const val PAYPAL_URL = "https://www.paypal.com/qrcodes/p2pqrc/NA5XLSRVHXYHS"
internal const val TELEGRAM_URL = "https://t.me/+ImOETIeVhZtmMTFl"

/** A link as a QR code to scan with a phone, with its name under it; selecting it opens the link here. */
@Composable
private fun QrCard(title: String, text: String, url: String, action: String, modifier: Modifier = Modifier.width(210.dp)) {
    val context = LocalContext.current
    val qr = remember(url) { qrBitmap(url, 360).asImageBitmap() }
    val shape = RoundedCornerShape(16.dp)
    Column(modifier.card(shape, focusScale = 1.03f) {
            com.lagradost.cloudstream3.CloudStreamApp.openBrowser(url, context.findActivity())
        }.background(Palette.pane(0.6f), shape).border(1.dp, Color.White.copy(alpha = 0.08f), shape).padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        androidx.compose.foundation.Image(qr, title, (if (isWide) Modifier.size(170.dp) else Modifier.fillMaxWidth().aspectRatio(1f)).clip(RoundedCornerShape(10.dp)))
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 10.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = Palette.muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (!isWide) Spacer(Modifier.weight(1f))
        // Phones and tablets: a button to open the link here (scanning a code on your own screen isn't possible).
        if (!isTv) PillButton(action, null, compact = true, modifier = Modifier.padding(top = 10.dp)) {
            com.lagradost.cloudstream3.CloudStreamApp.openBrowser(url, context.findActivity())
        }
    }
}

/** Settings → Metadata & integrations → Torrents: off until the person has read what it means. */
@Composable
private fun TorrentSettings() {
    Heading("Torrents")
    var on by remember { mutableStateOf(io.github.sherazi5110.cloudstream.Torrents.enabled) }
    var asking by remember { mutableStateOf(false) }
    SwitchRow("Torrent streaming", "Plays torrent sources (Torrentio and other add-ons, magnet links) while they download. Off by default.", on) {
        if (it) asking = true else { on = false; io.github.sherazi5110.cloudstream.Torrents.enabled = false }
    }
    if (on) {
        var limit by remember { mutableStateOf(io.github.sherazi5110.cloudstream.Torrents.uploadLimitKb) }
        Text("Upload limit while watching", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
        ChoiceChips(listOf(50, 100, 500, 0), { if (it == 0) "No limit" else if (it >= 1000) "${it / 1000} MB/s" else "$it KB/s" }, { it == limit }) {
            limit = it; io.github.sherazi5110.cloudstream.Torrents.uploadLimitKb = it
        }
    }
    Hint("Faster and private: sign in to a debrid service above (Real-Debrid, TorBox, AllDebrid, Premiumize). Torrent sources " +
        "then play through it as ordinary links, with no torrenting on this device, and this switch can stay off.")
    if (asking) SimpleDialog("Turn on torrent streaming?", { asking = false }, confirm = "I understand, turn it on", onConfirm = {
        on = true; io.github.sherazi5110.cloudstream.Torrents.enabled = true; asking = false
    }) {
        Hint("While a torrent plays, this device downloads it from other people and also uploads parts of it to them; that's " +
            "how BitTorrent works. Your IP address is visible to everyone sharing the same torrent, and in many countries " +
            "copyright holders watch torrents for that. Many people use a VPN.")
        Hint("Only stream what you're allowed to. Uploading is limited (Upload limit, below), and the downloaded file is " +
            "deleted when you stop watching. A debrid service avoids all this (Debrid service, above).")
    }
}

private val languageCodes = listOf("en", "hi", "ur", "ar", "es", "fr", "de", "it", "pt", "tr", "ru", "ja", "ko", "zh", "ta", "te", "ml", "kn", "bn", "pa", "mr", "gu",
    "hr", "sr", "bs", "mk", "sl", "sq", "pl", "cs", "sk", "hu", "ro", "bg", "el", "nl", "sv", "no", "da", "fi", "uk", "fa", "he", "id", "ms", "vi", "th")

/** Your first and second language of a "hi,en" setting, each picked from a row; more, or rarer ones, can be typed. */
@Composable
internal fun PreferredLanguages(what: String, value: String, none: String, onChange: (String) -> Unit) {
    val name = { code: String -> io.github.sherazi5110.cloudstream.Engine.languageName(code) }
    val chosen = value.split(',').map { it.trim() }.filter { it.isNotBlank() }.distinctBy { name(it) }
    @Composable
    fun row(title: String, place: Int) {
        val now = chosen.getOrNull(place)
        // The one chosen when the page opened is near the start; the row doesn't jump as you pick.
        val codes = remember { (listOfNotNull(now?.takeIf { it in languageCodes }) + languageCodes).distinct() }
        val offered = codes.filter { c -> place == 0 || name(c) != name(chosen[0]) }
        Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 10.dp))
        androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 6.dp)) {
            item(key = "none") { Chip(if (place == 0) none else "None", now == null) { onChange(chosen.take(place).joinToString(",")) } }
            // One that was typed.
            if (now != null && offered.none { name(it) == name(now) }) item(key = "own") { Chip(name(now), true) { } }
            items(offered.size, key = { offered[it] }) { i ->
                val code = offered[i]
                Chip(name(code), now != null && name(now) == name(code)) {
                    // Picking the second as the first: they change places rather than being there twice.
                    val list = chosen.toMutableList()
                    val before = list.indexOfFirst { name(it) == name(code) }
                    if (before >= 0 && place < list.size) list[before] = list[place]
                    if (place < list.size) list[place] = code else list += code
                    onChange(list.distinctBy { name(it) }.joinToString(","))
                }
            }
        }
    }
    row("$what: first choice", 0)
    if (chosen.isNotEmpty()) row("$what: second choice", 1)
    if (chosen.size > 2) Hint("Then: " + chosen.drop(2).joinToString(", ") { name(it) })
    if (chosen.isNotEmpty()) OutlinedTextField(value, { onChange(it) }, singleLine = true, modifier = Modifier.tvKeyboard().remoteStop().fillMaxWidth().padding(top = 4.dp),
        label = { Text("More languages: type codes in order, e.g. hi,en,ta") })
}


/** AniList, MyAnimeList and Simkl ([io.github.sherazi5110.cloudstream.Trackers]): sign in, and what you watch is marked there. */
@Composable
private fun TrackingSection() {
    val T = io.github.sherazi5110.cloudstream.Trackers
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) { val off = T.onChange { version++ }; onDispose { off() } }
    var pin by remember { mutableStateOf<io.github.sherazi5110.cloudstream.Trackers.Pin?>(null) }
    Hint("Signed in, an episode or film you finish here (80%) is marked on your account: anime on AniList and MyAnimeList " +
        "(episode count, Watching or Completed), films, shows and anime on Simkl. Each profile signs in on its own.")
    io.github.sherazi5110.cloudstream.Trackers.Service.entries.forEach { s ->
        androidx.compose.runtime.key(s, version) {
            var id by remember { mutableStateOf(T.clientId(s)) }
            Text(s.label + (T.user(s)?.takeIf { T.signedIn(s) }?.let { if (it.isBlank()) " · signed in" else " · signed in as $it" } ?: ""),
                style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 14.dp))
            if (T.clientId(s).isBlank() || !T.signedIn(s)) {
                androidx.compose.material3.OutlinedTextField(id, { id = it; T.setClientId(s, it) }, singleLine = true,
                    label = { Text("${s.label} app ID") },
                    supportingText = { Text(when (s) {
                        io.github.sherazi5110.cloudstream.Trackers.Service.ANILIST -> "anilist.co/settings/developer → Create client, redirect URL ${T.ANILIST_REDIRECT}"
                        io.github.sherazi5110.cloudstream.Trackers.Service.MAL -> "myanimelist.net/apiconfig → Create ID (type: other), redirect URL ${T.MAL_REDIRECT}"
                        io.github.sherazi5110.cloudstream.Trackers.Service.SIMKL -> "simkl.com/settings/developer → New app (any redirect URL)"
                    }) }, modifier = Modifier.tvKeyboard().fillMaxWidth())
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 6.dp)) {
                if (T.signedIn(s)) PillButton("Sign out", null, primary = false, compact = true) { T.signOut(s) }
                else PillButton("Sign in", null, compact = true) {
                    when {
                        T.clientId(s).isBlank() -> io.github.sherazi5110.cloudstream.App.toast("Add the app ID first")
                        s == io.github.sherazi5110.cloudstream.Trackers.Service.SIMKL -> scope.launch {
                            runCatching { T.simklPin() }.onSuccess { p ->
                                pin = p
                                val ok = T.simklWait(p)
                                pin = null
                                io.github.sherazi5110.cloudstream.App.toast(if (ok) "Simkl: signed in" else "Simkl: the code ran out, try again")
                            }.onFailure { io.github.sherazi5110.cloudstream.App.toast("Simkl: ${it.message}") }
                        }
                        isTv -> io.github.sherazi5110.cloudstream.App.toast("Sign in to ${s.label} on a phone or tablet (it needs a browser)")
                        else -> T.signInUrl(s)?.let { url ->
                            runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
                        }
                    }
                }
            }
            if (s == io.github.sherazi5110.cloudstream.Trackers.Service.SIMKL) pin?.let { p ->
                Text("Go to ${p.url} and enter ${p.code}", style = MaterialTheme.typography.titleLarge, color = Palette.accentText, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}

/**
 * Sync with WeTrakr: a code to enter on wetrakr.com/activate (a QR code on TVs), then what's watched here is
 * marked watched there. Each profile connects its own account.
 */
@Composable
private fun WeTrakrSection() {
    val scope = rememberCoroutineScope()
    var connected by remember { mutableStateOf(io.github.sherazi5110.cloudstream.WeTrakr.connected) }
    var code by remember { mutableStateOf<io.github.sherazi5110.cloudstream.WeTrakr.DeviceCode?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var job by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    DisposableEffect(Unit) { onDispose { job?.cancel() } }
    Hint("WeTrakr (wetrakr.com) is a free tracker for movies, shows and anime. Connected, what you watch here shows as now watching " +
        "there and is marked watched once you've seen 80% of it. Each profile connects its own account; only a sign-in token is kept on this device.")
    when {
        !io.github.sherazi5110.cloudstream.WeTrakr.available -> Hint("Not available in this build yet.")
        connected -> {
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("✓ Connected to WeTrakr", style = MaterialTheme.typography.titleSmall, color = Palette.accentText, modifier = Modifier.weight(1f))
                PillButton("Disconnect", null, primary = false, compact = true) {
                    io.github.sherazi5110.cloudstream.WeTrakr.disconnect(); connected = false; status = null
                }
            }
            var share by remember { mutableStateOf(io.github.sherazi5110.cloudstream.WeTrakr.shareNowPlaying) }
            SwitchRow("Show what I'm watching", "WeTrakr shows the title as playing, with its progress. Off: titles are only marked watched when you finish them.", share) {
                share = it; io.github.sherazi5110.cloudstream.WeTrakr.shareNowPlaying = it
            }
            val syncScope = rememberCoroutineScope()
            var syncing by remember { mutableStateOf(false) }
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Two-way sync: what you watch in other apps on WeTrakr (and on the website) shows as watched here, " +
                    "and what you watch or mark watched here is sent there. Checked when the app opens or comes back, every 5 minutes, " +
                    "and when you open a title. Sync now imports your whole WeTrakr history again.",
                    style = MaterialTheme.typography.bodySmall, color = Palette.muted, modifier = Modifier.weight(1f))
                PillButton(if (syncing) "Syncing…" else "Sync now", null, primary = false, compact = true) {
                    if (!syncing) {
                        syncing = true
                        syncScope.launch {
                            val sum = runCatching { io.github.sherazi5110.cloudstream.WeTrakrSync.pull(full = true) }.getOrNull()
                            syncing = false
                            App.toast(if (sum == null) (io.github.sherazi5110.cloudstream.WeTrakrSync.lastError ?: "Couldn't reach WeTrakr. Try again in a moment.")
                                else "WeTrakr: ${sum.films} films and ${sum.episodes} episodes watched, marked here too")
                        }
                    }
                }
            }
        }
        code != null -> {
            val c = code!!
            Text("Go to ${c.url.removePrefix("https://")} on your phone or computer and enter:", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
            Text(c.userCode, style = MaterialTheme.typography.displaySmall, color = Palette.accentText, modifier = Modifier.padding(vertical = 6.dp))
            if (App.isTv) {
                val qr = remember(c.url) { qrBitmap(c.url + "?code=" + c.userCode, 480).asImageBitmap() }
                androidx.compose.foundation.Image(qr, "QR code for WeTrakr", Modifier.size(180.dp).background(Color.White, RoundedCornerShape(8.dp)).padding(8.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spinner(Modifier.size(22.dp))
                Text("Waiting for you to approve…", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 10.dp).weight(1f))
                PillButton("Cancel", null, primary = false, compact = true) { job?.cancel(); code = null }
            }
        }
        else -> PillButton("Connect WeTrakr", Icons.Filled.Link, compact = true, modifier = Modifier.padding(top = 6.dp)) {
            status = null
            job = scope.launch {
                try {
                    val c = io.github.sherazi5110.cloudstream.WeTrakr.start()
                    code = c
                    val until = System.currentTimeMillis() + c.expiresIn * 1000L
                    while (System.currentTimeMillis() < until) {
                        kotlinx.coroutines.delay(c.interval * 1000L)
                        if (io.github.sherazi5110.cloudstream.WeTrakr.poll(c)) { connected = true; code = null; App.toast("WeTrakr connected"); return@launch }
                    }
                    code = null; status = "The code expired. Try again."
                } catch (e: kotlinx.coroutines.CancellationException) { throw e
                } catch (e: Exception) { code = null; status = "Couldn't connect: ${e.message}" }
            }
        }
    }
    status?.let { Hint(it) }
}


/** Titles hidden with long-press → Hide (issue #64), each with Restore, and Restore all. */
@Composable
private fun HiddenTitlesSection() {
    val items = io.github.sherazi5110.cloudstream.Hidden.items
    Heading("Hidden titles")
    if (items.isEmpty()) {
        Text("None. Long-press a poster (or hold OK on a TV remote) and choose Hide to keep a title out of Home, catalogs and search.",
            style = MaterialTheme.typography.bodySmall, color = Palette.muted)
        return
    }
    items.toList().forEach { h ->
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).background(Palette.surface, RoundedCornerShape(10.dp)).padding(10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            NetImage(h.poster, Modifier.width(36.dp).aspectRatio(2f / 3f))
            Text(h.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, modifier = Modifier.padding(start = 12.dp).weight(1f))
            PillButton("Restore", null, primary = false, compact = true) { io.github.sherazi5110.cloudstream.Hidden.restore(h.url) }
        }
    }
    PillButton("Restore all (${items.size})", null, Modifier.padding(top = 8.dp), primary = false, compact = true) {
        io.github.sherazi5110.cloudstream.Hidden.restoreAll()
    }
}



/** MDBList's popular lists (or a search): tap one to add it to Home, again to remove it. */
@Composable
private fun MdbBrowse(onClose: () -> Unit, onToggle: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    var lists by remember { mutableStateOf<List<MdbList.ListInfo>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var asked by remember { mutableStateOf("") }
    var on by remember { mutableStateOf(Settings.mdblistLinks.map { it.trim() }.toSet()) }
    androidx.compose.runtime.LaunchedEffect(asked) {
        lists = null; error = null
        runCatching { MdbList.browse(asked) }.onSuccess { lists = it }.onFailure { error = it.message ?: it.toString(); lists = emptyList() }
    }
    SimpleDialog("MDBList lists", onClose, confirm = "Done", onConfirm = onClose) {
        androidx.compose.material3.OutlinedTextField(query, { query = it }, singleLine = true, label = { Text("Search lists (e.g. netflix, horror, anime)") },
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { asked = query }), modifier = Modifier.tvKeyboard().remoteStop().fillMaxWidth())
        Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton("Search", null, primary = false, compact = true) { asked = query }
            if (asked.isNotEmpty()) PillButton("Popular", null, primary = false, compact = true) { query = ""; asked = "" }
        }
        error?.let { Hint(it) }
        val l = lists
        if (l == null) Spinner(Modifier.fillMaxWidth().then(Modifier.heightIn(min = 120.dp)))
        else if (l.isEmpty() && error == null) Hint("No lists found.")
        else androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
            items(l.size) { i ->
                val it = l[i]
                val added = it.link in on
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(it.name, style = MaterialTheme.typography.titleSmall)
                        Text("by ${it.user} · ${it.items} titles · ${it.likes} likes", style = MaterialTheme.typography.bodySmall)
                    }
                    Chip(if (added) "✓ On Home" else "Add", added, compact = true) { onToggle(it.link); on = if (added) on - it.link else on + it.link }
                }
            }
        }
    }
}

/** Settings → Metadata & integrations → AI subtitle translation: the service, your API key and the model. */
@Composable
internal fun AiTranslationSettings() {
    val ai = io.github.sherazi5110.cloudstream.AiTranslator
    Heading("AI subtitle translation")
    var provider by remember { mutableStateOf(ai.provider) }
    ChoiceChips(io.github.sherazi5110.cloudstream.AiTranslator.Provider.entries.toList(), { it.label }, { it == provider }) { p ->
        provider = p; ai.provider = p
    }
    if (provider == io.github.sherazi5110.cloudstream.AiTranslator.Provider.OFF) {
        Hint("Translate subtitles with an AI on your own API key (Claude, OpenAI, OpenRouter, Groq, DeepSeek, Gemini or a local server). " +
            "It reads many lines at once, so names, jokes and tone come through better than with Google Translate, which is used when this is off.")
        return
    }
    var key by remember(provider) { mutableStateOf(ai.apiKey) }
    var model by remember(provider) { mutableStateOf(ai.model) }
    var base by remember(provider) { mutableStateOf(ai.baseUrl) }
    val field = Modifier.remoteStop().fillMaxWidth().padding(top = 8.dp)
    // OpenAI-compatible services by name, free ones first: a tap fills in the address (the model is picked from its list).
    if (provider == io.github.sherazi5110.cloudstream.AiTranslator.Provider.OPENAI) {
        val services = io.github.sherazi5110.cloudstream.OpenAiCompat.services
        val current = io.github.sherazi5110.cloudstream.OpenAiCompat.serviceOf(base.ifBlank { ai.defaultBase(provider) })
        ChoiceChips(services, { if (it.free) "${it.name} (free)" else it.name }, { it == current }) { s ->
            base = s.base; ai.baseUrl = s.base; model = ""; ai.model = ""
        }
        current?.let { s -> Hint(if (s.keys.isBlank()) "Runs on your own computer: type its address below (for example http://192.168.1.20:11434/v1), no key needed."
            else "Get a key at ${s.keys}" + (if (s.free) " (free account)." else ".") + " Leave Model empty to use a good one from ${s.name}'s list.") }
    }
    androidx.compose.material3.OutlinedTextField(key, { key = it.trim(); ai.apiKey = it }, singleLine = true, modifier = field.tvKeyboard(),
        label = { Text("API key (paste it here)") }, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
    androidx.compose.material3.OutlinedTextField(model, { model = it; ai.model = it }, singleLine = true, modifier = field.tvKeyboard(),
        label = { Text("Model") }, placeholder = { Text(ai.defaultModel(provider).ifBlank { "Empty: picked for you" }) })
    if (provider == io.github.sherazi5110.cloudstream.AiTranslator.Provider.OPENAI) androidx.compose.material3.OutlinedTextField(base, { base = it; ai.baseUrl = it }, singleLine = true, modifier = field.tvKeyboard(),
        label = { Text("Service address") }, placeholder = { Text(ai.defaultBase(provider)) })
    Hint(when (provider) {
        io.github.sherazi5110.cloudstream.AiTranslator.Provider.CLAUDE -> "Your key from the Claude Console (console.anthropic.com → API keys). The model is ${ai.defaultModel(provider)} unless you type another."
        io.github.sherazi5110.cloudstream.AiTranslator.Provider.OPENAI -> "Pick a service above, or type the address of any other service with OpenAI's API. Groq, OpenRouter (its \":free\" models), " +
            "Mistral and Cerebras have free accounts; Ollama and LM Studio run on your own computer. A model that doesn't exist is replaced by one from the service's list."
        else -> "Your key from Google AI Studio (AIza…) or a Google Cloud Vertex AI key (AQ.…). Type the Gemini model to use; if Google has no model by that name, a current Flash model is used instead."
    } + " The key stays on this device: backups and cloud sync leave it out, and it's sent only to this service. The service's own prices apply.")
    var testing by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    PillButton(if (testing) "Testing…" else "Test", null, primary = false, compact = true, modifier = Modifier.padding(top = 8.dp)) {
        if (testing) return@PillButton
        if (!ai.ready) { result = "Add an API key first"; return@PillButton }
        testing = true; result = null
        scope.launch {
            result = withContext(Dispatchers.IO) {
                runCatching { ai.translate(listOf("Where are you going?", "I'll be right back."), "Spanish").joinToString("  /  ") }
                    .fold({ "Works: $it" }, { "Didn't work: ${it.message}" })
            }
            testing = false
        }
    }
    result?.let { Hint(it) }
    SpeechToTextSettings()
}

/** Speech to text for live podcast subtitles: Whisper (OpenAI-compatible) or Gemini, on your own key. */
@Composable
internal fun SpeechToTextSettings() {
    val stt = io.github.sherazi5110.cloudstream.SpeechToText
    Heading("Live subtitles (speech to text)")
    var provider by remember { mutableStateOf(stt.provider) }
    ChoiceChips(io.github.sherazi5110.cloudstream.SpeechToText.Provider.entries.toList(), { it.label }, { it == provider }) { p -> provider = p; stt.provider = p }
    if (provider == io.github.sherazi5110.cloudstream.SpeechToText.Provider.OFF) {
        Hint("Podcasts can show live subtitles of what's said, also translated: the audio goes to a speech-to-text service on your own key " +
            "(OpenAI's Whisper, Groq's Whisper, or Gemini). Claude doesn't take audio, but can still translate the lines (above).")
        return
    }
    var key by remember(provider) { mutableStateOf(stt.apiKey) }
    var model by remember(provider) { mutableStateOf(stt.model) }
    var base by remember(provider) { mutableStateOf(stt.baseUrl) }
    val field = Modifier.remoteStop().fillMaxWidth().padding(top = 8.dp)
    androidx.compose.material3.OutlinedTextField(key, { key = it.trim(); stt.apiKey = it }, singleLine = true, modifier = field.tvKeyboard(),
        label = { Text("API key (paste it here)") }, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
    androidx.compose.material3.OutlinedTextField(model, { model = it; stt.model = it }, singleLine = true, modifier = field.tvKeyboard(),
        label = { Text("Model") }, placeholder = { Text(stt.defaultModel(provider).ifBlank { "a Gemini model name" }) })
    if (provider == io.github.sherazi5110.cloudstream.SpeechToText.Provider.OPENAI)
        androidx.compose.material3.OutlinedTextField(base, { base = it; stt.baseUrl = it }, singleLine = true, modifier = field.tvKeyboard(),
            label = { Text("Service address") }, placeholder = { Text("https://api.openai.com/v1") })
    Hint(if (provider == io.github.sherazi5110.cloudstream.SpeechToText.Provider.OPENAI)
        "OpenAI: model whisper-1. Groq (faster, cheaper): address https://api.groq.com/openai/v1, model whisper-large-v3-turbo. " +
            "Uses the translation key above when it's the same service and this box is empty."
    else "Your key from Google AI Studio (AIza…) or a Google Cloud Vertex AI key (AQ.…), and a Gemini model that understands audio.")
}
