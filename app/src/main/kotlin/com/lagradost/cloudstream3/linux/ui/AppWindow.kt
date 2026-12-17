package com.lagradost.cloudstream3.linux.ui

import com.lagradost.cloudstream3.linux.Os
import android.widget.Toast
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.linux.Engine
import com.lagradost.cloudstream3.linux.PluginManager
import com.lagradost.cloudstream3.linux.LiveTv
import com.lagradost.cloudstream3.linux.Profiles
import com.lagradost.cloudstream3.linux.Settings
import com.lagradost.cloudstream3.linux.Updates
import javafx.animation.FadeTransition
import javafx.application.Application
import javafx.application.Platform
import javafx.geometry.Insets
import javafx.geometry.Pos
import javafx.scene.Node
import javafx.scene.Scene
import javafx.scene.control.ProgressIndicator
import javafx.scene.effect.GaussianBlur
import javafx.scene.image.Image
import javafx.scene.image.ImageView
import javafx.scene.input.KeyCode
import javafx.scene.input.KeyEvent
import javafx.scene.layout.BorderPane
import javafx.scene.layout.Region
import javafx.scene.layout.StackPane
import javafx.scene.layout.VBox
import javafx.scene.paint.Color
import javafx.stage.Stage
import javafx.util.Duration
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.logging.Level
import java.util.logging.Logger
import kotlin.system.exitProcess

object AppInfo {
    const val NAME = "Stream Goat"
    const val VERSION = "14.0.2"
    const val CREDIT = "Syed Ali Hamza"
}

/** The first window size for a screen's usable area (in JavaFX's scaled units). */
internal data class WindowFit(val width: Double, val height: Double, val minWidth: Double, val minHeight: Double, val maximized: Boolean) {
    companion object {
        fun of(screenW: Double, screenH: Double): WindowFit {
            val w = minOf(1366.0, screenW * 0.92)
            val h = minOf(840.0, screenH * 0.9)
            // A small screen (or a big scaling): the whole screen, as the window can't be its usual size anyway.
            val small = screenW < 1366.0 / 0.92 || screenH < 840.0 / 0.9
            return WindowFit(w, h, minOf(980.0, screenW * 0.8), minOf(640.0, screenH * 0.8), small)
        }
    }
}

class DesktopApp : Application() {
    override fun start(stage: Stage) {
        // Inter (SIL OFL) for the same look on every distro; missing glyphs fall back to system fonts.
        listOf("Inter-Regular", "Inter-SemiBold", "Inter-Bold", "InterDisplay-ExtraBold").forEach { f ->
            DesktopApp::class.java.getResourceAsStream("/ui/fonts/$f.otf")?.use { javafx.scene.text.Font.loadFont(it, 13.0) }
        }
        com.lagradost.cloudstream3.linux.Settings.migrateToProfiles()
        val window = AppWindow(stage)
        // Sized to the screen: at 150% display scaling a 1080p screen is only 1280×~690 in these units, and the
        // window used to open at 1366×840, past the screen's edges (issue #89).
        val screen = javafx.stage.Screen.getPrimary().visualBounds
        val fit = WindowFit.of(screen.width, screen.height)
        val scene = Scene(window, fit.width, fit.height, Color.web(Theme.background))
        scene.stylesheets += DesktopApp::class.java.getResource("/ui/theme.css")!!.toExternalForm()
        stage.title = AppInfo.NAME
        // The window icon is the logo in the current theme colour.
        stage.icons.setAll(Logo.image(256.0))
        Theme.onChange { stage.icons.setAll(Logo.image(256.0)) }
        stage.minWidth = fit.minWidth
        stage.minHeight = fit.minHeight
        if (fit.maximized) stage.isMaximized = true
        stage.scene = scene
        stage.fullScreenExitHint = ""
        stage.setOnCloseRequest {
            // Closing while a video plays keeps where it was (the background save used to be cut off by the exit).
            Playback.active?.quitForExit()
            Platform.exit()
            exitProcess(0)
        }
        stage.show()
        // The window is up: an installed update works (Boot drops one that never gets here).
        com.lagradost.cloudstream3.linux.Boot.started()
        // VLC starts in the background now, so the first video or Settings doesn't freeze the window (issue #68).
        Vlc.warmUp()
        val startMs = java.lang.management.ManagementFactory.getRuntimeMXBean().startTime
        System.err.println("I/app: window shown ${System.currentTimeMillis() - startMs} ms after launch")
        window.startup(repoLink)
    }

    companion object {
        private var repoLink: String? = null

        fun launch(link: String?) {
            repoLink = link
            // JavaFX warns when loaded from the classpath; harmless for an application.
            Logger.getLogger("com.sun.javafx.application.PlatformImpl").level = Level.SEVERE
            Application.launch(DesktopApp::class.java)
        }
    }
}

enum class Tab(val label: String, val icon: String, val forKids: Boolean = true) {
    HOME("Home", Icons.HOME),
    LIVE("Live TV", Icons.TV),
    SEARCH("Search", Icons.SEARCH),
    LIBRARY("My list", Icons.LIBRARY),
    EXTENSIONS("Extensions & add-ons", Icons.EXTENSION, forKids = false),
    SETTINGS("Settings", Icons.SETTINGS, forKids = false),
}

/** A page that puts its own controls in the top bar (e.g. Home's source picker). */
interface TopBarActions {
    fun topBarActions(): List<Node>

    /** True when the page has its own search box (the top bar's Search button is hidden). */
    val hasOwnSearch: Boolean get() = false
}

/**
 * Root layout, back to front: wallpaper, icon rail + pages under a floating top bar, status
 * pill, overlays (sheets, loading screen), toasts, the player surface, and the startup splash.
 */
class AppWindow(val stage: Stage) : StackPane() {
    private companion object {
        val KEYBOARD: javafx.css.PseudoClass = javafx.css.PseudoClass.getPseudoClass("keyboard")
        val ARROWS = setOf(KeyCode.UP, KeyCode.DOWN, KeyCode.LEFT, KeyCode.RIGHT)
        const val FOCUS_KEY = "app.focusSpot"
    }

    /** Whether the keyboard (or a remote) is in use: since the last key, no mouse press or scroll. */
    val keyboardInUse: Boolean get() = pseudoClassStates.contains(KEYBOARD)

    private val wallpaper = StackPane().apply { isMouseTransparent = true }
    private val content = StackPane()
    private val topBar = TopBar(this)
    private val main = StackPane(content, topBar).apply { minWidth = 0.0; minHeight = 0.0 }
    private val layout = BorderPane(main)
    private val overlay = StackPane().apply { isPickOnBounds = false }
    private val playerLayer = StackPane().apply { isPickOnBounds = false }
    private val navItems = mutableMapOf<Tab, Node>()
    private val pages = mutableMapOf<Tab, Node>()
    private val backStack = ArrayDeque<Node>()
    private var splash: Node? = null
    var currentTab = Tab.HOME
        private set
    private val statusPill = hbox(8.0).apply {
        styleClass += "status-pill"
        isVisible = false
        isMouseTransparent = true
        maxWidth = Region.USE_PREF_SIZE
        maxHeight = Region.USE_PREF_SIZE
    }


    init {
        Nav.window = this
        StackPane.setAlignment(topBar, Pos.TOP_CENTER)
        // The side rail is gone: the tabs, Search, Extensions, Settings and the profile are in the top bar.
        val toastHost = VBox(8.0).apply {
            alignment = Pos.BOTTOM_CENTER
            isPickOnBounds = false
            pad(0.0, 0.0, 28.0, 0.0)
        }
        Toasts.host = toastHost
        StackPane.setAlignment(statusPill, Pos.TOP_RIGHT)
        StackPane.setMargin(statusPill, Insets(16.0, 22.0, 0.0, 0.0))
        // The intro plays unless it's turned off; screenshot tours skip it (except the "intro" tour).
        splash = SplashScreen(Settings.startupAnimation &&
            (System.getenv("CS_SCREENSHOT") == null || System.getenv("CS_SCREENSHOT_ONLY") == "intro"))
        children.addAll(wallpaper, layout, statusPill, overlay, toastHost, playerLayer, splash)

        applyTheme()
        Theme.onChange { applyTheme() }

        // Focus rings show while the keyboard (or a remote) is in use, not after mouse clicks (theme.css, ".root:keyboard").
        addEventFilter(javafx.scene.input.MouseEvent.MOUSE_PRESSED) { pseudoClassStateChanged(KEYBOARD, false) }
        addEventFilter(javafx.scene.input.ScrollEvent.SCROLL) { pseudoClassStateChanged(KEYBOARD, false) }
        addEventFilter(KeyEvent.KEY_PRESSED) { e ->
            pseudoClassStateChanged(KEYBOARD, true)
            // Report a glitch: F12, or ⌘⇧R on a Mac (also over the player).
            if (e.code == KeyCode.F12 || (Os.isMac && e.isMetaDown && e.isShiftDown && e.code == KeyCode.R)) {
                GlitchWindow.report(stage); e.consume(); return@addEventFilter
            }
            (playerLayer.children.firstOrNull() as? PlayerKeys)?.let { it.handle(e); return@addEventFilter }
            val target = e.target as? Node
            val plain = !e.isShiftDown && !e.isShortcutDown && !e.isAltDown && !e.isControlDown
            when {
                // macOS: JavaFX only binds Space to buttons there; Enter (a remote's OK) did nothing on a focused button.
                // Armed on the press and fired on the release, as Space does.
                Os.isMac && e.code == KeyCode.ENTER && plain && target is javafx.scene.control.ButtonBase && target !is javafx.scene.control.MenuButton -> {
                    if (enterArmed == null && !target.isDisabled) { enterArmed = target; target.arm() }
                    e.consume()
                }
                e.code == KeyCode.ESCAPE -> { if (closeOverlay() || back()) e.consume() }
                // Backspace (a TV remote's Back) too, unless it's deleting text.
                e.code == KeyCode.BACK_SPACE && e.target !is javafx.scene.control.TextInputControl &&
                    (e.target as? javafx.scene.control.ComboBoxBase<*>)?.isEditable != true -> { if (closeOverlay() || back()) e.consume() }
                // The arrow keys on a card or a button in a scrolling list: the focus moves that way (as on a TV),
                // instead of the list scrolling under it (JavaFX's scroll panes take the arrow keys).
                // Also Up and Down out of a one-line text box, and Left and Right off a drop-down or colour picker: a remote
                // has no Tab key, so these were dead ends (the box moves its caret, the page scrolls under the picker).
                e.code in ARROWS && plain && target != null && (arrowsMoveFocus(target) || arrowsLeave(target, e.code)) ->
                    if (moveFocus(target, e.code, focusScope() ?: this)) e.consume()
                // Tab stays inside an open sheet or menu, like a dialog's.
                e.code == KeyCode.TAB && !e.isShortcutDown && overlay.children.isNotEmpty() && scene?.focusOwner !is javafx.scene.control.TextArea ->
                    if (tabInOverlay(backwards = e.isShiftDown)) e.consume()
                e.code == KeyCode.F11 || (Os.isMac && e.code == KeyCode.F && e.isControlDown && e.isMetaDown) ->
                    { stage.isFullScreen = !stage.isFullScreen; e.consume() }
                e.code == KeyCode.LEFT && e.isAltDown -> { back(); e.consume() }
                // macOS: ⌘[ goes back, ⌘W closes the window (⌘Q quits through the app menu).
                Os.isMac && e.isMetaDown && e.code == KeyCode.OPEN_BRACKET -> { back(); e.consume() }
                // Like the window's close button (stage.close() skipped the close request: no progress saved, no clean exit).
                Os.isMac && e.isMetaDown && e.code == KeyCode.W -> {
                    stage.fireEvent(javafx.stage.WindowEvent(stage, javafx.stage.WindowEvent.WINDOW_CLOSE_REQUEST)); e.consume()
                }
                (e.code == KeyCode.F && e.isShortcutDown && !(Os.isMac && e.isControlDown)) || (e.code == KeyCode.SLASH && e.target !is javafx.scene.control.TextInputControl) -> {
                    show(Tab.SEARCH); (pages[Tab.SEARCH] as? SearchPage)?.focusField(); e.consume()
                }
            }
        }
        addEventFilter(KeyEvent.KEY_RELEASED) { e ->
            val armed = enterArmed ?: return@addEventFilter
            if (e.code != KeyCode.ENTER) return@addEventFilter
            enterArmed = null
            e.consume()
            if (armed.isArmed && e.target === armed) { armed.disarm(); armed.fire() } else armed.disarm()
        }
        show(Tab.HOME)
        Profiles.onChange { Platform.runLater { profileChanged() } }
        // The arrow keys can also find a control behind an open sheet: the focus goes back inside it.
        sceneProperty().addListener { _, _, scene -> scene?.focusOwnerProperty()?.addListener { _, old, now -> keepFocusInOverlay(old, now); keepClearOfTopBar(now)
            enterArmed?.takeIf { it !== now }?.let { it.disarm(); enterArmed = null }
        } }
    }

    /** macOS: the button Enter went down on; it fires when Enter is let go on it. */
    private var enterArmed: javafx.scene.control.ButtonBase? = null

    /** Controls the arrow keys can leave though they handle some arrows themselves (see the key filter). */
    private fun arrowsLeave(target: Node, code: KeyCode): Boolean = when (target) {
        is javafx.scene.control.TextField -> (code == KeyCode.UP || code == KeyCode.DOWN) &&
            (target.properties["keys.ownArrows"] as? () -> Boolean)?.invoke() != true
        is javafx.scene.control.ComboBoxBase<*> -> !target.isEditable && !target.isShowing && (code == KeyCode.LEFT || code == KeyCode.RIGHT)
        else -> false
    }

    /**
     * Where Tab and the arrow keys move inside an open overlay: the overlay, or a sheet opened inside it (the loading
     * screen's source list), so they don't reach the buttons behind its dimmed backdrop.
     */
    private fun focusScope(): Node? {
        val top = overlay.children.lastOrNull() ?: return null
        return (top as? javafx.scene.Parent)?.childrenUnmodifiable?.lastOrNull { it is InnerSheet && it.isVisible } ?: top
    }

    /** Cards, rows and buttons (they don't use the arrow keys themselves) inside something that scrolls. */
    private fun arrowsMoveFocus(target: Node): Boolean =
        ("clickable" in target.styleClass || (target is javafx.scene.control.ButtonBase && target !is javafx.scene.control.MenuButton)) &&
            generateSequence(target.parent) { it.parent }.any { it is javafx.scene.control.ScrollPane }

    /** Home and Live TV run under the floating top bar: what the keyboard moves to is scrolled out from under it. */
    private fun keepClearOfTopBar(now: Node?) {
        // Only controls (not the banner, which takes the focus while its slides change) and only while keys are in use.
        if (now == null || !now.isFocusTraversable || !pseudoClassStates.contains(KEYBOARD) || !isInside(now, content) || content.padding.top > 0) return
        Platform.runLater {
            if (scene?.focusOwner !== now) return@runLater
            val pane = generateSequence(now.parent) { it.parent }.takeWhile { it !== content }
                .filterIsInstance<javafx.scene.control.ScrollPane>().lastOrNull() ?: return@runLater
            val under = topBar.coveredHeight + 10 - (now.localToScene(now.layoutBounds)?.minY ?: return@runLater)
            val extra = ((pane.content as? Region)?.height ?: return@runLater) - pane.viewportBounds.height
            if (under > 0 && extra > 0) pane.vvalue = (pane.vvalue - under / extra).coerceIn(0.0, 1.0)
        }
    }

    /** After switching profile: its own look, library and home; kids lose the grown-up pages. */
    private fun profileChanged() {
        backStack.forEach { (it as? Disposable)?.dispose() }
        backStack.clear()
        pages.values.forEach { (it as? Disposable)?.dispose() }
        pages.clear()
        Theme.changed()
        Vlc.optionsChanged(Playback.active != null)
        topBar.render()
        PluginManager.bumpVersion()
        show(Tab.HOME)
    }

    /** The top bar sits over the page; it turns solid once the page scrolls under it. */
    fun setTopBarSolid(solid: Boolean) = topBar.setSolid(solid)

    private fun applyTheme() {
        style = Theme.rootStyle()
        scene?.fill = Color.web(Theme.background)
        styleClass.remove("glass")
        if (Theme.isGlass) styleClass += "glass"
        val path = Theme.wallpaper
        if (path == null) {
            wallpaper.children.setAll(listOfNotNull(
                // Drawn once and kept as a picture: its layered gradients were redrawn on every frame (slow on Retina Macs).
                if (Theme.isGlass) Region().apply { style = Theme.glassBackdropStyle(); isMouseTransparent = true; isCache = true; cacheHint = javafx.scene.CacheHint.QUALITY } else null,
            ))
            return
        }
        // Blurred: decoded small (a blur hides it) and blurred once, then kept as a picture. Blurring the whole window
        // again for every change above it (a hover, a scroll, a loading animation) made the app lag, most of all on
        // Retina Macs, where the window has four times the pixels.
        val blurred = Theme.wallpaperBlur || Theme.isGlass
        val view = ImageView(Image(File(path).toURI().toString(), if (blurred) 640.0 else 1920.0, if (blurred) 360.0 else 1080.0, true, true, true)).apply {
            isPreserveRatio = false
            fitWidthProperty().bind(this@AppWindow.widthProperty())
            fitHeightProperty().bind(this@AppWindow.heightProperty())
            if (blurred) { effect = GaussianBlur(if (Theme.isGlass) 24.0 else 18.0); isCache = true; cacheHint = javafx.scene.CacheHint.QUALITY }
        }
        val dim = Region().apply { styleClass += "wallpaper-dim"; opacity = Theme.wallpaperDim }
        wallpaper.children.setAll(view, dim)
    }

    private fun page(tab: Tab): Node = pages.getOrPut(tab) {
        when (tab) {
            Tab.HOME -> HomePage()
            Tab.LIVE -> LiveTvPage()
            Tab.SEARCH -> SearchPage()
            Tab.LIBRARY -> LibraryPage()
            Tab.EXTENSIONS -> ExtensionsPage()
            Tab.SETTINGS -> SettingsPage()
        }
    }

    fun show(tab: Tab) {
        if (Profiles.isKids && !tab.forKids) return
        if (tab == Tab.LIVE && !LiveTv.availableToProfile) return
        backStack.forEach { (it as? Disposable)?.dispose() }
        backStack.clear()
        navItems[currentTab]?.styleClass?.remove("active")
        currentTab = tab
        navItems[tab]?.styleClass?.add("active")
        val node = page(tab)
        setContent(node)
        (node as? Refreshable)?.onShow()
    }

    /** Shows a page under the top bar; Home's banner runs underneath it, other pages start below. */
    private fun setContent(node: Node) {
        content.children.setAll(node)
        com.lagradost.cloudstream3.linux.Glitch.screen = (node as? GlitchNamed)?.glitchName ?: "${currentTab.label}" +
            (if (node !== pages[currentTab]) " → ${node.javaClass.simpleName.removeSuffix("Page")}" else "")
        com.lagradost.cloudstream3.linux.Glitch.step("Opened ${com.lagradost.cloudstream3.linux.Glitch.screen}")
        val fullBleed = node is HomePage || node is LiveTvPage
        content.padding = if (fullBleed) Insets.EMPTY else Insets(TopBar.BAR + 4, 0.0, 0.0, 0.0)
        topBar.setSolid(!fullBleed)
        topBar.pageChanged(node, currentTab)
    }

    /** Home's Search button: searches only the extension Home shows; elsewhere, every extension. */
    fun searchFrom(tab: Tab) {
        val only = if (tab == Tab.HOME) (pages[Tab.HOME] as? HomePage)?.searchProvider else null
        show(Tab.SEARCH)
        (pages[Tab.SEARCH] as? SearchPage)?.scopeTo(only)
    }

    /** Opens Search with [query] already running (e.g. a similar title from TMDB). */
    fun search(query: String) {
        show(Tab.SEARCH)
        (pages[Tab.SEARCH] as? SearchPage)?.run(query)
    }

    /** Opens a settings category directly. */
    fun openSettings(category: String) {
        show(Tab.SETTINGS)
        (pages[Tab.SETTINGS] as? SettingsPage)?.open(category)
    }

    /** Remembers where the keyboard focus is on [page] before something covers it (a sub-page, the player). */
    private fun saveFocus(page: Node?) {
        (page as? javafx.scene.Parent)?.let { p -> p.properties[FOCUS_KEY] = focusSpot(p) }
    }

    /** Back on [page]: the focus returns to where it was (or the page's default, e.g. Play), see [restoreFocus]. */
    private fun restorePageFocus(page: Node?) {
        val p = page as? javafx.scene.Parent ?: return
        val spot = p.properties.remove(FOCUS_KEY) as? FocusSpot ?: return
        restoreFocus(p, spot, (p as? DefaultFocus)?.defaultFocus())
    }

    /** Opens a sub-page (details, view-all) on top of the current tab. */
    fun push(node: Node) {
        val below = backStack.lastOrNull() ?: pages[currentTab]
        val fromPage = below != null && isInside(scene?.focusOwner, below)
        saveFocus(below)
        backStack.addLast(node)
        setContent(node)
        // Opened from the page with the keyboard: carry on in the new page (its first control), not at the top bar's logo.
        if (fromPage) { node.applyCss(); focusables(node).firstOrNull()?.requestFocus() }
        node.opacity = 0.0
        animate(node.opacityProperty(), 1.0, 160.0)
    }

    fun back(): Boolean {
        val top = backStack.removeLastOrNull() ?: return false
        (top as? Disposable)?.dispose()
        val node = backStack.lastOrNull() ?: page(currentTab)
        setContent(node)
        (node as? Refreshable)?.onShow()
        restorePageFocus(node)
        return true
    }

    /** Where the keyboard focus was before the sheet or menu opened; it goes back there when it closes. */
    private var focusBeforeOverlay: Node? = null

    fun showOverlay(node: Node) {
        overlay.children.lastOrNull()?.let { (it as? Disposable)?.dispose() }
        if (overlay.children.isEmpty()) {
            focusBeforeOverlay = scene?.focusOwner?.takeIf { !isInside(it, overlay) }
            // A text box's caret and selection, put back with the focus (a text box given the focus selects all of it,
            // so the next key typed replaced what was there).
            selectionBeforeOverlay = (focusBeforeOverlay as? javafx.scene.control.TextInputControl)?.let { it.anchor to it.caretPosition }
        }
        overlay.children.setAll(node)
        // Keyboard and remote users land in what opened, at its first control (a close button only when it's all there is).
        // Not in a text box: the arrows and Back act on its text there; sheets for typing (a PIN) focus their own field.
        node.applyCss()
        val all = focusables(node).filter { it !is javafx.scene.control.TextInputControl }
        (all.firstOrNull { "btn-icon" !in it.styleClass } ?: all.firstOrNull())?.requestFocus()
    }

    private var selectionBeforeOverlay: Pair<Int, Int>? = null

    /** Moves the focus into a sheet opened inside the overlay (see [InnerSheet]): its first row, else its close button. */
    fun focusInnerSheet(sheet: Node) {
        sheet.applyCss()
        val all = focusables(sheet)
        (all.firstOrNull { "btn-icon" !in it.styleClass } ?: all.firstOrNull())?.requestFocus()
    }

    /** Tab and Shift+Tab inside the open sheet or menu: from its last control back to its first, and the other way. */
    private fun tabInOverlay(backwards: Boolean): Boolean {
        val all = focusables(focusScope() ?: return false)
        if (all.isEmpty()) return false
        val i = all.indexOf(scene?.focusOwner)
        val next = when {
            i < 0 -> if (backwards) all.last() else all.first()
            backwards -> if (i == 0) all.last() else return false
            else -> if (i == all.lastIndex) all.first() else return false
        }
        next.requestFocus()
        generateSequence(next.parent) { it.parent }.filterIsInstance<javafx.scene.control.ScrollPane>().forEach { it.reveal(next) }
        return true
    }

    /** The focus went behind the open sheet or menu (the arrow keys found a control there): back to where it was in it. */
    private fun keepFocusInOverlay(old: Node?, now: Node?) {
        val top = overlay.children.lastOrNull() ?: return
        if (now == null || !overlay.isVisible || playerLayer.children.isNotEmpty() || isInside(now, overlay)) return
        Platform.runLater {
            val owner = scene?.focusOwner
            if (overlay.children.lastOrNull() !== top || !overlay.isVisible || playerLayer.children.isNotEmpty() || owner == null || isInside(owner, overlay)) return@runLater
            (old?.takeIf { it.scene != null && isInside(it, top) } ?: focusables(top).firstOrNull())?.requestFocus()
        }
    }

    fun isTopOverlay(node: Node) = overlay.children.lastOrNull() === node

    /** Closes the sheet or menu on top; a [Blocking] one (startup profile picker) only with [force]. */
    fun closeOverlay(force: Boolean = false): Boolean {
        val top = overlay.children.lastOrNull() ?: return false
        if (!force && (top as? Blocking)?.blocking == true) return true
        (top as? Disposable)?.dispose()
        overlay.children.clear()
        // The focus goes back to what opened it (or was in use before), if it's still on screen.
        focusBeforeOverlay?.takeIf { it.scene === scene && !it.isDisabled && generateSequence(it) { n -> n.parent }.all { n -> n.isVisible } }?.let { back ->
            back.requestFocus()
            val sel = selectionBeforeOverlay
            // After the text box's own select-all on focus (it runs later), as it was: typing carries on where it was.
            if (back is javafx.scene.control.TextInputControl && sel != null) Platform.runLater {
                if (back.isFocused) back.selectRange(sel.first.coerceAtMost(back.length), sel.second.coerceAtMost(back.length))
            }
        }
        focusBeforeOverlay = null
        selectionBeforeOverlay = null
        return true
    }

    /** While the player fills the window, hide everything else so JavaFX does no extra work. */
    fun enterPlayer(surface: Node) {
        saveFocus(backStack.lastOrNull() ?: pages[currentTab])
        layout.isVisible = false
        overlay.isVisible = false
        wallpaper.isVisible = false
        playerLayer.children.setAll(surface)
        surface.requestFocus()
    }

    fun exitPlayer(surface: Node) {
        playerLayer.children.remove(surface)
        layout.isVisible = true
        overlay.isVisible = true
        wallpaper.isVisible = true
        val visible = backStack.lastOrNull() ?: pages[currentTab]
        (visible as? Refreshable)?.onShow()
        // Back from the player: the keyboard focus is on what started it again (Play, the episode), not lost.
        restorePageFocus(visible)
    }

    fun startup(repoLink: String?) {
        Toast.showHandler = { msg -> Platform.runLater { Toasts.show(msg) } }
        // The last run didn't close properly (a crash in the video engine, a force-quit freeze): say what's known.
        com.lagradost.cloudstream3.linux.Glitch.pending?.let { report ->
            if (System.getenv("CS_SCREENSHOT") == null) javafx.animation.PauseTransition(javafx.util.Duration.seconds(4.5)).apply {
                setOnFinished { GlitchWindow.showCrash(stage, report) }
            }.play()
        }
        // Test builds: once, what the developer log is and why it can't be turned off.
        if (com.lagradost.cloudstream3.linux.DevLog.enabled && System.getenv("CS_SCREENSHOT") == null && !com.lagradost.cloudstream3.linux.DevLog.noticeShown())
            javafx.animation.PauseTransition(javafx.util.Duration.seconds(3.0)).apply {
                setOnFinished {
                    javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.INFORMATION).apply {
                        initOwner(stage); title = "Test build: developer logs"; headerText = "Test build: developer logs"
                        contentText = "This test build sends error logs, crash reports and glitch reports to the developer, so problems on " +
                            "every computer can be found and fixed. They include your system, the app's steps and its error lines; " +
                            "passwords, tokens, email addresses and your user folder's name are removed. This is part of testing and " +
                            "can't be turned off; release versions don't send anything."
                    }.show()
                }
            }.play()
        ui.launch {
            PluginManager.progress.collectLatest { p ->
                (splash as? SplashScreen)?.status(if (p.total == 0) "Starting…" else "Loading extensions ${p.done}/${p.total}")
                statusPill.isVisible = p.running && splash == null
                statusPill.children.setAll(
                    ProgressIndicator().apply { setPrefSize(16.0, 16.0); setMaxSize(16.0, 16.0) },
                    label("Loading extensions ${p.done}/${p.total}", "small"),
                )
            }
        }
        ui.launch {
            val shownAt = System.currentTimeMillis()
            // The splash stays up while extensions load: at least briefly, at most a few seconds.
            val loading = launch {
                val failures = withContext(Engine.dispatcher) { PluginManager.loadAll() }
                // Stremio add-ons everyone starts with (Streaming Catalogs, Cinemeta), once each.
                runCatching { com.lagradost.cloudstream3.linux.StremioAddons.preinstall() }
                // Google Drive backup: when something changed, every 5 minutes.
                com.lagradost.cloudstream3.linux.CloudBackup.startAuto()
                if (failures.isNotEmpty()) {
                    Toasts.show("${failures.size} extension(s) failed to load", "Details" to { show(Tab.EXTENSIONS) }, 6.0)
                }
            }
            if (System.getenv("CS_SCREENSHOT_ONLY") == "intro") Screenshots.captureIntro(this@AppWindow)
            // The app opens when the intro has played (or was skipped) and extensions have loaded (at most ~6 s).
            val intro = splash as? SplashScreen
            if (intro != null && !intro.finished) {
                val done = kotlinx.coroutines.CompletableDeferred<Unit>()
                intro.whenFinished { done.complete(Unit) }
                done.await()
            }
            while (loading.isActive && System.currentTimeMillis() - shownAt < 6000) delay(50)
            delay((1100 - (System.currentTimeMillis() - shownAt)).coerceAtLeast(0))
            // With a PIN on the last-used profile the picker always comes up, so a restart can't skip the PIN.
            if (Profiles.all().size > 1 && (Profiles.askOnStart || Profiles.current.pin != null) && System.getenv("CS_SCREENSHOT") == null) {
                showOverlay(ProfilePicker(startup = true))
            }
            hideSplash()
            loading.join()
            // Carry on with downloads that were running when the app closed.
            runCatching { com.lagradost.cloudstream3.linux.Downloads.init() }
            // WeTrakr: watched history in, every 30 minutes (posters and titles show what was watched elsewhere).
            runCatching { com.lagradost.cloudstream3.linux.WeTrakrSync.start() }
            // Back in the window: what was finished meanwhile in another WeTrakr app shows here (at most every 2 minutes).
            stage.focusedProperty().addListener { _, _, focused ->
                if (focused) ui.launch(kotlinx.coroutines.Dispatchers.IO) { runCatching { com.lagradost.cloudstream3.linux.WeTrakrSync.pull() } }
                // And what changed on the other devices (the shared Google Drive backup; at most once a minute).
                // Leaving the window: what changed here goes up now (like a phone app going to the background).
                com.lagradost.cloudstream3.linux.CloudBackup.soon(always = !focused)
            }
            if (Settings.autoUpdateExtensions) {
                val updated = withContext(Engine.dispatcher) { runCatching { PluginManager.updateAll() }.getOrDefault(emptyList()) }
                if (updated.isNotEmpty()) Toasts.show("Updated ${updated.joinToString()}")
            }
            if (Settings.autoInstallExtensions) {
                val added = withContext(Engine.dispatcher) { runCatching { PluginManager.installMissing(includeNew = true) }.getOrDefault(emptyList()) }
                if (added.isNotEmpty()) Toasts.show("Installed ${added.size} new extension(s)")
            }
            if (Settings.checkUpdates && System.currentTimeMillis() - Updates.lastCheck > 20 * 3600_000L &&
                System.getenv("CS_SCREENSHOT") == null) {
                Updates.lastCheck = System.currentTimeMillis()
                runCatching { Updates.check(AppInfo.VERSION) }.getOrNull()?.let { r ->
                    if (r.patch != null) Toasts.show("Stream Goat ${r.version} is available (${"%.1f".format(r.patch.size / 1048576.0)} MB)",
                        "Settings" to { show(Tab.SETTINGS) }, 15.0)
                    else Toasts.show("Stream Goat ${r.version} is available", "Download" to { openUrl(r.url) }, 15.0)
                }
            }
            Screenshots.runIfRequested(this@AppWindow)
        }
        repoLink?.let {
            show(Tab.EXTENSIONS)
            (pages[Tab.EXTENSIONS] as? ExtensionsPage)?.promptAddRepository(it)
        }
    }

    private fun hideSplash() {
        val node = splash ?: return
        splash = null
        statusPill.isVisible = PluginManager.progress.value.running
        FadeTransition(Duration.millis(320.0), node).apply {
            toValue = 0.0
            setOnFinished { children.remove(node) }
        }.play()
    }
}

/** Pages that refresh when navigated to. */
interface Refreshable {
    fun onShow()
}

/** A page's control for the keyboard focus when the one that had it is gone after a re-render (Details: Play). */
interface DefaultFocus {
    fun defaultFocus(): Node?
}

/** A sheet shown inside an overlay (not through showOverlay): Tab and the arrow keys stay in it while it's there. */
interface InnerSheet

/** Pages/overlays that cancel their work when closed. */
interface Disposable {
    fun dispose()
}

/** Global navigation entry points. */
object Nav {
    lateinit var window: AppWindow

    fun open(api: MainAPI, item: SearchResponse) =
        window.push(DetailsPage(api, item.url, item.name, item.posterUrl, item.posterHeaders))

    fun open(apiName: String, url: String, name: String, poster: String?) {
        val api = Engine.provider(apiName)
        if (api == null) {
            Toasts.show("The \"$apiName\" extension isn't loaded")
            return
        }
        window.push(DetailsPage(api, url, name, poster, null))
    }
}

/** A page that names itself in glitch reports ("Details: Dune (HDHub4U)"). */
interface GlitchNamed { val glitchName: String }
