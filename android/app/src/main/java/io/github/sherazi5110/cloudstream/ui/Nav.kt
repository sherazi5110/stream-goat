package io.github.sherazi5110.cloudstream.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import io.github.sherazi5110.cloudstream.Playable

/** The bottom bar (phone) / icon rail (TV) destinations. */
enum class Tab(val label: String) { HOME("Home"), LIVE("Live TV"), SPORTS("Sports"), SEARCH("Search"), LIBRARY("My list"), MUSIC("Music"), PODCASTS("Podcasts"), YOUTUBE("YouTube"), EXTENSIONS("Extensions"), MORE("Settings") }

/** Screens opened on top of a tab. */
sealed interface Screen {
    data class Details(val apiName: String, val url: String, val name: String, val posterUrl: String?) : Screen
    /** Finds sources for [playable]. [chooseSource]: you pick one on the sources screen; else the best one starts. */
    data class Player(
        val api: MainAPI, val response: LoadResponse, val playable: Playable, val chooseSource: Boolean = false,
        /** Starts by itself only with a source in your language; without one the sources open. */
        val languageOnly: Boolean = false,
        /** Live TV: the channel list being watched, for CH+ / CH−. */
        val channels: List<io.github.sherazi5110.cloudstream.LiveTv.Channel>? = null,
        val channel: io.github.sherazi5110.cloudstream.LiveTv.Channel? = null,
    ) : Screen
    /** A YouTube video's watch page (the video, its channel, Up next and comments). */
    data class YtWatch(val item: io.github.sherazi5110.cloudstream.yt.Yt.Item) : Screen
    /** A Live TV channel that's a YouTube, Twitch or Dailymotion channel: plays in that service's embed player. */
    data class WebPlayer(
        val channel: io.github.sherazi5110.cloudstream.LiveTv.Channel,
        val channels: List<io.github.sherazi5110.cloudstream.LiveTv.Channel> = emptyList(),
    ) : Screen
    /** "See all": one catalog of one extension, endlessly scrolling. */
    data class Catalog(val apiName: String, val sectionName: String, val title: String) : Screen
    /** A Settings section opened on its own (portrait). */
    data class SettingsPage(val section: String) : Screen
    /** Discover: browse by genre (Movies or Series, sorted by the add-on's catalogs), and the extensions' sections. */
    data object Discover : Screen
    data class Repository(val url: String, val name: String) : Screen
    /** Extensions → Add from phone: a QR code; links sent from a phone are added here. */
    data object AddFromPhone : Screen
    /** The debrid account's own files (Cloud library). */
    data object CloudLibrary : Screen
    /** Settings → Providers → Test all extensions. */
    data object ProviderTests : Screen
}

/** A tiny back stack: one per app, kept in memory (the activity survives rotation). */
object Nav {
    var tab by mutableStateOf(Tab.HOME)
    val stack = mutableStateListOf<Screen>()

    /** Text typed into Search, kept when leaving the tab. */
    var searchQuery by mutableStateOf("")
    /** The search that ran (Enter or a suggestion); typing alone only shows suggestions. */
    var searchSubmitted by mutableStateOf("")
    /** Search only this extension (Home's Search button); null searches every extension (the Search tab). */
    var searchScope by mutableStateOf<String?>(null)
    /** The extension Home shows, for Home's Search button. */
    var homeProvider: String? = null

    /** Home's Search button: searches the extension Home shows. */
    fun searchHome() {
        select(Tab.SEARCH)
        searchScope = homeProvider
    }

    /**
     * Where Back goes from Search, Extensions and Settings: the tab (and its pages) they were opened from. On phones
     * always, as they aren't in the bottom bar; elsewhere for a search opened from a page (Discover).
     */
    private val cameFrom = ArrayList<Pair<Tab, List<Screen>>>()
    private fun aside(t: Tab) = t == Tab.SEARCH || t == Tab.EXTENSIONS || t == Tab.MORE

    /** The phone layout shows (set by AppRoot). */
    internal var phone = false

    /** Live and Listen in the phone's bar reopen the page of theirs used last (also after a restart). */
    internal fun lastOf(spot: BarSpot): String? = last[spot.name] ?: runCatching { io.github.sherazi5110.cloudstream.Settings.profilePrefs.getString("bar_${spot.name}", null) }.getOrNull()
    private val last = HashMap<String, String>()
    private fun remember(t: Tab) {
        val spot = BarSpot.entries.firstOrNull { it.tabs.size > 1 && t in it.tabs } ?: return
        if (last.put(spot.name, t.name) != t.name) runCatching { io.github.sherazi5110.cloudstream.Settings.profilePrefs.edit().putString("bar_${spot.name}", t.name).apply() }
    }

    /** Searches every extension for [text] (an actor's name from the Cast row; a title from Discover, [comeBack] to it). */
    fun search(text: String, comeBack: Boolean = false) {
        val from = if (comeBack || phone) tab to stack.toList() else null
        stack.clear()
        FocusKeeper.forgetPlaces()
        select(Tab.SEARCH)
        searchScope = null
        searchQuery = text
        searchSubmitted = text
        cameFrom.clear()
        if (from != null && from.first != Tab.SEARCH) cameFrom += from
    }

    val top: Screen? get() = stack.lastOrNull()

    /** Which screen of which tab is showing: [FocusKeeper] remembers the selected item of each one you leave. */
    private fun place(): String = "${tab.name}:${stack.size}"

    fun open(to: Screen) {
        // A YouTube video kept in My list plays as one.
        val screen = if (to is Screen.Details && to.apiName == YT_LIST && to.url.startsWith("https://youtu.be/")) to.url.substringAfterLast('/').let { Screen.YtWatch(io.github.sherazi5110.cloudstream.yt.Yt.videoItem(it, to.name, "", to.posterUrl, 0)) } else to
        // Opening the same title twice in a row (double tap) shouldn't stack it.
        if (stack.lastOrNull() != screen) {
            FocusKeeper.leaving(place())
            stack.add(screen)
            io.github.sherazi5110.cloudstream.GlitchReport.step("Opened " + io.github.sherazi5110.cloudstream.GlitchReport.describe(screen))
        }
    }

    fun replace(screen: Screen) {
        if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
        stack.add(screen)
        io.github.sherazi5110.cloudstream.GlitchReport.step("Opened " + io.github.sherazi5110.cloudstream.GlitchReport.describe(screen))
    }

    /** Returns false when there is nothing to go back to (the system then leaves the app). */
    fun back(): Boolean {
        if (stack.isNotEmpty()) {
            stack.removeAt(stack.lastIndex)
            // Back where you were: the same item selected (the episode, the download, the poster you opened).
            FocusKeeper.returning(place())
            io.github.sherazi5110.cloudstream.GlitchReport.step("Back to " + io.github.sherazi5110.cloudstream.GlitchReport.describe(top))
            return true
        }
        if (aside(tab)) cameFrom.removeLastOrNull()?.let { (t, pages) ->
            tab = t; stack.addAll(pages)
            FocusKeeper.returning(place())
            return true
        }
        if (tab != Tab.HOME) {
            tab = Tab.HOME
            return true
        }
        return false
    }

    fun select(tab: Tab) {
        // The Search tab itself searches every extension (Home's Search button narrows it afterwards).
        if (tab == Tab.SEARCH) searchScope = null
        // Kids profiles have no Settings or Extensions pages unless a parent unlocks them.
        io.github.sherazi5110.cloudstream.GlitchReport.step("Tab ${tab.label}")
        if (tab == Tab.EXTENSIONS || tab == Tab.MORE) ProfileUi.guarded { go(tab) } else go(tab)
    }

    private fun go(to: Tab) {
        // Settings → Extensions → back: Settings again, then the page before it. Never round in circles.
        if (!phone || !aside(to)) cameFrom.clear()
        else if (to != tab) { cameFrom.removeAll { it.first == to }; cameFrom += tab to stack.toList() }
        stack.clear(); FocusKeeper.forgetPlaces(); tab = to
        remember(to)
    }
}
