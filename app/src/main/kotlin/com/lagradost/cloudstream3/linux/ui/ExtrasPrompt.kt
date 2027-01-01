// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package com.lagradost.cloudstream3.linux.ui

import com.lagradost.cloudstream3.linux.Extras
import javafx.geometry.Pos
import javafx.scene.Node
import javafx.scene.control.TextField
import javafx.scene.layout.Region
import javafx.scene.layout.StackPane

/** "Unlock premium features": join the Telegram channel, and enter the key pinned there; then [done]. */
class ExtrasPrompt(private val done: () -> Unit) : StackPane() {
    private val field = TextField().apply { id = "extras-code"; styleClass += "text-input"; promptText = "GOAT-XXXX-XXXX-XXXX"; setOnAction { submit() } }
    private val error = label("", "error-text")

    init {
        val scrim = Region().apply { styleClass += "scrim"; onClick(false) { Nav.window.closeOverlay() } }
        val box = vbox(14.0, icon(Icons.LOCK, 30.0).apply { styleClass += "accent-icon" }, label("Unlock premium features", "h3"),
            label("Free: join our Telegram channel and enter the key pinned there. Once is enough.", "muted").apply { isWrapText = true },
            vbox(4.0, *Extras.Extra.entries.map { label("•  " + it.label) }.toTypedArray()),
            button("Join Telegram", null, "btn-primary") { openUrl(TELEGRAM) }, field, error,
            hbox(10.0, button("Not now", null, "btn-ghost") { Nav.window.closeOverlay() }, button("Unlock", null, "btn-accent") { submit() }).apply { alignment = Pos.CENTER }).apply {
            styleClass += "sheet"; alignment = Pos.CENTER; pad(28.0, 36.0, 24.0, 36.0)
            maxWidth = 440.0; maxHeight = Region.USE_PREF_SIZE
            setOnMouseClicked { it.consume() }
        }
        children.addAll(scrim, box)
    }

    private fun submit() {
        if (!Extras.unlock(field.text)) { error.text = "That key isn't right. Check the pinned message."; return }
        if (Nav.window.isTopOverlay(this)) Nav.window.closeOverlay(force = true)
        Toasts.show("Premium features unlocked. Thank you!")
        // Wherever it was entered: the locked YouTube page is replaced.
        Nav.window.unlocked()
        done()
    }

    companion object {
        private const val TELEGRAM = "https://t.me/+ImOETIeVhZtmMTFl"

        /** Does [action] when the extras are open; else asks for the key first and does it after. */
        fun use(action: () -> Unit) { if (Extras.open) action() else Nav.window.showOverlay(ExtrasPrompt(action)) }

        /** What a locked page shows: what it is, and the way to open it; then [done]. */
        fun card(title: String, text: String, done: () -> Unit): Node = vbox(12.0, icon(Icons.LOCK, 34.0).apply { styleClass += "accent-icon" }, label("$title is locked", "h3"),
            label(text, "muted").apply { isWrapText = true; textAlignment = javafx.scene.text.TextAlignment.CENTER }, button("Unlock", Icons.LOCK, "btn-accent") { use(done) }).apply {
            styleClass += "settings-section"; alignment = Pos.CENTER; pad(32.0, 32.0, 32.0, 32.0); maxWidth = 460.0; maxHeight = Region.USE_PREF_SIZE
        }

        /** A whole page that is locked. */
        fun page(title: String, done: () -> Unit): Node = StackPane(card(title, "It opens with the free key pinned in our Telegram channel.", done))

        /** [node] with a small lock while the extras are closed. */
        fun locked(node: Node): Node = if (Extras.open) node else StackPane(node, icon(Icons.LOCK, 14.0).apply { isMouseTransparent = true; style = "-fx-background-color: rgba(0,0,0,0.65); -fx-background-radius: 10; -fx-padding: 3;" }).apply {
            StackPane.setAlignment(children[1], Pos.TOP_RIGHT); maxWidth = Region.USE_PREF_SIZE; maxHeight = Region.USE_PREF_SIZE }
    }
}
