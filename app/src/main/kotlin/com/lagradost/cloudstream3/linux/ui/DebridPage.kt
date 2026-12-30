package com.lagradost.cloudstream3.linux.ui

import com.lagradost.cloudstream3.linux.CloudApi
import com.lagradost.cloudstream3.linux.Debrid
import com.lagradost.cloudstream3.linux.Engine
import com.lagradost.cloudstream3.linux.Settings
import javafx.geometry.Pos
import javafx.scene.Node
import javafx.scene.control.PasswordField
import javafx.scene.control.ProgressIndicator
import javafx.scene.input.Clipboard
import javafx.scene.input.ClipboardContent
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.Region
import javafx.scene.layout.VBox
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Settings → Metadata & integrations → Debrid service: pick Real-Debrid, TorBox, AllDebrid or Premiumize, then sign in
 * with a code entered on the service's page or with the account's API key. See [Debrid].
 */
internal class DebridPage(private val page: SettingsPage, private val indexing: Boolean) {
    private fun open() = page.open(ID)
    private fun hint(text: String) = label(text, "muted").apply { isWrapText = true; maxWidth = 860.0 }

    fun nodes(): List<Node> {
        val kind = Debrid.kind
        return if (Debrid.active && kind != null) signedIn(kind) else signIn()
    }

    // ---------- not signed in ----------

    private fun signIn(): List<Node> {
        val kinds = Debrid.Kind.entries
        val nodes = mutableListOf<Node>(
            hint("Have a Real-Debrid, TorBox, AllDebrid or Premiumize account? Sign in, and torrent sources (Torrentio and other Stremio add-ons, " +
                "magnet links from extensions) play through it as normal streams. This computer never joins a torrent and shares nothing."),
            vbox(6.0, label("Service", "settings-heading"), chipFlow(kinds.map { it.label }, chosen?.ordinal ?: -1) { i -> chosen = kinds[i]; open() }),
        )
        chosen?.let { nodes += signInFor(it) }
        return nodes
    }

    private fun signInFor(kind: Debrid.Kind): Node {
        val status = label("", "muted").apply { isWrapText = true; maxWidth = 780.0 }
        fun fail(t: Throwable) { status.text = t.message ?: "$t"; status.styleClass.setAll("label", "error-text") }
        fun say(text: String) { status.text = text; status.styleClass.setAll("label", "muted") }
        fun done() { Toasts.show("Signed in to ${kind.label}"); chosen = null; if (page.scene != null) open() }

        val card = VBox(12.0).apply { styleClass += "card"; pad(16.0, 18.0); maxWidth = 860.0 }
        if (kind.codeSignIn) {
            val code = label("", "h1").apply { style = "-fx-font-size: 34px; -fx-text-fill: -cs-accent-text;" }
            val go = button("Open ${kind.site}", Icons.OPEN, "btn-accent", "btn-small") {}
            val copy = button("Copy code", Icons.COPY, "btn-ghost", "btn-small") { Clipboard.getSystemClipboard().setContent(ClipboardContent().apply { putString(code.text) }) }
            val box = vbox(8.0, code, hbox(10.0, go, copy)).apply { isVisible = false; isManaged = false }
            val start = button("Sign in with a code", Icons.KEY, "btn-accent", "btn-small") {}
            start.setOnAction {
                start.isDisable = true; say("Getting a code from ${kind.label}…")
                waiting?.cancel()
                waiting = ui.launch {
                    try {
                        val c = Debrid.startCode(kind)
                        code.text = c.code
                        box.isVisible = true; box.isManaged = true; start.isVisible = false; start.isManaged = false
                        go.setOnAction { openUrl(c.directUrl ?: c.url) }
                        say("Enter the code at ${c.url.removePrefix("https://").removePrefix("www.")} and allow Stream Goat. This page moves on by itself.")
                        val until = System.currentTimeMillis() + c.expiresInSeconds * 1000L
                        while (System.currentTimeMillis() < until) {
                            delay(c.intervalSeconds * 1000L)
                            // A network hiccup while the code is being entered: keep waiting. The service's own "no" ends it.
                            val account = try { Debrid.finishCode(kind, c) } catch (e: Debrid.Problem) { throw e }
                                catch (e: CancellationException) { throw e } catch (_: Exception) { null }
                            if (account != null) { done(); return@launch }
                        }
                        throw Debrid.Problem("The code expired. Get a new one.")
                    } catch (e: CancellationException) { throw e
                    } catch (e: Exception) {
                        box.isVisible = false; box.isManaged = false; start.isVisible = true; start.isManaged = true; start.isDisable = false
                        fail(e)
                    }
                }
            }
            card.children += listOf(start, box, label("Or paste your API key:", "muted", "small"))
        }
        val key = PasswordField().apply { promptText = "${kind.label} API key"; HBox.setHgrow(this, Priority.ALWAYS) }
        val save = button("Sign in with this key", Icons.CHECK, if (kind.codeSignIn) "btn-ghost" else "btn-accent", "btn-small") {}
        save.setOnAction {
            if (key.text.isBlank() || save.isDisable) return@setOnAction
            save.isDisable = true; say("Checking the key with ${kind.label}…")
            waiting?.cancel()
            ui.launch {
                runCatching { Debrid.signInWithKey(kind, key.text) }.onSuccess { done() }.onFailure { fail(it) }
                save.isDisable = false
            }
        }
        key.setOnAction { save.fire() }
        card.children += listOf(
            hbox(10.0, icon(Icons.KEY, 18.0).apply { styleClass += "faint-icon" }, key, save),
            hbox(8.0, label("Find it at", "muted", "small"), label(kind.keyPage, "link-button").onClick { openUrl("https://${kind.keyPage}") }),
            status,
            label("The key stays on this computer: backups and cloud sync leave it out, and it's sent only to ${kind.label}.", "faint", "small").apply { isWrapText = true; maxWidth = 780.0 },
        )
        return vbox(6.0, label(kind.label, "settings-heading"), card)
    }

    // ---------- signed in ----------

    private fun signedIn(kind: Debrid.Kind): List<Node> {
        val name = label(kind.label, "bold").apply { style = "-fx-font-size: 16px;" }
        val state = label("Checking the account…", "muted").apply { isWrapText = true; maxWidth = 760.0 }
        if (!indexing) ui.launch {
            runCatching { Debrid.account() }.onSuccess { a ->
                if (a == null) return@onSuccess
                a.name?.let { name.text = "${kind.label} · $it" }
                state.text = if (!a.premium) "This account isn't premium right now, so most torrents won't play through it."
                    else "✓ Premium" + (a.expires?.let { " until " + java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(it)) } ?: "")
                state.styleClass.setAll("label", if (a.premium) "good-text" else "error-text")
            }.onFailure { state.text = "Couldn't check the account: ${it.message}"; state.styleClass.setAll("label", "error-text") }
        }
        val account = VBox(8.0, name, state,
            hint("Torrent sources now play through ${kind.label}: ones marked ⚡ Cached start right away, others first download there. Nothing is shared from this computer."),
            hbox(10.0, button("Cloud library", Icons.FOLDER, "btn-accent", "btn-small") { LibraryPage.wantCloud = true; Nav.window.show(Tab.LIBRARY) }
                .tooltip("What's already on your account, to play straight away"),
                button("Sign out", null, "btn-ghost", "btn-small") { Debrid.signOut(); open() }),
        ).apply { styleClass += "card"; pad(16.0, 18.0); maxWidth = 860.0 }
        return listOf(account,
            page.section("Prepare links",
                page.row("Get the next sources ready", "While a video plays, the next ⚡ cached sources get their stream, so choosing another (or moving on when one " +
                    "fails) starts at once. Services limit how many links you make, so keep this low.",
                    page.combo(listOf(0, 1, 2, 3), Settings.debridPrepare, { if (it == 0) "Off" else if (it == 1) "1 source" else "$it sources" }) { Settings.debridPrepare = it })),
            page.section("Torrent results",
                page.row("Only ⚡ cached", "Hide torrents the service says aren't ready (they'd have to download there first).", Switch(Settings.debridOnlyCached) { Settings.debridOnlyCached = it }),
                page.row("Hide cinema recordings", "CAM, TS and screener copies.", Switch(Settings.debridHideCam) { Settings.debridHideCam = it }),
                page.row("Order", null, page.combo(listOf("best", "largest", "smallest"), Settings.debridSort,
                    { when (it) { "largest" -> "Largest first"; "smallest" -> "Smallest first"; else -> "Best quality first" } }) { Settings.debridSort = it }),
                page.row("Largest size", "Sizes come from the sources' descriptions (Torrentio's 💾).",
                    page.combo(listOf(0, 2, 5, 10, 20, 40), Settings.debridMaxGb, { if (it == 0) "Any size" else "Up to $it GB" }) { Settings.debridMaxGb = it }),
                page.row("Per resolution", "At most this many torrents of each quality.",
                    page.combo(listOf(0, 1, 2, 3, 5), Settings.debridPerResolution, { if (it == 0) "No limit" else "$it each" }) { Settings.debridPerResolution = it }),
                page.row("How many", "At most this many torrents in all. Direct sources aren't affected.",
                    page.combo(listOf(0, 5, 10, 20, 40), Settings.debridMaxResults, { if (it == 0) "All" else "$it" }) { Settings.debridMaxResults = it })),
        )
    }

    companion object {
        const val ID = "debrid"
        /** The service being signed in to (kept while the page is drawn again). */
        private var chosen: Debrid.Kind? = null
        /** Waiting for a code to be entered; another sign-in ends it. */
        private var waiting: Job? = null
    }
}

/**
 * Library → Cloud library: what's already on the debrid account (TorBox torrents, Usenet and web downloads; Real-Debrid
 * and AllDebrid torrents; Premiumize folders), newest first. An item opens to its videos; one video plays at once.
 */
internal class CloudLibraryView : VBox(14.0) {
    private var items: List<Debrid.CloudItem>? = null
    private var error: String? = null
    private var loading = false
    private var kind: String? = null
    private var onlyReady = false
    private var open: String? = null
    private var busy: String? = null
    private val files = HashMap<String, List<Debrid.File>>()

    init { load() }

    fun load() {
        if (loading) return
        loading = true; error = null
        render()
        ui.launch {
            runCatching { Debrid.cloud() }.onSuccess { items = it }.onFailure { error = it.message ?: "Couldn't read your cloud" }
            loading = false
            render()
        }
    }

    private fun play(item: Debrid.CloudItem, file: Debrid.File) {
        if (busy != null) return
        busy = item.id + "|" + file.id
        render()
        ui.launch {
            val response = runCatching { CloudApi.api.load(CloudApi.url(item, file)) }.getOrNull()
            busy = null
            render()
            val target = response?.let { Engine.playables(it).firstOrNull() }
            if (response == null || target == null) Toasts.show("Couldn't open ${file.path.substringAfterLast('/')}")
            else Playback.open(CloudApi.api, response, target)
        }
    }

    private fun openItem(item: Debrid.CloudItem) {
        if (!item.ready) { Toasts.show("Still downloading on ${Debrid.kind?.label ?: "the service"}" + (item.progress?.let { " ($it%)" } ?: "")); return }
        if (busy != null) return
        val known = files[item.id]
        if (known?.size == 1) { play(item, known[0]); return }
        if (open == item.id) { open = null; render(); return }
        open = item.id
        if (known != null) { render(); return }
        busy = item.id
        render()
        ui.launch {
            val list = runCatching { Debrid.cloudFiles(item) }.onFailure { Toasts.show(it.message ?: "Couldn't list the files") }.getOrNull()
            busy = null
            if (list != null) files[item.id] = list
            when (list?.size) {
                null -> open = null
                0 -> { open = null; Toasts.show("No video files in ${item.name}") }
                1 -> { open = null; play(item, list[0]); return@launch }
            }
            render()
        }
    }

    private fun render(): Unit = keepFocus(this) {
        val all = items.orEmpty()
        val kinds = all.map { it.type }.distinct()
        val head = hbox(10.0,
            label("On your ${Debrid.kind?.label ?: "debrid"} account", "h3"), spacer(),
            if (loading) spinner() else button("Refresh", Icons.REFRESH, "btn-ghost", "btn-small") { load() })
        val names = listOf("All · ${all.size}") + (if (kinds.size > 1) kinds.map { k -> "${typeLabel(k)} · ${all.count { it.type == k }}" } else emptyList())
        val picks = chipFlow(names, if (kind == null) 0 else kinds.indexOf(kind) + 1) { i -> kind = if (i == 0) null else kinds[i - 1]; render() }
        picks.children += label("Ready only", "chip").apply { if (onlyReady) styleClass += "selected"; onClick { onlyReady = !onlyReady; render() } }
        val shown = all.filter { (kind == null || it.type == kind) && (!onlyReady || it.ready) }
        children.setAll(listOfNotNull(head, picks.takeIf { all.isNotEmpty() },
            error?.let { label(it, "error-text").apply { isWrapText = true } },
            if (items != null && all.isEmpty()) label("Nothing on your account yet. Torrents you play through ${Debrid.kind?.label ?: "the service"} show up here.", "muted") else null,
        ) + shown.map(::row))
    }

    private fun spinner() = ProgressIndicator().apply { setPrefSize(20.0, 20.0); setMaxSize(20.0, 20.0) }

    private fun row(item: Debrid.CloudItem): Node {
        val status = if (item.ready) "Ready" else "Downloading" + (item.progress?.let { " $it%" } ?: "")
        val head = hbox(14.0,
            vbox(3.0, label(item.name, "bold"),
                label(listOfNotNull(typeLabel(item.type), size(item.size), status).joinToString("  ·  "), if (item.ready) "faint" else "accent-text", "small")).apply { minWidth = 0.0; HBox.setHgrow(this, Priority.ALWAYS) },
            when { busy == item.id -> spinner(); item.ready -> icon(Icons.PLAY, 20.0).apply { styleClass += "accent-icon" }; else -> Region() },
        ).apply { styleClass += "source-row"; onClick { openItem(item) } }
        val list = files[item.id]?.takeIf { open == item.id && it.size > 1 } ?: return head
        return VBox(6.0, head, VBox(4.0, *list.sortedBy { it.path.lowercase() }.map { f ->
            hbox(12.0, label(f.path.substringAfterLast('/')).apply { minWidth = 0.0; HBox.setHgrow(this, Priority.ALWAYS); maxWidth = Double.MAX_VALUE },
                label(size(f.size).orEmpty(), "faint", "small"),
                if (busy == item.id + "|" + f.id) spinner() else icon(Icons.PLAY, 16.0).apply { styleClass += "accent-icon" }).apply {
                styleClass.addAll("card-row", "hover-row"); pad(9.0, 12.0); alignment = Pos.CENTER_LEFT
                onClick { play(item, f) }
            }
        }.toTypedArray()).apply { styleClass += "card"; pad(6.0) })
    }

    private fun typeLabel(type: String) = when (type) {
        "torrents", "torrent", "magnet" -> "Torrents"
        "usenet" -> "Usenet"
        "webdl" -> "Web downloads"
        "folder" -> "Folders"
        else -> type
    }

    private fun size(bytes: Long): String? = when {
        bytes <= 0 -> null
        bytes >= 1L shl 30 -> "%.1f GB".format(bytes / (1L shl 30).toDouble())
        else -> "%d MB".format(bytes / (1L shl 20))
    }
}
