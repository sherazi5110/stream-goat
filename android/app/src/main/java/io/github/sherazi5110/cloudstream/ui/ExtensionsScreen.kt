package io.github.sherazi5110.cloudstream.ui

import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.focus.FocusRequester
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.sherazi5110.cloudstream.App
import io.github.sherazi5110.cloudstream.NuvioPlugins
import io.github.sherazi5110.cloudstream.PluginManager
import io.github.sherazi5110.cloudstream.PluginWrapper
import io.github.sherazi5110.cloudstream.RepositoryData
import io.github.sherazi5110.cloudstream.RepositoryManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A repository link opened from outside (cloudstreamrepo://…), waiting for the user to confirm. */
object PendingRepo {
    var url by mutableStateOf<String?>(null)
}

@Composable
fun ExtensionsScreen() {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val version by PluginManager.version.collectAsState()
    var repos by remember { mutableStateOf(RepositoryManager.getRepositories()) }
    val installed = remember(version) { PluginManager.installed().sortedBy { (it.name ?: it.internalName).lowercase() } }
    var adding by remember { mutableStateOf(PendingRepo.url != null) }
    var busy by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val name = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':')?.let { if (it.endsWith(".cs3")) it else "$it.cs3" } ?: "local.cs3"
            val result = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)!!.use { PluginManager.sideload(name, it).getOrThrow() } }
            }
            App.toast(result.fold({ "Installed ${it.manifest.name ?: name}" }, { "Couldn't install: ${it.message}" }))
        }
    }

    // 0 CloudStream extensions, 1 Stremio add-ons, 2 Nuvio plugins.
    var kind by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }
    val shownInstalled = remember(installed, query) { installed.filter { matches(query, it.name ?: it.internalName, it.internalName) } }
    val phone = !isWide
    val edge = if (phone) phoneEdge else 16.dp
    fun fromFile() { runCatching { picker.launch(arrayOf("*/*")) }.onFailure { App.toast("This device has no file picker") } }
    fun updateAll() {
        busy = true
        scope.launch {
            val updated = withContext(Dispatchers.IO) { PluginManager.updateAll() }
            busy = false
            App.toast(if (updated.isEmpty()) "Everything is up to date" else "Updated ${updated.joinToString()}")
        }
    }
    val body: @Composable () -> Unit = body@{
        if (kind == 1) { StremioTab(); return@body }
        if (kind == 2) { NuvioTab(); return@body }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = edge, end = edge, bottom = (if (phone) 20.dp else 32.dp) + LocalBottomInset.current), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!phone) item {
                // Wraps onto a second line on phones.
                FlowRow(Modifier.padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(if (isWide) 12.dp else 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PillButton("Add repository", Icons.Filled.Add, compact = true) { adding = true }
                    PillButton("Add from phone", Icons.Filled.PhoneAndroid, primary = false, compact = true) { Nav.open(Screen.AddFromPhone) }
                    PillButton("Update all", Icons.Filled.Refresh, primary = false, compact = true) { updateAll() }
                    if (!isTv) PillButton("From file", Icons.Filled.FileOpen, primary = false, compact = true) { fromFile() }
                }
            }
            // Sites the person adds themselves, opened like an extension (the app ships none and doesn't check them).
            item { SectionTitle("Repositories", Modifier.padding(top = if (phone) 12.dp else 20.dp, bottom = 4.dp)) }
            if (repos.isEmpty()) item {
                Text("Add a repository by its address, a cloudstreamrepo:// link or a shortcode, the same ones the official app accepts.",
                    style = MaterialTheme.typography.bodyMedium)
            }
            uniqueItems(repos, key = { "repo|${it.url}" }) { repo ->
                ListRow(repo.name, repo.description ?: repo.url, repo.iconUrl, onClick = { Nav.open(Screen.Repository(repo.url, repo.name)) }) {
                    IconAction(Icons.Filled.Delete, "Remove") {
                        Confirm.ask("Remove ${repo.name}?", "The repository is removed from your list. Extensions you installed from it stay.", "Remove") {
                            RepositoryManager.removeRepository(repo.url)
                            repos = RepositoryManager.getRepositories()
                            PluginManager.bumpVersion()
                        }
                    }
                }
            }
            item {
                // Measured when the page opens (then kept 5 minutes); Ping measures again.
                LaunchedEffect(PluginManager.loaded.size, installed.size) {
                    io.github.sherazi5110.cloudstream.Ping.start(PluginManager.loaded.values.flatMap { p -> p.providers.map { it.mainUrl to emptyMap<String, String>() } }, limit = 300)
                }
                // A small phone or large text: the buttons under the heading, which had no room beside them.
                val under = phone && (smallPhone || androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f)
                if (under) SectionTitle("Installed · ${installed.size}", Modifier.padding(top = 20.dp))
                Row(Modifier.fillMaxWidth().padding(top = if (under) 8.dp else 24.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (!under) SectionTitle("Installed · ${installed.size}", Modifier.weight(1f))
                    // How fast each extension's site answers (#156).
                    if (installed.isNotEmpty()) PillButton("Ping", Icons.Filled.Refresh, primary = false, compact = true) {
                        io.github.sherazi5110.cloudstream.Ping.start(PluginManager.loaded.values.flatMap { p -> p.providers.map { it.mainUrl to emptyMap<String, String>() } },
                            force = true, limit = 300)
                    }
                    if (phone && installed.isNotEmpty()) PillButton("Update all", null, Modifier.padding(start = 8.dp), primary = false, compact = true) { updateAll() }
                }
            }
            if (installed.size > 6) item { ExtensionSearch(query) { query = it } }
            uniqueItems(shownInstalled, key = { "plugin|${it.internalName}" }) { data ->
                val failure = PluginManager.failures[data.internalName]
                val loaded = PluginManager.loaded.values.firstOrNull { it.data.internalName == data.internalName }
                val detail = when {
                    failure != null -> "Failed to load: ${failure.message ?: failure}"
                    loaded != null -> listOf("v${loaded.data.version}", loaded.providers.joinToString { it.name }.ifBlank { null }).filterNotNull().joinToString(" · ")
                    else -> "Loading…"
                }
                // The extension's own settings (some, like Eclipsia, have a limit per provider, timeouts, which
                // scrapers to use…), opened like the official app's gear button.
                val settings = (loaded?.instance as? com.lagradost.cloudstream3.plugins.Plugin)?.openSettings
                val ctx = LocalContext.current
                ListRow(data.name ?: data.internalName, detail, null, warning = failure != null) {
                    // One per site the extension uses (most have one; packs like a multi-site extension have several).
                    val sites = loaded?.providers?.map { it.mainUrl }?.distinct().orEmpty()
                    if (sites.size == 1) PingBadge(io.github.sherazi5110.cloudstream.Ping.results[sites[0]], Modifier.padding(end = 6.dp))
                    else if (sites.size > 1) {
                        // Several: the fastest of them, with how many answered.
                        val rs = sites.map { io.github.sherazi5110.cloudstream.Ping.results[it] }
                        val best = rs.filterIsInstance<io.github.sherazi5110.cloudstream.Ping.Answered>().minByOrNull { it.ms }
                        PingBadge(best ?: rs.firstOrNull { it != null }, Modifier.padding(end = 4.dp))
                        if (best != null) Text("${rs.count { it is io.github.sherazi5110.cloudstream.Ping.Answered }}/${sites.size}",
                            style = MaterialTheme.typography.labelSmall, color = Palette.muted, modifier = Modifier.padding(end = 6.dp))
                    }
                    if (settings != null) IconAction(Icons.Filled.Settings, "Settings") {
                        val activity = ctx.findActivity() ?: ctx
                        runCatching { settings.invoke(activity) }
                            .onFailure { App.toast("Couldn't open its settings: ${it.message ?: it}") }
                    }
                    // A failed one (e.g. its file is missing after restoring a backup): download it again in one tap.
                    if (failure != null) IconAction(Icons.Filled.Refresh, "Reinstall") {
                        App.toast("Reinstalling ${data.name ?: data.internalName}…")
                        scope.launch {
                            val r = withContext(Dispatchers.IO) { PluginManager.reinstall(data.internalName) }
                            PluginManager.bumpVersion()
                            r.onSuccess { App.toast("${data.name ?: data.internalName} works again") }
                                .onFailure { App.toast("Couldn't reinstall: ${it.message ?: it}") }
                        }
                    }
                    IconAction(Icons.Filled.Delete, "Uninstall") {
                        Confirm.ask("Uninstall ${data.name ?: data.internalName}?", "You can install it again from its repository.", "Uninstall") {
                            PluginManager.uninstall(data.internalName); PluginManager.bumpVersion()
                        }
                    }
                }
            }
        }
    }
    if (phone) PhonePage(kind, header = {
        PhoneTitle("Extensions", back = true) {
            if (busy) Spinner(Modifier.size(28.dp))
            // Stremio add-ons and Nuvio plugins are added with the field on their own page.
            if (kind == 0) Box {
                var menu by remember { mutableStateOf(false) }
                PillButton("Add", PhoneIcons.Plus, compact = true) { menu = true }
                androidx.compose.material3.DropdownMenu(menu, { menu = false }) {
                    androidx.compose.material3.DropdownMenuItem(text = { Text("Add repository") }, onClick = { menu = false; adding = true })
                    androidx.compose.material3.DropdownMenuItem(text = { Text("Add from phone") }, onClick = { menu = false; Nav.open(Screen.AddFromPhone) })
                    androidx.compose.material3.DropdownMenuItem(text = { Text("From file") }, onClick = { menu = false; fromFile() })
                }
            }
        }
        KindSwitch(kind) { kind = it }
        Spacer(Modifier.height(8.dp))
    }) { body() }
    else Column(Modifier.fillMaxSize().topSafe()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Extensions", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            if (busy) Spinner(Modifier.size(32.dp))
        }
        KindSwitch(kind) { kind = it }
        Spacer(Modifier.height(18.dp))
        body()
    }

    if (adding) AddRepoDialog(PendingRepo.url.orEmpty(), onDismiss = { adding = false; PendingRepo.url = null }) { input ->
        adding = false
        PendingRepo.url = null
        busy = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { RepositoryManager.addRepository(input) } }
            busy = false
            result.onSuccess {
                repos = RepositoryManager.getRepositories()
                Nav.open(Screen.Repository(it.url, it.name))
            }.onFailure { App.toast(it.message ?: "Not a repository") }
        }
    }
}

@Composable
private fun AddRepoDialog(initial: String, onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add repository") },
        text = {
            // On a TV a box in a pop-up doesn't open the keyboard by itself: ask for it when the box is
            // selected and when OK is pressed on it.
            val focus = remember { androidx.compose.ui.focus.FocusRequester() }
            val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
            OutlinedTextField(text, { text = it }, singleLine = true, placeholder = { Text("https://…/repo.json or shortcode") },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { keyboard?.hide(); if (text.isNotBlank()) onAdd(text.trim()) }),
                modifier = Modifier.tvKeyboard().focusRequester(focus)
                    .onFocusChanged { if (it.isFocused) keyboard?.show() }
                    .onPreviewKeyEvent { e ->
                        val ok = e.key == androidx.compose.ui.input.key.Key.DirectionCenter || e.key == androidx.compose.ui.input.key.Key.Enter
                        if (ok && e.type == androidx.compose.ui.input.key.KeyEventType.KeyUp) keyboard?.show()
                        false
                    })
            LaunchedEffect(Unit) { kotlinx.coroutines.delay(200); runCatching { focus.requestFocus() } }
        },
        confirmButton = { TextButton(onClick = { if (text.isNotBlank()) onAdd(text.trim()) }) { Text("Add") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        containerColor = Palette.pane(0.96f),
    )
}

@Composable
fun IconAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tint: Color = Color.White, onClick: () -> Unit) {
    Icon(icon, label, tint = tint, modifier = Modifier.size(40.dp).card(RoundedCornerShape(50), onClick = onClick).padding(9.dp))
}

/**
 * A round button whose icon changes with the state (Install, a spinner while it works, then Uninstall): the same
 * button throughout, so the remote's selection never leaves it.
 */
@Composable
internal fun StateAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, busy: Boolean, tint: Color = Color.White, onClick: () -> Unit) {
    Box(Modifier.size(40.dp).card(RoundedCornerShape(50)) { if (!busy) onClick() }, contentAlignment = Alignment.Center) {
        if (busy) androidx.compose.material3.CircularProgressIndicator(color = Palette.accent, strokeWidth = 3.dp, modifier = Modifier.size(24.dp))
        else Icon(icon, label, tint = tint, modifier = Modifier.padding(9.dp))
    }
}

@Composable
private fun ListRow(
    title: String,
    detail: String?,
    iconUrl: String?,
    warning: Boolean = false,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = {},
) {
    val body: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
        if (iconUrl != null) NetImage(iconUrl, Modifier.size(40.dp).background(Palette.surfaceHigh, RoundedCornerShape(8.dp)), contentScale = androidx.compose.ui.layout.ContentScale.Fit)
        else if (warning) Icon(Icons.Filled.Warning, null, tint = Palette.warning, modifier = Modifier.size(28.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
    }
    // A row that opens (a repository) keeps its buttons (delete) beside it, where → reaches them.
    if (onClick != null) ActionRow(onClick, Modifier.fillMaxWidth(), RoundedCornerShape(if (Palette.phone) 18.dp else 12.dp), Palette.surface,
        androidx.compose.foundation.layout.PaddingValues(12.dp), actions = { trailing() }, content = body)
    else Row(
        Modifier.fillMaxWidth().background(Palette.surface, RoundedCornerShape(if (Palette.phone) 18.dp else 12.dp)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        body()
        trailing()
    }
}

/** Every word of [query] appears in one of [fields] (case ignored). */
private fun matches(query: String, vararg fields: String?): Boolean {
    val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return true
    val text = fields.filterNotNull().joinToString(" ").lowercase()
    return words.all { it in text }
}

@Composable
private fun ExtensionSearch(query: String, hint: String = "Search extensions", onChange: (String) -> Unit) {
    if (!isWide) return PhoneField(query, onChange, hint, Modifier.padding(vertical = 6.dp))
    OutlinedTextField(query, onChange, singleLine = true, placeholder = { Text(hint) },
        leadingIcon = { Icon(Icons.Filled.Search, null) },
        trailingIcon = { if (query.isNotEmpty()) IconAction(Icons.Filled.Close, "Clear") { onChange("") } },
        shape = RoundedCornerShape(50),
        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(unfocusedContainerColor = Palette.surface, focusedContainerColor = Palette.surface,
            unfocusedBorderColor = Color.Transparent, focusedBorderColor = Palette.accent),
        modifier = Modifier.tvKeyboard().fillMaxWidth().padding(vertical = 6.dp))
}

private val statusText = mapOf(0 to "Down", 2 to "Slow", 3 to "Beta")

/** One repository's extensions, with install / update / uninstall. */
@Composable
fun RepositoryScreen(screen: Screen.Repository) {
    val scope = rememberCoroutineScope()
    val version by PluginManager.version.collectAsState()
    var plugins by remember(screen) { mutableStateOf<List<PluginWrapper>?>(null) }
    var failed by remember(screen) { mutableStateOf(false) }
    val working = remember { mutableStateMapOf<String, Boolean>() }
    LaunchedEffect(screen) {
        val data = RepositoryManager.getRepositories().firstOrNull { it.url == screen.url } ?: RepositoryData(name = screen.name, url = screen.url)
        val list = withContext(Dispatchers.IO) { RepositoryManager.getRepoPlugins(data) }
        if (list == null) failed = true else plugins = list.sortedBy { it.plugin.name.lowercase() }
    }
    val installed = remember(version) { PluginManager.installed().associateBy { it.internalName } }
    var query by remember(screen) { mutableStateOf("") }
    val shown = remember(plugins, query) {
        plugins.orEmpty().filter { w -> val p = w.plugin
            matches(query, p.name, p.internalName, p.description, p.language, p.tvTypes?.joinToString(" ")) }
    }

    Column(Modifier.fillMaxSize()) {
        BackBar(screen.name)
        when {
            failed -> EmptyState("Couldn't read this repository", screen.url, Modifier.fillMaxWidth())
            plugins == null -> Spinner(Modifier.fillMaxWidth().height(200.dp))
            else -> LazyColumn(contentPadding = (if (isWide) 16.dp else phoneEdge).let { PaddingValues(start = it, end = it, bottom = 32.dp) }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    ExtensionSearch(query, "Search ${plugins.orEmpty().size} extensions (name, language, type)") { query = it }
                }
                if (shown.isEmpty()) item { Text("No extensions match \"$query\".", style = MaterialTheme.typography.bodyMedium, color = Palette.muted) }
                if (query.isBlank()) item {
                    PillButton("Install all", Icons.Filled.Download, Modifier.padding(bottom = 8.dp)) {
                        scope.launch {
                            plugins.orEmpty().filter { it.plugin.internalName !in installed && it.plugin.status != 0 }.forEach { w ->
                                working[w.plugin.internalName] = true
                                withContext(Dispatchers.IO) { PluginManager.install(w) }
                                working.remove(w.plugin.internalName)
                            }
                        }
                    }
                }
                uniqueItems(shown, key = { it.plugin.internalName }) { w ->
                    val p = w.plugin
                    val have = installed[p.internalName]
                    val detail = listOfNotNull(
                        statusText[p.status],
                        p.language?.uppercase(),
                        p.tvTypes?.take(3)?.joinToString(", "),
                        "v${p.version}",
                        p.description,
                    ).joinToString(" · ")
                    // One button for Install → (spinner) → Uninstall / Update: only its icon changes, so the remote's
                    // selection stays on it. (It used to be swapped for a spinner and back, which dropped the selection
                    // to the side bar's Home icon.)
                    val busy = working[p.internalName] == true
                    val update = have != null && PluginManager.outdated(have, p.version, p.url)
                    ListRow(p.name, detail, p.iconUrl?.replace("%size%", "64")) {
                        // A single call (not one per state), so it stays the same button when the state changes.
                        StateAction(
                            when { have == null -> Icons.Filled.Download; update -> Icons.Filled.Refresh; else -> Icons.Filled.Delete },
                            when { have == null -> "Install"; update -> "Update"; else -> "Uninstall" },
                            busy, if (update) Palette.accent else Color.White,
                        ) {
                            if (have == null || update) {
                                working[p.internalName] = true
                                scope.launch {
                                    val r = withContext(Dispatchers.IO) { PluginManager.install(w) }
                                    working.remove(p.internalName)
                                    r.onFailure { App.toast("${p.name}: ${it.message}") }
                                }
                            } else Confirm.ask("Uninstall ${p.name}?", "You can install it again from here.", "Uninstall") { PluginManager.uninstall(p.internalName); PluginManager.bumpVersion() }
                        }
                    }
                }
            }
        }
    }
}


/** Stremio add-ons: install by manifest address (or stremio:// link); their catalogs join Home and Search. */
@Composable
internal fun StremioTab() {
    val scope = rememberCoroutineScope()
    var version by remember { mutableStateOf(0) }
    val addons = remember(version) { io.github.sherazi5110.cloudstream.StremioAddons.all() }
    var url by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    if (importing) StremioImportDialog(onClose = { importing = false }, onDone = { version++ })
    LaunchedEffect(addons) { io.github.sherazi5110.cloudstream.Ping.start(addons.map { it.url to emptyMap<String, String>() }) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = (if (isWide) 16.dp else phoneEdge).let { PaddingValues(start = it, end = it, top = 16.dp, bottom = 16.dp + LocalBottomInset.current) }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Text("Add-ons are installed by the address of their manifest.json (or a stremio:// link). Streams from every add-on that has them " +
                "play in the built-in player. Torrent add-ons such as Torrentio: sign in to your debrid service in Settings → Metadata & " +
                "integrations → Debrid service (or set the add-on up with it at its configure page), or turn on Settings → Metadata & integrations → Torrent streaming.",
                style = MaterialTheme.typography.bodySmall)
            // Above the address box: from the box, ▼ would go past these small buttons to the wide rows below.
            FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(if (isTv || isWide) "Import from my Stremio account" else "Import from Stremio", Icons.Filled.Download, primary = false, compact = true) { importing = true }
                PillButton(if (isTv || isWide) "Add from phone (no typing)" else "Add from phone", Icons.Filled.PhoneAndroid, primary = false, compact = true) { Nav.open(Screen.AddFromPhone) }
            }
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(url, { url = it }, singleLine = true, modifier = Modifier.tvKeyboard().weight(1f), placeholder = { Text("https://…/manifest.json") })
                PillButton("Install", Icons.Filled.Download, Modifier.padding(start = 10.dp), compact = true) {
                    if (url.isBlank() || busy) return@PillButton
                    busy = true
                    scope.launch {
                        val r = withContext(Dispatchers.IO) { runCatching { io.github.sherazi5110.cloudstream.StremioAddons.install(url) } }
                        busy = false
                        r.onSuccess { App.toast("Installed ${it.manifest.name}"); url = ""; version++ }.onFailure { App.toast(it.message ?: "Not a Stremio add-on") }
                    }
                }
            }
            if (busy) Spinner(Modifier.fillMaxWidth().height(48.dp))
        }
        uniqueItems(addons, key = { it.url }) { a ->
            ListRow(a.manifest.name, listOf("v${a.manifest.version}", a.manifest.types.joinToString(", "), a.manifest.description).filter { it.isNotBlank() }.joinToString(" · "),
                a.manifest.logo) {
                PingBadge(io.github.sherazi5110.cloudstream.Ping.results[a.url], Modifier.padding(end = 6.dp))
                androidx.compose.material3.Switch(a.enabled, onCheckedChange = { io.github.sherazi5110.cloudstream.StremioAddons.setEnabled(a.url, it); version++ },
                    colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = Palette.accent))
                IconAction(Icons.Filled.Delete, "Remove") {
                    Confirm.ask("Remove ${a.manifest.name}?", "You can add the add-on again with its link.", "Remove") { io.github.sherazi5110.cloudstream.StremioAddons.remove(a.url); version++ }
                }
            }
        }
    }
}

/**
 * CloudStream · Stremio · Nuvio as one segmented switch, apart from the buttons below it. On phones all three always
 * fit side by side, with their short names; with room to spare they carry their full ones.
 */
@Composable
internal fun KindSwitch(kind: Int, onPick: (Int) -> Unit) {
    if (!isWide) return Segments(listOf("CloudStream", "Stremio", "Nuvio"), kind) { onPick(it) }
    val full = isTv || androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600
    val names = if (full) listOf("CloudStream extensions", "Stremio add-ons", "Nuvio plugins") else listOf("CloudStream", "Stremio", "Nuvio")
    val density = androidx.compose.ui.platform.LocalDensity.current
    // On phones large text grows only as far as the three have room for.
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides
        androidx.compose.ui.unit.Density(density.density, if (full) density.fontScale else density.fontScale.coerceAtMost(1.1f))) {
    Row(Modifier.padding(horizontal = 16.dp).then(if (full) Modifier else Modifier.fillMaxWidth()).background(Palette.surface, RoundedCornerShape(50)).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        names.forEachIndexed { i, label ->
            val on = i == kind
            // Shared out by the length of the names, so the longest has room with large text too.
            Text(label, style = MaterialTheme.typography.labelLarge, color = if (on) Palette.onAccent else Palette.muted, maxLines = 1, softWrap = false,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.then(if (full) Modifier else Modifier.weight(label.length + 4f)).card(RoundedCornerShape(50)) { onPick(i) }
                    .then(if (on) Modifier.background(Palette.accentBrush, RoundedCornerShape(50)) else Modifier)
                    .padding(horizontal = if (full) 18.dp else 6.dp, vertical = if (full) 9.dp else 11.dp))
        }
    }
    }
}

/** Nuvio plugins: add a repository by its address, switch its plugins on and off. */
@Composable
internal fun NuvioTab() {
    val scope = rememberCoroutineScope()
    var version by remember { mutableStateOf(0) }
    androidx.compose.runtime.DisposableEffect(Unit) {
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        val stop = NuvioPlugins.onChange { main.post { version++ } }
        onDispose { stop() }
    }
    val repos = remember(version) { NuvioPlugins.repos() }
    var url by remember { mutableStateOf("") }
    // What is being loaded: "" a new repository, else a repository's address.
    var busy by remember { mutableStateOf<String?>(null) }
    val open = remember { mutableStateMapOf<String, Boolean>() }
    fun load(address: String, again: Boolean) {
        if (address.isBlank() || busy != null) return
        busy = if (again) address else ""
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { NuvioPlugins.add(address) } }
            busy = null
            r.onSuccess { App.toast(if (again) "${it.name} is up to date" else "Added ${it.name}: ${it.plugins.size} plugins"); if (!again) { url = ""; open[it.url] = true } }
                .onFailure { App.toast(it.message ?: "Not a plugin repository") }
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = (if (isWide) 16.dp else phoneEdge).let { PaddingValues(start = it, end = it, top = 16.dp, bottom = 16.dp + LocalBottomInset.current) }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Text("Nuvio plugins find streams for films and series. Add a plugin repository by its address; its streams then show in the source list of " +
                "titles from Cinemeta, other Stremio catalogs and Discover. Stream Goat comes with no plugins and doesn't check them: add only ones you trust.",
                style = MaterialTheme.typography.bodySmall)
            // Above the address box: from the box, ▼ would go past these small buttons to the wide rows below.
            FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(if (isTv || isWide) "Add from phone (no typing)" else "Add from phone", Icons.Filled.PhoneAndroid, primary = false, compact = true) { Nav.open(Screen.AddFromPhone) }
            }
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(url, { url = it }, singleLine = true, modifier = Modifier.tvKeyboard().weight(1f), placeholder = { Text("https://…/manifest.json") },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { load(url, false) }))
                PillButton("Add", Icons.Filled.Add, Modifier.padding(start = 10.dp), compact = true) { load(url, false) }
            }
            if (busy == "") Spinner(Modifier.fillMaxWidth().height(48.dp))
        }
        repos.forEach { repo ->
            val shown = open[repo.url] ?: (repos.size == 1)
            item(key = "repo|${repo.url}") {
                ListRow(repo.name, listOfNotNull(if (repo.enabled) "${repo.plugins.count { it.enabled }} of ${repo.plugins.size} plugins on" else "Off",
                    repo.description.ifBlank { repo.url }).joinToString(" · "), null, onClick = { open[repo.url] = !shown }) {
                    // One place each, so the remote's selection stays while it works.
                    StateAction(Icons.Filled.Refresh, "Update", busy == repo.url) { load(repo.url, true) }
                    IconAction(Icons.Filled.Delete, "Remove") {
                        Confirm.ask("Remove ${repo.name}?", "Its plugins go too. You can add it again with its address.", "Remove") { NuvioPlugins.remove(repo.url) }
                    }
                    NuvioSwitch(repo.enabled, "All plugins of ${repo.name}", Modifier.padding(end = 8.dp)) { NuvioPlugins.setEnabled(repo, it) }
                }
            }
            if (shown && repo.enabled) {
                uniqueItems(repo.plugins, key = { "plugin|${it.id}" }) { p ->
                    val last = NuvioPlugins.lastRuns[p.id]
                    Box(Modifier.padding(start = 20.dp)) {
                        ListRow(p.name, listOf(p.summary(), last?.toString().orEmpty(), p.description).filter { it.isNotBlank() }.joinToString(" · "), p.logo, warning = last?.error != null) {
                            NuvioSwitch(p.enabled, p.name) { NuvioPlugins.setEnabled(listOf(p), it) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NuvioSwitch(on: Boolean, label: String, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) =
    androidx.compose.material3.Switch(on, onCheckedChange = onChange, modifier = modifier.padding(start = 6.dp).semantics { contentDescription = label },
        colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = Palette.accent))
