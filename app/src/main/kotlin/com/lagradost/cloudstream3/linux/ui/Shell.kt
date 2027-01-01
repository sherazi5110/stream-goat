package com.lagradost.cloudstream3.linux.ui

import com.lagradost.cloudstream3.linux.Profiles
import javafx.geometry.Insets
import javafx.geometry.Pos
import javafx.scene.Node
import javafx.scene.control.ScrollPane
import javafx.scene.layout.HBox
import javafx.scene.layout.Pane
import javafx.scene.layout.Region
import javafx.scene.layout.StackPane
import javafx.scene.layout.VBox
import kotlinx.coroutines.launch

/**
 * The bar across the top: the page's own controls on the left (Home's source picker,
 * Live TV's source and search), then search and the profile. Transparent over a banner,
 * solid once something scrolls beneath it.
 */
class TopBar(private val window: AppWindow) : VBox() {
    private val actions = HBox(10.0).apply { alignment = Pos.CENTER_LEFT; isPickOnBounds = false }
    private val tabs = HBox(2.0).apply { styleClass += "nav-tabs"; alignment = Pos.CENTER }
    private val round = HBox(10.0).apply { alignment = Pos.CENTER }
    private val clock = label("", "nav-clock")
    private var page: Node? = null
    private var tab = Tab.HOME
    private var solid = false
    private val actionRow = hbox(10.0, actions).pad(0.0, 40.0, 0.0, 40.0)

    /** On every page opened from another one, always in the same place, for the mouse. */
    private val back = StackPane(icon(Icons.BACK, 20.0)).apply { styleClass += "nav-round"; id = "nav-back"; onClick { window.back() }; tooltip("Back (Esc)"); isVisible = false; isManaged = false }

    init {
        // As on Android: one floating pill (Home button, "Stream Goat", the tabs), then the date and time and round
        // buttons on the right. The page's own controls (Home's extension picker, Live TV's sources and search) sit
        // on a row of their own under it, so they never squeeze the tabs.
        // The app's logo (it also goes Home), not a second Home button next to the Home tab.
        val home = StackPane(Logo(40.0, round = true)).apply { styleClass += "nav-logo"; onClick { window.show(Tab.HOME) }; tooltip("Home") }
        val word = hbox(4.0, label("Stream", "nav-word"), label("Goat", "nav-word-accent")).pad(0.0, 10.0, 0.0, 12.0)
        val pill = hbox(0.0, home, word, tabs).apply {
            styleClass += "nav-pill"; alignment = Pos.CENTER_LEFT; maxWidth = Region.USE_PREF_SIZE; maxHeight = Region.USE_PREF_SIZE; minWidth = Region.USE_PREF_SIZE
        }
        clock.minWidth = Region.USE_PREF_SIZE
        round.minWidth = Region.USE_PREF_SIZE
        val row = hbox(14.0, back, pill, spacer(), clock, round).pad(0.0, 28.0, 0.0, 28.0).apply {
            alignment = Pos.CENTER_LEFT; minHeight = BAR; maxHeight = BAR; prefHeight = BAR
        }
        actionRow.apply { alignment = Pos.CENTER_LEFT; minHeight = ROW; maxHeight = ROW; prefHeight = ROW; isPickOnBounds = false; isVisible = false; styleClass += "topbar-actions" }
        row.styleClass += "topbar-row"
        // A narrow window: first the date goes, then the app's name; the tabs and buttons always fit whole.
        val fit = {
            fun show(n: Node, on: Boolean) { if (n.isManaged != on) { n.isManaged = on; n.isVisible = on } }
            val needed = (if (back.isManaged) 56.0 else 0.0) + home.prefWidth(-1.0) + tabs.prefWidth(-1.0) + round.prefWidth(-1.0) + 56 + 28 + 24
            show(word, needed + word.prefWidth(-1.0) <= row.width)
            show(clock, needed + word.prefWidth(-1.0) + clock.prefWidth(-1.0) + 14 <= row.width)
        }
        listOf(row.widthProperty(), back.managedProperty(), tabs.widthProperty(), round.widthProperty(), clock.textProperty()).forEach { it.addListener { _, _, _ -> javafx.application.Platform.runLater(fit) } }
        children += listOf(row, actionRow)
        minHeight = HEIGHT; prefHeight = HEIGHT; maxHeight = HEIGHT
        isPickOnBounds = false
        row.isPickOnBounds = false
        // Kept as a picture: its icons, gradients and shadows were drawn again for every frame of the page moving below.
        isCache = true
        render()
        val ticker = javafx.animation.Timeline(javafx.animation.KeyFrame(javafx.util.Duration.seconds(20.0), { tickClock() }))
        ticker.cycleCount = javafx.animation.Animation.INDEFINITE
        ticker.play()
        tickClock()
    }

    private fun tickClock() {
        val now = java.util.Date()
        clock.text = java.text.SimpleDateFormat("EEEE, MMMM d  ·  HH:mm", java.util.Locale.getDefault()).format(now)
    }

    fun render() {
        // Redrawn on every page change: the keyboard focus stays on the same tab or button.
        keepFocus(this) {
            val kids = Profiles.isKids
            tabs.children.setAll(listOf(Tab.HOME, Tab.DISCOVER, Tab.LIVE, Tab.YOUTUBE, Tab.MUSIC, Tab.LIBRARY).filter { (!kids || it.forKids) && (it != Tab.LIVE || com.lagradost.cloudstream3.linux.LiveTv.availableToProfile) &&
                (it != Tab.YOUTUBE || com.lagradost.cloudstream3.linux.Settings.showYouTube) && (it != Tab.MUSIC || com.lagradost.cloudstream3.linux.Settings.showMusic) }.map { t ->
                label(t.label, "nav-tab").apply {
                    // Never squeezed into "Ho…" (in code: CSS can't say "use the preferred width", and trying
                    // logged a warning on every redraw).
                    minWidth = javafx.scene.layout.Region.USE_PREF_SIZE
                    if (t == tab) styleClass += "active"
                    onClick { window.show(t) }
                }
            })
            fun roundButton(t: Tab, iconName: String, action: () -> Unit) = StackPane(icon(iconName, 20.0)).apply {
                styleClass += "nav-round"
                if (t == tab) styleClass += "active"
                onClick { action() }
                tooltip(t.label)
            }
            val p = Profiles.current
            val avatar = StackPane(Avatars.node(p.avatar, 44.0, round = true)).apply {
                styleClass += "nav-avatar"; onClick { ProfileMenu.show(this) }; tooltip(p.name)
            }
            round.children.setAll(listOfNotNull(
                // Search is on Home, Settings in the picture's menu.
                if (!kids) roundButton(Tab.EXTENSIONS, Icons.EXTENSION) { window.show(Tab.EXTENSIONS) } else null,
                StackPane(icon(Icons.FULLSCREEN, 18.0)).apply { styleClass += "nav-round"; onClick { window.stage.isFullScreen = !window.stage.isFullScreen }; tooltip("Fullscreen (F11)") },
                avatar,
            ))
        }
    }

    fun pageChanged(node: Node, tab: Tab) {
        page = node
        this.tab = tab
        val list = (node as? TopBarActions)?.topBarActions().orEmpty()
        actions.children.setAll(list)
        back.isVisible = window.canGoBack; back.isManaged = back.isVisible
        actionRow.isVisible = list.isNotEmpty()
        render()
    }

    /** How much of a page running under the bar it hides: the bar, and the controls row when it shows. */
    val coveredHeight: Double get() = if (actionRow.isVisible) HEIGHT else BAR

    /** The bar (and the controls row when it shows) get a solid background over scrolled content. */
    fun setSolid(solid: Boolean) {
        // Asked on every scroll step: taking the class off and on again restyled the whole bar each time.
        if (solid == this.solid) return
        this.solid = solid
        for (n in children) { n.styleClass.remove("solid"); if (solid) n.styleClass += "solid" }
    }

    companion object {
        /** The bar itself. */
        const val BAR = 68.0
        /** The row of page controls under it (Home, Live TV). */
        const val ROW = 50.0
        /** Room a page with its own controls leaves at the top (Home's and Live TV's banners start under both). */
        const val HEIGHT = BAR + ROW
    }
}

/**
 * A small floating panel under [anchor] (menus in the top bar). Drawn inside the window
 * rather than as a separate popup window, so it follows the theme like everything else.
 */
object Popover {
    fun show(anchor: Node, panel: Region, alignRight: Boolean = true) {
        val bounds = anchor.localToScene(anchor.boundsInLocal)
        val layer = Pane().apply {
            styleClass += "popover-layer"
            onClick(false) { Nav.window.closeOverlay() }
        }
        val top = bounds.maxY + 8
        // Never taller than the room under the anchor: a long menu (many extensions) scrolls instead of running off
        // the bottom of the window, where its last rows could not be reached.
        val room = (anchor.scene.height - top - 12).coerceAtLeast(160.0)
        val box: ScrollPane = (panel as? ScrollPane ?: ScrollPane(panel).apply {
            isFitToWidth = true
            hbarPolicy = ScrollPane.ScrollBarPolicy.NEVER
            vbarPolicy = ScrollPane.ScrollBarPolicy.AS_NEEDED
        }).apply { maxHeight = if (maxHeight > 0) minOf(maxHeight, room) else room }
        // Arrow keys move through the rows: keep the focused one in view.
        val follow = javafx.beans.value.ChangeListener<Node?> { _, _, now -> if (now != null) reveal(box, now) }
        anchor.scene.focusOwnerProperty().addListener(follow)
        layer.sceneProperty().addListener { _, _, scene -> if (scene == null) anchor.scene?.focusOwnerProperty()?.removeListener(follow) }
        box.styleClass += "popover"
        box.setOnMouseClicked { it.consume() }
        box.applyCss()
        box.autosize()
        layer.children += box
        val sceneWidth = anchor.scene.width
        box.layoutY = top
        box.layoutXProperty().bind(box.widthProperty().map { w ->
            if (alignRight) (bounds.maxX - w.toDouble()).coerceAtLeast(8.0) else bounds.minX.coerceAtMost(sceneWidth - w.toDouble() - 8)
        })
        Nav.window.showOverlay(layer)
    }

    /** A menu row: optional leading node, text, optional trailing text. */
    fun row(leading: Node?, text: String, trailing: String? = null, selected: Boolean = false, action: () -> Unit): Node =
        hbox(10.0, *listOfNotNull(leading, label(text, "popover-text"), spacer(), trailing?.let { label(it, "faint", "small") }).toTypedArray()).apply {
            styleClass += "popover-row"
            if (selected) styleClass += "selected"
            onClick { Nav.window.closeOverlay(); action() }
        }

    /** Scrolls [box] just enough to show [node], when it is one of its rows. */
    private fun reveal(box: ScrollPane, node: Node) {
        val content = box.content ?: return
        if (generateSequence(node.parent) { it.parent }.none { it === content }) return
        val extra = content.layoutBounds.height - box.viewportBounds.height
        if (extra <= 0) return
        val r = content.sceneToLocal(node.localToScene(node.layoutBounds)) ?: return
        val viewTop = box.vvalue * extra
        val viewBottom = viewTop + box.viewportBounds.height
        val target = when {
            r.minY < viewTop -> r.minY
            r.maxY > viewBottom -> r.maxY - box.viewportBounds.height
            else -> return
        }
        box.vvalue = (target / extra).coerceIn(0.0, 1.0)
    }

    fun separator(): Node = Region().apply { styleClass += "popover-separator" }

    fun panel(vararg rows: Node): VBox = VBox(2.0, *rows).apply { padding = Insets(8.0); minWidth = 240.0 }
}
