// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package com.lagradost.cloudstream3.linux.ui

import com.lagradost.cloudstream3.linux.Lyrics
import com.lagradost.cloudstream3.linux.Music
import com.lagradost.cloudstream3.linux.MusicCharts
import com.lagradost.cloudstream3.linux.MusicLibrary
import com.lagradost.cloudstream3.linux.Settings
import com.lagradost.cloudstream3.linux.yt.YtMusic
import javafx.animation.Animation
import javafx.animation.Interpolator
import javafx.animation.KeyFrame
import javafx.animation.KeyValue
import javafx.animation.Timeline
import javafx.geometry.Insets
import javafx.geometry.Pos
import javafx.scene.Node
import javafx.scene.control.TextField
import javafx.scene.image.ImageView
import javafx.scene.input.Clipboard
import javafx.scene.input.ClipboardContent
import javafx.scene.layout.FlowPane
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.Region
import javafx.scene.layout.StackPane
import javafx.scene.layout.VBox
import javafx.scene.shape.Arc
import javafx.scene.shape.Circle
import javafx.util.Duration
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Told about the music while [node] is on screen (and once when it gets there). */
internal fun followMusic(node: Node, ticks: Boolean = false, update: () -> Unit) {
    val open = ArrayList<AutoCloseable>()
    fun set(on: Boolean) {
        open.forEach { it.close() }; open.clear()
        if (!on) return
        open += Music.watch(update)
        if (ticks) open += Music.ticks(update)
        update()
    }
    node.sceneProperty().addListener { _, _, scene -> set(scene != null) }
    if (node.scene != null) set(true)
}

internal fun songCount(n: Int) = if (n == 1) "1 song" else "$n songs"

/** A square cover with rounded corners; [radius] half the size makes it round. */
internal fun cover(url: String?, size: Double, radius: Double): StackPane = StackPane().apply {
    styleClass += "music-cover"
    setMinSize(size, size); setPrefSize(size, size); setMaxSize(size, size)
    val view = ImageView()
    roundedClip(this, radius)
    children += view
    Images.load(view, url?.let(::webAddress), size, size, bias = 0.5)
}

/** Three bars that bounce while music plays (beside the song in the top pill); still when it's paused or in battery saver. */
internal class PlayingBars : HBox(3.0) {
    private val bars = List(3) { Region().apply { styleClass += "music-bar"; minWidth = 3.0; maxWidth = 3.0; minHeight = 15.0; maxHeight = 15.0 } }
    private val scales = bars.map { b -> javafx.scene.transform.Scale(1.0, 0.4, 0.0, 15.0).also { b.transforms += it } }
    private val dance = Timeline(
        *listOf(0.0 to listOf(0.35, 0.9, 0.6), 0.25 to listOf(1.0, 0.4, 0.8), 0.5 to listOf(0.55, 0.75, 0.35), 0.75 to listOf(0.8, 0.35, 1.0), 1.0 to listOf(0.35, 0.9, 0.6)).map { (at, heights) ->
            KeyFrame(Duration.millis(at * 1100), *scales.zip(heights).map { (s, h) -> KeyValue(s.yProperty(), h, Interpolator.EASE_BOTH) }.toTypedArray())
        }.toTypedArray()).apply { cycleCount = Animation.INDEFINITE }

    init {
        alignment = Pos.CENTER; minWidth = Region.USE_PREF_SIZE; maxHeight = 15.0
        children.addAll(bars)
        followMusic(this) { if (Music.playing && !Settings.batterySaver) dance.play() else { dance.pause(); if (!Music.playing) scales.forEach { it.y = 0.4 } } }
        sceneProperty().addListener { _, _, s -> if (s == null) dance.pause() }
    }
}

/** The cover in a circle with the song's progress drawn round it (the small players). */
internal class RingArt(private val size: Double) : StackPane() {
    private val ring = Arc(size / 2, size / 2, size / 2 - 1.5, size / 2 - 1.5, 90.0, 0.0).apply { styleClass += "music-ring"; isManaged = false }
    private val track = Circle(size / 2 - 1.5).apply { styleClass += "music-ring-track" }
    private var shown: String? = null

    init {
        setMinSize(size, size); setPrefSize(size, size); setMaxSize(size, size)
        followMusic(this, ticks = true) {
            val t = Music.current
            if (t?.thumbnail != shown || children.isEmpty()) { shown = t?.thumbnail; children.setAll(track, cover(shown, size - 9, (size - 9) / 2), ring) }
            ring.length = if (Music.length > 0) -360.0 * (Music.position.toDouble() / Music.length).coerceIn(0.0, 1.0) else 0.0
        }
    }
}

/** The song playing as a pill: its cover, name, bars, Play/Pause and Next; a click opens the full-screen player. [close] adds an X. */
internal class MusicPill(close: Boolean = false) : HBox(8.0) {
    private val title = label("", "bold")
    private val by = label("", "muted", "small")
    private val play = button(null, Icons.PLAY, "yt-icon-button") { Music.toggle() }.apply { tooltip("Play or pause") }

    init {
        styleClass.addAll("nav-pill", "music-pill")
        alignment = Pos.CENTER_LEFT
        maxWidth = 380.0; maxHeight = Region.USE_PREF_SIZE
        val words = vbox(1.0, title, by).apply { minWidth = 0.0; alignment = Pos.CENTER_LEFT }
        val open = hbox(10.0, RingArt(44.0), words).apply { minWidth = 0.0; onClick { MusicPlayer.open() } }
        HBox.setHgrow(open, Priority.ALWAYS)
        children.addAll(open, PlayingBars(), play, button(null, Icons.SKIP_NEXT, "yt-icon-button") { Music.next() }.apply { tooltip("Next") })
        if (close) children += button(null, Icons.CLOSE, "yt-icon-button") { Music.stop() }.apply { tooltip("Stop the music") }
        followMusic(this) {
            val t = Music.current
            title.text = t?.title.orEmpty()
            by.text = Music.error ?: if (Music.loading) "Loading…" else t?.artist.orEmpty()
            play.graphic = icon(if (Music.playing) Icons.PAUSE else Icons.PLAY, 20.0)
        }
    }
}

/** A song in a list: picture, title, artist, ⋮. A click plays it (the list after it plays next); a right click or ⋮ opens its menu. */
internal class SongRow(private val t: Music.Track, private val list: List<Music.Track>, private val playlist: String? = null) : HBox(4.0) {
    private val mark = StackPane().apply { styleClass += "music-now"; isVisible = false; isMouseTransparent = true }
    private val by = label("", "muted", "small")

    init {
        styleClass += "music-row"
        alignment = Pos.CENTER_LEFT
        minWidth = 0.0
        val picture = StackPane(cover(t.thumbnail, 54.0, 6.0), mark)
        val words = vbox(3.0, label(t.title, "music-row-title"), by).apply { minWidth = 0.0; alignment = Pos.CENTER_LEFT }
        HBox.setHgrow(words, Priority.ALWAYS)
        by.text = listOfNotNull(t.artist.ifBlank { null }, t.seconds.takeIf { it > 0 }?.let { ytTime(it * 1000) }).joinToString(" · ")
        val song = hbox(14.0, picture, words).apply { minWidth = 0.0; styleClass += "music-row-song"; onClick { Music.play(t, list) } }
        HBox.setHgrow(song, Priority.ALWAYS)
        children.addAll(song, button(null, Icons.MORE, "yt-icon-button") { menu() }.apply { tooltip("More") })
        setOnContextMenuRequested { e -> menu(); e.consume() }
        followMusic(this) {
            val now = Music.current?.url == t.url
            if (now != ("now" in styleClass)) if (now) styleClass += "now" else styleClass.remove("now")
            mark.isVisible = now
            if (now) mark.children.setAll(icon(if (Music.playing) Icons.PAUSE else Icons.PLAY, 20.0))
        }
    }

    private fun menu() = SongMenu.open(t, playlist)
}

/** A square card (a song, a playlist, an album): the cover, its name and a line under it; a Play button shows under the mouse. */
internal class MusicCard(art: String?, title: String, by: String, width: Double = WIDTH, menu: (() -> Unit)? = null, action: () -> Unit) : VBox(8.0) {
    init {
        styleClass += "music-card"
        minWidth = width; prefWidth = width; maxWidth = width
        val play = StackPane(icon(Icons.PLAY, 24.0)).apply { styleClass += "music-card-play"; setMinSize(46.0, 46.0); setMaxSize(46.0, 46.0); isMouseTransparent = true }
        val picture = StackPane(cover(art, width, 14.0), play)
        StackPane.setAlignment(play, Pos.BOTTOM_RIGHT); StackPane.setMargin(play, Insets(0.0, 10.0, 10.0, 0.0))
        children.addAll(picture, vbox(2.0, label(title, "music-card-title").apply { isWrapText = true; maxHeight = 38.0; alignment = Pos.TOP_LEFT }, label(by, "muted", "small")))
        onClick { action() }
        if (menu != null) setOnContextMenuRequested { e -> menu(); e.consume() }
    }
    companion object { const val WIDTH = 180.0 }
}

/** A row of songs as square cards, with Play all; long ones (charts) fill in a few at a time. */
internal fun songShelf(title: String, tracks: List<Music.Track>): Node = Shelf(title, null, pillLink("Play all") { Music.play(tracks.first(), tracks) }).apply {
    styleClass += "music-shelf"
    fillSoftly(row, tracks) { t -> MusicCard(t.thumbnail, t.title, t.artist, menu = { SongMenu.open(t) }) { Music.play(t, tracks) } }
}

/** A row of playlists, albums and mixes: one opens its songs. */
internal fun cardShelf(title: String, cards: List<YtMusic.Card>, open: (YtMusic.Card) -> Unit): Node = Shelf(title).apply {
    styleClass += "music-shelf"
    fillSoftly(row, cards) { c -> MusicCard(c.thumbnail, c.title, c.subtitle) { open(c) } }
}

private fun <T> fillSoftly(row: HBox, items: List<T>, make: (T) -> Node) {
    row.children += items.take(8).map(make)
    if (items.size > 8) ui.launch { items.drop(8).chunked(6).forEach { some -> delay(30); row.children += some.map(make) } }
}

internal fun pillLink(text: String, action: () -> Unit): Node = label(text, "music-pill-link").apply { minWidth = Region.USE_PREF_SIZE; onClick { action() } }

internal fun tag(text: String, accent: Boolean) = label(text.uppercase(), if (accent) "music-tag-accent" else "music-tag").apply { minWidth = Region.USE_PREF_SIZE }

/** A sheet from the bottom of the window (the song menu, saving to a playlist), closed by a click beside it or Esc. */
internal fun bottomSheet(vararg content: Node): StackPane = StackPane().apply {
    val scrim = Region().apply { styleClass += "scrim"; onClick(false) { Nav.window.closeOverlay() } }
    val sheet = VBox(*content).apply {
        styleClass.addAll("sheet", "music-sheet"); maxWidth = 820.0; maxHeight = Region.USE_PREF_SIZE; setOnMouseClicked { it.consume() }
        StackPane.setAlignment(this, Pos.BOTTOM_CENTER)
    }
    children.addAll(scrim, sheet)
}

/** What can be done with a song, as in YouTube Music's app. */
internal object SongMenu {
    fun open(t: Music.Track, playlist: String? = null) {
        val close = { Nav.window.closeOverlay(); Unit }
        fun line(path: String, text: String, action: () -> Unit) = hbox(18.0, icon(path, 21.0), label(text, "music-menu-text")).apply { styleClass += "music-menu-line"; onClick { close(); action() } }
        fun tile(path: String, text: String, action: () -> Unit) = VBox(8.0,
            StackPane(icon(path, 24.0)).apply { styleClass += "music-tile"; minHeight = 64.0; onClick { close(); action() } },
            label(text, "bold")).apply { alignment = Pos.CENTER; HBox.setHgrow(this, Priority.ALWAYS); prefWidth = 100.0; maxWidth = Double.MAX_VALUE }
        val liked = MusicLibrary.isFavourite(t)
        val words = vbox(2.0, label(t.title, "h3"), label(t.artist, "muted")).apply { minWidth = 0.0; HBox.setHgrow(this, Priority.ALWAYS) }
        Nav.window.showOverlay(bottomSheet(*listOfNotNull(
            hbox(12.0, cover(t.thumbnail, 50.0, 6.0), words,
                button(null, if (liked) Icons.FAVORITE else Icons.FAVORITE_OUTLINE, "yt-icon-button") { close(); MusicLibrary.toggleFavourite(t) }.apply { tooltip(if (liked) "Unlike" else "Like") },
                button(null, Icons.CLOSE, "yt-icon-button") { close() }.apply { tooltip("Close") }).apply { pad(16.0) },
            Popover.separator(),
            hbox(12.0, tile(Icons.QUEUE_MUSIC, "Play next") { Music.playNext(t) }, tile(Icons.PLAYLIST_ADD, "Save to playlist") { SaveToPlaylist.open(t) }, tile(Icons.SHARE, "Share") { share(t) }).apply { pad(16.0) },
            line(Icons.RADIO, "Start mix") { Music.startMix(t) },
            line(Icons.QUEUE_MUSIC, "Add to queue") { Music.addToQueue(t) },
            line(Icons.EDIT, if (Lyrics.own(t.url) != null) "Change your lyrics" else "Add lyrics") { LyricsSheet.open(t) },
            line(if (liked) Icons.FAVORITE else Icons.FAVORITE_OUTLINE, if (liked) "Remove from liked songs" else "Add to liked songs") { MusicLibrary.toggleFavourite(t) },
            line(Icons.VIDEOCAM, "Music video") { MusicPlayer.video(t) },
            playlist?.let { p -> line(Icons.CLOSE, "Remove from $p") { MusicLibrary.removeFromPlaylist(p, t) } },
        ).toTypedArray()))
    }

    private fun share(t: Music.Track) {
        val link = Music.videoId(t)?.let { "\nhttps://music.youtube.com/watch?v=$it" }.orEmpty()
        Clipboard.getSystemClipboard().setContent(ClipboardContent().apply { putString("${t.title} — ${t.artist}$link") })
        Toasts.show("Song copied: paste it anywhere to share it")
    }
}

/** A small sheet with a title and a close button (saving to a playlist, a new one, Music's setup). */
private fun dialog(title: String, vararg content: Node): StackPane = StackPane().apply {
    val scrim = Region().apply { styleClass += "scrim"; onClick(false) { Nav.window.closeOverlay() } }
    val sheet = VBox(14.0, hbox(14.0, label(title, "h2"), spacer(), button(null, Icons.CLOSE, "btn-ghost") { Nav.window.closeOverlay() }.apply { tooltip("Close") }), *content).apply {
        styleClass += "sheet"; pad(24.0, 26.0); maxWidth = 560.0; maxHeight = Region.USE_PREF_SIZE; setOnMouseClicked { it.consume() }
    }
    children.addAll(scrim, sheet)
}

private fun nameField(prompt: String, done: (String) -> Unit) = TextField().apply { promptText = prompt; setOnAction { text.trim().takeIf { it.isNotEmpty() }?.let(done) } }

internal object SaveToPlaylist {
    fun open(t: Music.Track) {
        fun save(name: String) { Nav.window.closeOverlay(); MusicLibrary.addToPlaylist(name, t) }
        val name = nameField("New playlist name", ::save)
        val lists = VBox(2.0, *MusicLibrary.playlists.keys.map { p -> hbox(12.0, icon(Icons.QUEUE_MUSIC, 20.0), label(p, "music-menu-text")).apply { styleClass += "music-menu-line"; onClick { save(p) } } }.toTypedArray())
        val scroll = pageScroll(lists).apply { maxHeight = 300.0; properties -= PAGE_SCROLL }
        Nav.window.showOverlay(dialog("Save to playlist", *listOfNotNull<Node>(scroll.takeIf { MusicLibrary.playlists.isNotEmpty() },
            hbox(10.0, name.apply { HBox.setHgrow(this, Priority.ALWAYS) }, button("Create and save", Icons.ADD, "btn-accent") { name.text.trim().takeIf { it.isNotEmpty() }?.let(::save) })).toTypedArray()))
        if (MusicLibrary.playlists.isEmpty()) name.requestFocus()
    }
}

internal object NewPlaylist {
    fun open(made: (String) -> Unit) {
        fun make(name: String) { Nav.window.closeOverlay(); MusicLibrary.createPlaylist(name); made(name) }
        val name = nameField("Name", ::make)
        Nav.window.showOverlay(dialog("New playlist", hbox(10.0, name.apply { HBox.setHgrow(this, Priority.ALWAYS) }, button("Create", Icons.ADD, "btn-accent") { name.text.trim().takeIf { it.isNotEmpty() }?.let(::make) })))
        name.requestFocus()
    }
}

/**
 * Your own lyrics for a song: a subtitle or lyrics file, or pasted text. Kept for the song; shared with other listeners
 * unless that's switched off.
 */
internal object LyricsSheet {
    private const val MAX = 300_000
    private const val EXAMPLE = "Paste the lyrics here, for example:   00:00:20,000 --> 00:00:35,000   The first line of the song"
    /** Goes up when a song's lyrics were added, changed or removed: the lyrics shown are read again. */
    var version = 0
        private set

    private fun changed() { version++; Music.changed() }

    fun open(t: Music.Track) {
        val mine = Lyrics.own(t.url)
        val note = label("", "bold").apply { isWrapText = true }
        fun say(text: String?, wrong: Boolean = false) { note.text = text.orEmpty(); note.styleClass.remove("error-text"); if (wrong) note.styleClass += "error-text"; note.isVisible = text != null; note.isManaged = text != null }
        val box = javafx.scene.control.TextArea(mine.orEmpty()).apply { promptText = EXAMPLE; isWrapText = true; prefRowCount = 9; styleClass += "music-lyrics-box" }
        fun tell() {
            box.styleClass.remove("rtl"); if (box.text.lineSequence().any(Lyrics::rightToLeft) && rtlFont) box.styleClass += "rtl"
            say(Lyrics.about(box.text)?.let { "✓ $it" } ?: if (box.text.isNotBlank()) "No lyrics in this text yet." else null)
        }
        box.textProperty().addListener { _, _, _ -> tell() }
        val share = javafx.scene.control.CheckBox("Share with other listeners").apply { isSelected = if (mine != null) Lyrics.isShared(t.url) else Lyrics.sharing }
        fun choose() {
            val file = javafx.stage.FileChooser().apply {
                title = "Choose lyrics"
                extensionFilters += javafx.stage.FileChooser.ExtensionFilter("Lyrics and subtitles", "*.srt", "*.vtt", "*.lrc", "*.ass", "*.ssa", "*.txt")
                extensionFilters += javafx.stage.FileChooser.ExtensionFilter("All files", "*.*")
            }.showOpenDialog(Nav.window.stage) ?: return
            val text = runCatching { if (file.length() > MAX) "" else lyricsText(file.readBytes()) }.getOrElse { say("Couldn't open that file: ${it.message}", true); return }
            if (Lyrics.about(text) == null) say("No lyrics in that file. Choose a .srt, .vtt, .lrc, .ass or .txt file.", true) else box.text = text.trim()
        }
        fun paste() {
            val text = Clipboard.getSystemClipboard().string.orEmpty()
            if (text.isBlank()) say("Nothing copied yet: copy the lyrics first.", true)
            else if (text.length > MAX) say("That's too long for a song's lyrics.", true)
            else box.text = text.trim()
        }
        fun save() {
            if (Lyrics.about(box.text) == null) { say("Choose a file or paste the lyrics first.", true); return }
            Nav.window.closeOverlay()
            save(t, box.text, share.isSelected)
        }
        val fromListener = Lyrics.isFromListener(t.url)
        val hint = when {
            mine != null -> "These show instead of the lyrics found by themselves."
            fromListener -> "The lyrics showing now were shared by another listener. If they're wrong, say so, or add better ones here."
            else -> "Choose a subtitle or lyrics file (.srt, .vtt, .lrc), or paste the text with its times. They're kept for this song."
        }
        Nav.window.showOverlay(dialog(if (mine != null) "Your lyrics" else "Add lyrics",
            label(hint, "muted").apply { isWrapText = true; minHeight = Region.USE_PREF_SIZE },
            hbox(10.0, button("Choose a file", Icons.FOLDER, "btn-ghost") { choose() }, button("Paste", Icons.SUBTITLES, "btn-ghost") { paste() }), box, note,
            VBox(4.0, share, label("Everyone who plays this song in Stream Goat can see them. Only the lyrics and the song's name are sent, nothing about you.", "muted")
                .apply { isWrapText = true; minHeight = Region.USE_PREF_SIZE; Insets(0.0, 0.0, 0.0, 26.0).let { padding = it } }),
            hbox(10.0, *listOfNotNull(
                if (mine != null) button("Remove", Icons.DELETE, "btn-ghost") { Nav.window.closeOverlay(); remove(t) }
                else if (fromListener) button("These are wrong", Icons.CLOSE, "btn-ghost") { Nav.window.closeOverlay(); wrong(t) } else null,
                spacer(), button("Save", Icons.CHECK, "btn-accent") { save() }).toTypedArray())))
        tell()
        box.requestFocus()
    }

    internal fun save(t: Music.Track, text: String, share: Boolean) {
        Lyrics.saveOwn(t.url, text)
        Lyrics.sharing = share
        changed()
        ui.launch {
            if (share && Lyrics.timed(Lyrics.read(text))) {
                val why = Lyrics.share(t)
                Toasts.show(if (why == null) "Lyrics saved and shared" else "Lyrics saved, not shared: $why")
            } else {
                Toasts.show(if (share) "Lyrics saved. Without times they aren't shared." else "Lyrics saved")
                if (!Lyrics.takeBack(t.url)) Toasts.show("The shared copy couldn't be removed: check your internet, then save again")
            }
        }
    }

    private fun remove(t: Music.Track) {
        Lyrics.removeOwn(t.url)
        changed()
        Toasts.show("Lyrics removed")
        ui.launch { Lyrics.takeBack(t.url) }
    }

    private fun wrong(t: Music.Track) {
        val id = Lyrics.wrong(t.url) ?: return
        changed()
        Toasts.show("Thanks. These won't show again here.")
        ui.launch { Lyrics.report(id) }
    }

    /** A file's text: UTF-8 or UTF-16, else an older code page (the Arabic one when most of it isn't Latin letters). */
    internal fun lyricsText(b: ByteArray): String {
        if (b.size >= 2 && (b[0] == 0xFF.toByte() && b[1] == 0xFE.toByte() || b[0] == 0xFE.toByte() && b[1] == 0xFF.toByte())) return String(b, Charsets.UTF_16)
        runCatching { return Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(b)).toString() }
        val high = b.count { it < 0 }
        val latin = b.count { it.toInt().toChar().let { c -> c in 'a'..'z' || c in 'A'..'Z' } }
        return String(b, java.nio.charset.Charset.forName(if (high > latin) "windows-1256" else "windows-1252"))
    }
}

/** The country and song languages for Music's charts (Settings → Music, and Music's first-time setup). */
internal fun musicChoices(changed: () -> Unit): List<Node> {
    val here = Settings.musicCountry.ifBlank { java.util.Locale.getDefault().country.lowercase() }
    val countries = java.util.Locale.getISOCountries().map { it.lowercase() to java.util.Locale.of("", it).getDisplayCountry(java.util.Locale.ENGLISH) }.sortedBy { it.second }
    val country = javafx.scene.control.ComboBox<String>().apply {
        items.setAll(countries.map { it.second }); prefWidth = 260.0; visibleRowCount = 14
        selectionModel.select(countries.indexOfFirst { it.first == here })
        setOnAction { countries.getOrNull(selectionModel.selectedIndex)?.let { Settings.musicCountry = it.first; changed() } }
    }
    val chips = FlowPane(8.0, 8.0)
    fun draw() { chips.children.setAll(MusicCharts.languages.keys.map { l ->
        val at = Settings.musicLanguages.indexOf(l)
        label(if (at >= 0) "${at + 1}. $l" else l, "chip").apply {
            if (at >= 0) styleClass += "selected"
            onClick { Settings.musicLanguages = Settings.musicLanguages.let { if (l in it) it - l else it + l }; keepFocus(chips) { draw() }; changed() }
        }
    }) }
    draw()
    return listOf(label("Your country", "bold"), country, label("Song languages (pick one or more)", "bold"), chips,
        label("Music's Home shows the top songs in your country, in each language and worldwide, from free public charts (Apple Music, Deezer). They play from YouTube.", "muted").apply { isWrapText = true })
}

/** The first time Music opens: your country and song languages, for the charts. */
internal fun openMusicSetup(changed: () -> Unit) {
    Settings.musicSetupDone = true
    Nav.window.showOverlay(dialog("Set up Music", *musicChoices(changed).toTypedArray(), hbox(10.0, spacer(), button("Done", Icons.CHECK, "btn-accent") { Nav.window.closeOverlay() })))
}
