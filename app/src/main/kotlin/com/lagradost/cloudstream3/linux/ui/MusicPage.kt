// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package com.lagradost.cloudstream3.linux.ui

import com.lagradost.cloudstream3.linux.HistoryStore
import com.lagradost.cloudstream3.linux.Music
import com.lagradost.cloudstream3.linux.MusicCharts
import com.lagradost.cloudstream3.linux.MusicLibrary
import com.lagradost.cloudstream3.linux.Settings
import com.lagradost.cloudstream3.linux.yt.Yt
import com.lagradost.cloudstream3.linux.yt.YtMusic
import javafx.geometry.Insets
import javafx.geometry.Pos
import javafx.scene.Node
import javafx.scene.control.ProgressIndicator
import javafx.scene.control.TextField
import javafx.scene.input.KeyCode
import javafx.scene.input.KeyEvent
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.Region
import javafx.scene.layout.StackPane
import javafx.scene.layout.VBox
import javafx.scene.shape.Circle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What Music's pages show, kept while the app runs, so coming back shows the same page at once. */
internal object MusicFeed {
    /** The charts last shown, with the country and languages they were for. */
    var charts: Pair<String, List<MusicCharts.Chart>> = "" to emptyList()
    /** Quick picks as they were when the Music tab opened: kept while songs play (they'd change with each one). */
    var quickPicks: List<Music.Track> = emptyList()
    /** Your playlists on YouTube and YouTube Music (signed in), and the songs of the ones opened. */
    var ytLists: List<Yt.Item> = emptyList()
    var ytmLists: List<YtMusic.Card> = emptyList()
    val listSongs = HashMap<String, List<Music.Track>>()
    /** The account Music's shelves were loaded for. */
    var loadedFor = -1
    /** Tests and pictures: nothing is asked for. */
    var offlineForTests = false

    val moods = listOf("Energize", "Relax", "Feel good", "Party", "Commute", "Workout", "Romance", "Sad", "Focus", "Sleep")
    val genres = listOf("Bollywood & Indian", "Punjabi", "Pop", "Hip-hop", "Romance", "Indie & alternative", "Chill", "Classical",
        "Sufi & Qawwali", "Rock", "Lo-fi", "Ghazal", "Arabic", "K-Pop", "Soundtracks", "Workout")
    private val colors = listOf("7C4DFF", "FF4081", "E53935", "FF6D00", "00BFA5", "9E9E9E", "40C4FF", "BDBDBD", "66BB6A", "D50000", "8D6E63", "FFD600", "FF7043", "EC407A", "26C6DA", "FFAB00")
    fun genreColor(i: Int) = "#" + colors[i % colors.size]

    fun tracks(items: List<HistoryStore.Entry>) = items.map { Music.Track(it.id, it.title, it.subtitle, it.image, 0) }
    fun choices() = Settings.musicCountry + Settings.musicLanguages
    val quick: List<Music.Track> get() = Music.ytmQuick.ifEmpty { quickPicks }

    fun forgetAccount() { Music.forgetAccountPicks(); quickPicks = emptyList(); ytLists = emptyList(); ytmLists = emptyList(); listSongs.clear() }
}

/**
 * The Music tab, laid out as on Android tablets and TVs: Home (moods, a featured list, Quick picks, YouTube Music's
 * shelves, charts), Explore, Library and Search in one pill, the song playing in a pill beside it, and a full-screen
 * player with lyrics.
 */
class MusicPage : VBox(8.0), Refreshable, Disposable, OwnBack, GlitchNamed {
    override val glitchName get() = "Music: " + (list?.title ?: if (searching) "search" else section)
    private var section = "home"
    private var searching = false
    /** A mood, genre or playlist opened on top of the section. */
    private var list: SongList? = null
    private val top = MusicTop()
    private val body = StackPane().apply { setVgrow(this, Priority.ALWAYS); minHeight = 0.0 }
    private val home by lazy { MusicHome(::openMood, ::openCard) }
    private val explore by lazy { MusicExplore(::openMood) }
    private val library by lazy { MusicShelf(::openList) }
    private val search by lazy { MusicSearch { ownBack() } }
    private val account = Yt.watchAccount { top.draw(); if (scene != null) onShow() }
    private var loading: Job? = null

    init {
        styleClass += "music-page"
        pad(4.0, 28.0, 0.0, 28.0)
        children.addAll(top, body)
        musicKeys(this)
        draw()
    }

    override fun onShow() {
        if (!Settings.musicSetupDone && !MusicFeed.offlineForTests) openMusicSetup { loadCharts() }
        // Nothing playing: the last song is ready to continue where it stopped.
        Music.restoreLast()
        load()
        (body.children.firstOrNull() as? Refreshable)?.onShow()
    }

    /** Home's shelves: once when the tab opens, and again for another account or after Refresh. */
    private fun load() {
        if (MusicFeed.offlineForTests || loading?.isActive == true) return
        if (MusicFeed.loadedFor != Yt.accountVersion) { if (MusicFeed.loadedFor >= 0) MusicFeed.forgetAccount(); MusicFeed.loadedFor = Yt.accountVersion }
        loading = ui.launch {
            withContext(Dispatchers.IO) { runCatching { Yt.init(); Yt.refreshAccount() } }
            launch { charts() }
            if (Music.ytmQuick.isEmpty()) Music.loadYtMusic()
            (Music.current ?: MusicFeed.tracks(MusicLibrary.songs.items.take(1)).firstOrNull())?.let { runCatching { Music.loadSuggestions(it) } }
            if (Music.popular.isEmpty()) runCatching { Music.loadPopular() }.onFailure { if (it is CancellationException) throw it; android.util.Log.w("music", "popular: ${it.message}") }
            keepPicks()
            home.loaded = true
            Music.changed()
        }
    }

    private fun loadCharts() { ui.launch { charts() } }

    /** The charts for your country, languages and the world (Settings → Music), once a day. */
    private suspend fun charts() {
        val choices = MusicFeed.choices()
        val fresh = runCatching { MusicCharts.load() }.getOrDefault(emptyList())
        if (choices == MusicFeed.choices() && (fresh.isNotEmpty() || MusicFeed.charts.first != choices)) { MusicFeed.charts = choices to fresh; Music.changed() }
    }

    private fun keepPicks() { if (MusicFeed.quickPicks.isEmpty()) MusicFeed.quickPicks = Music.suggestions.ifEmpty { Music.popular } }

    // ---------- moving around ----------

    private fun draw() {
        top.draw()
        val l = list
        val main = !searching && l == null
        top.isVisible = main; top.isManaged = main
        val view: Node = when {
            l != null -> l
            searching -> search
            section == "explore" -> explore
            section == "library" -> library
            else -> home
        }
        if (body.children.singleOrNull() !== view) body.children.setAll(view)
        if (view === search) search.focusField()
    }

    fun open(name: String) { section = name; list = null; searching = false; draw(); (body.children.firstOrNull() as? Refreshable)?.onShow() }
    private fun openSearch() { searching = true; draw() }

    override fun ownBack(): Boolean {
        when {
            list != null -> list = null
            searching -> searching = false
            section != "home" -> section = "home"
            else -> return false
        }
        draw()
        return true
    }

    private fun openMood(name: String) = show(SongList(name) { Music.search("$name songs") })

    /** A YouTube Music playlist, album or mix: its songs; a single song plays. */
    private fun openCard(c: YtMusic.Card) {
        val id = c.browseId ?: run { c.videoId?.let { Music.play(Music.Track("https://www.youtube.com/watch?v=$it", c.title, c.subtitle, c.thumbnail, 0)) }; return }
        openList("ytm:$id", c.title)
    }

    private fun show(l: SongList) { list = l; draw() }

    internal fun openList(id: String, name: String) = show(when {
        id == "fav" -> SongList(name, now = { MusicFeed.tracks(MusicLibrary.favourites.items) })
        id == "recent" -> SongList(name, now = { MusicFeed.tracks(MusicLibrary.songs.items.take(100)) }, action = "Clear" to { Confirm.ask("Clear recently played?", "The songs themselves aren't affected.", "Clear") { MusicLibrary.songs.clear(); Music.changed() } })
        id.startsWith("ytm:") -> SongList(name) { MusicFeed.listSongs[id] ?: YtMusic.songs(id.removePrefix("ytm:")).also { if (it.isNotEmpty()) MusicFeed.listSongs[id] = it } }
        id.startsWith("yt:") -> SongList(name) {
            MusicFeed.listSongs[id] ?: Yt.open(MusicFeed.ytLists.first { "yt:" + it.playlistId == id }).items.filter { it.isVideo }.map { i ->
                Music.Track("https://www.youtube.com/watch?v=${i.videoId}", i.title, i.subtitle.substringBefore('•').trim().removeSuffix(" - Topic"), i.thumbnail, i.durationMs / 1000)
            }.also { if (it.isNotEmpty()) MusicFeed.listSongs[id] = it }
        }
        else -> SongList(name, playlist = name, now = { MusicLibrary.playlists[name].orEmpty() }, action = "Delete" to {
            Confirm.ask("Delete $name?", "The playlist is removed. The songs themselves aren't affected.") { MusicLibrary.deletePlaylist(name); ownBack() }
        })
    })

    override fun dispose() { account.close(); loading?.cancel() }

    /** Home · Explore · Library · Search in one pill, the song playing beside it, then Refresh, Settings and the account. */
    private inner class MusicTop : HBox(12.0) {
        private val pill = HBox(2.0).apply { styleClass.addAll("nav-pill", "music-tabs"); alignment = Pos.CENTER; maxHeight = Region.USE_PREF_SIZE; minWidth = Region.USE_PREF_SIZE }
        private val playing = MusicPill()
        private val round = HBox(8.0).apply { alignment = Pos.CENTER; minWidth = Region.USE_PREF_SIZE }

        init {
            alignment = Pos.CENTER_LEFT
            minHeight = 56.0
            val note = StackPane(icon(Icons.MUSIC_NOTE, 20.0)).apply { styleClass += "music-note"; setMinSize(38.0, 38.0); setMaxSize(38.0, 38.0) }
            val middle = StackPane(playing).apply { StackPane.setAlignment(playing, Pos.CENTER_RIGHT); minWidth = 0.0; HBox.setHgrow(this, Priority.ALWAYS) }
            children.addAll(note, pill, middle, round)
            followMusic(this) { playing.isVisible = Music.current != null }
        }

        fun draw() = keepFocus(this) {
            fun tab(id: String, name: String) = label(name, "nav-tab").apply { minWidth = Region.USE_PREF_SIZE; if (id == section) styleClass += "active"; onClick { open(id) } }
            pill.children.setAll(tab("home", "Home"), tab("explore", "Explore"), tab("library", "Library"),
                label("Search", "nav-tab").apply { graphic = icon(Icons.SEARCH, 15.0); graphicTextGap = 7.0; minWidth = Region.USE_PREF_SIZE; onClick { openSearch() } })
            fun round(path: String, name: String, action: (Node) -> Unit) = StackPane(icon(path, 20.0)).apply { styleClass += "nav-round"; tooltip(name); onClick { action(this) } }
            round.children.setAll(
                round(Icons.REFRESH, "Refresh") { MusicFeed.forgetAccount(); loading?.cancel(); loading = null; home.loaded = false; load() },
                round(Icons.SETTINGS, "Music settings") { Nav.window.openSettings("music") },
                round(Icons.ACCOUNT, if (Yt.signedIn) Yt.accountName ?: "Your account" else "Sign in") { a ->
                    if (!Yt.signedIn) YtSignInSheet.open() else Popover.show(a, Popover.panel(
                        Popover.row(icon(Icons.LIBRARY, 18.0), "Your library") { open("library") },
                        Popover.row(icon(Icons.SETTINGS, 18.0), "Music settings") { Nav.window.openSettings("music") },
                        Popover.row(icon(Icons.ACCOUNT, 18.0), "Sign out") { ui.launch { Yt.signOut() } }))
                }.apply { if (Yt.signedIn) styleClass += "music-signed-in" })
        }
    }
}

/** Space, K, M, N and P, and a keyboard's own media keys (when a button or a text box doesn't take them first). */
internal fun musicKeys(page: Node) = page.addEventHandler(KeyEvent.KEY_PRESSED) { e ->
    if (e.target is javafx.scene.control.TextInputControl || e.isShortcutDown || e.isAltDown || e.isControlDown || Music.current == null) return@addEventHandler
    when (e.code) {
        KeyCode.SPACE, KeyCode.K, KeyCode.PLAY, KeyCode.PAUSE -> Music.toggle()
        KeyCode.M -> Music.toggleMute()
        KeyCode.N, KeyCode.TRACK_NEXT -> Music.next()
        KeyCode.P, KeyCode.TRACK_PREV -> Music.previous()
        KeyCode.J -> Music.seekTo(Music.position - 10_000)
        KeyCode.L -> Music.seekTo(Music.position + 10_000)
        else -> return@addEventHandler
    }
    e.consume()
}

private fun wait() = StackPane(ProgressIndicator().apply { setMaxSize(40.0, 40.0) }).apply { minHeight = 160.0 }

/** Parts of a page, each drawn again only when what it shows has changed (so nothing jumps while songs play). */
private class Parts : VBox(22.0) {
    private class Part(var shows: Any?, var node: Node)
    private val parts = LinkedHashMap<String, Part>()
    private var order = emptyList<Node>()

    /** [all]: a part's name, what it shows (null: left out) and how it's drawn. */
    fun set(all: List<Triple<String, Any?, () -> Node>>) {
        val wanted = all.filter { it.second != null }
        parts.keys.retainAll(wanted.map { it.first }.toSet())
        wanted.forEach { (name, shows, draw) ->
            val old = parts[name]
            if (old == null) parts[name] = Part(shows, draw()) else if (old.shows != shows) { old.shows = shows; old.node = draw() }
        }
        val now = wanted.map { parts.getValue(it.first).node }
        if (now != order) { order = now; children.setAll(now) }
    }
}

private class MusicHome(private val openMood: (String) -> Unit, private val openCard: (YtMusic.Card) -> Unit) : StackPane() {
    private val parts = Parts()
    /** Everything has been asked for: no waiting circle any more. */
    var loaded = MusicFeed.offlineForTests

    init {
        children += pageScroll(parts.pad(2.0, 12.0, 30.0, 0.0))
        followMusic(this) { draw() }
    }

    private fun draw() {
        val quick = MusicFeed.quick.ifEmpty { Music.suggestions.ifEmpty { Music.popular } }
        val recent = MusicFeed.tracks(MusicLibrary.songs.items.take(20))
        val liked = MusicFeed.tracks(MusicLibrary.favourites.items.take(20))
        // A featured playlist (YouTube Music's first one) or the first quick pick, big, at the top.
        val featured = Music.ytmShelves.firstOrNull { it.cards.isNotEmpty() }?.let { it.cards.first() to it.title }
        val charts = MusicFeed.charts.takeIf { it.first == MusicFeed.choices() }?.second.orEmpty()
        val ytm = Music.ytmShelves
        fun <T> some(list: List<T>) = list.takeIf { it.isNotEmpty() }
        parts.set(buildList {
            add(Triple("moods", MusicFeed.moods) { chipLine(HBox(8.0, *MusicFeed.moods.map { m -> label(m, "music-mood").apply { minWidth = Region.USE_PREF_SIZE; onClick { openMood(m) } } }.toTypedArray())) })
            add(Triple("featured", featured ?: quick.firstOrNull()) { Featured(featured, quick, openCard) })
            add(Triple("recent", some(recent)) { songShelf("Jump back in", recent) })
            add(Triple("quick", some(quick)) { VBox(8.0,
                HBox(label("Quick picks", "shelf-title"), spacer(), pillLink("Play all") { Music.play(quick.first(), quick) }).apply { alignment = Pos.CENTER_LEFT; styleClass += "music-shelf" },
                CardGrid(420.0, 18.0, 2.0).apply { children += quick.take(12).map { SongRow(it, quick) } }) })
            add(Triple("from", if (ytm.isNotEmpty()) "ytm" else null) { label("FROM YOUTUBE MUSIC", "music-over") })
            ytm.forEachIndexed { i, sh -> add(Triple("ytm$i", sh) { if (sh.songs.size >= 2) songShelf(sh.title, sh.songs) else cardShelf(sh.title, sh.cards, openCard) }) }
            if (ytm.isEmpty()) Music.shelves.forEachIndexed { i, sh -> add(Triple("yt$i", sh) { songShelf(sh.first, sh.second) }) }
            charts.forEach { c -> add(Triple("chart" + c.key, c) { songShelf(c.title, c.tracks) }) }
            add(Triple("liked", some(liked)) { songShelf("Your liked songs", liked) })
            add(Triple("trending", some(Music.popular).takeIf { ytm.none { it.title == "Trending" } }) { songShelf("Trending", Music.popular) })
            add(Triple("empty", (if (loaded) "nothing" else "wait").takeIf { quick.isEmpty() && charts.isEmpty() && ytm.isEmpty() }) {
                if (loaded) emptyState(Icons.MUSIC_NOTE, "Couldn't load Music", "YouTube Music didn't answer. Check your connection, then press Refresh above.") else wait() })
        })
    }
}

/** Home's big card: the cover (a record peeking out behind it), what it is, its title and Open / Play. */
private class Featured(card: Pair<YtMusic.Card, String>?, quick: List<Music.Track>, openCard: (YtMusic.Card) -> Unit) : HBox(36.0) {
    init {
        styleClass += "music-featured"
        alignment = Pos.CENTER_LEFT
        val first = quick.firstOrNull()
        val open = { if (card != null) openCard(card.first) else first?.let { Music.play(it, quick) }; Unit }
        val subtitle = card?.first?.subtitle ?: first?.artist.orEmpty()
        val buttons = hbox(10.0, button(if (card?.first?.browseId != null) "Open" else "Play", Icons.PLAY, "btn-accent", "music-big-button") { open() })
        if (card == null && quick.size > 1) buttons.children += button("Shuffle", Icons.SHUFFLE, "btn-ghost", "music-big-button") { Music.changeShuffle(true); Music.play(quick.random(), quick) }
        val words = VBox(8.0, hbox(8.0, tag("Featured", true), tag(card?.second ?: "Quick picks", false)),
            label(card?.first?.title ?: first?.title, "music-featured-title").apply { isWrapText = true; maxHeight = 88.0; minHeight = Region.USE_PREF_SIZE },
            label(subtitle, "music-featured-by").apply { isWrapText = true; maxHeight = 40.0; isVisible = subtitle.isNotBlank(); isManaged = isVisible },
            buttons.apply { padding = Insets(10.0, 0.0, 0.0, 0.0) }).apply { alignment = Pos.CENTER_LEFT; minWidth = 0.0 }
        setHgrow(words, Priority.ALWAYS)
        children.addAll(sleeve(card?.first?.thumbnail ?: first?.thumbnail).apply { onClick { open() } }, words)
    }

    /** A square cover with a record half out from behind it. */
    private fun sleeve(art: String?): StackPane {
        val size = 190.0
        val disc = StackPane(Circle(size * 0.47).apply { styleClass += "music-disc" }, *(1..6).map { k -> Circle(size * 0.47 * (0.4 + k * 0.09)).apply { styleClass += "music-groove" } }.toTypedArray(),
            Circle(size * 0.15).apply { styleClass += "music-disc-middle" }).apply { maxWidth = Region.USE_PREF_SIZE }
        val front = StackPane(cover(art, size, 14.0)).apply { styleClass += "music-sleeve"; maxWidth = Region.USE_PREF_SIZE }
        return StackPane(disc, front).apply {
            minWidth = size * 1.3; maxWidth = minWidth; minHeight = size; maxHeight = size
            StackPane.setAlignment(disc, Pos.CENTER_RIGHT); StackPane.setAlignment(front, Pos.CENTER_LEFT)
        }
    }
}

private class MusicExplore(openMood: (String) -> Unit) : StackPane() {
    private val parts = Parts()

    init {
        children += pageScroll(parts.pad(2.0, 12.0, 30.0, 0.0))
        followMusic(this) {
            parts.set(listOf(
                Triple("big", "big") { HBox(12.0).apply { children += listOf("New releases" to "New songs this week", "Charts" to "Top songs this week", "Party" to "Party").map { (name, q) ->
                    label(name, "music-explore-big").apply { maxWidth = Double.MAX_VALUE; prefWidth = 200.0; HBox.setHgrow(this, Priority.ALWAYS); onClick { openMood(q) } } } } },
                Triple("trending", Music.popular.takeIf { it.isNotEmpty() }) { songShelf("Trending", Music.popular) },
                Triple("genres", "genres") { VBox(12.0, label("Moods & genres", "shelf-title"), CardGrid(230.0, 10.0, 10.0).apply { children += MusicFeed.genres.mapIndexed { i, g ->
                    HBox(14.0, Region().apply { minWidth = 5.0; maxWidth = 5.0; style = "-fx-background-color: ${MusicFeed.genreColor(i)};" }, label(g, "bold")).apply {
                        styleClass += "music-genre"; alignment = Pos.CENTER_LEFT; minHeight = 54.0; prefHeight = 54.0; isFillHeight = true; roundedClip(this, 10.0); onClick { openMood(g) }
                    } } }).apply { styleClass += "music-shelf" } },
            ))
        }
    }
}

/** Library: the songs you like, your playlists here and on YouTube, and what you played. */
private class MusicShelf(private val openList: (String, String) -> Unit) : StackPane(), Refreshable {
    private class Item(val id: String, val name: String, val about: String, val cover: String?)
    private var filter = "all"
    private val chips = HBox(8.0)
    private val rows = VBox(2.0)
    private var drawn: Any? = null
    private var asking: Job? = null

    init {
        val new = button("New", Icons.ADD, "music-new") { NewPlaylist.open { openList(it, it) } }.apply { tooltip("New playlist") }
        StackPane.setAlignment(new, Pos.BOTTOM_RIGHT); StackPane.setMargin(new, Insets(0.0, 24.0, 24.0, 0.0))
        children.addAll(pageScroll(VBox(12.0, chips, rows).pad(2.0, 12.0, 90.0, 0.0)), new)
        followMusic(this) { draw() }
    }

    override fun onShow() {
        if (!Yt.signedIn || MusicFeed.offlineForTests || asking?.isActive == true) return
        asking = ui.launch {
            if (MusicFeed.ytmLists.isEmpty()) MusicFeed.ytmLists = runCatching { YtMusic.playlists() }.getOrDefault(emptyList())
            if (MusicFeed.ytmLists.isEmpty() && MusicFeed.ytLists.isEmpty()) MusicFeed.ytLists = runCatching { Yt.playlists().items.filter { it.playlistId != null } }.getOrDefault(emptyList())
            draw()
        }
    }

    private fun draw() {
        val all = buildList {
            val songs = MusicLibrary.songs.items; val liked = MusicLibrary.favourites.items
            if (filter != "recent") {
                add(Item("fav", "Liked songs", "Auto playlist · ${songCount(liked.size)}", null))
                MusicLibrary.playlists.forEach { (name, s) -> add(Item("pl:$name", name, "Playlist · ${songCount(s.size)}", s.firstOrNull()?.thumbnail)) }
            }
            if (filter != "playlists") add(Item("recent", "Recently played", songCount(songs.size), songs.firstOrNull()?.image))
            if (filter != "recent") {
                MusicFeed.ytmLists.forEach { add(Item("ytm:" + it.browseId, it.title, it.subtitle.ifBlank { "Your YouTube Music playlist" }, it.thumbnail)) }
                if (MusicFeed.ytmLists.isEmpty()) MusicFeed.ytLists.forEach { add(Item("yt:" + it.playlistId, it.title, "Your YouTube playlist", it.thumbnail)) }
            }
        }
        val now = filter to all.map { listOf(it.id, it.name, it.about, it.cover) }
        if (now == drawn) return
        drawn = now
        keepFocus(this) {
            chips.children.setAll(listOf("all" to "All", "playlists" to "Playlists", "recent" to "Recent").map { (id, name) ->
                label(name, "music-mood").apply { if (filter == id) styleClass += "selected"; onClick { filter = id; draw() } } })
            rows.children.setAll(all.map { i ->
                val picture = when {
                    i.id == "fav" -> StackPane(icon(Icons.FAVORITE, 28.0)).apply { styleClass += "music-liked"; setMinSize(62.0, 62.0); setMaxSize(62.0, 62.0) }
                    i.cover != null -> cover(i.cover, 62.0, 8.0)
                    else -> StackPane(icon(Icons.QUEUE_MUSIC, 26.0)).apply { styleClass += "music-no-cover"; setMinSize(62.0, 62.0); setMaxSize(62.0, 62.0) }
                }
                hbox(16.0, picture, vbox(3.0, label(i.name, "music-row-title"), label(i.about, "muted")).apply { alignment = Pos.CENTER_LEFT }).apply {
                    styleClass += "music-row"; pad(8.0, 10.0); onClick { openList(i.id.let { if (it.startsWith("pl:")) it.removePrefix("pl:") else it }, i.name) } }
            })
        }
    }
}

/** A playlist's, a mood's or a genre's songs, under its name with Back, Play all and Shuffle. */
private class SongList(val title: String, private val playlist: String? = null, private val now: (() -> List<Music.Track>)? = null, action: Pair<String, () -> Unit>? = null,
    private val ask: (suspend () -> List<Music.Track>)? = null) : VBox(8.0) {
    private val rows = VBox(2.0)
    private val buttons = hbox(10.0)
    private var songs: List<Music.Track>? = null
    private var filling: Job? = null

    constructor(title: String, ask: suspend () -> List<Music.Track>) : this(title, null, null, null, ask)

    init {
        val pill = MusicPill()
        val middle = StackPane(pill).apply { StackPane.setAlignment(pill, Pos.CENTER_RIGHT); minWidth = 0.0; HBox.setHgrow(this, Priority.ALWAYS) }
        children.addAll(hbox(12.0, button(null, Icons.BACK, "btn-ghost") { Nav.window.back() }.apply { tooltip("Back (Esc)") }, label(title, "h2").apply { minWidth = 60.0 },
            *listOfNotNull<Node>(action?.let { (name, run) -> button(name, null, "btn-ghost", "btn-small") { run() } }).toTypedArray(), middle).apply { minHeight = 56.0 },
            pageScroll(VBox(8.0, buttons, rows).pad(0.0, 12.0, 30.0, 0.0)).apply { setVgrow(this, Priority.ALWAYS); minHeight = 0.0 })
        if (now != null) followMusic(this) { pill.isVisible = Music.current != null; show(now.invoke()) }
        else { followMusic(this) { pill.isVisible = Music.current != null }; load() }
    }

    private fun load() {
        rows.children.setAll(wait()); buttons.children.clear()
        ui.launch {
            runCatching { ask!!() }.onSuccess(::show).onFailure {
                if (it is CancellationException) throw it
                rows.children.setAll(emptyState(Icons.MUSIC_NOTE, "Couldn't load these songs", it.message ?: "$it", button("Try again", Icons.REFRESH, "btn-accent") { load() }))
            }
        }
    }

    private fun show(list: List<Music.Track>) {
        if (list == songs) return
        songs = list
        filling?.cancel()
        buttons.children.setAll(if (list.isEmpty()) emptyList() else listOf(
            button("Play all", Icons.PLAY, "btn-accent") { Music.changeShuffle(false); Music.play(list.first(), list) },
            button("Shuffle", Icons.SHUFFLE, "btn-ghost") { Music.changeShuffle(true); Music.play(list.random(), list) }))
        if (list.isEmpty()) { rows.children.setAll(label(if (ask != null) "Nothing found." else "Nothing here yet. Click ⋮ on a song (or right-click it) to like or save it.", "muted").apply { pad(12.0, 4.0) }); return }
        rows.children.setAll(list.take(20).map { SongRow(it, list, playlist) })
        if (list.size > 20) filling = ui.launch { list.drop(20).chunked(12).forEach { some -> kotlinx.coroutines.delay(30); rows.children += some.map { SongRow(it, list, playlist) } } }
    }
}

/** Search: songs from YouTube Music, the top result big. */
private class MusicSearch(back: () -> Unit) : VBox(8.0) {
    private val field = TextField().apply { styleClass.setAll("text-field", "yt-search"); promptText = "Search songs, artists, albums"; setOnAction { run(text.trim()) } }
    private val results = VBox(2.0)
    private var job: Job? = null

    init {
        val glass = icon(Icons.SEARCH, 18.0)
        val box = StackPane(field, glass).apply { StackPane.setAlignment(glass, Pos.CENTER_LEFT); StackPane.setMargin(glass, Insets(0.0, 0.0, 0.0, 16.0)); styleClass.addAll("nav-pill", "yt-top"); HBox.setHgrow(this, Priority.ALWAYS); minWidth = 200.0 }
        val pill = MusicPill()
        children.addAll(hbox(12.0, button(null, Icons.BACK, "btn-ghost") { back() }.apply { tooltip("Back (Esc)") }, box, pill).apply { minHeight = 56.0 },
            pageScroll(results.pad(4.0, 12.0, 30.0, 0.0)).apply { setVgrow(this, Priority.ALWAYS); minHeight = 0.0 })
        followMusic(this) { pill.isVisible = Music.current != null; pill.isManaged = pill.isVisible }
        say("Search for a song or an artist. Music plays from YouTube, sound only, without ads, and keeps playing while you use the rest of the app.")
    }

    private fun say(text: String) { results.children.setAll(label(text, "muted").apply { isWrapText = true; pad(14.0, 4.0) }) }

    fun focusField() { javafx.application.Platform.runLater { if (scene != null) field.requestFocus() } }

    private fun run(q: String) {
        if (q.isEmpty()) return
        job?.cancel()
        results.children.setAll(wait())
        job = ui.launch {
            runCatching { Music.lookUp(q) }.onSuccess { show(it, q) }.onFailure { if (it is CancellationException) throw it; say("Search failed: ${it.message}") }
        }
    }

    private fun show(songs: List<Music.Track>, q: String) {
        val top = songs.firstOrNull() ?: run { say("Nothing found for “$q”"); return }
        val words = VBox(4.0, label(top.title, "h2"), label("Song · ${top.artist}" + (top.seconds.takeIf { it > 0 }?.let { " · " + ytTime(it * 1000) } ?: ""), "muted"),
            hbox(10.0, button("Play", Icons.PLAY, "btn-accent") { Music.play(top, songs) }, button("Save", Icons.PLAYLIST_ADD, "btn-ghost") { SaveToPlaylist.open(top) }).apply { padding = Insets(8.0, 0.0, 0.0, 0.0) })
            .apply { alignment = Pos.CENTER_LEFT; minWidth = 0.0 }
        results.children.setAll(listOf<Node>(hbox(16.0, cover(top.thumbnail, 110.0, 10.0), words).apply { styleClass += "music-top-result"; setOnContextMenuRequested { SongMenu.open(top) } }) + songs.drop(1).map { SongRow(it, songs) })
    }
}
