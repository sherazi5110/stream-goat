// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package com.lagradost.cloudstream3.linux.ui

import com.lagradost.cloudstream3.linux.Settings
import com.lagradost.cloudstream3.linux.SubtitleTranslator
import javafx.animation.PauseTransition
import javafx.geometry.Insets
import javafx.geometry.Pos
import javafx.scene.Cursor
import javafx.scene.Node
import javafx.scene.Scene
import javafx.scene.control.ProgressIndicator
import javafx.scene.control.Slider
import javafx.scene.image.ImageView
import javafx.scene.input.KeyCode
import javafx.scene.input.KeyEvent
import javafx.scene.input.MouseButton
import javafx.scene.input.MouseEvent
import javafx.scene.layout.HBox
import javafx.scene.layout.Pane
import javafx.scene.layout.Priority
import javafx.scene.layout.Region
import javafx.scene.layout.StackPane
import javafx.scene.layout.VBox
import javafx.stage.Stage
import javafx.stage.StageStyle
import javafx.util.Duration

/** Where the one picture shows: it's a single node, moved into the place that asks for it last. */
internal fun showYtPicture(into: Pane) {
    val screen = YtSession.screen
    if (screen.parent === into) return
    (screen.parent as? Pane)?.children?.remove(screen)
    into.children.add(0, screen)
}

private val SPEEDS = listOf(1f, 1.25f, 1.5f, 2f, 0.75f)
internal fun ytSpeed(s: Float) = (if (s % 1f == 0f) "%.1f".format(java.util.Locale.ROOT, s) else s.toString()) + "x"
private fun qualityName(h: Int) = if (h >= 2160) "${h}p 4K" else "${h}p"

/** Space, K, J, L, F, M, C and the arrows, as on youtube.com. True when [e] was one of them. */
private fun ytKey(e: KeyEvent, arrows: Boolean, full: () -> Unit): Boolean {
    if (e.isShortcutDown || e.isAltDown || e.isControlDown || e.isMetaDown) return false
    when (e.code) {
        KeyCode.SPACE, KeyCode.K, KeyCode.PLAY, KeyCode.PAUSE -> YtSession.toggle()
        KeyCode.J -> YtSession.skip(-10_000)
        KeyCode.L -> YtSession.skip(10_000)
        KeyCode.F -> full()
        KeyCode.M -> YtSession.toggleMute()
        KeyCode.C -> if (YtSession.captions.isNotEmpty()) YtSession.pickCaption(if (YtSession.caption == null) YtSession.defaultCaption() else null)
        KeyCode.LEFT -> if (arrows) YtSession.skip(-10_000) else return false
        KeyCode.RIGHT -> if (arrows) YtSession.skip(10_000) else return false
        KeyCode.UP -> if (arrows) YtSession.changeVolume(Settings.playerVolume + 5) else return false
        KeyCode.DOWN -> if (arrows) YtSession.changeVolume(Settings.playerVolume - 5) else return false
        else -> return false
    }
    return true
}

/** Loading, "Couldn't play" with Retry and Report, and Audio mode's cover: what lies over the picture wherever it shows. */
private class YtOverPicture(small: Boolean = false) : StackPane() {
    private val spinner = ProgressIndicator().apply { val s = if (small) 26.0 else 46.0; setMaxSize(s, s); isMouseTransparent = true }
    private val cover = StackPane().apply { styleClass += "yt-audio-cover" }
    private val problem = label("", "yt-problem-text").apply { isWrapText = true; maxWidth = 420.0; textAlignment = javafx.scene.text.TextAlignment.CENTER }
    private val error = VBox(12.0, problem, hbox(8.0,
        button("Retry", Icons.REFRESH, "btn-accent", "btn-small") { YtSession.retry() },
        *(if (small) emptyArray() else arrayOf<Node>(button("Report", Icons.BUG, "btn-ghost", "btn-small") { GlitchWindow.report(Nav.window.stage) })),
    ).apply { alignment = Pos.CENTER }).apply { alignment = Pos.CENTER; styleClass += "yt-problem"; maxWidth = Region.USE_PREF_SIZE; maxHeight = Region.USE_PREF_SIZE }
    private var covered: String? = null

    init {
        isPickOnBounds = false
        children.addAll(cover, spinner, error)
        cover.isMouseTransparent = true
        if (!small) cover.children += label("Audio mode: no picture, less data", "yt-problem-text")
    }

    fun update() {
        val s = YtSession
        spinner.isVisible = s.loading && s.error == null
        error.isVisible = s.error != null && !s.playing
        problem.text = s.error.orEmpty()
        cover.isVisible = s.audioOnly
        val id = s.item?.videoId
        if (s.audioOnly && covered != id) {
            covered = id
            val art = ImageView().apply { opacity = 0.45 }
            art.fitWidthProperty().bind(widthProperty()); art.fitHeightProperty().bind(heightProperty())
            cover.children.removeIf { it is ImageView }
            cover.children.add(0, art)
            Images.load(art, s.item?.let(::ytThumbnail), 640.0, 360.0, bias = 0.5)
        }
    }
}

/**
 * The watch page's player, as on Android: the picture with its quality on it, the timeline, and one line of buttons
 * (Play, the time, Quality, speed, Audio mode, audio language, captions, small window, full screen).
 */
class YtStage(onHide: () -> Unit, private val onFull: () -> Unit) : VBox(10.0) {
    private val over = YtOverPicture()
    private val badge = label("", "yt-quality-badge")
    private val live = label("●  LIVE", "yt-badge-live")
    private val picture = AspectBox().apply { styleClass += "yt-screen" }
    private val away = VBox(12.0, label("Playing in the small window", "yt-problem-text"), button("Bring it back", Icons.OPEN, "btn-accent", "btn-small") { YtPip.close() })
        .apply { alignment = Pos.CENTER; isVisible = false }
    private val seek = SeekBar { YtSession.seek(it) }
    private val play = button("Pause", Icons.PAUSE, "btn-accent", "btn-small") { YtSession.toggle() }
    private val time = label("", "yt-time")
    private val quality = chip("Quality") { a ->
        Popover.show(a, Popover.panel(*(listOf(0 to "Auto") + YtSession.qualities).map { (h, name) ->
            Popover.row(null, name, if (h == 0 && YtSession.quality == 0 && YtSession.height > 0) "${YtSession.height}p now" else null, selected = h == YtSession.quality) { YtSession.changeQuality(h) }
        }.toTypedArray()))
    }
    private val speed = chip("1.0x") { YtSession.changeSpeed(SPEEDS[(SPEEDS.indexOf(YtSession.speed) + 1) % SPEEDS.size]) }
    private val audio = chip("Audio mode") { YtSession.changeAudioOnly(!YtSession.audioOnly) }
    private val language = chip("Audio language") { a ->
        Popover.show(a, Popover.panel(*YtSession.languages.map { l ->
            Popover.row(null, l.language ?: "Original", if (l.original && l.language != null) "Original" else null, selected = l.language == YtSession.language || (YtSession.language == null && l.original)) { YtSession.changeLanguage(l.language) }
        }.toTypedArray()))
    }
    private val captions = chip("CC") { a -> Popover.show(a, captionsPanel()) }.apply { tooltip("Captions (C)") }
    private val volume = YtVolume()
    private val updates = ArrayList<AutoCloseable>()

    init {
        styleClass += "yt-pane"
        pad(12.0)
        val pip = chip("PiP") { YtPip.open() }.apply { tooltip("In a small window that stays on top") }
        val full = chip("Full screen") { onFull() }.apply { graphic = icon(Icons.FULLSCREEN, 14.0); graphicTextGap = 7.0; tooltip("Full screen (F)") }
        listOf(badge to Pos.TOP_LEFT, live to Pos.TOP_RIGHT).forEach { (n, at) -> StackPane.setAlignment(n, at); StackPane.setMargin(n, Insets(10.0)); n.isMouseTransparent = true }
        val hide = button("Hide", Icons.CHEVRON_DOWN, "yt-hide") { onHide() }.apply {
            tooltip("Back to the videos; this one carries on small in the corner (Esc)"); StackPane.setAlignment(this, Pos.TOP_LEFT); StackPane.setMargin(this, Insets(10.0))
        }
        StackPane.setMargin(badge, Insets(14.0, 10.0, 10.0, 104.0))
        picture.children.addAll(over, away, badge, live, hide)
        roundedClip(picture, 14.0)
        time.minWidth = Region.USE_PREF_SIZE
        play.minWidth = Region.USE_PREF_SIZE
        val chips = HBox(6.0, quality, speed, audio, language, captions, pip, full).apply { alignment = Pos.CENTER_RIGHT }
        val line = chipLine(chips)
        HBox.setHgrow(line, Priority.ALWAYS)
        (line as Region).maxWidth = Region.USE_PREF_SIZE
        val left = hbox(8.0, play, volume, time).apply { minWidth = Region.USE_PREF_SIZE }
        children.addAll(picture, seek, hbox(10.0, left, spacer(), line))
        picture.setOnMouseClicked { e ->
            if (e.button != MouseButton.PRIMARY) return@setOnMouseClicked
            if (e.clickCount == 2) onFull() else if (e.clickCount == 1) YtSession.toggle()
        }
        sceneProperty().addListener { _, _, scene ->
            updates.forEach { it.close() }; updates.clear()
            if (scene != null) { updates += YtSession.watch(::update); updates += YtSession.ticks(::tick); claim(); update() }
        }
    }

    /** No taller than what leaves the buttons under it in view. */
    var tallest: Double by picture::tallest

    /** The picture is here, unless it's in the small window. */
    fun claim() {
        away.isVisible = YtPip.isOpen
        if (!YtPip.isOpen && scene != null) showYtPicture(picture)
    }

    private fun update() {
        val s = YtSession
        away.isVisible = YtPip.isOpen
        over.isVisible = !YtPip.isOpen
        over.update()
        play.text = if (s.playing) "Pause" else "Play"
        play.graphic = icon(if (s.playing) Icons.PAUSE else Icons.PLAY, 18.0)
        badge.text = qualityName(s.height); badge.isVisible = s.height > 0 && !YtPip.isOpen
        live.isVisible = s.live && !YtPip.isOpen
        shown(quality, s.qualities.isNotEmpty())
        speed.text = ytSpeed(s.speed)
        select(audio, s.audioOnly)
        shown(language, s.languages.size > 1)
        shown(captions, s.captions.isNotEmpty()); select(captions, s.caption != null)
        volume.update()
        tick()
    }

    private fun tick() {
        val s = YtSession
        if (!seek.dragging) seek.set(s.position, s.duration)
        time.text = if (s.live) "● LIVE" else "${ytTime(s.position)} / ${ytTime(s.duration)}"
    }

    private fun chip(text: String, action: (Node) -> Unit) = label(text, "chip", "yt-chip").apply { minWidth = Region.USE_PREF_SIZE; onClick { action(this) } }
    private fun shown(n: Node, on: Boolean) { n.isVisible = on; n.isManaged = on }
    private fun select(n: Node, on: Boolean) { n.styleClass.remove("selected"); if (on) n.styleClass += "selected" }
}

private fun captionsPanel(): Region {
    val s = YtSession
    val rows = ArrayList<Node>()
    rows += Popover.row(null, "Off", selected = s.caption == null) { s.pickCaption(null) }
    s.captions.forEach { c -> rows += Popover.row(null, c.name, if (c.auto) "Automatic" else null, selected = c === s.caption) { s.pickCaption(c) } }
    rows += Popover.separator()
    rows += Popover.row(icon(Icons.LANGUAGE, 16.0), s.translating?.let { "Translating to $it…" } ?: "Translate to ${SubtitleTranslator.languageName(translateTo())}") { if (s.translating == null) s.translateCaptions(translateTo()) }
    return Popover.panel(*rows.toTypedArray())
}

/** The language captions are translated into: the one set for subtitles, else the computer's. */
private fun translateTo() = Settings.subtitleLanguage.ifBlank { java.util.Locale.getDefault().language.ifBlank { "en" } }

/** The speaker button and its slider (one volume for films, YouTube and Music). */
internal class YtVolume(dark: Boolean = false, private val muted: () -> Boolean = { YtSession.muted }, private val change: (Int) -> Unit = YtSession::changeVolume, toggle: () -> Unit = YtSession::toggleMute) : HBox(2.0) {
    private val mute = button(null, Icons.VOLUME_UP, if (dark) "player-button" else "yt-icon-button") { toggle() }.apply { tooltip("Mute (M)") }
    private val slider = Slider(0.0, 100.0, Settings.playerVolume.coerceAtMost(100).toDouble()).apply {
        styleClass += "player-volume"
        prefWidth = 90.0; minWidth = 50.0; isFocusTraversable = false
        valueProperty().addListener { _, _, v -> if (isValueChanging || isPressed) change(v.toInt()) }
    }
    init { alignment = Pos.CENTER_LEFT; children.addAll(mute, slider) }
    fun update() {
        mute.graphic = icon(if (muted() || Settings.playerVolume == 0) Icons.VOLUME_OFF else Icons.VOLUME_UP, 18.0)
        if (!slider.isValueChanging && !slider.isPressed) slider.value = if (muted()) 0.0 else Settings.playerVolume.coerceAtMost(100).toDouble()
    }
}

/** The video filling the window or the screen: controls that hide by themselves, and menus for quality, speed and captions. */
class YtFullscreen : StackPane(), PlayerKeys {
    private val over = YtOverPicture()
    private val title = label("", "player-title")
    private val channel = label("", "player-subtitle")
    private val badge = label("", "player-chip")
    private val seek = SeekBar { YtSession.seek(it) }
    private val play = button(null, Icons.PAUSE, "player-button") { YtSession.toggle() }
    private val time = label("", "player-time")
    private val volume = YtVolume(dark = true)
    private val menu = PlayerMenu()
    private val captions = control(Icons.SUBTITLES, "Captions (C)") { captionsMenu() }
    private val quality = control(Icons.TUNE, "Quality") { qualityMenu() }
    private val chrome: VBox
    private val hide = PauseTransition(Duration.seconds(2.8)).apply { setOnFinished { if (YtSession.playing && !menu.isVisible && !seek.dragging) controls(false) } }
    private val updates = ArrayList<AutoCloseable>()
    /** The window was full screen already (F11): leaving the video leaves it so. */
    private val wasFull = Nav.window.stage.isFullScreen

    init {
        styleClass += "builtin-player"
        isFocusTraversable = true
        val top = hbox(14.0, control(Icons.BACK, "Back (Esc)") { exit() }, vbox(2.0, title, channel), spacer(), badge).apply { styleClass += "player-top" }
        val bottom = VBox(6.0, seek, hbox(8.0,
            hbox(4.0, play, control(Icons.REPLAY_10, "Back 10 s (J)") { YtSession.skip(-10_000) }, control(Icons.FORWARD_10, "Forward 10 s (L)") { YtSession.skip(10_000) }, volume,
                Region().apply { minWidth = 10.0 }, time),
            spacer(),
            hbox(4.0, captions, control(Icons.SPEED, "Speed") { speedMenu() }, quality, control(Icons.FULLSCREEN_EXIT, "Leave full screen (F)") { exit() }),
        )).apply { styleClass += "player-bottom" }
        chrome = VBox(top, spacer(), bottom).apply { isPickOnBounds = false }
        menu.isVisible = false
        menu.onClosed = { wake() }
        children.addAll(over, chrome, menu)
        StackPane.setAlignment(menu, Pos.BOTTOM_RIGHT)
        addEventFilter(MouseEvent.MOUSE_MOVED) { wake() }
        addEventFilter(MouseEvent.MOUSE_DRAGGED) { wake() }
        setOnMouseClicked { e ->
            if (e.button != MouseButton.PRIMARY || e.target !== this && !isInside(e.target as? Node, YtSession.screen) && !isInside(e.target as? Node, over)) return@setOnMouseClicked
            if (menu.isVisible) menu.close() else if (e.clickCount == 2) exit() else if (e.clickCount == 1) YtSession.toggle()
        }
    }

    fun enter() {
        Nav.window.enterPlayer(this)
        showYtPicture(this)
        updates += YtSession.watch(::update); updates += YtSession.ticks(::tick)
        Nav.window.stage.isFullScreen = true
        update(); wake()
    }

    fun exit() {
        updates.forEach { it.close() }; updates.clear()
        hide.stop()
        cursor = Cursor.DEFAULT
        if (!wasFull) Nav.window.stage.isFullScreen = false
        Nav.window.exitPlayer(this)
        Nav.window.ytChanged()
    }

    override fun handle(e: KeyEvent) {
        wake()
        when {
            menu.isVisible && e.code == KeyCode.UP -> menu.move(-1)
            menu.isVisible && e.code == KeyCode.DOWN -> menu.move(1)
            menu.isVisible && (e.code == KeyCode.ENTER || e.code == KeyCode.SPACE) -> menu.pick()
            menu.isVisible && (e.code == KeyCode.ESCAPE || e.code == KeyCode.BACK_SPACE) -> menu.close()
            e.code == KeyCode.ESCAPE || e.code == KeyCode.BACK_SPACE || e.code == KeyCode.F11 -> exit()
            e.code == KeyCode.ENTER -> YtSession.toggle()
            !ytKey(e, arrows = true) { exit() } -> return
        }
        e.consume()
    }

    private fun wake() { controls(true); hide.playFromStart() }
    private fun controls(on: Boolean) {
        if (chrome.isVisible == on) return
        chrome.isVisible = on
        cursor = if (on) Cursor.DEFAULT else Cursor.NONE
    }

    private fun update() {
        val s = YtSession
        if (s.item == null) { exit(); return }
        over.update()
        title.text = s.meta?.title ?: s.item?.title.orEmpty()
        channel.text = s.meta?.author ?: s.item?.subtitle.orEmpty()
        play.graphic = icon(if (s.playing) Icons.PAUSE else Icons.PLAY, 22.0)
        badge.text = listOfNotNull("LIVE".takeIf { s.live }, qualityName(s.height).takeIf { s.height > 0 }, ytSpeed(s.speed).takeIf { s.speed != 1f }).joinToString("  ·  ")
        captions.isVisible = s.captions.isNotEmpty(); captions.isManaged = captions.isVisible
        quality.isVisible = s.qualities.isNotEmpty(); quality.isManaged = quality.isVisible
        volume.update()
        if (!s.playing) wake()
        tick()
    }

    private fun tick() {
        if (!chrome.isVisible) return
        val s = YtSession
        if (!seek.dragging) seek.set(s.position, s.duration)
        time.text = if (s.live) "● LIVE" else "${ytTime(s.position)} / ${ytTime(s.duration)}"
    }

    private fun control(path: String, tip: String, action: () -> Unit) = button(null, path, "player-button") { action() }.apply { graphic = icon(path, 22.0); isFocusTraversable = false; tooltip(tip) }

    private fun open(kind: String, title: String, items: List<PlayerMenu.Item>) { if (menu.isVisible && menu.kind == kind) menu.close() else menu.open(kind, title, items) }
    private fun item(text: String, hint: String? = null, on: Boolean, action: () -> Unit) = PlayerMenu.Item(text, hint, active = on) { menu.close(); action() }

    private fun qualityMenu() = open("quality", "Quality", listOf(item("Auto", if (YtSession.quality == 0 && YtSession.height > 0) "${YtSession.height}p now" else null, YtSession.quality == 0) { YtSession.changeQuality(0) }) +
        YtSession.qualities.map { (h, name) -> item(name, on = h == YtSession.quality) { YtSession.changeQuality(h) } })

    private fun speedMenu() = open("speed", "Speed", listOf(0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f).map { v -> item(if (v == 1f) "Normal" else ytSpeed(v), on = v == YtSession.speed) { YtSession.changeSpeed(v) } })

    private fun captionsMenu() = open("captions", "Captions", listOf(item("Off", on = YtSession.caption == null) { YtSession.pickCaption(null) }) +
        YtSession.captions.map { c -> item(c.name, if (c.auto) "Automatic" else null, c === YtSession.caption) { YtSession.pickCaption(c) } } +
        PlayerMenu.Item(YtSession.translating?.let { "Translating to $it…" } ?: "Translate to ${SubtitleTranslator.languageName(translateTo())}", icon = Icons.LANGUAGE, enabled = YtSession.translating == null) {
            menu.close(); YtSession.translateCaptions(translateTo()) })
}

/** The keys for the watch page itself (when a button or a text box doesn't take them first). */
internal fun ytPageKeys(page: Node, full: () -> Unit) = page.addEventHandler(KeyEvent.KEY_PRESSED) { e ->
    if (e.target !is javafx.scene.control.TextInputControl && ytKey(e, arrows = false, full)) e.consume()
}

/** The video carrying on away from its watch page: a small floating player at the bottom right (click: back to its page). */
class YtMini : VBox(8.0) {
    private val over = YtOverPicture(small = true)
    private val picture = AspectBox().apply { styleClass += "yt-screen"; children += over; cursor = Cursor.HAND }
    private val title = label("", "bold").apply { maxWidth = 210.0 }
    private val by = label("", "muted", "small").apply { maxWidth = 210.0 }
    private val play = button(null, Icons.PAUSE, "yt-icon-button") { YtSession.toggle() }
    private val line = Region().apply { styleClass += "yt-watched"; minHeight = 3.0; maxHeight = 3.0; minWidth = 0.0; maxWidth = 0.0; StackPane.setAlignment(this, Pos.BOTTOM_LEFT) }

    init {
        styleClass += "yt-mini"
        minWidth = WIDTH; prefWidth = WIDTH; maxWidth = WIDTH
        maxHeight = Region.USE_PREF_SIZE
        roundedClip(picture, 12.0)
        picture.children += line
        val open = { YtSession.item?.let { Nav.window.watchYt(it) }; Unit }
        picture.setOnMouseClicked { if (it.button == MouseButton.PRIMARY) open() }
        val words = vbox(1.0, title, by).apply { minWidth = 0.0; onClick { open() } }
        HBox.setHgrow(words, Priority.ALWAYS)
        children.addAll(picture, hbox(2.0, words, play.apply { tooltip("Play or pause") },
            button(null, Icons.CLOSE, "yt-icon-button") { YtSession.close() }.apply { tooltip("Close the video") }))
        isVisible = false; isManaged = false
        YtSession.watch(::update)
        YtSession.ticks { if (isVisible) line.maxWidth = if (YtSession.duration > 0) picture.width * YtSession.position / YtSession.duration else 0.0 }
    }

    /** Shown when a video is open and neither its page nor another window shows it. */
    fun show(on: Boolean) {
        val now = on && YtSession.item != null && !YtPip.isOpen
        if (now) showYtPicture(picture)
        if (now == isVisible) return
        isVisible = now; isManaged = now
        if (now) update()
    }

    private fun update() {
        if (!isVisible) return
        val s = YtSession
        if (s.item == null) { isVisible = false; isManaged = false; return }
        over.update()
        title.text = s.meta?.title ?: s.item?.title.orEmpty()
        by.text = s.meta?.author ?: s.item?.subtitle.orEmpty().substringBefore('•').trim()
        play.graphic = icon(if (s.playing) Icons.PAUSE else Icons.PLAY, 20.0)
    }

    private companion object { const val WIDTH = 330.0 }
}

/** Picture in picture: the video in a small window of its own that stays above other apps. */
object YtPip {
    private var stage: Stage? = null
    private var watching: AutoCloseable? = null
    val isOpen: Boolean get() = stage != null

    fun open() {
        if (stage != null || YtSession.item == null) return
        val over = YtOverPicture(small = true)
        val play = button(null, Icons.PAUSE, "player-button") { YtSession.toggle() }
        val buttons = hbox(6.0, button(null, Icons.OPEN, "player-button") { back() }.apply { tooltip("Back to the app") }, spacer(), play, spacer(),
            button(null, Icons.CLOSE, "player-button") { YtSession.close() }.apply { tooltip("Close the video") }).apply {
            styleClass += "yt-pip-bar"; maxHeight = Region.USE_PREF_SIZE; isVisible = false; StackPane.setAlignment(this, Pos.BOTTOM_CENTER)
        }
        val grip = Region().apply { setMinSize(18.0, 18.0); setMaxSize(18.0, 18.0); cursor = Cursor.SE_RESIZE; StackPane.setAlignment(this, Pos.BOTTOM_RIGHT) }
        val root = StackPane(over, buttons, grip).apply { styleClass.addAll("root", "yt-screen"); style = Theme.rootStyle() }
        val w = Stage(StageStyle.UNDECORATED)
        val screen = javafx.stage.Screen.getPrimary().visualBounds
        w.title = YtSession.item?.title ?: "YouTube"
        w.icons.setAll(Nav.window.stage.icons)
        w.isAlwaysOnTop = true
        w.scene = Scene(root, 400.0, 225.0, javafx.scene.paint.Color.BLACK).apply { stylesheets.setAll(Nav.window.scene.stylesheets) }
        w.x = screen.maxX - 424; w.y = screen.maxY - 249
        root.setOnMouseEntered { buttons.isVisible = true }
        root.setOnMouseExited { buttons.isVisible = false }
        // Dragged by the picture, sized by its corner (always 16:9); a double click goes back to the app.
        var dx = 0.0; var dy = 0.0
        root.setOnMousePressed { dx = it.screenX - w.x; dy = it.screenY - w.y }
        root.setOnMouseDragged { w.x = it.screenX - dx; w.y = it.screenY - dy }
        root.setOnMouseClicked { if (it.clickCount == 2) back() }
        grip.setOnMousePressed { it.consume() }
        grip.setOnMouseDragged { val width = (it.screenX - w.x).coerceIn(240.0, screen.width * 0.8); w.width = width; w.height = width * 9 / 16; it.consume() }
        w.scene.setOnKeyPressed { e -> if (e.code == KeyCode.ESCAPE) back() else ytKey(e, arrows = true) { back() } }
        w.setOnCloseRequest { close() }
        stage = w
        watching = YtSession.watch {
            if (YtSession.item == null) close() else { over.update(); play.graphic = icon(if (YtSession.playing) Icons.PAUSE else Icons.PLAY, 22.0) }
        }
        showYtPicture(root)
        over.update()
        w.show()
        Nav.window.ytChanged()
    }

    private fun back() { close(); Nav.window.stage.apply { isIconified = false; toFront(); requestFocus() } }

    fun close() {
        val w = stage ?: return
        stage = null
        watching?.close(); watching = null
        (YtSession.screen.parent as? Pane)?.children?.remove(YtSession.screen)
        w.hide()
        Nav.window.ytChanged()
    }
}
