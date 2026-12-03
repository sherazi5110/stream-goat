package com.lagradost.cloudstream3.linux.ui

import com.lagradost.cloudstream3.linux.Profiles
import javafx.geometry.Insets
import javafx.geometry.Pos
import javafx.scene.Node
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
class TopBar(private val window: AppWindow) : StackPane() {
    private val actions = HBox(10.0).apply { alignment = Pos.CENTER_LEFT }
    private val tabs = HBox(2.0).apply { styleClass += "nav-tabs"; alignment = Pos.CENTER }
    private val round = HBox(10.0).apply { alignment = Pos.CENTER }
    private val clock = label("", "nav-clock")
    private var page: Node? = null
    private var tab = Tab.HOME

    init {
        styleClass += "topbar"
        minHeight = HEIGHT; maxHeight = HEIGHT
        // One floating pill (Home button, "Stream Goat", the tabs), the page's own controls beside it, then the
        // date and time and round buttons on the right: the new look, as on Android.
        val home = StackPane(icon(Icons.HOME, 20.0)).apply { styleClass += "nav-home"; onClick { window.show(Tab.HOME) }; tooltip("Home") }
        val word = hbox(4.0, label("Stream", "nav-word"), label("Goat", "nav-word-accent")).pad(0.0, 10.0, 0.0, 12.0)
        val pill = hbox(0.0, home, word, tabs).apply { styleClass += "nav-pill"; alignment = Pos.CENTER_LEFT; maxWidth = Region.USE_PREF_SIZE }
        val row = hbox(14.0, pill, actions, spacer(), clock, round).pad(0.0, 24.0, 0.0, 24.0)
        children += row
        isPickOnBounds = false
        row.isPickOnBounds = false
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
        val kids = Profiles.isKids
        tabs.children.setAll(listOf(Tab.HOME, Tab.LIVE, Tab.LIBRARY).filter { (!kids || it.forKids) && (it != Tab.LIVE || com.lagradost.cloudstream3.linux.LiveTv.availableToProfile) }.map { t ->
            label(t.label, "nav-tab").apply {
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
            roundButton(Tab.SEARCH, Icons.SEARCH) { window.searchFrom(tab) },
            if (!kids) roundButton(Tab.EXTENSIONS, Icons.EXTENSION) { window.show(Tab.EXTENSIONS) } else null,
            if (!kids) roundButton(Tab.SETTINGS, Icons.SETTINGS) { window.show(Tab.SETTINGS) } else null,
            StackPane(icon(Icons.FULLSCREEN, 18.0)).apply { styleClass += "nav-round"; onClick { window.stage.isFullScreen = !window.stage.isFullScreen }; tooltip("Fullscreen (F11)") },
            avatar,
        ))
    }

    fun pageChanged(node: Node, tab: Tab) {
        page = node
        this.tab = tab
        actions.children.setAll((node as? TopBarActions)?.topBarActions().orEmpty())
        render()
    }

    fun setSolid(solid: Boolean) {
        styleClass.remove("solid")
        if (solid) styleClass += "solid"
    }

    companion object {
        const val HEIGHT = 80.0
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
            onClick { Nav.window.closeOverlay() }
        }
        panel.styleClass += "popover"
        panel.setOnMouseClicked { it.consume() }
        panel.applyCss()
        panel.autosize()
        layer.children += panel
        val sceneWidth = anchor.scene.width
        panel.layoutY = bounds.maxY + 8
        panel.layoutXProperty().bind(panel.widthProperty().map { w ->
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

    fun separator(): Node = Region().apply { styleClass += "popover-separator" }

    fun panel(vararg rows: Node): VBox = VBox(2.0, *rows).apply { padding = Insets(8.0); minWidth = 240.0 }
}
