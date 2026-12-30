package com.lagradost.cloudstream3.linux.ui

import com.lagradost.cloudstream3.linux.AiTranslator
import com.lagradost.cloudstream3.linux.AskAi
import com.lagradost.cloudstream3.linux.ContentFilter
import com.lagradost.cloudstream3.linux.Discover
import com.lagradost.cloudstream3.linux.DiscoverApi
import javafx.geometry.Pos
import javafx.scene.Node
import javafx.scene.control.ProgressIndicator
import javafx.scene.control.ScrollPane
import javafx.scene.control.TextField
import javafx.scene.layout.FlowPane
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.Region
import javafx.scene.layout.StackPane
import javafx.scene.layout.VBox
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Opens a title from Discover or a list: its own page when it has an id (Play searches every extension), else a search. */
fun openDiscover(t: Discover.Title) {
    if (DiscoverApi.canOpen(t.url)) Nav.open(DiscoverApi.api, t) else Nav.window.search(t.searchName ?: t.name)
}

private fun card(t: Discover.Title) = PosterCard.of(t) { openDiscover(t) }

/** Chips that wrap onto more lines instead of running off the side. */
internal fun chipFlow(names: List<String>, selected: Int = -1, onPick: (Int) -> Unit) = FlowPane(8.0, 8.0).apply {
    names.forEachIndexed { i, n ->
        children += label(n, "chip").apply { minWidth = Region.USE_PREF_SIZE; if (i == selected) styleClass += "selected"; onClick { onPick(i) } }
    }
}

/**
 * Discover, as on Android: what's out there from a film database (TMDB with a key, else IMDb's charts), and "Ask":
 * describe what you feel like watching and an AI suggests titles.
 */
class DiscoverPage : StackPane(), Refreshable {
    private val source = label("", "muted")
    private val ask = TextField().apply {
        styleClass.setAll("text-field", "search-field")
        promptText = "Ask: \"a funny space movie\", \"shows like Dark\", \"the film where a robot falls in love\"…"
    }
    private val askButton = button("Ask", Icons.SPARK, "btn-accent") { runAsk() }
    private val answer = VBox(12.0).apply { isVisible = false; isManaged = false }
    private val kind = ChipGroup { load() }
    private val genres = VBox(10.0)
    private val tip = label("Tip: with a free TMDB key (Settings → Metadata & integrations) Discover also shows what's trending, in cinemas and on Netflix, Prime Video, Disney+ and more.",
        "faint", "small").apply { isWrapText = true; maxWidth = 900.0 }
    private val rows = VBox(30.0)
    private var shown = ""
    private var job: Job? = null
    private var asking: Job? = null

    init {
        kind.setItems(listOf("Movies", "Series"))
        val icon = icon(Icons.SPARK, 20.0).apply { styleClass += "accent-icon" }
        val field = StackPane(ask, icon).apply { maxWidth = 760.0; HBox.setHgrow(this, Priority.ALWAYS) }
        StackPane.setAlignment(icon, Pos.CENTER_LEFT)
        StackPane.setMargin(icon, javafx.geometry.Insets(0.0, 0.0, 0.0, 16.0))
        ask.setOnAction { runAsk() }
        askButton.disableProperty().bind(ask.textProperty().map { it.isNullOrBlank() })
        children += pageScroll(vbox(26.0,
            vbox(16.0, vbox(2.0, label("Discover", "h2"), source), hbox(10.0, field, askButton), answer, kind, genres, tip),
            rows).pad(22.0, 36.0, 40.0, 36.0))
    }

    override fun onShow() = load()

    private val series get() = kind.selected == 1

    private fun load() {
        source.text = "From ${Discover.source} · opening a title searches all your extensions"
        tip.isVisible = !Discover.fromTmdb; tip.isManaged = tip.isVisible
        val key = "$series|${Discover.source}"
        if (key == shown) return
        shown = key
        genres.children.clear()
        rows.children.setAll(skeletonShelf(), skeletonShelf())
        job?.cancel()
        job = ui.launch {
            launch {
                val list = runCatching { Discover.genres(series) }.getOrDefault(emptyList())
                genres.children.setAll(chipFlow(list.map { it.second }) { i -> openGenre(list[i].first, list[i].second) })
                if (Discover.fromTmdb) genres.children += chipFlow(Discover.services.map { it.first }) { i ->
                    openGenre(Discover.SERVICE + Discover.services[i].second, "On ${Discover.services[i].first}")
                }
            }
            val list = runCatching { Discover.rows(series) }.getOrDefault(emptyList())
            if (list.isEmpty()) {
                shown = ""
                rows.children.setAll(emptyState(Icons.MOVIE, "Nothing to show", "Couldn't reach ${Discover.source}. Check your connection and try again.",
                    button("Try again", Icons.REFRESH, "btn-accent") { load() }))
                return@launch
            }
            rows.children.clear()
            // A few rows per frame: a page of posters at once held the window up for a moment.
            list.chunked(3).forEach { some ->
                some.forEach { r ->
                    rows.children += Shelf(r.title, onViewAll = r.genre?.let { g -> { openGenre(g, r.title) } }).apply {
                        ContentFilter.filter(r.items).forEach { add(card(it as Discover.Title)) }
                    }
                }
                kotlinx.coroutines.delay(16)
            }
        }
    }

    private fun openGenre(id: String, name: String) = Nav.window.push(DiscoverGenrePage(series, id, name))

    private fun runAsk() {
        val q = ask.text.trim().ifBlank { return }
        asking?.cancel()
        fun show(vararg nodes: Node) { answer.children.setAll(*nodes); answer.isVisible = true; answer.isManaged = true }
        fun clear() { asking?.cancel(); answer.children.clear(); answer.isVisible = false; answer.isManaged = false; ask.clear() }
        show(hbox(12.0, ProgressIndicator().apply { setPrefSize(20.0, 20.0) }, label("Looking for “$q”…", "bold"),
            button("Cancel", null, "btn-ghost", "btn-small") { clear() }))
        asking = ui.launch {
            val a = runCatching { AskAi.ask(q) }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it; AskAi.Answer(emptyList(), false) }
            val titles = ContentFilter.filter(a.titles).map { it as Discover.Title }
            val clear = button("Clear", null, "btn-ghost", "btn-small") { clear() }
            if (titles.isEmpty()) { show(hbox(12.0, label("Nothing found for “$q”", "bold"), clear)); return@launch }
            show(*listOfNotNull(
                Shelf(if (a.byAi) "Picked for “$q”" else "Titles matching “$q”", trailing = clear).apply { titles.forEach { add(card(it)) } },
                if (!a.byAi) label("The AI didn't answer, so these are title matches for your words.", "faint", "small")
                else if (!AiTranslator.ready) label("From a free AI. Your own AI (Settings → Metadata & integrations → AI) gives better picks.", "faint", "small") else null,
            ).toTypedArray())
        }
    }
}

/** Everything in one genre or on one streaming service, sorted; more loads while scrolling. */
class DiscoverGenrePage(private val series: Boolean, private val genre: String, name: String) : StackPane(), Disposable, GlitchNamed {
    override val glitchName = "Discover: $name"
    private val grid = FlowPane(18.0, 22.0)
    private val seen = HashSet<String>()
    private var page = 0
    private var finished = false
    private var job: Job? = null
    private val footer = hbox(10.0).apply { alignment = Pos.CENTER; minHeight = 44.0 }
    private val sorts = Discover.sorts
    private val sort = ChipGroup { restart() }
    private val scroll: ScrollPane

    init {
        sort.setItems(sorts.map { it.label })
        val header = hbox(14.0, button(null, Icons.BACK, "btn-ghost") { Nav.window.back() }.tooltip("Back (Esc)"), label(name, "h2"),
            label(if (series) "Series" else "Movies", "tag"), spacer(), sort)
        scroll = pageScroll(vbox(24.0, header, grid, footer).pad(22.0, 36.0, 40.0, 36.0))
        children += scroll
        scroll.vvalueProperty().addListener { _, _, _ -> more() }
        scroll.viewportBoundsProperty().addListener { _, _, _ -> more() }
        grid.heightProperty().addListener { _, _, _ -> more() }
        restart()
    }

    private fun restart() {
        job?.cancel(); job = null
        page = 0; finished = false; seen.clear(); grid.children.clear()
        if (sort.selected >= 0 && scene != null) scroll.vvalue = 0.0
        more()
    }

    private fun more() {
        if (finished || job?.isActive == true) return
        val below = ((scroll.content as Region).height - scroll.viewportBounds.height) * (1 - scroll.vvalue)
        if (page > 0 && below > scroll.viewportBounds.height * 1.5) return
        footer.children.setAll(ProgressIndicator().apply { setPrefSize(22.0, 22.0); setMaxSize(22.0, 22.0) })
        job = ui.launch {
            val got = runCatching { Discover.page(series, genre, sorts[sort.selected.coerceAtLeast(0)], page + 1) }
                .getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it; null }
            job = null
            if (got == null) {
                footer.children.setAll(label("Couldn't load from ${Discover.source}.", "muted"), button("Try again", Icons.REFRESH, "btn-ghost", "btn-small") { more() })
                return@launch
            }
            page++
            val new = got.filter { ContentFilter.allows(it) && seen.add(it.url) }
            grid.children += new.map(::card)
            finished = got.isEmpty() || new.isEmpty()
            footer.children.setAll(if (finished) listOf(label(if (grid.children.isEmpty()) "Nothing here from ${Discover.source}." else "That's everything · ${grid.children.size} titles", "muted")) else emptyList())
            if (!finished) javafx.application.Platform.runLater { more() }
        }
    }

    override fun dispose() { job?.cancel() }
}
