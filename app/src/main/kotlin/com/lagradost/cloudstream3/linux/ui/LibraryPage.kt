package com.lagradost.cloudstream3.linux.ui

import com.lagradost.cloudstream3.linux.Library
import com.lagradost.cloudstream3.newMovieSearchResponse
import javafx.scene.Node
import javafx.scene.layout.FlowPane
import javafx.scene.layout.StackPane
import javafx.scene.layout.VBox
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Continue Watching, bookmarks and full history. */
class LibraryPage : StackPane(), Refreshable {
    private val tabs = ChipGroup { render() }
    private val body = VBox(20.0)
    private val scroll = pageScroll(vbox(22.0, label("Library", "h2"), tabs, body).pad(22.0, 36.0, 40.0, 36.0))
    private var drawn = -1

    init {
        setTabs()
        com.lagradost.cloudstream3.linux.Debrid.onChange { ui.launch { cloud = null; setTabs(); if (scene != null) render() } }
        children += scroll
        Library.onChange { ui.launch { if (scene != null) render() } }
        // The Downloads tab rows update themselves; re-render only when one is added or removed.
        var count = -1
        com.lagradost.cloudstream3.linux.Downloads.onChange {
            javafx.application.Platform.runLater {
                val n = com.lagradost.cloudstream3.linux.Downloads.all().size
                if (n != count) { count = n; if (scene != null && tabs.selected == 3) render() }
            }
        }
    }

    /** What's on the debrid account; there with a service signed in. */
    private var cloud: CloudLibraryView? = null

    private fun setTabs() = tabs.setItems(listOf("Continue Watching", "My list", "History", "Downloads") +
        if (hasCloud) listOf("Cloud library") else emptyList())

    /** Not in kids profiles: it lists everything on the account. */
    private val hasCloud get() = com.lagradost.cloudstream3.linux.Debrid.active && !com.lagradost.cloudstream3.linux.Profiles.current.kids

    override fun onShow() {
        if (wantDownloads) { wantDownloads = false; tabs.select(3) }
        if (wantCloud) { wantCloud = false; if (hasCloud) tabs.select(4) }
        render()
    }

    private fun render() {
        // The keyboard focus stays on the same row or card (e.g. after Mark as watched).
        // Another tab starts at its top; the same one stays where it is.
        val same = tabs.selected == drawn
        drawn = tabs.selected
        if (!same) scroll.vvalue = 0.0
        val place = if (same && scene != null) Place.of(this) else null
        keepFocus(this) {
            body.children.setAll(when (tabs.selected) {
                0 -> continueWatching()
                1 -> bookmarks()
                2 -> history()
                4 -> cloud ?: CloudLibraryView().also { cloud = it }
                else -> DownloadsUi.page()
            })
        }
        place?.restore(this)
    }

    private fun continueWatching(): Node {
        val items = Library.continueWatching()
        if (items.isEmpty()) return emptyState(Icons.PLAY, "Nothing in progress", "Titles you start watching show up here so you can resume where you left off.")
        return FlowPane(18.0, 22.0).apply {
            items.forEach { e ->
                children += WideCard(e.name, listOfNotNull(e.episodeLabel, "${clock(e.position)} / ${clock(e.duration)}").joinToString("  ·  "), e.posterUrl, e.progress,
                    continueActions(e)) {
                    Nav.open(e.apiName, e.url, e.name, e.posterUrl)
                }
            }
        }
    }

    private fun bookmarks(): Node {
        val items = Library.bookmarks()
        if (items.isEmpty()) return emptyState(Icons.BOOKMARK_OUTLINE, "Your list is empty", "Use “Add to Library” on any title to keep it here.")
        return FlowPane(18.0, 22.0).apply {
            items.forEach { b ->
                children += PosterCard(b.name, b.posterUrl, topLeft = b.apiName.take(14), stamp = { stamp(b) }) { Nav.open(b.apiName, b.url, b.name, b.posterUrl) }
            }
        }
    }

    /** The same mark as on every other page (also when it was watched in another extension or on WeTrakr). */
    private suspend fun stamp(b: com.lagradost.cloudstream3.linux.Bookmark): com.lagradost.cloudstream3.linux.WeTrakrSync.Stamp? {
        val type = runCatching { com.lagradost.cloudstream3.TvType.valueOf(b.type.orEmpty()) }.getOrNull()
        val item = com.lagradost.cloudstream3.linux.Engine.provider(b.apiName)?.newMovieSearchResponse(b.name, b.url, type ?: com.lagradost.cloudstream3.TvType.Movie, fix = false)
        if (item != null) return com.lagradost.cloudstream3.linux.WeTrakrSync.stamp(item)
        return if (Library.lastWatched(b.apiName, b.url)?.finished == true) com.lagradost.cloudstream3.linux.WeTrakrSync.Stamp.WATCHED else null
    }

    private fun history(): Node {
        val items = Library.history()
        if (items.isEmpty()) return emptyState(Icons.HISTORY, "No history yet", "Everything you play is listed here.")
        val format = DateTimeFormatter.ofPattern("d MMM, HH:mm").withZone(ZoneId.systemDefault())
        val rows = items.map { e ->
            hbox(14.0,
                label(format.format(Instant.ofEpochMilli(e.updatedAt)), "faint", "small").apply { minWidth = 92.0 },
                vbox(2.0, label(e.name, "bold"), label(listOfNotNull(e.episodeLabel, e.apiName).joinToString("  ·  "), "muted", "small")),
                spacer(),
                if (e.finished) label("✓ Watched", "watched-badge") else progressBar(e.progress, 120.0),
                button(null, if (e.finished) Icons.REPLAY_10 else Icons.CHECK, "btn-ghost", "btn-small") {
                    if (e.finished) Library.markUnwatched(e.apiName, e.url, listOf(e.episodeData)) else Library.markWatched(e)
                }.apply {
                    tooltip(if (e.finished) "Mark as not watched" else "Mark as watched")
                    addEventHandler(javafx.scene.input.MouseEvent.MOUSE_CLICKED) { it.consume() }
                },
                button(null, Icons.DELETE, "btn-ghost", "btn-small") { Library.removeHistory(e.apiName, e.url) }.apply {
                    tooltip("Remove from history")
                    addEventHandler(javafx.scene.input.MouseEvent.MOUSE_CLICKED) { it.consume() }
                },
            ).apply {
                styleClass.addAll("card-row", "hover-row")
                pad(10.0, 12.0)
                onClick { Nav.open(e.apiName, e.url, e.name, e.posterUrl) }
            }
        }
        return vbox(12.0,
            hbox(10.0, spacer(), button("Clear history", Icons.DELETE, "btn-danger", "btn-small") { Library.clearHistory() }),
            VBox(*rows.toTypedArray()).apply { styleClass += "card"; pad(6.0) },
        )
    }

    companion object {
        /** Set before showing the Library to open it on the Downloads tab. */
        @JvmStatic var wantDownloads = false
        /** The same for the Cloud library tab. */
        var wantCloud = false
    }
}
