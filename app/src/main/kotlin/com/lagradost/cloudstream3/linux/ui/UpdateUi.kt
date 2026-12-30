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
 * One update, step by step in the same place: Update → downloading (a bar) → Restart now. Used by the pop-up at start
 * and by Settings → Updates and backup. The browser is only for copies nothing here can replace.
 */
class UpdateSteps(private val release: Updates.Release, private val later: (() -> Unit)? = null) : HBox(10.0) {
    private val status = label("", "muted", "small").apply { isWrapText = true; maxWidth = 320.0 }

    init {
        alignment = Pos.CENTER_RIGHT
        if (Updates.ready == release.version) installed() else offer()
    }

    private fun mb(bytes: Long) = "%.1f MB".format(bytes / 1048576.0)

    private fun show(vararg nodes: Node?) = children.setAll(nodes.filterNotNull())

    private fun laterButton() = later?.let { button("Later", null, "btn-ghost", "btn-small", action = it) }

    private fun offer() {
        val patch = release.patch
        val installer = release.installer
        status.text = when {
            patch != null -> "Small update, ${mb(patch.size)}"
            installer != null -> "Full version, ${mb(installer.size)}"
            else -> "Get it from the download page"
        }
        show(status, laterButton(), when {
            patch != null -> button("Update", Icons.DOWNLOAD, "btn-accent", "btn-small") { work("Installing…") { Updates.install(patch, it); ::installed } }
            installer != null -> button("Update", Icons.DOWNLOAD, "btn-accent", "btn-small") { full(installer) }
            else -> button("Download page", Icons.OPEN, "btn-accent", "btn-small") { openUrl(release.url); later?.invoke() }
        })
    }

    private fun full(installer: Updates.Installer) = work("Opening the installer…") { Updates.openInstaller(installer, it); ::installerOpen }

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

    private fun installed() {
        status.text = if (Updates.canRestart) "Installed. Restart to use it." else "Installed. It's used the next time you open the app."
        show(status, laterButton(), button(if (Updates.canRestart) "Restart now" else "Close now", Icons.REFRESH, "btn-accent", "btn-small") { Updates.restart() })
    }

    private fun installerOpen() {
        status.text = when {
            Os.isMac -> "Drag Stream Goat into Applications in the window that opened, then open it again."
            Os.isWindows -> "Follow the installer that opened. Stream Goat closes so it can be replaced."
            else -> "Install the package that opened, then open Stream Goat again."
        }
        show(status, button("Close Stream Goat", null, "btn-accent", "btn-small") { Platform.exit() })
    }

    private fun failed(e: Throwable) {
        status.text = "Couldn't update: ${e.message ?: e}"
        val installer = release.installer
        show(status, laterButton(), when {
            release.patch != null && installer != null -> button("Get the full version (${mb(installer.size)})", Icons.DOWNLOAD, "btn-ghost", "btn-small") { full(installer) }
            else -> button("Download page", Icons.OPEN, "btn-ghost", "btn-small") { openUrl(release.url); later?.invoke() }
        }, button("Try again", Icons.REFRESH, "btn-accent", "btn-small") { offer() })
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
