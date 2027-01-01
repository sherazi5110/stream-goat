// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package com.lagradost.cloudstream3.linux.ui

import com.lagradost.cloudstream3.linux.Os
import com.lagradost.cloudstream3.linux.AppDirs
import com.lagradost.cloudstream3.linux.CompatChecker
import com.lagradost.cloudstream3.linux.DnsProvider
import com.lagradost.cloudstream3.linux.Engine
import com.lagradost.cloudstream3.linux.LiveTv
import com.lagradost.cloudstream3.linux.AiTranslator
import com.lagradost.cloudstream3.linux.Debrid
import com.lagradost.cloudstream3.linux.Metadata
import com.lagradost.cloudstream3.linux.OpenAiCompat
import com.lagradost.cloudstream3.linux.StremioApi
import com.lagradost.cloudstream3.linux.Logs
import com.lagradost.cloudstream3.linux.Network
import com.lagradost.cloudstream3.linux.PluginManager
import com.lagradost.cloudstream3.linux.Profiles
import com.lagradost.cloudstream3.linux.ProviderTest
import com.lagradost.cloudstream3.linux.RepositoryManager
import com.lagradost.cloudstream3.linux.Settings
import com.lagradost.cloudstream3.linux.SiteOverrides
import com.lagradost.cloudstream3.linux.Updates
import com.lagradost.cloudstream3.linux.StorageInfo
import javafx.geometry.Pos
import javafx.scene.Node
import javafx.scene.control.ComboBox
import javafx.scene.control.Label
import javafx.scene.control.ProgressIndicator
import javafx.scene.control.Slider
import javafx.scene.control.TextArea
import javafx.scene.control.TextField
import javafx.scene.input.Clipboard
import javafx.scene.input.ClipboardContent
import javafx.scene.layout.FlowPane
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.Region
import javafx.scene.layout.StackPane
import javafx.scene.layout.VBox
import javafx.stage.FileChooser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Settings: a searchable category list on the left, the category's cards on the right. */
class SettingsPage : StackPane(), Refreshable {
    private data class Category(val id: String, val title: String, val icon: String, val build: () -> List<Node>)

    // The same menu, in the same order and with the same names, as the Android app's (plus the desktop's keyboard
    // shortcuts). Ids stay the old ones where other code opens a page by id ("storage" is General).
    private val categories = listOf(
        Category("extensions", "Extensions", Icons.EXTENSION) { extensions().take(1) },
        Category("providers", "Providers", Icons.NETWORK) { extensions().drop(1).take(1) },
        Category("storage", "General", Icons.STORAGE) { storage().let { listOf(it[1], siteAddresses(), it[0], it[4]) } },
        Category("updates", "Updates and backup", Icons.DOWNLOAD) { listOf(about()[2]) + storage().let { listOf(it[2], it[3]) } },
        Category("profiles", "Profiles", Icons.PEOPLE, ::profiles),
        Category("appearance", "Appearance", Icons.PALETTE, ::appearance),
        Category("playback", "Player", Icons.PLAY_CIRCLE, ::playback),
        Category("livetv", "Live TV", Icons.TV, ::liveTv),
        Category("youtube", "YouTube", Icons.YOUTUBE, ::youTube),
        Category("music", "Music", Icons.MUSIC_NOTE, ::music),
        Category("wetrakr", "WeTrakr sync", Icons.HISTORY, ::wetrakr),
        Category("metadata", "Metadata & integrations", Icons.SPARK, ::metadata),
        Category("network", "Network", Icons.NETWORK, ::network),
        Category("developer", "App logs", Icons.CODE, ::developer),
        Category("shortcuts", "Keyboard shortcuts", Icons.KEYBOARD, ::shortcuts),
        Category("about", "About", Icons.INFO) { about().take(2) },
    )

    /** Sub-pages opened from a category (not in the list on the left). */
    private val subPages = listOf(Category("tmdb", "TMDB", Icons.SPARK, ::tmdbPage), Category("anilist", "AniList", Icons.SPARK, ::anilistPage),
        Category("ai", "AI", Icons.SPARK, ::aiPage), Category(DebridPage.ID, "Debrid service", Icons.CLOUD_DOWNLOAD) { DebridPage(this, indexing).nodes() })
    private val parentOf = mapOf("tmdb" to "metadata", "anilist" to "metadata", "ai" to "metadata", DebridPage.ID to "metadata")

    /** Every setting's title and description, for search. */
    private val index = mutableListOf<Triple<String, String, String>>()
    private val nav = VBox()
    private val body = VBox(26.0)
    private val scroll = pageScroll(body.pad(6.0, 6.0, 40.0, 6.0))
    private val search = TextField().apply { promptText = "Search settings" }
    private var current = "appearance"

    init {
        nav.styleClass += "settings-nav"
        search.textProperty().addListener { _, _, q -> if (q.isBlank()) open(current) else showSearch(q) }
        // The list scrolls by itself when the window is shorter than it. Without that it pushed the whole page past the
        // bottom of the window, and the settings next to it had nothing left to scroll either.
        val list = pageScroll(nav.pad(0.0, 8.0, 24.0, 0.0)).apply { properties -= PAGE_SCROLL; VBox.setVgrow(this, Priority.ALWAYS) }
        val left = VBox(14.0, label("Settings", "h2"), search, list).apply { minWidth = 298.0; maxWidth = 298.0; minHeight = 0.0 }
        val right = scroll
        HBox.setHgrow(right, Priority.ALWAYS)
        children += HBox(26.0, left, right).pad(22.0, 32.0, 0.0, 22.0).apply { minHeight = 0.0 }
        buildIndex()
        renderNav()
        open(current)
    }

    override fun onShow() {
        if (search.text.isBlank()) open(current)
    }

    private fun renderNav() {
        nav.children.setAll(categories.map { c ->
            label(c.title, "settings-nav-item").apply {
                graphic = icon(if (c.id == "appearance" && !com.lagradost.cloudstream3.linux.Extras.open) Icons.LOCK else c.icon, 18.0)
                if (c.id == current || c.id == parentOf[current]) styleClass += "active"
                onClick { search.clear(); open(c.id) }
            }
        })
    }

    fun open(id: String) {
        // Another section starts at its top; the same one drawn again (a setting changed) stays where it is.
        if (id != current) { Place.forget(this); scroll.vvalue = 0.0 }
        val same = id == current
        val place = if (same && scene != null) Place.of(this) else null
        // Drawn again: the keyboard focus stays on the same control (a nav item, a colour), see keepFocus.
        keepFocus(this) {
            current = id
            renderNav()
            val c = (categories + subPages).first { it.id == id }
            val parent = parentOf[id]?.let { p -> categories.first { it.id == p } }
            val title: Node = if (parent == null) label(c.title, "h2") else hbox(12.0,
                button("Back", Icons.BACK, "btn-ghost", "btn-small") { open(parent.id) },
                vbox(0.0, label(parent.title, "faint", "small"), label(c.title, "h2")))
            body.children.setAll(listOf(title) + safeBuild(c))
        }
        place?.restore(this)
    }

    /** One broken section (an unusual extension, a bad setting) must never keep Settings from opening. */
    private fun safeBuild(c: Category): List<Node> = try {
        c.build()
    } catch (t: Throwable) {
        System.err.println("E/settings: section ${c.id} failed: $t")
        t.printStackTrace()
        listOf(section("Something went wrong",
            row("This section couldn't be shown", "${t::class.java.simpleName}: ${t.message ?: ""} — please report it (Developer & logs has the details).", Region())))
    }

    private fun buildIndex() {
        index.clear()
        indexing = true
        (categories + subPages).forEach { c -> indexCategory = c.id; runCatching { c.build() }.onFailure { System.err.println("E/settings: index ${c.id}: $it") } }
        indexing = false
    }

    private var indexing = false
    private var indexCategory = ""

    private fun showSearch(q: String) {
        val query = q.lowercase()
        val hits = index.filter { (_, t, d) -> t.lowercase().contains(query) || d.lowercase().contains(query) }
        body.children.setAll(listOf<Node>(label("Results for “$q”", "h2")) + if (hits.isEmpty()) listOf(label("No settings match.", "muted")) else listOf(
            VBox(*hits.map { (cat, t, d) ->
                hbox(14.0,
                    vbox(3.0, label(t, "bold"), label(d, "muted", "small").apply { isWrapText = true; maxWidth = 640.0 }),
                    spacer(),
                    label((categories + subPages).first { it.id == cat }.title, "tag"),
                ).apply {
                    styleClass.addAll("card-row", "hover-row")
                    pad(10.0, 12.0)
                    onClick { search.clear(); open(cat) }
                }
            }.toTypedArray()).apply { styleClass += "card"; pad(6.0) },
        ))
    }

    // ---------- building blocks ----------

    internal fun section(title: String, vararg rows: Node) = vbox(6.0,
        label(title, "settings-heading"),
        VBox(*rows).apply { styleClass += "settings-rows" },
    )

    internal fun row(title: String, description: String?, control: Node): Node {
        if (indexing) index += Triple(indexCategory, title, description ?: "")
        return hbox(18.0,
            vbox(3.0, label(title, "bold"), label(description, "muted", "small").apply {
                isWrapText = true; maxWidth = 560.0; isVisible = description != null; isManaged = isVisible
            }).apply { HBox.setHgrow(this, Priority.ALWAYS); minWidth = 0.0 },
            // Long descriptions (paths) wrap; the controls keep their full size.
            control.also { (it as? javafx.scene.layout.Region)?.minWidth = javafx.scene.layout.Region.USE_PREF_SIZE },
        ).apply { styleClass += "card-row" }
    }

    internal fun <T> combo(options: List<T>, selected: T, text: (T) -> String, onChange: (T) -> Unit) = ComboBox<String>().apply {
        items.setAll(options.map(text))
        selectionModel.select(options.indexOf(selected).coerceAtLeast(0))
        prefWidth = 240.0
        setOnAction { options.getOrNull(selectionModel.selectedIndex)?.let(onChange) }
    }

    private val languageCodes = listOf("en", "hi", "ur", "ar", "es", "fr", "de", "it", "pt", "tr", "ru", "ja", "ko", "zh", "ta", "te", "ml", "kn", "bn", "pa", "mr", "gu",
        "hr", "sr", "bs", "mk", "sl", "sq", "pl", "cs", "sk", "hu", "ro", "bg", "el", "nl", "sv", "no", "da", "fi", "uk", "fa", "he", "id", "ms", "vi", "th")

    /** Your first and second language of a "hi,en" setting, each in its own list; further ones typed earlier are kept. */
    private fun languageRows(what: String, about: String, none: String, get: () -> String, set: (String) -> Unit): Array<Node> {
        fun name(c: String) = com.lagradost.cloudstream3.linux.Preferred.languages(c).firstOrNull() ?: c
        val now = get().split(',').map { it.trim() }.filter { it.isNotBlank() }.distinctBy(::name)
        val picked = arrayOf(now.getOrNull(0), now.getOrNull(1))
        fun save() = set((listOfNotNull(picked[0], picked[1]) + now.drop(2)).distinctBy(::name).joinToString(","))
        fun list(i: Int): ComboBox<String> {
            val own = picked[i]?.let { p -> languageCodes.firstOrNull { name(it) == name(p) } ?: p }
            return combo((listOf<String?>(null) + languageCodes + own).distinct(), own, { it?.let(::name) ?: if (i == 0) none else "None" }) { picked[i] = it; save() }
        }
        return arrayOf(row("$what: first choice", about, list(0)), row("$what: second choice", "When there's nothing in the first one.", list(1)))
    }

    private fun openFolder(file: File) {
        file.mkdirs()
        com.lagradost.cloudstream3.linux.Os.open(file.absolutePath)
    }

    // ---------- categories ----------

    private fun profiles(): List<Node> {
        val list = VBox(4.0).apply {
            children.setAll(Profiles.all().map { p ->
                hbox(14.0, Avatars.node(p.avatar, 40.0, round = true), vbox(2.0, label(p.name, "bold"),
                    label(listOfNotNull(if (p.kids) "Kids profile · ${p.filter.extensions.size} extensions allowed" else "Profile",
                        if (p.pin != null) "PIN" else null, if (p.id == Profiles.current.id) "you are here" else null).joinToString(" · "), "faint", "small")),
                ).apply { styleClass += "card-row" }
            })
        }
        return listOf(
            section("Profiles", list, row("Manage profiles", "Add, edit or delete profiles; set avatars, PINs and kids profiles.",
                button("Manage profiles", Icons.PEOPLE, "btn-ghost") { Nav.window.showOverlay(ProfilePicker(startup = false, manage = true)) })),
            section("Adult content",
                row("Show adult (NSFW) content", "Extensions marked NSFW, and adult Live TV groups. Off by default, like the Android app. " +
                    "Only for this profile; kids profiles never see it.", Switch(Settings.showNsfw) { on -> setNsfw(on) })),
            section("Kids",
                row("Parent PIN", if (Profiles.hasParentPin) "Needed to leave a kids profile. Change it here (you'll need the current one)."
                    else "Not set yet. It's created when you make a kids profile, or set one now.",
                    button(if (Profiles.hasParentPin) "Change PIN" else "Set PIN", Icons.LOCK, "btn-ghost", "btn-small") { changeParentPin() })),
            section("Startup",
                row("Ask who's watching", "With more than one profile, show the profile picker when the app starts. It always shows when the last profile has a PIN.",
                    Switch(Profiles.askOnStart) { Profiles.askOnStart = it }),
                row("Startup animation", "The short Stream Goat intro when the app opens (a click or key skips it).",
                    Switch(Settings.startupAnimation) { Settings.startupAnimation = it })),
            section("What belongs to a profile", label(
                "Each profile has its own history, continue watching, list, home layout, theme and player preferences (subtitles, audio, volume). " +
                    "Extensions, Stremio add-ons, network and storage settings are shared by everyone.", "muted").apply { isWrapText = true; pad(10.0, 0.0) }),
        )
    }

    /** Turning adult content on needs a confirmation (and the parent PIN, if one is set); off is immediate. */
    private fun setNsfw(on: Boolean) {
        val done = { value: Boolean ->
            Settings.showNsfw = value
            PluginManager.bumpVersion()
            open("profiles")
        }
        if (!on) return done(false)
        open("profiles") // shows it off until confirmed
        Nav.window.showOverlay(ConfirmSheet("Show adult content?",
            "Adult (18+) extensions will show on Home, in Search and in Extensions for this profile. Only turn this on if you're an adult.",
            "I'm 18+, show it") {
            if (Profiles.hasParentPin) javafx.application.Platform.runLater {
                Nav.window.showOverlay(PinPrompt("Enter the parent PIN") { p -> Profiles.checkParentPin(p).also { if (it) javafx.application.Platform.runLater { done(true) } } })
            } else done(true)
        })
    }

    /** Current PIN (if any) → new PIN → repeat, each in the PIN pad. */
    private fun changeParentPin() {
        fun askNew() = Nav.window.showOverlay(PinPrompt("New parent PIN") { first ->
            javafx.application.Platform.runLater {
                Nav.window.showOverlay(PinPrompt("Repeat the new PIN") { again ->
                    (again == first).also { ok -> if (ok) { Profiles.setParentPin(first); Toasts.show("Parent PIN saved"); open("profiles") } }
                })
            }
            true
        })
        if (Profiles.hasParentPin) Nav.window.showOverlay(PinPrompt("Current parent PIN") { p ->
            Profiles.checkParentPin(p).also { if (it) javafx.application.Platform.runLater { askNew() } }
        }) else askNew()
    }

    /** Rainbow or accent-coloured logo, each shown as it would look. */
    private fun logoChoice(): Node = hbox(12.0, *listOf(true to "Rainbow", false to "Theme colour").map { (rainbow, name) ->
        val was = Theme.logoRainbow
        // Draw the preview in that style without changing the setting.
        val preview = javafx.scene.image.ImageView(run {
            if (was != rainbow) Theme.setLogoRainbowQuietly(rainbow)
            try { Brand.tile(112) } finally { if (was != rainbow) Theme.setLogoRainbowQuietly(was) }
        }).apply { fitWidth = 56.0; fitHeight = 56.0; isSmooth = true }
        vbox(6.0, preview, label(name, "bold")).apply {
            alignment = Pos.CENTER
            styleClass += "mode-card"
            if (was == rainbow) styleClass += "selected"
            onClick { Theme.logoRainbow = rainbow; open("appearance") }
        }
    }.toTypedArray())

    /** The fonts, each one shown in itself. */
    private fun fontChoice() = FlowPane(10.0, 10.0).apply {
        AppFont.Choice.entries.forEach { c ->
            val empty = c == AppFont.Choice.OWN && AppFont.ownName == null
            val family = AppFont.family(c) ?: "Inter"
            children += vbox(6.0, label(if (empty) "+" else "Aa \u0627\u0628\u062c 12").apply { style = "-fx-font-family: \"$family\"; -fx-font-size: 20px;" },
                label(if (c == AppFont.Choice.OWN) AppFont.ownName ?: c.label else c.label, "bold").apply { style = "-fx-font-family: \"Inter\";" }).apply {
                id = "font-${c.name.lowercase()}"
                styleClass += "preset-card"; minWidth = 150.0; maxWidth = 150.0
                if (AppFont.choice == c) styleClass += "selected"
                style = "-fx-background-color: -cs-surface-2;"
                onClick {
                    if (empty) chooseFont() else { AppFont.choose(c); open("appearance") }
                }
            }
        }
    }

    private fun chooseFont() {
        val file = FileChooser().apply { title = "Choose a font"; extensionFilters += FileChooser.ExtensionFilter("Fonts", "*.ttf", "*.otf", "*.TTF", "*.OTF") }.showOpenDialog(scene.window) ?: return
        runCatching { AppFont.add(file) }.onSuccess { open("appearance") }.onFailure { Toasts.show(it.message ?: "Couldn't read that font") }
    }

    private fun appearance(): List<Node> {
        if (!com.lagradost.cloudstream3.linux.Extras.open) return listOf(ExtrasPrompt.card("Appearance", "Themes, fonts and wallpaper open with the free key pinned in our Telegram group. What you already chose stays.") { renderNav(); open("appearance") })
        val presets = FlowPane(10.0, 10.0).apply {
            ThemePreset.entries.forEach { p ->
                val bg = when (p.mode) {
                    ThemeMode.GLASS -> "linear-gradient(to bottom right, ${Theme.mix("#0b0b0b", p.accent, 0.75, 1.0)}, ${Theme.ink(p.accent, 0.14)} 75%)"
                    ThemeMode.LIGHT -> "#f4f4f7"
                    ThemeMode.AMOLED -> "#000000"
                    ThemeMode.MIDNIGHT -> "#0a0f1c"
                    ThemeMode.DARK -> "#0b0b10"
                    ThemeMode.CINEMA -> "#0b1216"
                }
                val dot = Region().apply { style = "-fx-background-color: ${p.accent}; -fx-background-radius: 999;"; setMinSize(14.0, 14.0); setMaxSize(14.0, 14.0) }
                val text = label(p.label, "bold").apply { style = "-fx-text-fill: ${if (p.mode == ThemeMode.LIGHT) "#15151b" else "white"};" }
                children += hbox(8.0, dot, text).apply {
                    styleClass += "preset-card"
                    if (Theme.preset == p) styleClass += "selected"
                    style = "-fx-background-color: $bg;"
                    onClick { Theme.apply(p); open("appearance") }
                }
            }
        }
        val modes = FlowPane(12.0, 12.0).apply {
            ThemeMode.entries.forEach { m ->
                val preview = when (m) {
                    ThemeMode.CINEMA -> "#0b1216" to "#1f2e39"
                    ThemeMode.DARK -> "#0b0b10" to "#1d1d26"
                    ThemeMode.AMOLED -> "#000000" to "#131316"
                    ThemeMode.MIDNIGHT -> "#0a0f1c" to "#18223a"
                    ThemeMode.LIGHT -> "#f4f4f7" to "#ffffff"
                    ThemeMode.GLASS -> "linear-gradient(to bottom right, ${Theme.mix("#0b0b0b", Theme.accent, 0.75, 1.0)}, ${Theme.ink(Theme.accent, 0.14)} 85%)" to "rgba(255,255,255,0.28)"
                }
                val swatch = StackPane(Region().apply {
                    style = "-fx-background-color: ${preview.second}; -fx-background-radius: 6;"
                    setMaxSize(70.0, 26.0)
                }, Region().apply {
                    style = "-fx-background-color: ${Theme.accent}; -fx-background-radius: 999;"
                    setMaxSize(26.0, 6.0); StackPane.setAlignment(this, Pos.BOTTOM_LEFT); translateX = 10.0; translateY = -10.0
                }).apply {
                    style = "-fx-background-color: ${preview.first}; -fx-background-radius: 8;"
                    setMinSize(120.0, 64.0); setMaxSize(120.0, 64.0)
                }
                children += vbox(8.0, swatch, label(m.label, "bold")).apply {
                    styleClass += "mode-card"
                    if (Theme.mode == m) styleClass += "selected"
                    onClick { Theme.mode = m; open("appearance") }
                }
            }
        }
        val accents = hbox(10.0).apply {
            Accent.entries.forEach { a ->
                children += Region().apply {
                    styleClass += "swatch"
                    style = "-fx-background-color: ${a.hex};"
                    if (Theme.accent.equals(a.hex, true)) styleClass += "selected"
                    tooltip(a.label)
                    onClick { Theme.accent = a.hex; open("appearance") }
                }
            }
            val custom = TextField(Theme.accent).apply { prefWidth = 110.0; promptText = "#rrggbb" }
            custom.setOnAction {
                val v = custom.text.trim().let { if (it.startsWith("#")) it else "#$it" }
                if (v.matches(Regex("#[0-9a-fA-F]{6}"))) { Theme.accent = v; open("appearance") } else Toasts.show("Use a colour like #22c55e")
            }
            children.addAll(Region().apply { minWidth = 8.0 }, custom)
        }
        val wallpaper = Theme.wallpaper
        val dim = Slider(0.2, 0.95, Theme.wallpaperDim).apply {
            prefWidth = 240.0; minWidth = 240.0; maxWidth = 240.0
            valueChangingProperty().addListener { _, _, changing -> if (!changing) Theme.wallpaperDim = value }
            setOnMouseReleased { Theme.wallpaperDim = value }
        }
        return listOf(
            section("Theme",
                row("Presets", "One click for a matching mode and accent colour.", Region()),
                presets.pad(0.0, 0.0, 12.0, 0.0),
                row("Mode", "Dark, true-black AMOLED (saves power on OLED screens), midnight blue, light, or liquid glass (translucent panels over a soft colour backdrop or your wallpaper).", Region()),
                modes.pad(0.0, 0.0, 12.0, 0.0),
                row("Accent colour", "Buttons, highlights and the player's progress bar. Enter a hex colour for your own.", accents),
                row("Logo", "The circle behind the goat (and its inner ears): the artwork's rainbow, or your accent colour. " +
                    "The start animation and the offline goat follow it too.", logoChoice()),
                row("Font", "Every font is sized to fit the app, so buttons and lists stay as they are. Your own: a .ttf or .otf file. Letters a font doesn't have come from the computer.",
                    if (AppFont.ownName == null) Region() else hbox(8.0, button("Choose another file", null, "btn-ghost", "btn-small") { chooseFont() }, button("Remove", Icons.DELETE, "btn-danger", "btn-small") { AppFont.removeOwn(); open("appearance") })),
                fontChoice().pad(0.0, 0.0, 12.0, 0.0),
            ),
            section("Home & details",
                row("Featured slider", "Rotate the big banner on Home through the first catalog's top titles.",
                    Switch(Settings.heroSlider) { Settings.heroSlider = it }),
                row("Anti-spoiler mode", "Blur thumbnails and hide descriptions of episodes you haven't watched yet.",
                    Switch(Settings.antiSpoiler) { Settings.antiSpoiler = it }),
            ),
            section("Background",
                row("Wallpaper", wallpaper?.let { File(it).name } ?: "Show your own image behind the app.",
                    hbox(8.0,
                        button(if (wallpaper == null) "Choose image" else "Change", Icons.IMAGE, "btn-ghost", "btn-small") {
                            FileChooser().apply {
                                title = "Choose wallpaper"
                                extensionFilters += FileChooser.ExtensionFilter("Images", "*.jpg", "*.jpeg", "*.png", "*.bmp", "*.gif")
                            }.showOpenDialog(scene.window)?.let { file ->
                                // Copy it so the wallpaper survives the original being moved.
                                val target = File(AppDirs.data, "wallpaper.${file.extension}")
                                file.copyTo(target, overwrite = true)
                                Theme.wallpaper = target.absolutePath
                                open("appearance")
                            }
                        },
                        if (wallpaper != null) button("Remove", Icons.DELETE, "btn-danger", "btn-small") { Theme.wallpaper = null; open("appearance") } else Region(),
                    )),
                row("Dim", "Darkens (or lightens) the wallpaper so text stays readable.", dim),
                row("Blur", "Soft-focus the wallpaper.", Switch(Theme.wallpaperBlur) { Theme.wallpaperBlur = it }),
            ),
        )
    }

    private fun tabSwitch(tab: Tab, on: Boolean, set: (Boolean) -> Unit) = Switch(on) { set(it); Nav.window.tabsChanged(tab, it) }

    private fun youTube(): List<Node> {
        val speeds = listOf(0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
        return listOf(
            section("YouTube",
                row("YouTube tab", "Off hides the tab.", tabSwitch(Tab.YOUTUBE, Settings.showYouTube) { Settings.showYouTube = it }),
                row("Account", if (com.lagradost.cloudstream3.linux.yt.Yt.signedIn) "Signed in${com.lagradost.cloudstream3.linux.yt.Yt.accountName?.let { " as $it" }.orEmpty()}: your home, subscriptions, history and playlists are your own." else "Sign in with a code on your phone for your own home page, subscriptions, history and playlists.",
                    if (com.lagradost.cloudstream3.linux.yt.Yt.signedIn) button("Sign out", null, "btn-ghost", "btn-small") { ui.launch { com.lagradost.cloudstream3.linux.yt.Yt.signOut(); open("youtube") } }
                    else button("Sign in", Icons.ACCOUNT, "btn-accent", "btn-small") { YtSignInSheet.open() })),
            section("Playing",
                row("Quality", "The highest quality videos start at. Auto picks what your connection handles. You can still change it in the player.",
                    combo(listOf(0, 2160, 1440, 1080, 720, 480, 360, 240), Settings.ytQuality, { if (it == 0) "Auto" else "${it}p" }) { Settings.ytQuality = it }),
                row("Captions", "Turn captions on when a video has them.", Switch(Settings.ytCaptions) { Settings.ytCaptions = it }),
                row("Autoplay", "Play the next video when one ends.", Switch(Settings.ytAutoplay) { Settings.ytAutoplay = it }),
                row("Speed", "How fast videos play.", combo(speeds, Settings.ytSpeed, { if (it == 1f) "Normal" else "${it.toString().removeSuffix(".0")}×" }) { Settings.ytSpeed = it })),
        )
    }

    private fun music(): List<Node> {
        val m = com.lagradost.cloudstream3.linux.Music
        val presets = com.lagradost.cloudstream3.linux.EqPresets.names
        val left = m.sleepAt.takeIf { it > 0 }?.let { ((it - System.currentTimeMillis()) / 60_000 + 1).coerceAtLeast(1) }
        val timers = listOf(0, 15, 30, 45, 60, 90)
        return listOf(
            section("Music", row("Music tab", "Off hides the tab.", tabSwitch(Tab.MUSIC, Settings.showMusic) { Settings.showMusic = it; if (!it) m.stop() })),
            section("Playback",
                row("Audio quality", "High is the best there is; Normal is up to 160 kbps, with less data.", combo(listOf(true, false), Settings.musicHighQuality, { if (it) "High" else "Normal" }) { Settings.musicHighQuality = it }),
                row("Autoplay", "Starts a radio mix when the queue ends.", Switch(Settings.musicAutoplay) { Settings.musicAutoplay = it }),
                row("Keep music playing", "Music keeps playing while you use the rest of the app. It pauses when a video starts.", Switch(Settings.musicBackground) { Settings.musicBackground = it }),
                row("Track transition", "A fade softens the join between songs.", combo(listOf(0, 2, 4, 6, 8), Settings.musicFade, { if (it == 0) "Off" else "Fade $it s" }) { Settings.musicFade = it; m.applySound() })),
            LyricsPreview(Settings.lyricsMotion).let { sample -> section("Lyrics",
                row("Lyrics animation", "How the words come to life as they're sung. Urdu, Arabic and Persian go from right to left.",
                    combo(com.lagradost.cloudstream3.linux.LyricsMotion.entries, Settings.lyricsMotion, { it.title }) { Settings.lyricsMotion = it; sample.play(it) }), sample) },
            section("Sound",
                row("Playback speed", "Lyrics and progress follow the speed.", combo(listOf(0.75f, 0.9f, 1f, 1.1f, 1.25f, 1.5f), Settings.musicSpeed, { it.toString().removeSuffix(".0") + "×" }) { Settings.musicSpeed = it; m.applySound() }),
                row("Equalizer", "Applied to the music player.", combo(listOf(-1) + presets.indices, Settings.musicEq, { if (it < 0) "Off" else presets[it] }) { Settings.musicEq = it; m.applySound() }),
                row("Volume boost", "Plays music louder than the volume slider alone.", combo(listOf(100, 125, 150, 175, 200), Settings.musicBoost, { "$it %" }) { Settings.musicBoost = it; m.applySound() })),
            section("Timer",
                row("Sleep timer", if (left != null) "Pauses in about $left min." else "Pauses the music after the chosen time.",
                    combo(timers, timers.minBy { kotlin.math.abs(it - (left ?: 0)) }, { if (it == 0) "Off" else "$it min" }) { m.sleepAt = if (it == 0) 0 else System.currentTimeMillis() + it * 60_000L })),
            section("Charts", VBox(12.0, *musicChoices {}.toTypedArray()).pad(14.0, 16.0),
                row("First-time setup", "Asks for your country and languages again when Music opens.", button("Run the setup again", null, "btn-ghost", "btn-small") { Settings.musicSetupDone = false; Nav.window.show(Tab.MUSIC) })),
        )
    }

    private fun playback(): List<Node> {
        // Never start VLC on the window's thread (it can take many seconds on Windows): show "Starting…" and fill
        // the row in when it's ready.
        val engineLabel = label("Starting…", "muted")
        val vlcEngine = !Vlc.isLoaded || Vlc.factory != null
        if (!Vlc.isLoaded) Vlc.warmUp { javafx.application.Platform.runLater {
            val ok = Vlc.factory != null
            engineLabel.text = if (ok) "Ready" else "Not installed"
            engineLabel.styleClass.setAll("label", if (ok) "good-text" else "error-text")
        } } else {
            engineLabel.text = if (Vlc.factory != null) "Ready" else "Not installed"
            engineLabel.styleClass.setAll("label", if (Vlc.factory != null) "good-text" else "error-text")
        }
        val qualities = listOf(0, 2160, 1440, 1080, 720, 480)
        return listOf(
            section("Player",
                row("Player engine", if (!vlcEngine) "VLC's libraries aren't available, so videos can't play. " + com.lagradost.cloudstream3.linux.Os.vlcHint else
                    "Videos play inside this window using VLC${if (Vlc.isLoaded) " " + Vlc.version.orEmpty() else ""}: every format VLC plays, hardware decoding, source switching, online subtitles, audio languages, speed and zoom.",
                    engineLabel),
                row("Which player plays a video", "mpv (FFmpeg inside) reads streams itself, like ExoPlayer on Android: separate audio " +
                    "languages (NetMirror), subtitle tracks, the real length and exact seeking. VLC is the backup: if one can't play a source, " +
                    "the other is tried. You can also switch while watching (Sources menu)." +
                    (if (Mpv.available) "" else " mpv isn't installed here, so VLC plays everything."),
                    combo(listOf("AUTO", "VLC"), Settings.playerEngine.let { if (it == "VLC") it else "AUTO" }, { when (it) { "VLC" -> "VLC"; else -> "mpv (recommended)" } }) {
                        Settings.playerEngine = it
                    }),
                row("Battery saver", "For low-end PCs and laptops on battery: skips the H.264 deblocking filter (much less CPU), buffers longer and does no extra processing. Hardware decoding stays on.",
                    Switch(Settings.batterySaver) { Settings.batterySaver = it; Vlc.optionsChanged(Playback.active != null) }),
                row("Find sources before you press Play", "When a title's page opens, its sources are looked up in the background, so Play starts sooner. Found sources are kept for 20 minutes.",
                    Switch(Settings.prepareSources) { Settings.prepareSources = it }),
                *(if (com.lagradost.cloudstream3.linux.Os.isMac) emptyArray<javafx.scene.Node>() else arrayOf<javafx.scene.Node>(
                row("Anime enhance", "Crisper line art for animation in low quality: small video is upscaled to your screen with Lanczos instead of a soft stretch. Auto: anime and cartoons up to 1440p. In the player: the Picture menu (Z) shows whether it's sharpening the video; E turns it on or off.",
                    combo(com.lagradost.cloudstream3.linux.Picture.modes.map { it.first }, Settings.animeEnhance, { com.lagradost.cloudstream3.linux.Picture.modeName(it) }) { Settings.animeEnhance = it; Vlc.optionsChanged(Playback.active != null) }))),
                row("HDR colour fix", "HDR10, Dolby Vision and HLG video is shown in normal (SDR) colour here, which on its own looks grey and washed out; this corrects contrast and colour. Auto: sources marked HDR or Dolby Vision.",
                    combo(com.lagradost.cloudstream3.linux.Picture.modes.map { it.first }, Settings.hdrFix, { com.lagradost.cloudstream3.linux.Picture.modeName(it) }) { Settings.hdrFix = it }),
            ),
            section("Language, quality and subtitles",
                *languageRows("Language", "Sources in it are at the top, and its audio track is picked when a source has several.", "Any", { Settings.audioLanguage }) { Settings.audioLanguage = it },
                row("Quality on top", "This quality comes first in the sources, then lower ones, then higher ones. On a low-end PC, 1080p or 720p saves the most power.",
                    combo(qualities, Settings.preferredQuality, { if (it == 0) "Best available" else if (it == 2160) "4K" else "${it}p" }) { Settings.preferredQuality = it }),
                row("Subtitles when a video starts", null,
                    combo(listOf("OFF", "LANGUAGE", "VIDEO"), Settings.subtitleStart, { when (it) { "OFF" -> "Off"; "LANGUAGE" -> "In my language"; else -> "As the video has them" } }) { Settings.subtitleStart = it }),
                *languageRows("Subtitles", "Used with “In my language”.", "None", { Settings.subtitleLanguage }) { Settings.subtitleLanguage = it },
            ),
            section("Sources",
                row("When you press Play", "“Start in my language” starts a source whose name says your language (above), and lists the sources when there's none.",
                    combo(listOf("BEST", "LANGUAGE", "CHOOSE"), Settings.playStart, { when (it) { "BEST" -> "Start the best source"; "LANGUAGE" -> "Start in my language"; else -> "Let me choose" } }) { Settings.playStart = it }),
                row("Source search limit", "How long an extension may keep looking. Sources found earlier are usable right away.",
                    combo(listOf(20, 40, 60, 120), Settings.sourcesTimeoutSeconds, { "$it seconds" }) { Settings.sourcesTimeoutSeconds = it }),
            ),
            section("Episodes & subtitles",
                row("Auto-play next episode", "Near the end (or at the credits, for anime) a 10-second countdown starts the next episode; Cancel stops it.",
                    Switch(Settings.autoPlayNext) { Settings.autoPlayNext = it }),
                row("Skip intro buttons (anime)", "Shows “Skip intro”, “Skip recap” and “Skip credits” while they play. Times come from AniSkip, a free community database.",
                    Switch(Settings.skipButtons) { Settings.skipButtons = it }),
                row("Skip intros automatically (anime)", "Jumps over intros and recaps without asking.",
                    Switch(Settings.autoSkip) { Settings.autoSkip = it }),
            ),
            subtitleStyle(),
        )
    }

    /** Subtitle look, with a live preview. VLC applies it from the next video on. */
    private fun subtitleStyle(): Node {
        val sample = Label("The quick brown fox jumps over the lazy dog")
        fun refresh() {
            val px = when (Settings.subtitleSize) { "SMALL" -> 17; "LARGE" -> 27; "HUGE" -> 34; else -> 21 }
            val outline = Settings.subtitleOutline
            sample.style = "-fx-font-size: ${px}px; -fx-font-weight: bold; -fx-text-fill: ${Settings.subtitleColor};" +
                (if (outline > 0) " -fx-effect: dropshadow(gaussian, black, ${outline * 1.6}, 0.9, 0, 0);" else "") +
                (if (Settings.subtitleBackground) " -fx-background-color: rgba(0,0,0,0.67); -fx-padding: 2 8 2 8;" else "")
        }
        fun changed() { refresh(); Vlc.optionsChanged(Playback.active != null) }
        refresh()
        val preview = StackPane(sample).apply { styleClass += "subtitle-preview"; alignment = Pos.BOTTOM_CENTER }
        val colors = hbox(8.0).apply {
            listOf("#ffffff", "#fff176", "#80deea", "#a5d6a7", "#ffab91").forEach { c ->
                children += Region().apply {
                    styleClass += "swatch"; style = "-fx-background-color: $c;"
                    if (Settings.subtitleColor.equals(c, true)) styleClass += "selected"
                    onClick { Settings.subtitleColor = c; changed(); open("playback") }
                }
            }
        }
        return section("Subtitle style",
            preview.pad(4.0, 0.0, 8.0, 0.0),
            row("Size", null, combo(listOf("SMALL", "NORMAL", "LARGE", "HUGE"), Settings.subtitleSize, { it.lowercase().replaceFirstChar(Char::uppercase) }) { Settings.subtitleSize = it; changed() }),
            row("Colour", null, colors),
            row("Outline", "A dark edge keeps text readable on bright scenes.",
                combo(listOf(0, 2, 4, 6), Settings.subtitleOutline, { when (it) { 0 -> "None"; 2 -> "Thin"; 4 -> "Normal"; else -> "Thick" } }) { Settings.subtitleOutline = it; changed() }),
            row("Background box", "A dark box behind the text.", Switch(Settings.subtitleBackground) { Settings.subtitleBackground = it; changed() }),
        )
    }

    private fun network(): List<Node> {
        val result = label("", "muted", "small").apply { isWrapText = true }
        return listOf(
            section("DNS",
                row("DNS over HTTPS", "Gets past ISP blocking of streaming sites, like the Android app's DNS setting. Applies immediately.",
                    combo(DnsProvider.entries, Settings.dns, { it.label }) {
                        Settings.dns = it
                        Network.init()
                        Toasts.show("DNS: ${it.label}")
                    }),
                row("Automatic fallback", "If the DNS-over-HTTPS resolver fails, use system DNS for a minute instead of failing requests.",
                    Switch(Settings.dnsFallback) { Settings.dnsFallback = it; Network.init() }),
                row("Get past network blocks", "When a network (school, office, internet provider) blocks an extension's site by its name, " +
                    "that site alone is looked up with a secure DNS, for 30 minutes at a time. Not a VPN: it can't get past every kind of block.",
                    Switch(Settings.autoUnblock) { Settings.autoUnblock = it; if (!it) com.lagradost.cloudstream3.linux.Unblock.reset() }),
            ),
            section("Connections",
                row("Load repositories through jsDelivr", "Use the jsDelivr CDN when raw.githubusercontent.com is slow or blocked.",
                    Switch(RepositoryManager.useJsDelivr) { RepositoryManager.useJsDelivr = it }),
                row("Cookies", "Sites' login and session cookies (${Network.cookies.size} stored).",
                    button("Clear", Icons.DELETE, "btn-ghost", "btn-small") { Network.cookies.clear(); Toasts.show("Cookies cleared") }),
                row("Connection test", "Checks DNS and HTTPS to a few well-known hosts with the current settings.",
                    button("Run test", Icons.REFRESH, "btn-ghost", "btn-small") {
                        result.text = "Testing…"
                        ui.launch {
                            result.text = withContext(Dispatchers.IO) {
                                listOf("https://raw.githubusercontent.com", "https://www.google.com", "https://cloudflare.com").joinToString("\n") { url ->
                                    val start = System.currentTimeMillis()
                                    val r = runCatching {
                                        Network.client.newCall(okhttp3.Request.Builder().url(url).head().build()).execute().use { it.code }
                                    }
                                    "${url.removePrefix("https://")}: " + r.fold({ "HTTP $it in ${System.currentTimeMillis() - start} ms" }, { "failed (${it.message})" })
                                }
                            }
                        }
                    }),
                result,
            ),
        )
    }

    private fun extensions(): List<Node> = listOf(
        section("Extension updates",
            row("Manage extensions", "Repositories, installing, updating and removing extensions.",
                button("Open", Icons.EXTENSION, "btn-accent", "btn-small") { Nav.window.show(Tab.EXTENSIONS) }),
            row("Update extensions automatically", "When the app starts.",
                Switch(Settings.autoUpdateExtensions) { Settings.autoUpdateExtensions = it }),
            row("Install new extensions automatically", "Every extension of your repositories that isn't installed yet (in your languages), when the app starts.",
                Switch(Settings.autoInstallExtensions) { Settings.autoInstallExtensions = it }),
            row("Translated extensions", "Android extensions are converted for ${com.lagradost.cloudstream3.linux.Os.name} once and cached. Clearing forces a fresh conversion on next start.",
                button("Clear", Icons.DELETE, "btn-ghost", "btn-small") {
                    StorageInfo.clear(File(com.lagradost.cloudstream3.linux.Platform.context.getCacheDir(), "translated"))
                    Toasts.show("Cleared — restart to re-translate")
                }),
        ),
        section("Extension languages",
            row("Extension languages", "Only extensions in these languages show on Home and in Search. None picked = all.", multiChips(
                (Engine.allProviders().filter { it !is StremioApi }.mapNotNull { runCatching { (it.lang as String?)?.trim()?.lowercase() }.getOrNull()?.takeIf { l -> l.isNotEmpty() } } + listOf("en", "hi")).distinct().sortedBy { langName(it) },
                ::langName, { Settings.extensionLanguages }) { Settings.extensionLanguages = it }),
            row("Preferred media", "Only extensions that offer these types show. None picked = everything.", multiChips(
                listOf("Movie", "TvSeries", "Anime", "AsianDrama", "Cartoon", "Documentary", "Live"),
                { mediaLabels[it] ?: it },
                { Settings.mediaTypes }) { Settings.mediaTypes = it }),
        ),
    )

    /** Toggle chips over [options] for a set setting; picking none means "all". */
    private fun multiChips(options: List<String>, label: (String) -> String, get: () -> Set<String>, set: (Set<String>) -> Unit): Node {
        val box = javafx.scene.layout.FlowPane(6.0, 6.0).apply { maxWidth = 460.0 }
        fun render() {
            keepFocus(box) {
                val now = get()
                box.children.setAll(options.map { o ->
                    label(label(o), "chip").apply {
                        minWidth = Region.USE_PREF_SIZE
                        if (o in now) styleClass += "selected"
                        onClick { set(if (o in get()) get() - o else get() + o); render() }
                    }
                })
            }
        }
        render()
        return box
    }

    private fun langName(code: String) = runCatching { java.util.Locale(code).getDisplayLanguage(java.util.Locale.ENGLISH) }.getOrNull()
        ?.takeIf { it.isNotBlank() && it != code } ?: code.uppercase()

    /** Point an extension at a new domain when its site moves (until the extension is updated). */
    private fun siteAddresses(): Node {
        val apis = Engine.allProviders().filter { it.mainUrl.startsWith("http") && it !is StremioApi }
        val rows = apis.map { api ->
            val original = SiteOverrides.original(api)
            val field = TextField(SiteOverrides.get(api) ?: "").apply { promptText = original; prefWidth = 300.0 }
            val save = {
                SiteOverrides.set(api, field.text.takeIf { it.isNotBlank() })
                Toasts.show(if (field.text.isBlank()) "${api.name} uses its own address again" else "${api.name} now uses ${api.mainUrl}")
            }
            field.setOnAction { save() }
            row(api.name, "Default: $original", hbox(8.0, field,
                button("Save", null, "btn-ghost", "btn-small") { save() },
                button(null, Icons.REFRESH, "btn-ghost", "btn-small") { field.clear(); save() }.tooltip("Use the default address"),
            ))
        }
        return section("Site addresses (clone site)",
            row("When a site moves", "Streaming sites often change domain before their extension is updated. Enter the new address (e.g. https://newsite.example) to keep using the extension.", Region()),
            *rows.ifEmpty { listOf(label("No extensions installed.", "muted")) }.toTypedArray(),
        )
    }

    /**
     * Deletes the extension (or Stremio add-on) that provides [api]. An extension can provide several
     * providers; they all go, so the confirmation names them. [done] runs after it's removed.
     */
    private fun deleteProvider(api: com.lagradost.cloudstream3.MainAPI, done: (List<com.lagradost.cloudstream3.MainAPI>) -> Unit) {
        if (api is com.lagradost.cloudstream3.linux.StremioApi) {
            val addon = com.lagradost.cloudstream3.linux.StremioAddons.all().firstOrNull { it.base == api.mainUrl } ?: return
            Nav.window.showOverlay(ConfirmSheet("Remove ${addon.manifest.name}?", "This Stremio add-on is removed from Home, Search and Live TV.", "Remove") {
                com.lagradost.cloudstream3.linux.StremioAddons.remove(addon.url)
                Toasts.show("${addon.manifest.name} removed")
                done(listOf(api))
            })
            return
        }
        val plugin = PluginManager.loaded.values.firstOrNull { p -> p.providers.any { it === api } }
            ?: return Toasts.show("Couldn't find the extension file for ${api.name}")
        val providers = plugin.providers
        val name = plugin.data.name ?: plugin.data.internalName
        val also = providers.filter { it !== api }.map { it.name }.distinct()
        val message = if (also.isEmpty()) "The extension is uninstalled. You can install it again from Extensions."
            else "This extension also provides ${also.joinToString()}; those are removed too. You can install it again from Extensions."
        Nav.window.showOverlay(ConfirmSheet("Delete $name?", message, "Delete") {
            PluginManager.uninstall(plugin.data.internalName)
            Toasts.show("$name deleted")
            done(providers)
        })
    }

    private fun developer(): List<Node> {
        val tests = VBox(8.0)
        val rowsByApi = mutableMapOf<com.lagradost.cloudstream3.MainAPI, Node>()
        fun testRow(api: com.lagradost.cloudstream3.MainAPI): Node {
            val steps = VBox(4.0)
            val state = label("Not tested", "faint", "small")
            lateinit var run: () -> Unit
            val runButton = button("Test", Icons.BUG, "btn-ghost", "btn-small") { run() }
            run = {
                runButton.isDisable = true
                state.text = "Testing…"
                steps.children.clear()
                ui.launch {
                    var ok = true
                    ProviderTest.run(api).collect { s ->
                        ok = ok && s.ok
                        steps.children += hbox(8.0,
                            label(if (s.ok) "✓" else "✗", if (s.ok) "good-text" else "error-text", "bold"),
                            label(s.name, "bold", "small"),
                            label("${s.detail} · ${s.ms} ms", "muted", "small").apply { isWrapText = true; maxWidth = 560.0 },
                        )
                    }
                    state.text = if (ok) "Working" else "Problem found"
                    state.styleClass.setAll("label", if (ok) "good-text" else "error-text", "small")
                    runButton.isDisable = false
                }
            }
            val deleteButton = button(null, Icons.DELETE, "btn-danger", "btn-small") {
                deleteProvider(api) { gone -> gone.forEach { g -> rowsByApi.remove(g)?.let { tests.children.remove(it) } } }
            }.tooltip("Delete this extension")
            return vbox(6.0, hbox(12.0, label(api.name, "bold"), label(api.mainUrl, "faint", "small"), spacer(), state, runButton, deleteButton), steps)
                .apply { styleClass += "card-row" }
                .also { rowsByApi[api] = it }
        }
        Engine.allProviders().forEach { tests.children += testRow(it) }
        if (tests.children.isEmpty()) tests.children += label("No extensions loaded.", "muted").pad(12.0)

        val compat = VBox(6.0)
        val compatButton = button("Check installed extensions", Icons.BUG, "btn-ghost", "btn-small") {
            compat.children.setAll(hbox(8.0, ProgressIndicator().apply { setPrefSize(16.0, 16.0) }, label("Checking…", "muted")))
            ui.launch {
                val results = withContext(Dispatchers.IO) {
                    PluginManager.installed().map { p ->
                        p.name.orEmpty().ifEmpty { p.internalName } to runCatching { CompatChecker.check(File(p.filePath)) }
                    }
                }
                compat.children.setAll(results.sortedByDescending { (_, r) -> r.getOrNull()?.count { it.matters } ?: Int.MAX_VALUE }.map { (name, r) ->
                    val issues = r.getOrNull()
                    // Only what could stop browsing or playing counts: an Android screen of the extension (its settings,
                    // dialogs, Compose UI) isn't used here, and a step the extension guards itself just falls back.
                    val relevant = issues?.filter { it.matters }.orEmpty()
                    val screens = issues?.count { it.screenOnly } ?: 0
                    val guarded = issues?.count { it.handled && !it.screenOnly } ?: 0
                    val os = com.lagradost.cloudstream3.linux.Os.name
                    val note = listOfNotNull(
                        "its Android settings screens aren't available on $os".takeIf { screens > 0 },
                        "$guarded Android-only check(s) fall back by themselves".takeIf { guarded > 0 },
                    ).joinToString("; ")
                    vbox(3.0,
                        hbox(8.0, label(name, "bold"), spacer(), label(when {
                            issues == null -> "Couldn't check"
                            relevant.isEmpty() -> "Works on $os"
                            else -> "${relevant.size} issue(s) may stop it"
                        }, if (issues != null && relevant.isEmpty()) "good-text" else "error-text", "small")),
                        *listOfNotNull(note.takeIf { it.isNotEmpty() }?.let { label(it.replaceFirstChar { c -> c.uppercase() } + ".", "faint", "small").apply { isWrapText = true } }).toTypedArray(),
                        *relevant.take(6).map { label(it.toString(), "muted", "small").apply { isWrapText = true } }.toTypedArray(),
                    ).apply { styleClass += "card-row" }
                })
            }
        }

        val log = TextArea(Logs.tail().joinToString("\n")).apply {
            styleClass += "log-view"
            isEditable = false
            // Wrapped, so jumping to the newest line never scrolls the view sideways.
            isWrapText = true
            prefRowCount = 18
            javafx.application.Platform.runLater { positionCaret(text.length) }
        }
        return listOf(
            section("Provider testing",
                row("Test extensions", "Runs home → search → details → sources against each provider and shows exactly where it fails.",
                    button("Test all", Icons.BUG, "btn-accent", "btn-small") {
                        tests.children.forEach { r -> ((r as VBox).children[0] as HBox).children.last().let { (it as javafx.scene.control.Button).fire() } }
                    }),
                tests,
            ),
            section("Compatibility",
                row("${com.lagradost.cloudstream3.linux.Os.name} compatibility check", "Looks for Android APIs an extension uses that don't exist on ${com.lagradost.cloudstream3.linux.Os.name}, without running it.", compatButton),
                compat,
            ),
            section("Logs",
                row("Application log", Logs.file.absolutePath, hbox(8.0,
                    button("Refresh", Icons.REFRESH, "btn-ghost", "btn-small") { log.text = Logs.tail().joinToString("\n"); log.positionCaret(log.text.length) },
                    button("Copy", Icons.COPY, "btn-ghost", "btn-small") {
                        Clipboard.getSystemClipboard().setContent(ClipboardContent().apply { putString(log.text) })
                        Toasts.show("Log copied")
                    },
                    button("Open folder", Icons.FOLDER, "btn-ghost", "btn-small") { openFolder(Logs.file.parentFile) },
                )),
                log.pad(0.0, 0.0, 12.0, 0.0),
            ),
        )
    }

    private fun storage(): List<Node> {
        val rows = StorageInfo.entries().map { e ->
            val size = label("…", "stat-value")
            ui.launch { size.text = withContext(Dispatchers.IO) { StorageInfo.human(StorageInfo.size(e.dir)) } }
            row(e.label, e.description, hbox(10.0, size,
                button("Open", Icons.FOLDER, "btn-ghost", "btn-small") { openFolder(e.dir) },
                if (e.clearable) button("Clear", Icons.DELETE, "btn-danger", "btn-small") {
                    ui.launch {
                        withContext(Dispatchers.IO) { StorageInfo.clear(e.dir) }
                        if (e.dir.name == "images") Images.clearDisk()
                        Toasts.show("${e.label} cleared")
                        open("storage")
                    }
                } else Region(),
            ))
        }
        return listOf(
            section("Space used", *rows.toTypedArray()),
            section("Downloads",
                row("App data", AppDirs.data.absolutePath, button("Open", Icons.FOLDER, "btn-ghost", "btn-small") { openFolder(AppDirs.data) }),
                row("Downloads", com.lagradost.cloudstream3.linux.Downloads.folder().absolutePath + "\nMovies and episodes you download for offline viewing.", hbox(8.0,
                    button("Change…", Icons.EDIT, "btn-ghost", "btn-small") {
                        val dir = javafx.stage.DirectoryChooser().apply {
                            title = "Folder for downloads"
                            com.lagradost.cloudstream3.linux.Downloads.folder().let { f -> (if (f.isDirectory) f else f.parentFile)?.takeIf { it.isDirectory }?.let { initialDirectory = it } }
                        }.showDialog(scene?.window) ?: return@button
                        Settings.downloadFolder = dir.absolutePath
                        open("storage")
                    },
                    button("Open", Icons.FOLDER, "btn-ghost", "btn-small") { openFolder(com.lagradost.cloudstream3.linux.Downloads.folder()) },
                    if (Settings.downloadFolder.isNotBlank()) button("Default", Icons.REFRESH, "btn-ghost", "btn-small") { Settings.downloadFolder = ""; open("storage") } else Region(),
                )),
                row("Downloads at the same time", null, javafx.scene.control.ComboBox<Int>().apply {
                    items.setAll(1, 2, 3, 4, 5); value = Settings.parallelDownloads
                    setOnAction { Settings.parallelDownloads = value }
                }),
                row("Connections per download", "Like a download manager (IDM): a file is fetched in 4 MB pieces, or a stream in segments, " +
                    "this many at the same time. More is usually faster; some sites limit connections (then try 4).", javafx.scene.control.ComboBox<Int>().apply {
                    items.setAll(1, 2, 4, 6, 8, 12, 16); value = Settings.downloadConnections
                    setOnAction { Settings.downloadConnections = value }
                }),
                row("Ask which source and quality", "When you press Download, choose the source and, for streams, the quality. Off: the best one is picked.",
                    Switch(Settings.downloadAsk) { Settings.downloadAsk = it }),
            ),
            section("Google Drive backup", *cloudBackupRows(::row) { open("updates") }.toTypedArray()),
            section("Backup file",
                row("Back up", "Settings, profiles, My list, history and progress, repositories, the list of extensions and their settings, Live TV sources and Stremio add-ons, in one file. It also works with the Android app.",
                    button("Back up…", Icons.DOWNLOAD, "btn-ghost", "btn-small") {
                        val file = javafx.stage.FileChooser().apply {
                            title = "Save backup"; initialFileName = com.lagradost.cloudstream3.linux.Backup.fileName()
                            extensionFilters += javafx.stage.FileChooser.ExtensionFilter("Backup (*.json)", "*.json")
                        }.showSaveDialog(scene?.window) ?: return@button
                        runCatching { file.writeText(com.lagradost.cloudstream3.linux.Backup.export()) }
                            .onSuccess { Toasts.show("Backup saved to ${file.name}") }.onFailure { Toasts.show("Couldn't save: ${it.message}") }
                    }),
                row("Restore", "Replaces settings, profiles and library with the backup's, then downloads its extensions. Restart the app afterwards.",
                    button("Restore…", Icons.REFRESH, "btn-ghost", "btn-small") {
                        val file = javafx.stage.FileChooser().apply {
                            title = "Restore backup"; extensionFilters += javafx.stage.FileChooser.ExtensionFilter("Backup (*.json)", "*.json")
                        }.showOpenDialog(scene?.window) ?: return@button
                        if (!confirm("Replace your settings, profiles and library with this backup?")) return@button
                        ui.launch {
                            val r = withContext(Dispatchers.IO) { runCatching { com.lagradost.cloudstream3.linux.Backup.import(file.readText()) } }
                            r.onFailure { Toasts.show("Couldn't restore: ${it.message}") }.onSuccess {
                                Toasts.show("Restored. Downloading extensions…")
                                val got = withContext(Dispatchers.IO) { runCatching { com.lagradost.cloudstream3.linux.PluginManager.installMissing(false) }.getOrDefault(emptyList()) }
                                Toasts.show("Restored${if (got.isNotEmpty()) " with ${got.size} extension(s)" else ""}. Restart the app to finish.", seconds = 10.0)
                            }
                        }
                    }),
            ),
            section("Reset",
                row("Reset settings", "App settings and this profile's theme, player and home settings go back to defaults. Extensions, repositories, profiles, library and history are kept.",
                    button("Reset settings", Icons.REFRESH, "btn-ghost", "btn-small") {
                        if (!confirm("Reset all settings to their defaults?")) return@button
                        listOf("linux_settings", Profiles.file("home_catalogs"), Profiles.file("profile_settings"), "site_overrides").forEach {
                            com.lagradost.cloudstream3.linux.Platform.context.getSharedPreferences(it, 0).edit().clear().apply()
                        }
                        Theme.mode = Theme.mode // re-applies the (default) theme
                        Toasts.show("Settings reset. Restart the app to finish.")
                    }),
                row("Erase everything", "Deletes all extensions, repositories, library, history, settings and caches, then closes the app. This can't be undone.",
                    button("Erase all data", Icons.DELETE, "btn-danger", "btn-small") {
                        if (!confirm("Erase ALL CloudStream data (extensions, library, history, settings)? This can't be undone.")) return@button
                        AppDirs.data.listFiles()?.forEach { it.deleteRecursively() }
                        kotlin.system.exitProcess(0)
                    }),
            ),
        )
    }

    private fun confirm(text: String): Boolean =
        javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.CONFIRMATION, text,
            javafx.scene.control.ButtonType.OK, javafx.scene.control.ButtonType.CANCEL).apply {
            headerText = null
            dialogPane.stylesheets += SettingsPage::class.java.getResource("/ui/theme.css")!!.toExternalForm()
        }.showAndWait().orElse(javafx.scene.control.ButtonType.CANCEL) == javafx.scene.control.ButtonType.OK

    // ---------- Metadata & integrations ----------

    private fun hubCard(logo: Node, color: String, title: String, text: String, tags: List<Node>, right: List<Node>): Node {
        val tile = StackPane(logo).apply { styleClass += "hub-logo"; style = "-fx-background-color: $color;" }
        roundedClip(tile, 13.0)
        val info = vbox(5.0, label(title, "bold").apply { style = "-fx-font-size: 15px;" },
            label(text, "muted").apply { isWrapText = true; maxWidth = 640.0 },
            hbox(6.0, *tags.toTypedArray()).pad(4.0, 0.0, 0.0, 0.0)).apply { HBox.setHgrow(this, Priority.ALWAYS); minWidth = 0.0 }
        val side = vbox(12.0, *right.toTypedArray()).apply { alignment = javafx.geometry.Pos.TOP_RIGHT; minWidth = javafx.scene.layout.Region.USE_PREF_SIZE }
        if (indexing) index += Triple(indexCategory, title, text)
        return hbox(16.0, tile, info, side).apply { styleClass += "hub-card"; alignment = javafx.geometry.Pos.TOP_LEFT }
    }

    /** WeTrakr sync: connect with a code, then what's watched here is marked watched there. */
    private fun wetrakr(): List<Node> = listOf(
        label("Each profile connects its own WeTrakr account. Only a sign-in token is kept on this computer, never a password.", "muted").apply { isWrapText = true; maxWidth = 860.0 },
            hubCard(label("WT"), "linear-gradient(to bottom right, #f43f5e, #7c3aed)", "WeTrakr sync",
                "WeTrakr (wetrakr.com) is a free tracker for movies, shows and anime. Connected, it syncs both ways: what you watch here " +
                    "is marked watched there (from 80%), and what you watched in other WeTrakr apps is marked watched here, with a stamp " +
                    "on the posters. Checked when the app opens or comes back and every 5 minutes; Sync now imports your whole history.",
                listOf(when {
                    !com.lagradost.cloudstream3.linux.WeTrakr.available -> label("Not available in this build yet", "status-warn")
                    com.lagradost.cloudstream3.linux.WeTrakr.connected -> label("✓ Connected", "status-ok")
                    else -> label("Not connected", "status-warn")
                }),
                when {
                    !com.lagradost.cloudstream3.linux.WeTrakr.available -> emptyList()
                    com.lagradost.cloudstream3.linux.WeTrakr.connected -> listOf(
                        Switch(com.lagradost.cloudstream3.linux.WeTrakr.shareNowPlaying) { com.lagradost.cloudstream3.linux.WeTrakr.shareNowPlaying = it }
                            .tooltip("Show what I'm watching on WeTrakr (off: only mark titles watched when they finish)"),
                        button("Sync now", Icons.REFRESH, "btn-ghost", "btn-small") {}.also { b ->
                            b.setOnAction {
                                b.isDisable = true; b.text = "Syncing…"
                                ui.launch {
                                    val sum = runCatching { com.lagradost.cloudstream3.linux.WeTrakrSync.pull(full = true) }.getOrNull()
                                    b.isDisable = false; b.text = "Sync now"
                                    Toasts.show(if (sum == null) (com.lagradost.cloudstream3.linux.WeTrakrSync.lastError ?: "Couldn't reach WeTrakr. Try again in a moment.")
                                        else "WeTrakr: ${sum.films} films and ${sum.episodes} episodes watched, marked here too")
                                }
                            }
                        }.tooltip("Imports your whole WeTrakr watch history again"),
                        button("Disconnect", null, "btn-ghost", "btn-small") { com.lagradost.cloudstream3.linux.WeTrakr.disconnect(); open("wetrakr") })
                    else -> listOf(button("Connect WeTrakr", Icons.CHEVRON_RIGHT, "btn-accent", "btn-small") {
                        WeTrakrWindow.connect(Nav.window.stage) { open("wetrakr") }
                    })
                }),
    )

    private fun metadata(): List<Node> {
        val tmdbStatus = when {
            Metadata.tmdbKey.isBlank() -> label("Add your free API key", "status-warn")
            else -> label("✓ Your API key", "status-ok")
        }
        return listOf(
            label("Extensions often give only a title and a poster. These services fill in ratings, artwork and cast for every extension " +
                "and Stremio add-on, matched by title, year and IMDb ID. Settings and keys stay on this computer.", "muted").apply { isWrapText = true; maxWidth = 860.0 },
            hubCard(label("TMDB"), "linear-gradient(to bottom right, #0d253f, #01b4e4)", "The Movie Database (TMDB)",
                "Ratings, wide backdrops, title logos, cast with photos, trailers and similar titles for films and series from every extension.",
                listOf(tmdbStatus, label(Metadata.language, "tag")) + if (Metadata.posterRatings) listOf(label("Ratings on posters", "tag")) else emptyList(),
                listOf(Switch(Metadata.tmdbEnabled) { Metadata.tmdbEnabled = it },
                    button("Configure TMDB", Icons.CHEVRON_RIGHT, "btn-accent", "btn-small") { open("tmdb") }.apply { contentDisplay = javafx.scene.control.ContentDisplay.RIGHT; id = "configure-tmdb" })),
            hubCard(label("AL"), "linear-gradient(to bottom right, #02a9ff, #2b2d42)", "AniList (anime)",
                "Anime scores and banners for anime titles. No account or key needed.",
                listOf(label("✓ Ready · no key needed", "status-ok")),
                listOf(Switch(Metadata.anilist) { Metadata.anilist = it })),
            hubCard(label("IMDb"), "linear-gradient(to bottom right, #7c3aed, #c026d3)", "Cinemeta (IMDb ratings)",
                "Stremio's free catalog: IMDb ratings and IDs, also when TMDB has no match or no key is set. No key needed.",
                listOf(label("✓ Ready", "status-ok")),
                listOf(Switch(Metadata.cinemeta) { Metadata.cinemeta = it })),
            hubCard(icon(Icons.SPARK, 26.0).apply { style += "-fx-background-color: white;" }, "linear-gradient(to bottom right, #f97316, #db2777)", "AI (your own key)",
                "Translates subtitles so names, jokes and tone come through, and answers Discover's Ask. Claude, OpenAI, Gemini, Groq, OpenRouter and others, some of them free, or a model on your own computer.",
                listOf(if (AiTranslator.ready) label("✓ ${AiTranslator.serviceName}", "status-ok") else label("Not set up · Google Translate is used", "status-warn")),
                listOf(button("Set up AI", Icons.CHEVRON_RIGHT, "btn-accent", "btn-small") { open("ai") }.apply { contentDisplay = javafx.scene.control.ContentDisplay.RIGHT })),
            hubCard(icon(Icons.CLOUD_DOWNLOAD, 26.0).apply { style += "-fx-background-color: white;" }, "linear-gradient(to bottom right, #0891b2, #1d4ed8)", "Debrid service",
                "Torrent sources (Torrentio and other add-ons, magnet links) play as normal streams through your Real-Debrid, TorBox, AllDebrid or Premiumize account. This computer never joins a torrent.",
                listOf(if (Debrid.active) label("✓ ${Debrid.kind?.label}", "status-ok") else label("Not signed in · torrent sources are left out", "status-warn")),
                listOf(button(if (Debrid.active) "Debrid settings" else "Sign in", Icons.CHEVRON_RIGHT, "btn-accent", "btn-small") { open(DebridPage.ID) }.apply { contentDisplay = javafx.scene.control.ContentDisplay.RIGHT })),
            hubCard(icon(Icons.SUBTITLES, 26.0).apply { style += "-fx-background-color: white;" }, "linear-gradient(to bottom right, #16a34a, #065f46)", "OpenSubtitles",
                "Online subtitles in the player (Subtitles → Search online). No account needed.",
                listOf(label("✓ Ready", "status-ok")), emptyList()),
            hbox(10.0, label("TMDB", "tmdb-badge"), label("This product uses the TMDB API but is not endorsed or certified by TMDB.", "faint", "small")),
        )
    }

    private fun tmdbPage(): List<Node> {
        val key = javafx.scene.control.PasswordField().apply {
            text = Metadata.tmdbKey
            promptText = "TMDB API key (v3) or read access token"
            HBox.setHgrow(this, Priority.ALWAYS)
        }
        val status = label(if (Metadata.tmdbKey.isBlank()) "" else "Saved", "muted")
        val test = button("Test & save", Icons.CHECK, "btn-accent", "btn-small") {
            status.text = "Checking…"; status.styleClass.setAll("label", "muted")
            ui.launch {
                val problem = Metadata.testKey(key.text)
                if (problem == null) {
                    Metadata.tmdbKey = key.text
                    status.text = "✓ Key works and is saved"; status.styleClass.setAll("label", "status-ok")
                } else {
                    status.text = problem; status.styleClass.setAll("label", "error-text")
                }
            }
        }
        val help = hbox(6.0, label("Free: make an account on themoviedb.org → Settings → API → request a key (Developer, personal use), then paste the \"API Key\" or the \"API Read Access Token\".", "muted", "small").apply { isWrapText = true; maxWidth = 640.0 },
            label("Open themoviedb.org", "link-button").onClick { openUrl("https://www.themoviedb.org/settings/api") })
        val (count, bytes) = Metadata.cacheStats()
        val languages = listOf("en-US" to "English (US)", "en-GB" to "English (UK)", "ar-SA" to "Arabic", "hi-IN" to "Hindi", "ur-PK" to "Urdu", "es-ES" to "Spanish",
            "fr-FR" to "French", "de-DE" to "German", "it-IT" to "Italian", "pt-BR" to "Portuguese (Brazil)", "tr-TR" to "Turkish", "ja-JP" to "Japanese", "ko-KR" to "Korean")
        return listOf(
            section("TMDB", row("Use TMDB", "Turn TMDB on or off without removing your key.", Switch(Metadata.tmdbEnabled) { Metadata.tmdbEnabled = it })),
            vbox(10.0, label("API KEY", "section-label"), VBox(10.0, hbox(10.0, icon(Icons.KEY, 18.0).apply { styleClass += "faint-icon" }, key, test), status, help).apply { styleClass += "card"; pad(16.0, 18.0) }),
            section("What to use TMDB for",
                row("Ratings on posters", "A small TMDB score on cards in Home, Search and View all. Looked up as posters appear, then cached.", Switch(Metadata.posterRatings) { Metadata.posterRatings = it }),
                row("Banner and title page artwork", "Wide backdrops and title logos when the extension only has a poster.", Switch(Metadata.artwork) { Metadata.artwork = it }),
                row("Cast with photos, trailers and similar titles", "Shown on the title page.", Switch(Metadata.extras) { Metadata.extras = it }),
                row("Replace the extension's plot", "Use TMDB's description even when the extension has its own.", Switch(Metadata.replaceExtension) { Metadata.replaceExtension = it })),
            section("Language & cache",
                row("Language", "For plots, titles and logos.", combo(languages, languages.firstOrNull { it.first == Metadata.language } ?: languages[0], { it.second }) { Metadata.language = it.first }),
                row("Cache", "$count lookups saved · ${bytes / 1024} KB. Kept for a week.", button("Clear cache", Icons.DELETE, "btn-ghost", "btn-small") { Metadata.clearCache(); open("tmdb") })),
            hbox(10.0, label("TMDB", "tmdb-badge"), label("This product uses the TMDB API but is not endorsed or certified by TMDB.", "faint", "small")),
        )
    }

    /** The AI for subtitles and Discover's Ask: the service, your API key and the model (as on Android). */
    private fun aiPage(): List<Node> {
        val ai = AiTranslator
        val provider = ai.provider
        val pick = chipFlow(AiTranslator.Provider.entries.map { it.label }, provider.ordinal) { i -> ai.provider = AiTranslator.Provider.entries[i]; open("ai") }
        if (indexing) index += Triple(indexCategory, "AI subtitle translation", "Claude, OpenAI, Gemini, Groq, OpenRouter, Mistral, DeepSeek, Ollama: your own API key and model.")
        val about = label("With AI set up, “Translate subtitles” in the player sends many lines at once, so names, jokes and tone come through better than " +
            "with Google Translate (used when this is off, or for lines the AI can't do), and Discover's Ask gets better picks.", "muted").apply { isWrapText = true; maxWidth = 860.0 }
        if (provider == AiTranslator.Provider.OFF) return listOf(vbox(6.0, label("Service", "settings-heading"), pick), about)
        val status = label(if (ai.ready) "Saved" else "", "muted").apply { isWrapText = true; maxWidth = 700.0 }
        val key = javafx.scene.control.PasswordField().apply { text = ai.apiKey; promptText = "API key (paste it here)"; HBox.setHgrow(this, Priority.ALWAYS) }
        val model = TextField(ai.model).apply { promptText = "Model: " + ai.defaultModel(provider).ifBlank { "empty = picked for you" }; HBox.setHgrow(this, Priority.ALWAYS) }
        val base = TextField(ai.baseUrl).apply { promptText = "Service address: " + ai.defaultBase(provider); HBox.setHgrow(this, Priority.ALWAYS) }
        key.textProperty().addListener { _, _, t -> ai.apiKey = t.orEmpty() }
        model.textProperty().addListener { _, _, t -> ai.model = t.orEmpty() }
        base.textProperty().addListener { _, _, t -> ai.baseUrl = t.orEmpty() }
        val nodes = mutableListOf<Node>(vbox(6.0, label("Service", "settings-heading"), pick))
        if (provider == AiTranslator.Provider.OPENAI) {
            val services = OpenAiCompat.services
            val current = OpenAiCompat.serviceOf(ai.baseUrl.ifBlank { ai.defaultBase(provider) })
            nodes += vbox(8.0, chipFlow(services.map { if (it.free) "${it.name} (free)" else it.name }, services.indexOf(current)) { i ->
                ai.baseUrl = services[i].base; ai.model = ""; open("ai")
            }, label(when {
                current == null -> "Another service with OpenAI's API: its address below."
                current.keys.isBlank() -> "Runs on your own computer, no key needed. The address below is Ollama's; LM Studio uses http://localhost:1234/v1."
                else -> "Get a key at ${current.keys}" + (if (current.free) " (free account)." else ".") + " Leave Model empty to use a good one from ${current.name}'s list."
            }, "muted", "small").apply { isWrapText = true; maxWidth = 760.0 },
                if (current != null && current.keys.isNotBlank()) label("Open ${current.keys}", "link-button").onClick { openUrl("https://${current.keys}") } else Region())
        }
        val test = button("Test", Icons.CHECK, "btn-accent", "btn-small") {}
        test.setOnAction {
            if (!ai.ready) { status.text = "Add an API key first"; status.styleClass.setAll("label", "error-text"); return@setOnAction }
            test.isDisable = true; status.text = "Asking ${ai.serviceName}…"; status.styleClass.setAll("label", "muted")
            ui.launch {
                val result = withContext(Dispatchers.IO) { runCatching { ai.translate(listOf("Where are you going?", "I'll be right back."), "Spanish").joinToString("  /  ") } }
                test.isDisable = false
                result.onSuccess { status.text = "✓ Works: $it"; status.styleClass.setAll("label", "status-ok") }
                    .onFailure { status.text = "Didn't work: ${it.message ?: it}"; status.styleClass.setAll("label", "error-text") }
            }
        }
        nodes += vbox(10.0, label("KEY AND MODEL", "section-label"), VBox(10.0, *listOfNotNull(
            hbox(10.0, icon(Icons.KEY, 18.0).apply { styleClass += "faint-icon" }, key, test),
            hbox(10.0, *listOfNotNull(model, base.takeIf { provider == AiTranslator.Provider.OPENAI }).toTypedArray()),
            status).toTypedArray()).apply { styleClass += "card"; pad(16.0, 18.0); maxWidth = 860.0 })
        nodes += label(when (provider) {
            AiTranslator.Provider.CLAUDE -> "Your key from the Claude Console (console.anthropic.com → API keys). The model is ${ai.defaultModel(provider)} unless you type another."
            AiTranslator.Provider.OPENAI -> "Groq, OpenRouter (its \":free\" models), Mistral and Cerebras have free accounts. A model that doesn't exist is replaced by one from the service's list."
            else -> "Your key from Google AI Studio (AIza…) or a Google Cloud Vertex AI key (AQ.…). If Google has no model by the name you type, a current Flash model is used instead."
        } + " The key stays on this computer: backups and cloud sync leave it out, and it's sent only to this service. The service's own prices apply.", "muted", "small").apply { isWrapText = true; maxWidth = 860.0 }
        nodes += about
        return nodes
    }

    private fun anilistPage(): List<Node> = listOf(
        section("AniList", row("Use AniList for anime", "Scores and banners for titles extensions mark as anime.", Switch(Metadata.anilist) { Metadata.anilist = it })),
    )

    // ---------- Live TV sources ----------

    private fun liveTv(): List<Node> {
        val kinds = listOf(LiveTv.Kind.STREMIO to "Stremio / Nuvio add-on", LiveTv.Kind.M3U to "M3U playlist", LiveTv.Kind.XTREAM to "Xtream Codes login")
        var kind = LiveTv.Kind.M3U
        val url = TextField().apply { HBox.setHgrow(this, Priority.ALWAYS) }
        val epg = TextField().apply { promptText = "TV guide (XMLTV) address, optional, e.g. https://…/guide.xml.gz"; HBox.setHgrow(this, Priority.ALWAYS) }
        val user = TextField().apply { promptText = "Username"; HBox.setHgrow(this, Priority.ALWAYS) }
        val pass = javafx.scene.control.PasswordField().apply { promptText = "Password"; HBox.setHgrow(this, Priority.ALWAYS) }
        val name = TextField().apply { promptText = "Name (optional)"; prefWidth = 200.0 }
        val status = label("", "muted").apply { isWrapText = true }
        val extra = VBox(10.0)
        val row = hbox(10.0)
        lateinit var add: javafx.scene.control.Button
        fun runAdd(work: suspend () -> String) {
            status.text = "Checking…"; status.styleClass.setAll("label", "muted")
            ui.launch {
                try {
                    val message = withContext(Dispatchers.IO) { work() }
                    status.text = message
                    url.clear(); epg.clear(); user.clear(); pass.clear(); name.clear()
                    Toasts.show(message, seconds = 6.0)
                    open("livetv")
                } catch (t: Throwable) {
                    status.text = "Couldn't add it: ${t.message ?: t}"
                    status.styleClass.setAll("label", "error-text")
                }
            }
        }
        val chooseFile = button("Choose file…", Icons.FILE, "btn-ghost") {
            FileChooser().apply {
                title = "Choose an M3U playlist"
                extensionFilters += FileChooser.ExtensionFilter("Playlists", "*.m3u", "*.m3u8", "*.txt")
            }.showOpenDialog(scene.window)?.let { url.text = it.toURI().toString() }
        }.tooltip("A playlist file on this computer")
        fun layoutFields() {
            url.promptText = when (kind) {
                LiveTv.Kind.STREMIO -> "Add-on address: https://…/manifest.json or stremio://…"
                LiveTv.Kind.M3U -> "Playlist address (…/playlist.m3u), or choose a file"
                LiveTv.Kind.XTREAM -> "Server address, e.g. http://provider.example:8080"
            }
            row.children.setAll(when (kind) {
                LiveTv.Kind.M3U -> listOf(url, chooseFile, add)
                else -> listOf(url, add)
            })
            extra.children.setAll(when (kind) {
                LiveTv.Kind.STREMIO -> emptyList()
                LiveTv.Kind.M3U -> listOf(hbox(10.0, epg, name))
                LiveTv.Kind.XTREAM -> listOf(hbox(10.0, user, pass, name))
            })
        }
        add = button("Add source", Icons.ADD, "btn-accent") {
            val k = kind
            runAdd {
                val (source, count) = LiveTv.add(k, url.text, name.text, epg.text, user.text, pass.text)
                "Added ${source.name}: $count channels. They're in Live TV."
            }
        }
        val tabs = ChipGroup { i -> kind = kinds[i].first; layoutFields() }.apply { setItems(kinds.map { it.second }, 1) }
        layoutFields()
        // iptv-org's whole list (10,000+ channels) is mostly region-locked elsewhere: say so, and offer one country.
        val indexHint = label("That's iptv-org's whole list: 10,000+ channels from every country, and many play only in their own country " +
            "or have stopped. Live TV opens on your country's channels from it, or add just one country below (smaller and quicker).", "muted").apply {
            isWrapText = true; isVisible = false; isManaged = false
        }
        url.textProperty().addListener { _, _, t -> indexHint.isVisible = kind == LiveTv.Kind.M3U && LiveTv.isIptvOrgIndex(t.orEmpty()); indexHint.isManaged = indexHint.isVisible }
        val allCountries = java.util.Locale.getISOCountries().map { it to LiveTv.countryName(it) }.sortedBy { it.second }
        val home = LiveTv.homeCountry
        val countryPick = javafx.scene.control.ComboBox<Pair<String, String>>().apply {
            items.setAll(listOf(home to LiveTv.countryName(home) + " · your country") + allCountries)
            selectionModel.select(0)
            converter = object : javafx.util.StringConverter<Pair<String, String>>() {
                override fun toString(p: Pair<String, String>?) = p?.second.orEmpty()
                override fun fromString(s: String?) = null
            }
        }
        val addCountry = button("Add its channels", Icons.ADD, "btn-ghost") {
            val code = countryPick.value?.first ?: home
            runAdd {
                val (source, count) = LiveTv.add(LiveTv.Kind.M3U, LiveTv.iptvOrgCountryUrl(code), "${LiveTv.countryName(code)} (iptv-org)")
                "Added ${source.name}: $count channels. They're in Live TV."
            }
        }
        val byCountry = VBox(10.0, label("From iptv-org, the open list of publicly available channels, one country at a time. Region-locked channels " +
            "from your own country play; channels with broken links are hidden by the automatic check.", "muted").apply { isWrapText = true },
            hbox(10.0, countryPick, addCountry)).apply { styleClass += "card"; pad(16.0, 18.0) }
        val form = VBox(12.0, tabs, row, extra, indexHint, status).apply { styleClass += "card"; pad(16.0, 18.0) }
        val sources = LiveTv.sources()
        val list = VBox().apply {
            styleClass += "card"; pad(4.0, 18.0)
            if (sources.isEmpty()) children += label("No sources yet.", "muted").apply { pad(12.0, 0.0) }
            sources.forEach { s ->
                val badge = label(s.name.filter { it.isLetterOrDigit() }.take(2).uppercase(), "provider-badge")
                val info = vbox(3.0, hbox(8.0, label(s.name, "bold"), label(s.kind.label.uppercase(), "tag")),
                    label(when (s.kind) {
                        LiveTv.Kind.M3U -> (if (s.url.startsWith("file:")) "File: " + java.io.File(java.net.URI(s.url)).name else s.url) + (s.epgUrl?.let { " · guide: $it" } ?: "")
                        LiveTv.Kind.XTREAM -> "${s.url} · ${s.user}"
                        LiveTv.Kind.STREMIO -> "Stremio add-on · also listed under Extensions → Stremio add-ons"
                    }, "muted", "small").apply { maxWidth = 620.0 }).apply { HBox.setHgrow(this, Priority.ALWAYS); minWidth = 0.0 }
                val refresh = button(null, Icons.REFRESH, "btn-ghost", "btn-small") {
                    ui.launch { val n = LiveTv.channels(s.id, force = true).size; LiveTv.loadGuides(force = true); Toasts.show("${s.name}: $n channels") }
                }.tooltip("Download the channel list and guide again")
                val remove = button(null, Icons.DELETE, "btn-ghost", "btn-small") { Confirm.ask("Remove ${s.name}?", "Its channels leave Live TV. You can add it again with its link.", "Remove") { LiveTv.remove(s.id); open("livetv") } }.tooltip("Remove")
                children += hbox(14.0, badge, info, refresh, remove, Switch(s.enabled) { LiveTv.setEnabled(s.id, it) }).apply { styleClass += "card-row" }
            }
        }
        return listOf(
            label("Sources added here appear only in Live TV, never on Home or in Search. Works with Stremio and Nuvio TV add-ons, " +
                "M3U playlists with optional XMLTV TV guides (by address or as a file), and Xtream Codes logins from IPTV providers.", "muted").apply { isWrapText = true; maxWidth = 860.0 },
            vbox(10.0, label("ADD A SOURCE", "section-label"), form),
            vbox(10.0, label("FREE CHANNELS BY COUNTRY", "section-label"), byCountry),
            vbox(10.0, label("YOUR LIVE TV SOURCES", "section-label"), list),
            section("Options",
                row("Check channels automatically", "When Live TV opens, the channels showing are tested in the background (each once a day) and " +
                    "ones with broken links are hidden. A channel whose stream works but won't play is reported as a problem in the app instead.",
                    Switch(LiveTv.autoCheck) { LiveTv.autoCheck = it }),
                row("Hide channels that don't work", "Broken links found by the check, or that failed to play.",
                    Switch(LiveTv.hideNotWorking) { LiveTv.hideNotWorking = it }),
                row("Hide region-locked channels", "Channels marked as playing only in their own country are left out, except ones from your country.",
                    Switch(LiveTv.hideRegionLocked) { LiveTv.hideRegionLocked = it }),
                row("Your country", "For region-locked channels and the country Live TV opens on. From your system's region unless you pick one.",
                    javafx.scene.control.ComboBox<Pair<String, String>>().apply {
                        items.setAll(allCountries)
                        selectionModel.select(allCountries.indexOfFirst { it.first == home }.coerceAtLeast(0))
                        converter = object : javafx.util.StringConverter<Pair<String, String>>() {
                            override fun toString(p: Pair<String, String>?) = p?.second.orEmpty()
                            override fun fromString(s: String?) = null
                        }
                        valueProperty().addListener { _, _, v -> v?.let { LiveTv.homeCountry = it.first } }
                    }),
                row("Play channels with an expired certificate", "Many public channels' servers let their security certificate run out. When one " +
                    "fails for that reason it's tried again accepting it, if the certificate is otherwise genuine (right address, trusted issuer). Only for Live TV streams.",
                    Switch(LiveTv.allowExpired) { LiveTv.allowExpired = it }),
                row("Refresh playlists every day", "Download channel lists again when they're more than a day old. Guides refresh every 12 hours.",
                    Switch(LiveTv.refreshDaily) { LiveTv.refreshDaily = it }),
                row("Allow Live TV in kids profiles", "Kids then see only channels in children's groups (Kids, Cartoons, Animation, Family…).",
                    Switch(LiveTv.allowKids) { LiveTv.allowKids = it }),
                row("Retry without encryption", "Off by default. When a playlist channel's secure (https) address fails, for example because " +
                    "its server's certificate has expired, try the same address over plain http. Never used for Xtream logins. " +
                    "Over plain http someone on your network could in theory change what you see.",
                    Switch(LiveTv.retryPlain) { LiveTv.retryPlain = it })),
        )
    }

    private fun about(): List<Node> = listOf(
        vbox(10.0, Logo(96.0), label(AppInfo.NAME, "h1"), label("Created by ${AppInfo.CREDIT}", "about-credit"),
            label("Version ${AppInfo.VERSION} for ${com.lagradost.cloudstream3.linux.Os.name}", "muted")).apply { alignment = javafx.geometry.Pos.CENTER_LEFT; pad(4.0, 0.0, 10.0, 0.0) },
        section(AppInfo.NAME,
            row("Version ${AppInfo.VERSION}", "Movies, series, anime and Live TV from CloudStream extensions and Stremio add-ons, on Linux, Windows and Android. Free software under GPL-3.0.",
                label("v${AppInfo.VERSION}", "tag", "accent")),
            row("Premium features", if (com.lagradost.cloudstream3.linux.Extras.open) "Unlocked. Thank you for joining!" else "YouTube, Appearance and patterns for your profile picture: free, with the key pinned in our Telegram group.",
                if (com.lagradost.cloudstream3.linux.Extras.open) label("Unlocked", "tag", "accent") else button("Unlock", Icons.LOCK, "btn-ghost", "btn-small") { ExtrasPrompt.use { open("about") } }),
            row("Copyright", "© 2026–2027 ${AppInfo.CREDIT}: Stream Goat's own design, interface and code. Built on CloudStream and other free software, © their authors.", label("", "muted")),
            row("Built on", "The upstream CloudStream library, libVLC through vlcj (player), JavaFX. Online subtitles: OpenSubtitles via the Stremio addon protocol.", label("", "muted")),
            row("Report a glitch or problem", "Opens a short form, then GitHub's new-issue page with your version, system, last steps and the app's recent errors filled in (needs a GitHub account). " +
                "To include a picture of a page, press ${if (com.lagradost.cloudstream3.linux.Os.isMac) "⌘⇧R" else "F12"} there, or choose Report a glitch in the profile menu.",
                button("Report", Icons.BUG, "btn-ghost", "btn-small") { GlitchWindow.reportWithoutPicture(Nav.window.stage) }),
        ),
        section("App updates",
            row("Check for updates", "Updates install from inside the app: a small download, then a restart. When the small one doesn't fit, " +
                "the full version is downloaded and its installer opened. You have ${AppInfo.VERSION} (build ${Updates.build}).", updateButton()),
            row("Check automatically", "Once a day when the app starts.", Switch(Settings.checkUpdates) { Settings.checkUpdates = it }),
            row("Test builds", "Get the newest test versions (may have bugs) instead of releases.", Switch(Settings.testBuilds) { Settings.testBuilds = it }),
            row("Release notes", Updates.RELEASES, button("Open", Icons.FILE, "btn-ghost", "btn-small") { openUrl(Updates.RELEASES) }),
        ),
    )

    private fun updateButton(): Node {
        val status = label("", "muted", "small")
        val check = button("Check now", Icons.REFRESH, "btn-ghost", "btn-small") {}
        val box = hbox(10.0, status, check)
        check.setOnAction {
            check.isDisable = true
            status.text = "Checking…"
            ui.launch {
                val result = runCatching { Updates.check(AppInfo.VERSION) }
                check.isDisable = false
                result.fold({ r ->
                    if (r == null) status.text = "You have the latest ${if (Settings.testBuilds) "test build" else "version"} (${AppInfo.VERSION})"
                    else box.children.setAll(label("${r.version}${if (Settings.testBuilds) r.build?.let { " ($it)" }.orEmpty() else ""}", "bold"), UpdateSteps(r))
                }, { status.text = "Couldn't check: ${it.message ?: it}" })
            }
        }
        return box
    }

    /** Every shortcut in one searchable list. */
    private fun shortcuts(): List<Node> {
        val all = listOf(
            Triple("Anywhere", "/  or  ${Os.shortcutKey}F", "Search"),
            Triple("Anywhere", if (Os.isMac) "Esc  or  ⌘[" else "Esc  or  Alt+←", "Back / close"),
            Triple("Anywhere", if (Os.isMac) "⌃⌘F  or  F11" else "F11", "Full screen"),
            Triple("Player", "Space  or  K", "Play / pause"),
            Triple("Player", "←  /  →  (J / L)", "Seek 10 seconds"),
            Triple("Player", "Shift + ←  /  →", "Seek 1 minute"),
            Triple("Player", "↑  /  ↓  or mouse wheel", "Volume"),
            Triple("Player", "M", "Mute"),
            Triple("Player", "F  or double-click", "Full screen"),
            Triple("Player", "S", "Sources"),
            Triple("Player", "C", "Subtitles (and online search)"),
            Triple("Player", "Q", "Quality"),
            Triple("Player", "A", "Audio language and equalizer"),
            Triple("Player", "Z", "Picture menu: zoom, anime enhance, HDR colour fix"),
            Triple("Player", "Shift + Z", "Cycle zoom (fit, fill, stretch, …)"),
            Triple("Player", "E", "Anime enhance on / off (says whether it's sharpening this video)"),
            Triple("Player", "[  /  ]", "Slower / faster"),
            Triple("Player", "G  /  H", "Subtitles earlier / later"),
            Triple("Player", "0 – 9", "Jump to 0 % – 90 %"),
            Triple("Player", "Home", "Back to the start"),
            Triple("Player", "Shift + S", "Screenshot to Pictures/Stream Goat"),
            Triple("Player", "N", "Next episode"),
        )
        val list = VBox()
        fun render(q: String) {
            val shown = all.filter { q.isBlank() || it.second.contains(q, true) || it.third.contains(q, true) || it.first.contains(q, true) }
            list.children.setAll(shown.map { (scope, keys, action) ->
                row(action, scope, label(keys, "kbd"))
            }.ifEmpty { listOf(label("No shortcut matches “$q”.", "muted")) })
        }
        render("")
        val search = TextField().apply { promptText = "Filter shortcuts (e.g. volume, subtitles, seek)"; styleClass += "search-field" }
        search.textProperty().addListener { _, _, v -> render(v.trim()) }
        return listOf(search, vbox(10.0, label("SHORTCUTS", "section-label"), list.apply { styleClass += "card"; pad(4.0, 18.0) }))
    }
}

/** Labels for the "Preferred media" chips (top level: Settings builds its sections while it is being created). */
private val mediaLabels = mapOf("Movie" to "Movies", "TvSeries" to "TV series", "Anime" to "Anime", "AsianDrama" to "Asian dramas",
    "Cartoon" to "Cartoons", "Documentary" to "Documentaries", "Live" to "Live")
