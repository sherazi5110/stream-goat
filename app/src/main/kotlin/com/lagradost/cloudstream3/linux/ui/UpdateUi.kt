package com.lagradost.cloudstream3.linux.ui

import com.lagradost.cloudstream3.linux.Os
import com.lagradost.cloudstream3.linux.Updates
import javafx.application.Platform
import javafx.geometry.Pos
import javafx.scene.Node
import javafx.scene.control.ProgressBar
import javafx.scene.layout.HBox
import javafx.scene.layout.VBox
import kotlinx.coroutines.launch

/**
 * One update, step by step in the same place: Update → downloading (a bar) → the installer opens. Used by the pop-up at
 * start and by Settings → Updates and backup.
 */
class UpdateSteps(private val release: Updates.Release, private val later: (() -> Unit)? = null) : HBox(10.0) {
    private val status = label("", "muted", "small").apply { isWrapText = true; maxWidth = 320.0 }

    init {
        alignment = Pos.CENTER_RIGHT
        offer()
    }

    private fun mb(bytes: Long) = "%.0f MB".format(bytes / 1048576.0)

    private fun show(vararg nodes: Node?) = children.setAll(nodes.filterNotNull())

    private fun laterButton() = later?.let { button("Later", null, "btn-ghost", "btn-small", action = it) }

    private fun offer() {
        val installer = release.installer
        status.text = if (installer != null) "Full version, ${mb(installer.size)}" else "Get it from the download page"
        show(status, laterButton(), if (installer != null) button("Update", Icons.DOWNLOAD, "btn-accent", "btn-small") { full(installer) }
            else button("Download page", Icons.OPEN, "btn-accent", "btn-small") { openUrl(release.url); later?.invoke() })
    }

    private fun full(installer: Updates.Installer) = work("Opening…") { Updates.openInstaller(installer, it); { done(installer) } }

    /** Runs [run] with a progress bar; what it returns shows the next step. */
    private fun work(last: String, run: suspend ((Double) -> Unit) -> (() -> Unit)) {
        val bar = ProgressBar(0.0).apply { prefWidth = 180.0; styleClass += "update-bar" }
        status.text = "Downloading…"
        show(status, bar)
        ui.launch {
            runCatching {
                run { f -> Platform.runLater { bar.progress = f; status.text = if (f >= 0.995) last else "Downloading… ${(f * 100).toInt()} %" } }
            }.fold({ it() }, ::failed)
        }
    }

    private fun done(installer: Updates.Installer) {
        status.text = when {
            installer.name.endsWith(".flatpak") -> "${installer.name} is in Downloads: open it to install, then open Stream Goat again."
            !installer.opens -> "${installer.name} is in Downloads: unpack it in place of this copy. Your settings stay."
            Os.isMac -> "Drag Stream Goat into Applications in the window that opened and choose Replace, then open it again."
            Os.isWindows -> "Follow the installer that opened. Stream Goat closes so it can be replaced."
            else -> "Install the package that opened, then open Stream Goat again."
        }
        show(status, button("Close Stream Goat", null, "btn-accent", "btn-small") { Platform.exit() })
    }

    private fun failed(e: Throwable) {
        status.text = "Couldn't update: ${e.message ?: e}"
        show(status, laterButton(), button("Download page", Icons.OPEN, "btn-ghost", "btn-small") { openUrl(release.url); later?.invoke() }, button("Try again", Icons.REFRESH, "btn-accent", "btn-small") { offer() })
    }

    companion object {
        /** The pop-up at start: what's new in one place, until it's answered. */
        fun popUp(release: Updates.Release) {
            var card: VBox? = null
            card = VBox(10.0,
                hbox(16.0, label("Stream Goat ${release.version} is ready to install", "bold"), spacer(),
                    label("What's new", "link-button").onClick { openUrl(release.url) }),
                UpdateSteps(release) { Toasts.remove(card) },
            ).apply { styleClass += "toast"; id = "update-card"; maxWidth = 620.0 }
            Toasts.keep(card)
        }
    }
}
