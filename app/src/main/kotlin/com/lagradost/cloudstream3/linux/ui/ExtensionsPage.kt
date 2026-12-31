package com.lagradost.cloudstream3.linux.ui

import com.lagradost.cloudstream3.linux.Engine
import com.lagradost.cloudstream3.linux.PluginData
import com.lagradost.cloudstream3.linux.PluginManager
import com.lagradost.cloudstream3.linux.PluginWrapper
import com.lagradost.cloudstream3.linux.RepositoryData
import com.lagradost.cloudstream3.linux.RepositoryManager
import com.lagradost.cloudstream3.linux.LiveTv
import com.lagradost.cloudstream3.linux.NuvioPlugins
import com.lagradost.cloudstream3.linux.StremioAddons
import com.lagradost.cloudstream3.linux.StremioApi
import com.lagradost.cloudstream3.linux.statusName
import javafx.geometry.Pos
import javafx.scene.Node
import javafx.scene.control.Alert
import javafx.scene.control.ButtonType
import javafx.scene.control.ComboBox
import javafx.scene.control.ProgressIndicator
import javafx.scene.control.TextField
import javafx.scene.image.ImageView
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.StackPane
import javafx.scene.layout.VBox
import javafx.stage.FileChooser
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/** One line in the extension list: something a repository offers, or a side-loaded file. */
data class ExtRow(val wrapper: PluginWrapper?, val installed: PluginData?) {
    val internalName get() = wrapper?.plugin?.internalName ?: installed!!.internalName
    val name get() = wrapper?.plugin?.name ?: installed?.name ?: installed!!.internalName
    val hasUpdate get() = installed != null && wrapper != null && PluginManager.outdated(installed, wrapper.plugin.version, wrapper.plugin.url)
}

/** Type filter chips, matched against a plugin's tvTypes. */
private val TYPE_FILTERS: List<Pair<String, Set<String>?>> = listOf(
    "All types" to null,
    "Movies" to setOf("Movie", "AnimeMovie", "Documentary"),
    "TV" to setOf("TvSeries", "AsianDrama", "Cartoon", "Documentary"),
    "Anime" to setOf("Anime", "AnimeMovie", "OVA"),
    "Live" to setOf("Live"),
    "Other" to setOf("Torrent", "Music", "AudioBook", "Audio", "Podcast", "CustomMedia", "Others", "NSFW"),
)

private fun typeName(type: String) = when (type) {
    "TvSeries" -> "TV"
    "AsianDrama" -> "Asian drama"
    "AnimeMovie" -> "Anime movie"
    "AudioBook" -> "Audiobook"
    "CustomMedia" -> "Custom"
    else -> type
}

class ExtensionsPage : StackPane(), Refreshable {
    private val repoField = TextField().apply { promptText = "Repository URL or shortcode (the same ones the Android app uses)" }
    private val repoList = VBox()
    private val filterField = TextField().apply { promptText = "Search extensions (name, language, type)" }
    private val language = ComboBox<String>().apply { items.setAll("All languages"); selectionModel.select(0) }
    private val repoFilter = ComboBox<String>().apply { items.setAll("All repositories"); selectionModel.select(0) }
    private val view = ChipGroup { applyFilter() }
    private val types = ChipGroup { applyFilter() }
    private var rows: List<ExtRow> = emptyList()
    private var shown = PAGE
    /** What was installed, then what can be: each its own grid of rows under a heading. */
    private val installedTitle = label("", "h3")
    private val installedGrid = grid()
    private val availableTitle = label("", "h3")
    private val availableGrid = grid()
    private val note = label("", "muted")
    private val stats = label("", "muted")
    private val busy = mutableSetOf<String>()
    private var available: List<PluginWrapper> = emptyList()
    private var perRepo: Map<RepositoryData, List<PluginWrapper>?> = emptyMap()
    private var loadingRepos = false
    /** All repositories listed, or only the first few. */
    private var allRepos = false
    /** The repositories read, and when: opening the page again shows them at once instead of reading them all again. */
    private var readRepos: List<String> = emptyList()
    private var readAt = 0L
    private val typing = javafx.animation.PauseTransition(javafx.util.Duration.millis(140.0)).apply { setOnFinished { applyFilter() } }
    private var filling = false

    init {
        val header = hbox(12.0,
            vbox(4.0, label("Extensions", "h2"), stats),
            spacer(),
            button("Update all", Icons.REFRESH, "btn-ghost") { updateAll() },
            button("Install from file", Icons.FILE, "btn-ghost") { sideload() },
        )
        growWide(repoField)
        val addRow = hbox(10.0, repoField, button("Add repository", Icons.ADD, "btn-accent") { addRepository(repoField.text) })
        repoField.setOnAction { addRepository(repoField.text) }
        val repoCard = vbox(10.0, label("REPOSITORIES", "section-label"), addRow, repoList).apply { styleClass += "card" }

        filling = true
        view.setItems(listOf("All", "Installed", "Updates"))
        types.setItems(TYPE_FILTERS.map { it.first })
        filling = false
        filterField.textProperty().addListener { _, _, _ -> typing.playFromStart() }
        language.setOnAction { applyFilter() }
        repoFilter.setOnAction { applyFilter() }
        growWide(filterField)
        val filters = vbox(12.0, hbox(10.0, filterField, repoFilter, language), hbox(20.0, view, types))

        val lists = vbox(10.0, installedTitle, installedGrid, availableTitle, availableGrid, note)
        VBox.setMargin(availableTitle, javafx.geometry.Insets(16.0, 0.0, 0.0, 0.0))
        val extensions = VBox(20.0, header, repoCard, filters, lists)
        val addons = StremioPane()
        val nuvio = NuvioPane()
        val body = StackPane(extensions).apply { alignment = Pos.TOP_LEFT }
        // The kinds of sources: CloudStream extensions (repositories), Stremio add-ons (manifest URLs), Nuvio plugins.
        val kind = ChipGroup { i -> body.children.setAll(when (i) { 0 -> extensions; 1 -> addons.also { it.render() }; else -> nuvio.also { it.render() } }) }.apply {
            setItems(listOf("CloudStream extensions", "Stremio add-ons", "Nuvio plugins"), 0)
            id = "ext-kind"
        }
        val page = VBox(18.0, kind, body).pad(22.0, 36.0, 32.0, 36.0)
        val scroll = pageScroll(page)
        children += scroll
        // More rows come in while scrolling: a big repository lists hundreds.
        scroll.vvalueProperty().addListener { _, _, v ->
            val left = (1 - v.toDouble()) * (page.height - scroll.viewportBounds.height)
            if (rows.size > shown && left < 900) { shown += PAGE; renderGrid() }
        }
        ui.launch { PluginManager.version.collect { applyFilter() } }
    }

    /** As many columns of about 360 px as fit, all as wide as each other. */
    private fun grid() = object : javafx.scene.layout.TilePane(12.0, 10.0) {
        init { alignment = Pos.TOP_LEFT; prefColumns = 1; tileAlignment = Pos.CENTER_LEFT }
        private fun tile(width: Double): Double {
            val columns = ((width + hgap) / (360.0 + hgap)).toInt().coerceAtLeast(1)
            return Math.floor((width - hgap * (columns - 1)) / columns)
        }
        override fun computePrefHeight(width: Double): Double {
            if (width > 0) prefTileWidth = tile(width)
            return super.computePrefHeight(width)
        }
        override fun layoutChildren() {
            if (width > 0) tile(width).let { if (prefTileWidth != it) prefTileWidth = it }
            super.layoutChildren()
        }
    }

    private fun growWide(node: Node) = javafx.scene.layout.HBox.setHgrow(node, Priority.ALWAYS)

    override fun onShow() {
        val repos = RepositoryManager.getRepositories()
        if (repos.map { it.url } == readRepos && System.currentTimeMillis() - readAt < 10 * 60_000L) applyFilter() else refresh()
    }

    fun refresh() {
        val repos = RepositoryManager.getRepositories()
        // What's known stays on screen while the repositories are read again.
        renderRepos(repos, perRepo.filterKeys { it in repos })
        if (loadingRepos) return
        loadingRepos = true
        stats.text = "Reading ${repos.size} repositories…"
        ui.launch {
            val read = withContext(Engine.dispatcher) {
                coroutineScope { repos.map { r -> async { r to RepositoryManager.getRepoPlugins(r) } }.awaitAll() }.toMap()
            }
            perRepo = read
            available = read.values.filterNotNull().flatten()
            loadingRepos = false
            readRepos = repos.map { it.url }.takeIf { read.values.all { v -> v != null } }.orEmpty()
            readAt = System.currentTimeMillis()
            renderRepos(repos, read)
            filling = true
            val selectedRepo = repoFilter.value
            repoFilter.items.setAll(listOf("All repositories") + repos.map { it.name }.distinct())
            repoFilter.value = selectedRepo?.takeIf { it in repoFilter.items } ?: "All repositories"
            val langs = available.mapNotNull { it.plugin.language }.distinct().sortedBy { languageName(it) }
            val selected = language.value
            language.items.setAll(listOf("All languages") + langs.map { "${languageName(it)} ($it)" })
            language.value = selected?.takeIf { it in language.items } ?: "All languages"
            filling = false
            applyFilter()
        }
    }

    private fun renderRepos(repos: List<RepositoryData>, plugins: Map<RepositoryData, List<PluginWrapper>?>) {
        if (repos.isEmpty()) {
            repoList.children.setAll(label("No repositories yet. Paste a repository link above — any CloudStream repository works.", "muted").apply { isWrapText = true })
            return
        }
        val few = if (allRepos || repos.size <= FEW_REPOS + 1) repos else repos.take(FEW_REPOS)
        repoList.children.setAll(few.map { repo ->
            val list = plugins[repo]
            val count = when {
                repo !in plugins -> "loading…"
                list == null -> "unreachable"
                else -> "${list.size} extensions"
            }
            val text = vbox(2.0, label(repo.name, "bold"), label(repo.url, "faint", "small")).apply { minWidth = 0.0; growWide(this) }
            hbox(12.0,
                text,
                label(count, if (list == null && repo in plugins) "error-text" else "muted", "small").apply { minWidth = javafx.scene.layout.Region.USE_PREF_SIZE },
                button("Install all", Icons.DOWNLOAD, "btn-ghost", "btn-small") { installAll(list.orEmpty()) }.apply {
                    isDisable = list.isNullOrEmpty(); minWidth = javafx.scene.layout.Region.USE_PREF_SIZE
                },
                button(null, Icons.DELETE, "btn-danger", "btn-small") { removeRepository(repo) }.tooltip("Remove repository and its extensions"),
            ).apply { styleClass += "card-row" }
        })
        // A long list folds up, so the extensions stay in view.
        if (repos.size > FEW_REPOS + 1) repoList.children += button(if (allRepos) "Show fewer" else "Show all ${repos.size} repositories", null, "btn-ghost", "btn-small") {
            allRepos = !allRepos
            renderRepos(RepositoryManager.getRepositories(), perRepo)
        }.also { VBox.setMargin(it, javafx.geometry.Insets(10.0, 0.0, 0.0, 0.0)) }
    }

    private fun applyFilter() {
        if (filling) return
        val installed = PluginManager.installed()
        val byName = installed.associateBy { it.internalName }
        val offered = available.mapTo(HashSet()) { it.plugin.internalName }
        val rows = available.map { ExtRow(it, byName[it.plugin.internalName]) } +
            installed.filter { it.internalName !in offered }.map { ExtRow(null, it) }
        val words = filterField.text.trim().lowercase().split(' ').filter { it.isNotEmpty() }
        val lang = language.value?.substringAfterLast('(')?.removeSuffix(")")?.takeIf { language.selectionModel.selectedIndex > 0 }
        val repo = repoFilter.value?.takeIf { repoFilter.selectionModel.selectedIndex > 0 }
        val typeSet = TYPE_FILTERS.getOrNull(types.selected)?.second
        // Adult (NSFW) extensions stay out of the list unless turned on in Settings → Profiles; installed ones stay manageable.
        val nsfw = com.lagradost.cloudstream3.linux.ContentFilter.nsfwAllowed
        val hiddenAdult = rows.count { it.installed == null && "NSFW" in it.wrapper?.plugin?.tvTypes.orEmpty() && !nsfw }
        fun text(row: ExtRow): String = row.wrapper?.plugin.let { p ->
            listOfNotNull(row.name, row.internalName, p?.description, p?.language?.let { languageName(it) }, p?.tvTypes?.joinToString(" ") { typeName(it) }).joinToString(" ").lowercase()
        }
        this.rows = rows.filter { row ->
            (nsfw || row.installed != null || "NSFW" !in row.wrapper?.plugin?.tvTypes.orEmpty()) &&
                (words.isEmpty() || text(row).let { t -> words.all { it in t } }) &&
                (lang == null || row.wrapper?.plugin?.language == lang) &&
                (repo == null || row.wrapper?.repository?.name == repo) &&
                (typeSet == null || row.wrapper?.plugin?.tvTypes.orEmpty().any { it in typeSet }) &&
                when (view.selected) {
                    1 -> row.installed != null
                    2 -> row.hasUpdate
                    else -> true
                }
        }.sortedWith(compareBy({ it.installed == null }, { !it.hasUpdate }, { it.name.lowercase() }))
        shown = PAGE
        renderGrid()
        val loaded = Engine.allProviders().size
        if (!loadingRepos) stats.text = "${available.size} available · ${installed.size} installed · $loaded providers loaded" +
            (PluginManager.failures.size.takeIf { it > 0 }?.let { " · $it failed" } ?: "") +
            (if (hiddenAdult > 0) " · $hiddenAdult adult (NSFW) hidden, see Settings → Profiles" else "")
    }

    /** Rows already drawn, by extension: scrolling on, or installing one, draws only what's new. */
    private val drawn = HashMap<String, Pair<List<Any?>, Node>>()

    private fun rowNode(row: ExtRow): Node {
        val state = listOf(row, row.internalName in busy, PluginManager.failures[row.internalName]?.message)
        val key = row.internalName + "|" + row.wrapper?.repositoryData?.url
        drawn[key]?.let { (was, node) -> if (was == state) return node }
        return extRow(row).also { drawn[key] = state to it }
    }

    private fun renderGrid() {
        val (mine, others) = rows.partition { it.installed != null }
        val visible = others.take((shown - mine.size).coerceAtLeast(0))
        if (rows.isEmpty()) drawn.clear()
        installedTitle.text = "Installed · ${mine.size}"
        availableTitle.text = "Available · ${others.size}"
        listOf(installedTitle, installedGrid).forEach { it.isVisible = mine.isNotEmpty(); it.isManaged = it.isVisible }
        listOf(availableTitle, availableGrid).forEach { it.isVisible = others.isNotEmpty(); it.isManaged = it.isVisible }
        fun fill(pane: javafx.scene.layout.Pane, nodes: List<Node>) {
            val old = pane.children
            // Only more at the end (scrolling on): add those, and leave the rest alone.
            if (old.size < nodes.size && old.indices.all { old[it] === nodes[it] }) old.addAll(nodes.subList(old.size, nodes.size))
            else if (old.size != nodes.size || old.indices.any { old[it] !== nodes[it] }) old.setAll(nodes)
        }
        fill(installedGrid, mine.map { rowNode(it) })
        fill(availableGrid, visible.map { rowNode(it) })
        note.text = if (available.isEmpty() && loadingRepos) "Loading extensions…" else "No extensions match these filters"
        note.isVisible = rows.isEmpty(); note.isManaged = note.isVisible
    }

    private fun languageName(code: String) =
        Locale.forLanguageTag(code).getDisplayLanguage(Locale.ENGLISH).ifBlank { code }

    fun promptAddRepository(link: String) {
        val alert = Alert(Alert.AlertType.CONFIRMATION, "Add this extension repository?\n\n$link", ButtonType.OK, ButtonType.CANCEL).apply {
            title = "Add repository"
            headerText = null
            dialogPane.stylesheets += ExtensionsPage::class.java.getResource("/ui/theme.css")!!.toExternalForm()
        }
        if (alert.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK) addRepository(link)
    }

    private fun addRepository(input: String) {
        if (input.isBlank()) return
        ui.launch {
            try {
                val repo = withContext(Engine.dispatcher) { RepositoryManager.addRepository(input.trim()) }
                repoField.clear()
                Toasts.show("Added ${repo.name}")
                refresh()
            } catch (t: Throwable) {
                Toasts.show("Couldn't add repository: ${t.message ?: t}", seconds = 7.0)
            }
        }
    }

    private fun removeRepository(repo: RepositoryData) {
        val alert = Alert(Alert.AlertType.CONFIRMATION, "Remove ${repo.name} and uninstall its extensions?", ButtonType.OK, ButtonType.CANCEL).apply {
            headerText = null
            dialogPane.stylesheets += ExtensionsPage::class.java.getResource("/ui/theme.css")!!.toExternalForm()
        }
        if (alert.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) return
        RepositoryManager.removeRepository(repo.url)
        refresh()
    }

    private fun install(wrapper: PluginWrapper) {
        val name = wrapper.plugin.internalName
        if (!busy.add(name)) return
        renderGrid()
        ui.launch {
            val result = withContext(Engine.dispatcher) { PluginManager.install(wrapper) }
            busy.remove(name)
            result.fold(
                { Toasts.show("Installed ${wrapper.plugin.name}" + it.providers.takeIf { p -> p.isNotEmpty() }?.let { p -> " · ${p.joinToString { a -> a.name }}" }.orEmpty()) },
                { Toasts.show("${wrapper.plugin.name} failed: ${it.message ?: it}", seconds = 8.0) },
            )
            applyFilter()
        }
    }

    private fun installAll(list: List<PluginWrapper>) {
        val installed = PluginManager.installed().map { it.internalName }.toSet()
        list.filter { it.plugin.status != 0 && it.plugin.internalName !in installed }.forEach { install(it) }
    }

    private fun uninstall(row: ExtRow) = Confirm.ask("Uninstall ${row.name}?", "You can install it again from its repository.", "Uninstall") {
        PluginManager.uninstall(row.internalName)
        Toasts.show("Uninstalled ${row.name}")
        applyFilter()
    }

    private fun updateAll() {
        ui.launch {
            Toasts.show("Checking for updates…")
            val updated = withContext(Engine.dispatcher) { PluginManager.updateAll() }
            Toasts.show(if (updated.isEmpty()) "All extensions are up to date" else "Updated ${updated.joinToString()}")
            refresh()
        }
    }

    private fun sideload() {
        val file: File = FileChooser().apply {
            title = "Install extension"
            extensionFilters += FileChooser.ExtensionFilter("CloudStream extension", "*.cs3", "*.jar")
        }.showOpenDialog(scene.window) ?: return
        ui.launch {
            val result = withContext(Engine.dispatcher) { PluginManager.sideload(file) }
            result.fold(
                { Toasts.show("Loaded ${it.manifest.name}: ${it.providers.joinToString { p -> p.name }.ifEmpty { "no providers" }}") },
                { Toasts.show("${file.name} failed: ${it.message ?: it}", seconds = 8.0) },
            )
            applyFilter()
        }
    }

    /** One extension: picture, name, a line about it, and what can be done with it. */
    private fun extRow(row: ExtRow): Node {
        val p = row.wrapper?.plugin
        val iconView = ImageView()
        Images.load(iconView, p?.iconUrl?.replace("%size%", "96"), 40.0, 40.0)
        val iconBox = StackPane(label(row.name.filter { it.isLetterOrDigit() }.take(2).uppercase(), "bold", "muted"), iconView).apply {
            styleClass += "ext-icon"
            setMinSize(40.0, 40.0); setMaxSize(40.0, 40.0)
            roundedClip(this, 11.0)
        }
        val failure = PluginManager.failures[row.internalName]
        val version = (p?.version ?: row.installed?.version)?.let { "v$it" }
        val about = listOfNotNull(
            p?.status?.takeIf { it != 1 }?.let { statusName(it) },
            p?.language?.let { languageName(it) },
            p?.tvTypes?.take(3)?.joinToString(", ") { typeName(it) }?.takeIf { it.isNotBlank() },
            version,
            if (repoFilter.items.size > 2) row.wrapper?.repository?.name else null,
        ).joinToString(" · ")
        val text = vbox(3.0, label(row.name, "bold"),
            if (failure != null) label("Failed to load: ${failure.message ?: failure}", "error-text", "small") else label(about, "faint", "small")).apply {
            growWide(this); minWidth = 0.0
        }
        val actions = hbox(6.0).apply { alignment = Pos.CENTER_RIGHT; minWidth = javafx.scene.layout.Region.USE_PREF_SIZE }
        when {
            row.internalName in busy -> actions.children += ProgressIndicator().apply { setPrefSize(20.0, 20.0) }
            row.installed == null -> actions.children += button("Install", Icons.DOWNLOAD, "btn-ghost", "btn-small") { install(row.wrapper!!) }.apply { isDisable = p?.status == 0 }
            else -> {
                if (row.hasUpdate) actions.children += button("Update", Icons.REFRESH, "btn-accent", "btn-small") { install(row.wrapper!!) }
                // A failed one (e.g. its file is missing after restoring a backup): download it again in one click.
                else if (failure != null) actions.children += button("Reinstall", Icons.REFRESH, "btn-accent", "btn-small") { reinstall(row) }
                actions.children += button(null, Icons.DELETE, "btn-ghost", "btn-small") { uninstall(row) }.tooltip("Uninstall")
            }
        }
        return hbox(12.0, iconBox, text, actions).apply {
            styleClass += "ext-row"
            maxWidth = Double.MAX_VALUE; minHeight = 62.0
            (failure?.let { it.message ?: it.toString() } ?: p?.description)?.takeIf { it.isNotBlank() }?.let { tooltip(it) }
        }
    }

    private fun reinstall(row: ExtRow) {
        if (busy.add(row.internalName)) renderGrid()
        ui.launch {
            val r = withContext(Engine.dispatcher) { PluginManager.reinstall(row.internalName) }
            busy -= row.internalName
            r.onSuccess { Toasts.show("${row.name} works again") }
                .onFailure { Toasts.show("Couldn't reinstall: ${it.message ?: it}", seconds = 8.0) }
            applyFilter()
        }
    }

    private companion object {
        const val PAGE = 60
        const val FEW_REPOS = 3
    }
}

/** Installed Stremio add-ons: add by manifest URL, turn on/off, remove. */
class StremioPane : VBox(18.0) {
    private val field = TextField().apply { promptText = "Add-on address: https://…/manifest.json or stremio://…" }
    private val list = VBox(12.0)
    private val status = label("", "muted")

    init {
        javafx.scene.layout.HBox.setHgrow(field, Priority.ALWAYS)
        val install = button("Install add-on", Icons.ADD, "btn-accent") { install(field.text) }
        field.setOnAction { install(field.text) }
        val header = vbox(4.0, label("Stremio add-ons", "h2"), label(
            "Stremio community add-ons work here: their catalogs show on Home, in Search and in the catalog editor, and their " +
                "streams play in the built-in player. Add-ons that only offer torrents aren't supported.", "muted").apply { isWrapText = true; maxWidth = 900.0 })
        val add = vbox(10.0, label("ADD AN ADD-ON", "section-label"), hbox(10.0, field, install), status).apply { styleClass += "card" }
        children.addAll(header, add, importCard(), list)
        StremioAddons.onChange { javafx.application.Platform.runLater { render() } }
    }

    private var linkJob: kotlinx.coroutines.Job? = null

    /**
     * Your Stremio account's add-ons, brought here: sign in on Stremio's page in the browser (the app waits for it),
     * or with email and password. Nothing about the account is kept.
     */
    private fun importCard(): Node {
        val state = label("", "muted").apply { isWrapText = true }
        val email = TextField().apply { promptText = "Stremio email"; prefColumnCount = 22 }
        val password = javafx.scene.control.PasswordField().apply { promptText = "Password"; prefColumnCount = 16 }
        fun done(r: StremioAddons.ImportResult) { state.text = r.summary(); state.styleClass.setAll("label", "muted"); Toasts.show(r.summary()) }
        fun failed(t: Throwable) { state.text = t.message ?: t.toString(); state.styleClass.setAll("label", "error-text") }
        val browser = button("Sign in with the browser", Icons.ADD, "btn-accent") {
            linkJob?.cancel()
            state.text = "Getting a code from Stremio…"; state.styleClass.setAll("label", "muted")
            linkJob = ui.launch {
                try {
                    val code = withContext(Engine.dispatcher) { com.lagradost.cloudstream3.linux.StremioAccount.createLink() }
                    openUrl(code.link)
                    state.text = "In the page that opened (${code.link}), sign in to Stremio and allow this device (code ${code.code}). Waiting…"
                    repeat(200) {
                        kotlinx.coroutines.delay(3000)
                        val key = withContext(Engine.dispatcher) { com.lagradost.cloudstream3.linux.StremioAccount.readLink(code.code) }
                        if (key != null) {
                            state.text = "Adding your add-ons…"
                            done(withContext(Engine.dispatcher) { com.lagradost.cloudstream3.linux.StremioAccount.import(key, endSession = false) })
                            return@launch
                        }
                    }
                    state.text = "The code ran out: try again."
                } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (t: Throwable) { failed(t) }
            }
        }
        fun withEmail() {
            if (email.text.isBlank() || password.text.isEmpty()) return
            linkJob?.cancel()
            state.text = "Signing in…"; state.styleClass.setAll("label", "muted")
            val (e, p) = email.text.trim() to password.text
            password.clear()
            ui.launch {
                try {
                    val key = withContext(Engine.dispatcher) { com.lagradost.cloudstream3.linux.StremioAccount.login(e, p) }
                    state.text = "Adding your add-ons…"
                    done(withContext(Engine.dispatcher) { com.lagradost.cloudstream3.linux.StremioAccount.import(key, endSession = true) })
                } catch (t: Throwable) { failed(t) }
            }
        }
        password.setOnAction { withEmail() }
        val signIn = button("Sign in and import", null, "btn-ghost") { withEmail() }
        return vbox(10.0, label("IMPORT FROM YOUR STREMIO ACCOUNT", "section-label"),
            label("Adds the add-ons of your Stremio account here. Stream Goat doesn't keep your sign-in or password.", "faint", "small").apply { isWrapText = true },
            browser, hbox(10.0, email, password, signIn), state).apply { styleClass += "card" }
    }

    private fun install(text: String) {
        if (text.isBlank()) return
        status.text = "Installing…"
        status.styleClass.setAll("label", "muted")
        ui.launch {
            try {
                val addon = withContext(Engine.dispatcher) { StremioAddons.install(text) }
                field.clear()
                status.text = "Installed ${addon.manifest.name} ${addon.manifest.version}"
                Toasts.show("${addon.manifest.name} added")
            } catch (t: Throwable) {
                status.text = "Couldn't install: ${t.message ?: t}"
                status.styleClass.setAll("label", "error-text")
            }
        }
    }

    fun render() {
        val addons = StremioAddons.all()
        val nodes = addons.map { card(it) }.toMutableList<Node>()
        if (addons.none { it.url == StremioAddons.CINEMETA }) {
            nodes += hbox(12.0, vbox(2.0, label("Cinemeta", "bold"),
                label("Stremio's official catalog of films and series: popular, new and featured lists with rich details. Add a streaming add-on to play them.", "faint", "small").apply { isWrapText = true }).apply { HBox.setHgrow(this, Priority.ALWAYS) },
                button("Add", Icons.ADD, "btn-ghost") { install(StremioAddons.CINEMETA) }).apply { styleClass += "card" }
        }
        if (addons.isEmpty()) nodes.add(0, label("No add-ons yet. Paste an add-on's manifest address above, or start with Cinemeta below.", "muted"))
        list.children.setAll(nodes)
    }

    private fun card(a: StremioAddons.Addon): Node {
        val m = a.manifest
        val logo = StackPane().apply {
            styleClass += "addon-logo"
            setMinSize(46.0, 46.0); setMaxSize(46.0, 46.0)
            if (m.logo != null) children += ImageView().also { Images.load(it, m.logo, 46.0, 46.0) }
            else children += label(m.name.filter { it.isLetterOrDigit() }.take(2).uppercase(), "bold")
            roundedClip(this, 12.0)
        }
        val catalogs = m.catalogs.count { !it.needsExtra && !LiveTv.isTvType(it.type) }
        val tv = m.catalogs.any { LiveTv.isTvType(it.type) }
        val tags = hbox(6.0, *listOfNotNull(
            if (catalogs > 0) label("$catalogs catalogs", "tag") else null,
            if (tv) label("Live TV channels", "tag", "accent").tooltip("Its TV channels are in Live TV") else null,
            if (m.catalogs.any { it.searchable }) label("Search", "tag") else null,
            if (m.resources.any { it.name == "meta" }) label("Details", "tag") else null,
            if (m.resources.any { it.name == "stream" }) label("Streams", "tag", "accent") else null,
            if (m.resources.any { it.name == "subtitles" }) label("Subtitles", "tag") else null,
            label(m.types.joinToString(" · "), "faint", "small"),
        ).toTypedArray())
        val text = vbox(4.0, hbox(8.0, label(m.name, "bold"), label("v${m.version}", "faint", "small")),
            label(m.description.ifBlank { a.base }, "muted", "small").apply { isWrapText = true; maxHeight = 36.0 }, tags).apply {
            HBox.setHgrow(this, Priority.ALWAYS); minWidth = 0.0
        }
        val api = if (catalogs > 0) Engine.allProviders().firstOrNull { it is StremioApi && it.mainUrl == a.base } else null
        val tune = api?.let { button(null, Icons.TUNE, "btn-ghost") { Nav.window.showOverlay(HomeManager(Engine.providers().filter { p -> p.hasMainPage }, it)) }.tooltip("Choose its catalogs for Home") }
        val remove = button(null, Icons.DELETE, "btn-ghost") { Confirm.ask("Remove ${m.name}?", "You can add the add-on again with its link.", "Remove") { StremioAddons.remove(a.url); Toasts.show("${m.name} removed") } }.tooltip("Remove")
        val toggle = Switch(a.enabled) { StremioAddons.setEnabled(a.url, it) }
        return hbox(14.0, *listOfNotNull(logo, text, tune, remove, toggle).toTypedArray()).apply {
            styleClass += "card"
            if (!a.enabled) opacity = 0.6
        }
    }
}

/** Nuvio plugins: add a repository by its address, switch its plugins on and off. */
class NuvioPane : VBox(18.0) {
    private val field = TextField().apply { promptText = "Repository address: https://…/manifest.json or its GitHub page"; id = "nuvio-address" }
    private val list = VBox(18.0)
    private val status = label("", "muted")
    private var busy = false

    init {
        HBox.setHgrow(field, Priority.ALWAYS)
        val add = button("Add repository", Icons.ADD, "btn-accent") { load(field.text) }
        field.setOnAction { load(field.text) }
        children.addAll(vbox(4.0, label("Nuvio plugins", "h2"), label(
            "Nuvio plugins find streams for films and series. Their streams show in the source list of titles from Cinemeta, other Stremio catalogs and " +
                "Discover. Stream Goat comes with no plugins and doesn't check them: add only ones you trust.", "muted").apply { isWrapText = true; maxWidth = 900.0 }),
            vbox(10.0, label("ADD A PLUGIN REPOSITORY", "section-label"), hbox(10.0, field, add), status).apply { styleClass += "card" }, list)
        var stop: (() -> Unit)? = null
        sceneProperty().addListener { _, _, shown ->
            stop?.invoke()
            stop = if (shown == null) null else NuvioPlugins.onChange { javafx.application.Platform.runLater { render() } }
        }
    }

    private fun load(address: String, name: String? = null) {
        if (address.isBlank() || busy) return
        busy = true
        status.text = if (name == null) "Downloading the plugins…" else "Updating $name…"
        status.styleClass.setAll("label", "muted")
        ui.launch {
            try {
                val repo = withContext(Engine.dispatcher) { NuvioPlugins.add(address) }
                if (name == null) field.clear()
                status.text = if (name == null) "Added ${repo.name}: ${repo.plugins.size} plugins" else "${repo.name} is up to date"
            } catch (t: Throwable) {
                status.text = "Couldn't ${if (name == null) "add it" else "update $name"}: ${t.message ?: t}"
                status.styleClass.setAll("label", "error-text")
            } finally { busy = false }
        }
    }

    fun render() {
        val repos = NuvioPlugins.repos()
        list.children.setAll(if (repos.isEmpty()) listOf(label("No plugin repositories yet. Paste one's address above.", "muted")) else repos.map { section(it) })
    }

    private fun section(repo: NuvioPlugins.Repo): Node {
        val update = button(null, Icons.REFRESH, "btn-ghost") { load(repo.url, repo.name) }.tooltip("Update its plugins")
        val remove = button(null, Icons.DELETE, "btn-ghost") {
            Confirm.ask("Remove ${repo.name}?", "Its plugins go too. You can add it again with its address.", "Remove") { NuvioPlugins.remove(repo.url); Toasts.show("${repo.name} removed") }
        }.tooltip("Remove")
        val about = vbox(3.0, label(repo.name, "h3"), label(listOf(if (repo.enabled) "${repo.plugins.count { it.enabled }} of ${repo.plugins.size} plugins on" else "Off",
            repo.description.ifBlank { repo.url }).joinToString(" · "), "faint", "small")).apply { HBox.setHgrow(this, Priority.ALWAYS); minWidth = 0.0 }
        val head = hbox(10.0, about, update, remove, Switch(repo.enabled) { NuvioPlugins.setEnabled(repo, it) }).apply { alignment = Pos.CENTER_LEFT }
        return VBox(10.0, head).apply { if (repo.enabled) children += repo.plugins.map { card(it) } }
    }

    private fun card(p: NuvioPlugins.Plugin): Node {
        val logo = StackPane().apply {
            styleClass += "addon-logo"
            setMinSize(40.0, 40.0); setMaxSize(40.0, 40.0)
            if (p.logo != null) children += ImageView().also { Images.load(it, p.logo, 40.0, 40.0) }
            else children += label(p.name.filter { it.isLetterOrDigit() }.take(2).uppercase(), "bold")
            roundedClip(this, 10.0)
        }
        val last = NuvioPlugins.lastRuns[p.id]
        val text = vbox(3.0, hbox(8.0, label(p.name, "bold"), label(p.summary(), "faint", "small")), label(p.description, "muted", "small").apply { isManaged = p.description.isNotBlank() }).apply {
            HBox.setHgrow(this, Priority.ALWAYS); minWidth = 0.0
        }
        val ran = label(last?.toString().orEmpty(), if (last?.error != null) "error-text" else "faint", "small").tooltip("The last time it was asked")
        return hbox(14.0, logo, text, ran, Switch(p.enabled) { NuvioPlugins.setEnabled(listOf(p), it) }).apply {
            styleClass += "card"
            alignment = Pos.CENTER_LEFT
            if (!p.enabled) opacity = 0.6
        }
    }
}
