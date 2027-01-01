// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package com.lagradost.cloudstream3.linux.ui

import com.lagradost.cloudstream3.linux.Lyrics
import com.lagradost.cloudstream3.linux.LyricsMotion
import com.lagradost.cloudstream3.linux.Music
import com.lagradost.cloudstream3.linux.MusicLibrary
import com.lagradost.cloudstream3.linux.Settings
import com.lagradost.cloudstream3.linux.yt.Yt
import javafx.animation.AnimationTimer
import javafx.geometry.Pos
import javafx.scene.Node
import javafx.scene.control.ProgressIndicator
import javafx.scene.effect.DropShadow
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.Region
import javafx.scene.layout.StackPane
import javafx.scene.layout.VBox
import javafx.scene.paint.Color
import javafx.scene.paint.CycleMethod
import javafx.scene.paint.LinearGradient
import javafx.scene.paint.Stop
import javafx.scene.text.Text
import javafx.scene.text.TextFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * The full-screen player, as on Android tablets and TVs: the cover on a record player on the left; the title, actions,
 * timeline and controls on the right, with Lyrics · Up next · Info under them. The corner button shows the lyrics alone, big.
 */
class MusicPlayer : StackPane(), OwnBack {
    private val heading = label("NOW PLAYING", "music-over")
    private val smallPlay = round(Icons.PAUSE, "Play or pause") { Music.toggle() }
    private val words = round(Icons.FULLSCREEN, "Lyrics alone") { showLyrics(!lyricsOnly) }
    private val change = round(Icons.EDIT, "Add or change lyrics") { Music.current?.let(LyricsSheet::open) }
    private val body = StackPane().apply { VBox.setVgrow(this, Priority.ALWAYS); minHeight = 0.0 }
    private var lyricsOnly = false
    private val whole by lazy { WholePlayer() }

    init {
        styleClass += "music-player"
        // Black stays black on AMOLED screens.
        if (Theme.mode == ThemeMode.AMOLED) styleClass += "plain"
        val bar = hbox(14.0, round(Icons.CHEVRON_DOWN, "Close (Esc)") { ownBack() || Nav.window.closeCover() }, heading, spacer(), change, smallPlay, words)
        children += VBox(10.0, bar, body).pad(16.0, 40.0, 0.0, 40.0)
        musicKeys(this)
        followMusic(this) {
            // Nothing playing any more: the player closes.
            if (Music.current == null) javafx.application.Platform.runLater { if (scene != null && Music.current == null) Nav.window.closeCover() }
            smallPlay.children.setAll(icon(if (Music.playing) Icons.PAUSE else Icons.PLAY, 20.0))
        }
        showLyrics(false)
    }

    private fun round(path: String, name: String, action: () -> Unit) = StackPane(icon(path, 20.0)).apply { styleClass += "nav-round"; tooltip(name); onClick { action() } }

    internal fun showLyrics(on: Boolean) {
        lyricsOnly = on
        heading.text = if (on) "LYRICS" else "NOW PLAYING"
        smallPlay.isVisible = on
        change.isVisible = on
        words.children.setAll(icon(if (on) Icons.FULLSCREEN_EXIT else Icons.FULLSCREEN, 20.0))
        words.styleClass.remove("active"); if (on) words.styleClass += "active"
        body.children.setAll(if (on) LyricsView(big = true) else whole)
    }

    override fun ownBack(): Boolean { if (!lyricsOnly) return false; showLyrics(false); return true }

    companion object {
        fun open() { if (Music.current != null) Nav.window.showCover(MusicPlayer()) }

        /** The song's video, in the YouTube tab's player (the music pauses: one thing at a time). */
        fun video(t: Music.Track) {
            val id = Music.videoId(t) ?: run { Toasts.show("Play this song first, then open its video"); return }
            Music.pauseForVideo()
            Nav.window.closeCover()
            Nav.window.watchYt(Yt.videoItem(id, t.title, t.artist, t.thumbnail, t.seconds * 1000))
        }
    }
}

private class WholePlayer : HBox(24.0) {
    private val record = Turntable()
    private val title = label("", "music-title").apply { isWrapText = true; maxHeight = 92.0 }
    private val by = label("", "music-by")
    private val actions = HBox(8.0)
    private val seek = SeekBar { Music.seekTo(it) }.apply { styleClass += "music-seek" }
    private val at = label("", "yt-time")
    private val end = label("", "yt-time")
    private val play = StackPane().apply { styleClass += "music-play"; setMinSize(64.0, 64.0); setMaxSize(64.0, 64.0); tooltip("Play or pause (Space)"); onClick { Music.toggle() } }
    private val volume = YtVolume(muted = { Music.muted }, change = Music::changeVolume, toggle = Music::toggleMute)
    private var tab = "lyrics"
    private val tabs = HBox(6.0)
    private val page = StackPane().apply { VBox.setVgrow(this, Priority.ALWAYS); minHeight = 0.0 }
    private var shown: String? = null

    init {
        val left = StackPane(record).apply { minWidth = 0.0; minHeight = 0.0 }
        val right = VBox(6.0, label("PLAYING FROM YOUTUBE", "music-over", "accent-text"), title, by,
            chipLine(actions).also { VBox.setMargin(it, javafx.geometry.Insets(8.0, 0.0, 6.0, 0.0)) },
            seek, hbox(8.0, at, spacer(), end),
            hbox(18.0, control(Icons.SKIP_PREVIOUS, "Previous (P)") { Music.previous() }, play, control(Icons.SKIP_NEXT, "Next (N)") { Music.next() }, spacer(), volume),
            tabs, Region().apply { styleClass += "popover-separator" }, page).apply { minWidth = 0.0; minHeight = 0.0 }
        children.addAll(left, right)
        // 42 % for the record, the rest for the song.
        widthProperty().addListener { _, _, w -> val x = (w.toDouble() - 24) * 0.42; left.minWidth = x; left.prefWidth = x; left.maxWidth = x }
        setHgrow(right, Priority.ALWAYS)
        followMusic(this) { update() }
        followMusic(seek, ticks = true) { tick() }
        drawTabs()
    }

    private fun control(path: String, name: String, action: () -> Unit) = button(null, path, "yt-icon-button") { action() }.apply { graphic = icon(path, 28.0); tooltip(name) }

    private fun action(path: String, name: String, on: Boolean = false, run: () -> Unit) = label(name, "music-action").apply {
        graphic = icon(path, 15.0); graphicTextGap = 7.0; minWidth = Region.USE_PREF_SIZE; if (on) styleClass += "on"; onClick { run() }
    }

    private fun update() {
        val t = Music.current ?: return
        record.art(t.thumbnail)
        title.text = t.title
        by.text = Music.error ?: if (Music.loading) "Loading…" else t.artist
        by.styleClass.remove("error-text"); if (Music.error != null) by.styleClass += "error-text"
        play.children.setAll(if (Music.loading) ProgressIndicator().apply { setMaxSize(28.0, 28.0) } else icon(if (Music.playing) Icons.PAUSE else Icons.PLAY, 32.0))
        val liked = MusicLibrary.isFavourite(t)
        keepFocus(actions) { actions.children.setAll(
            action(if (liked) Icons.FAVORITE else Icons.FAVORITE_OUTLINE, "Like", liked) { MusicLibrary.toggleFavourite(t) },
            action(Icons.PLAYLIST_ADD, "Playlist") { SaveToPlaylist.open(t) },
            action(Icons.RADIO, "Radio") { Music.startMix(t) },
            action(Icons.SHUFFLE, "Shuffle", Music.shuffle) { Music.changeShuffle(!Music.shuffle) },
            action(if (Music.repeat == 2) Icons.REPEAT_ONE else Icons.REPEAT, if (Music.repeat == 2) "Repeat this song" else "Repeat", Music.repeat > 0) { Music.changeRepeat((Music.repeat + 1) % 3) },
            action(Icons.VIDEOCAM, "Music video") { MusicPlayer.video(t) }) }
        volume.update()
        if (shown != t.url) { shown = t.url; if (tab == "info") drawPage() }
        tick()
    }

    private fun tick() {
        if (!seek.dragging) seek.set(Music.position, Music.length)
        at.text = ytTime(Music.position); end.text = ytTime(Music.length)
    }

    private fun drawTabs(): Unit = keepFocus(tabs) {
        tabs.children.setAll(listOf("lyrics" to "LYRICS", "next" to "UP NEXT", "info" to "INFO").map { (id, name) ->
            label(name, "music-tab").apply { if (id == tab) styleClass += "active"; onClick { tab = id; drawTabs() } } })
        if (tab == "lyrics") tabs.children.addAll(spacer(), button(null, Icons.EDIT, "yt-icon-button") { Music.current?.let(LyricsSheet::open) }.apply { graphic = icon(Icons.EDIT, 17.0); tooltip("Add or change lyrics") })
        drawPage()
    }

    private fun drawPage(): Unit { page.children.setAll(when (tab) { "next" -> NextSongs(); "info" -> info(); else -> LyricsView(big = false) }) }

    private fun info(): Node {
        val t = Music.current ?: return Region()
        val rows = listOfNotNull("Title" to t.title, "Artist" to t.artist.ifBlank { "Unknown" }, (Music.length.takeIf { it > 0 } ?: (t.seconds * 1000)).takeIf { it > 0 }?.let { "Length" to ytTime(it) },
            "Plays from" to "YouTube", "Up next" to songCount(Music.upNext.size))
        return pageScroll(VBox(12.0, *rows.map { (k, v) -> HBox(label(k, "muted").apply { minWidth = 120.0 }, label(v).apply { isWrapText = true }) }.toTypedArray()).pad(14.0, 4.0))
    }
}

/** What plays after this song, then similar songs (YouTube Music's suggestions). */
private class NextSongs : StackPane() {
    private val rows = VBox(2.0)
    private var drawn: Any? = null
    init {
        children += pageScroll(rows.pad(6.0, 8.0, 24.0, 0.0))
        followMusic(this) {
            val next = Music.upNext.take(50)
            val similar = Music.suggestions.filter { s -> s.url != Music.current?.url && next.none { it.url == s.url } }.take(30)
            val now = next to similar
            if (now != drawn) {
                drawn = now
                rows.children.setAll(next.map { SongRow(it, Music.queue) } + (if (similar.isEmpty()) emptyList() else
                    listOf<Node>(label("Similar songs", "h3").apply { pad(14.0, 4.0, 6.0, 4.0) }) + similar.map { t -> SongRow(t, listOf(t) + similar.filter { it.url != t.url }) }))
                if (rows.children.isEmpty()) rows.children += label("Nothing after this song yet.", "muted").apply { pad(12.0, 4.0) }
            }
        }
    }
}

/**
 * Synced lyrics: the line being sung fills with the accent as it's sung and stays in view; a click on a line goes there.
 * [big]: the lyrics alone (large lines, the sung one about a third down); otherwise a few lines under the controls.
 */
internal class LyricsView(private val big: Boolean) : StackPane() {
    private val lines = VBox(if (big) 14.0 else 8.0)
    private val scroll = pageScroll(lines)
    private var url: String? = null
    private var list: List<Lyrics.Line> = emptyList()
    private var version = 0
    private var now = -2
    /** Scrolled by hand: it stays there for a few seconds. */
    private var heldUntil = 0L
    private var motion = LyricsMotion.FILL

    /** While something in the sung line moves: draws it evenly between the player's own reports (ten a second at most). */
    private val clock = object : AnimationTimer() {
        private var on = false
        private var said = -1L
        private var saidAt = 0L
        private var drawn = 0L
        private var at = 0L
        override fun handle(time: Long) {
            val line = list.getOrNull(now)
            if (scene == null || !Music.playing || line == null || Music.position - line.ms >= motion.moving) { stop(); line?.let { draw(Music.position) }; return }
            if (Music.position != said) { said = Music.position; saidAt = time }
            if (Settings.batterySaver && time - drawn < 64_000_000) return
            drawn = time
            val next = said + ((time - saidAt) / 1e6 * Settings.musicSpeed).toLong().coerceAtMost(700)
            // A report a little behind what's drawn already: it waits there (a jump back in the song goes there).
            if (next > at || at - next > 700) at = next
            draw(at)
        }
        override fun start() { if (!on) { on = true; said = -1; at = 0; super.start() } }
        override fun stop() { on = false; super.stop() }
        val running get() = on
    }

    init {
        styleClass += if (big) "music-lyrics-big" else "music-lyrics"
        lines.pad(12.0, 10.0, if (big) 400.0 else 160.0, 0.0)
        children += scroll
        scroll.addEventFilter(javafx.scene.input.ScrollEvent.SCROLL) { heldUntil = System.currentTimeMillis() + 5_000 }
        followMusic(this) { Music.current?.let { if (it.url != url || version != LyricsSheet.version) load(it) } }
        followMusic(lines, ticks = true) { sing() }
        // The page got its size: the sung line is where it belongs from the start.
        heightProperty().addListener { _, _, _ -> javafx.application.Platform.runLater { follow(false) } }
    }

    private fun load(t: Music.Track) {
        url = t.url
        version = LyricsSheet.version
        Lyrics.cached(t.url)?.let { show(it); return }
        children.setAll(ProgressIndicator().apply { setMaxSize(34.0, 34.0) })
        ui.launch {
            val found = runCatching { Lyrics.find(t) }.onFailure { if (it is CancellationException) throw it }.getOrDefault(emptyList())
            if (url == t.url && version == LyricsSheet.version) show(found)
            else if (url == t.url) load(t)
        }
    }

    private fun show(found: List<Lyrics.Line>) {
        list = found; now = -2
        if (found.isEmpty()) {
            children.setAll(VBox(14.0, label("No synced lyrics found for this song", "muted"), button("Add lyrics", Icons.ADD, "btn-accent") { Music.current?.let(LyricsSheet::open) })
                .apply { alignment = Pos.CENTER; maxHeight = Region.USE_PREF_SIZE })
            return
        }
        val timed = Lyrics.timed(found)
        val sung = found.filter { it.text.isNotBlank() }
        val rightward = sung.count { Lyrics.rightToLeft(it.text) } * 2 > sung.size
        motion = Settings.lyricsMotion
        lines.children.setAll(found.map { l -> LyricLine(l, rightward, motion).apply { if (timed) onClick { heldUntil = 0; Music.seekTo(l.ms) } else styleClass += "still" } })
        scroll.vvalue = 0.0
        children.setAll(scroll)
        sing()
        javafx.application.Platform.runLater { follow(false) }
    }

    private fun sing() {
        // Lyrics without times only stand there.
        if (list.isEmpty() || lines.children.size != list.size || !Lyrics.timed(list)) return
        val i = list.indexOfLast { it.ms <= Music.position }
        if (i != now) {
            val before = now
            now = i
            // Only the lines that change: the ones between the old and the new sung line.
            val range = if (before == -2) list.indices else (minOf(before, i).coerceAtLeast(0)..maxOf(before, i).coerceAtMost(list.lastIndex))
            for (k in range) (lines.children[k] as LyricLine).mark(if (k == i) "sung" else if (k < i) "past" else null)
            follow(before != -2)
        }
        val line = list.getOrNull(i) ?: return
        if (Music.playing && Music.position - line.ms < motion.moving) clock.start()
        if (!clock.running || i != shown) draw(Music.position)
        shown = i
    }
    private var shown = -1

    private fun draw(position: Long) {
        val line = list.getOrNull(now) ?: return
        // It's sung until its end (the next line's start when it has none).
        val end = line.end ?: list.getOrNull(now + 1)?.ms ?: (line.ms + 4000)
        (lines.children.getOrNull(now) as? LyricLine)?.sing(position - line.ms, end - line.ms)
    }

    private fun follow(smoothly: Boolean) {
        val l = lines.children.getOrNull(now.coerceAtLeast(0)) ?: return
        if (now < 0 || System.currentTimeMillis() < heldUntil || lines.height <= scroll.viewportBounds.height) return
        val y = l.boundsInParent.minY - if (big) scroll.viewportBounds.height * 0.32 else 34.0
        val to = (y / (lines.height - scroll.viewportBounds.height)).coerceIn(0.0, 1.0)
        if (smoothly) animate(scroll.vvalueProperty(), to, 380.0) else scroll.vvalue = to
    }
}

/**
 * A font with every Urdu, Arabic and Persian letter (Vazirmatn, SIL OFL), read when it's first needed. Inter has none,
 * and letters taken from several of the computer's fonts within one word came out in the wrong order.
 */
internal val rtlFont: Boolean by lazy {
    listOf("Vazirmatn-Regular", "Vazirmatn-Bold").all { f -> DesktopApp::class.java.getResourceAsStream("/ui/fonts/$f.ttf")?.use { javafx.scene.text.Font.loadFont(it, 13.0) } != null }
}

/**
 * One line of the lyrics. As it's sung, its words come to life the way [motion] has it, from where they're read: the
 * right in Urdu and Arabic ([rightward]: most of the song is, so a pause's ♪ is there too).
 */
internal class LyricLine(line: Lyrics.Line, private val rightward: Boolean, private val motion: LyricsMotion) : VBox() {
    val text = line.text.ifBlank { if (line.ms >= 0) "♪" else " " }
    private class Piece(val word: LyricsMotion.Word, val node: Text, val rtl: Boolean)
    /** The words, while it's being sung (else each row is one piece of text). */
    private var pieces: List<Piece> = emptyList()
    private val music = line.text.isBlank()
    val rows: List<TextFlow> get() = children.map { it as TextFlow }

    init { styleClass += "music-line"; whole() }

    /** A row of the line. (Always a new one: given other words, a TextFlow kept its place but not its width.) */
    private fun row(words: List<Text>): TextFlow = TextFlow(*words.toTypedArray()).apply {
        maxWidth = Double.MAX_VALUE; minHeight = Region.USE_PREF_SIZE
        val rtl = if (music) rightward else Lyrics.rightToLeft(words.joinToString("") { it.text })
        nodeOrientation = if (rtl) javafx.geometry.NodeOrientation.RIGHT_TO_LEFT else javafx.geometry.NodeOrientation.LEFT_TO_RIGHT
        if (rtl && !music) { rtlFont; styleClass += "rtl" }
    }

    private fun piece(t: String) = Text(t).apply { styleClass += "music-word" }
    private fun whole() { pieces = emptyList(); children.setAll(text.lines().map { row(listOf(piece(it))) }) }

    private fun split() {
        val words = LyricsMotion.words(text)
        val made = ArrayList<Piece>()
        var start = 0
        children.setAll(text.lines().map { row ->
            val nodes = ArrayList<Text>()
            var at = 0
            words.filter { it.start >= start && it.end <= start + row.length }.forEach { w ->
                if (w.start - start > at) nodes += piece(row.substring(at, w.start - start))
                val t = row.substring(w.start - start, w.end - start)
                // A colour set in code loses to the theme's own, so these have none there.
                nodes += Text(t).apply { styleClass += "music-sung-word"; made += Piece(w, this, Lyrics.rightToLeft(t)) }
                at = w.end - start
            }
            if (at < row.length) nodes += piece(row.substring(at))
            start += row.length + 1
            row(nodes)
        })
        pieces = made
    }

    fun mark(state: String?) {
        styleClass.removeAll("sung", "past")
        state?.let { styleClass += it }
        if (state == "sung") split() else if (pieces.isNotEmpty()) whole()
    }

    /** [at] ms after it began, of the [length] ms it's sung. */
    fun sing(at: Long, length: Long) {
        val accent = Color.web(Theme.accentText)
        val rest = if (Theme.isLight) Color.rgb(16, 16, 20, 0.6) else Color.rgb(255, 255, 255, 0.7)
        pieces.forEach { p ->
            val look = motion.look(p.word, at, length)
            val t = p.node
            val em = t.font.size
            val base = if (look.rest == 1f) rest else rest.deriveColor(0.0, 1.0, 1.0, look.rest.toDouble())
            val colour = if (look.lit == 1f) accent else base.interpolate(accent, look.lit.toDouble())
            val part = look.part.toDouble()
            t.fill = when {
                part >= 1 -> colour
                part <= 0 -> base
                else -> LinearGradient(if (p.rtl) 1.0 else 0.0, 0.0, if (p.rtl) 0.0 else 1.0, 0.0, true, CycleMethod.NO_CYCLE, Stop(part, colour), Stop(part, base))
            }
            t.translateX = look.shift * em * (if (t.parent.nodeOrientation == javafx.geometry.NodeOrientation.RIGHT_TO_LEFT) 1 else -1)
            t.translateY = -look.lift * em
            t.scaleX = look.scale.toDouble(); t.scaleY = look.scale.toDouble()
            t.effect = if (look.glow <= 0f) null else ((t.effect as? DropShadow) ?: DropShadow(em * 0.7, accent).apply { spread = 0.35 }).apply { color = accent.deriveColor(0.0, 1.0, 1.0, look.glow.toDouble()) }
        }
    }
}

/** Settings: a line read from each side, played twice when it opens and each time the [motion] changes. */
internal class LyricsPreview(motion: LyricsMotion) : VBox(6.0) {
    private var from = 0L
    private val round = LyricsMotion.SAMPLE_MS + 900
    /** Tests: it stands at this moment. */
    internal var still: Long? = null
    private val clock = object : AnimationTimer() {
        override fun handle(now: Long) {
            still?.let { show(it); return stop() }
            if (from == 0L) from = now
            val ms = (now - from) / 1_000_000
            show(if (ms >= round * 2) round else ms % round)
            if (ms >= round * 2 || scene == null) stop()
        }
    }

    init {
        styleClass += "music-lyrics-sample"
        play(motion)
        sceneProperty().addListener { _, _, s -> if (s == null) clock.stop() else { from = 0; clock.start() } }
    }

    fun play(motion: LyricsMotion) {
        children.setAll(LyricsMotion.SAMPLES.map { s -> LyricLine(Lyrics.Line(0, s), false, motion).apply { styleClass += "still"; mark("sung") } })
        show(0); from = 0
        if (scene != null) clock.start()
    }

    private fun show(ms: Long) = children.forEach { (it as LyricLine).sing(ms, LyricsMotion.SAMPLE_MS) }
}

/** The song carrying on while you use the rest of the app: its pill at the bottom right (X stops the music). */
class MusicMini : StackPane() {
    private var on = false
    /** Paused from here or by itself it stays; a video that took over the sound puts it away. */
    private var playedHere = false

    init {
        isPickOnBounds = false
        maxWidth = USE_PREF_SIZE; maxHeight = USE_PREF_SIZE
        children += MusicPill(close = true)
        isVisible = false; isManaged = false
        Music.watch(::update)
        YtSession.others += { playedHere = false; update() }
    }

    /** [on]: another page than Music is showing. */
    fun show(on: Boolean) { this.on = on; if (!on) playedHere = false; update() }

    private fun update() {
        if (Music.playing) playedHere = true
        val now = on && Music.current != null && playedHere
        if (now != isVisible) { isVisible = now; isManaged = now }
    }
}
