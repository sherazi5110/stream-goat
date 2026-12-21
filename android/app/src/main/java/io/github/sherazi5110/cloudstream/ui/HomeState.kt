package io.github.sherazi5110.cloudstream.ui

import kotlinx.coroutines.withContext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.SearchResponse
import io.github.sherazi5110.cloudstream.Engine
import io.github.sherazi5110.cloudstream.Library
import io.github.sherazi5110.cloudstream.PluginManager
import io.github.sherazi5110.cloudstream.Settings
import io.github.sherazi5110.cloudstream.Titles
import io.github.sherazi5110.cloudstream.WatchEntry
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/** What Home shows: the chosen extension's catalogs (as they arrive) and Continue Watching. */
class HomeState {
    var providers by mutableStateOf<List<MainAPI>>(emptyList())
    var api by mutableStateOf<MainAPI?>(null)
    val sections = mutableStateListOf<Engine.HomeSection>()
    var loading by mutableStateOf(false)
    /** The catalogs came back empty because there's no internet connection. */
    var offline by mutableStateOf(false)
    var continueWatching by mutableStateOf<List<WatchEntry>>(emptyList())
    /** Bumped when the user edits catalogs, so Home reloads. */
    var catalogVersion by mutableStateOf(0)
    var editing by mutableStateOf(false)
    /** The banner's ring, kept while a title's page is open (Back returns to the same title in front). */
    val carousel = CarouselState()
    /** Home's scroll position (phone and wide layouts), kept while a title's page is open. */
    val phoneList = androidx.compose.foundation.lazy.LazyListState()
    val wideList = androidx.compose.foundation.lazy.LazyListState()
    /** What the catalogs on screen were loaded for: coming back to Home with the same doesn't load them again. */
    internal var loadedFor: Any? = null

    /**
     * Banner titles: 10 picked at random from all of the extension's rows, once three rows (or all of them) have
     * loaded, then kept until Home loads again. Until then, the first row's first titles.
     */
    val featured: List<SearchResponse> get() = picked.takeIf { it.isNotEmpty() }
        ?: sections.firstOrNull()?.list?.list.orEmpty().filterNot { io.github.sherazi5110.cloudstream.Hidden.isHidden(it.url) }.take(6)
    private var picked by mutableStateOf<List<SearchResponse>>(emptyList())

    private fun pickFeatured() {
        picked = sections.flatMap { it.list.list }.distinctBy { it.url }
            .filterNot { io.github.sherazi5110.cloudstream.Hidden.isHidden(it.url) || it.posterUrl.isNullOrBlank() }
            .shuffled().take(10)
    }

    /** Extensions already checked for a newer copy after their Home failed (once per run). */
    private val repaired = mutableSetOf<String>()

    private var job: kotlinx.coroutines.Job? = null
    private var loadingFor: Any? = null

    /**
     * Loads Home's rows for the chosen extension, once: the loading runs on its own (not on the screen), so opening a
     * title while slow rows are still coming and going back doesn't start again from an empty page at the top.
     */
    fun load() {
        val api = api ?: run { sections.clear(); return }
        val key = listOf(api.name, catalogVersion, io.github.sherazi5110.cloudstream.ContentFilter.nsfwAllowed)
        if (loadingFor == key && (job?.isActive == true || sections.isNotEmpty())) return
        loadingFor = key
        job?.cancel()
        sections.clear()
        picked = emptyList()
        Nav.homeProvider = api.name
        // Next start, this extension loads before the others so Home shows sooner (as in the official app).
        api.sourcePlugin?.let { if (it != Settings.homePluginFile) Settings.homePluginFile = it }
        loading = true
        offline = false
        job = io.github.sherazi5110.cloudstream.App.scope.launch(kotlinx.coroutines.Dispatchers.Main) {
            Engine.home(listOf(api)).collect { section ->
                val i = sections.indexOfFirst { it.order > section.order }.let { if (it == -1) sections.size else it }
                sections.add(i, section)
                if (picked.isEmpty() && sections.size >= 3) pickFeatured()
            }
            loading = false
            if (picked.isEmpty()) pickFeatured()
            offline = sections.isEmpty() && !io.github.sherazi5110.cloudstream.App.online()
            if (sections.isEmpty()) loadingFor = null
            // Nothing loaded while online: the extension may have been replaced or fixed in its repository. Get the
            // newer copy (once per run) and load Home again with it.
            if (sections.isEmpty() && !offline && repaired.add(api.name)) {
                val fixed = withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { PluginManager.repair(api) }.getOrDefault(false) }
                if (fixed) {
                    io.github.sherazi5110.cloudstream.App.toast("${api.name.trim()} had stopped working: updated it from its repository")
                    // The new copy of the extension, not the old one still held here.
                    Engine.provider(api.name)?.let { this@HomeState.api = it }
                    loadingFor = null
                    catalogVersion++
                }
            }
        }
    }

    /** Home shows another extension only until the last-used one has loaded. */
    var standIn = false

    fun choose(api: MainAPI) {
        standIn = false
        Settings.lastHomeProvider = api.name
        this.api = api
    }
}

/**
 * One Home for the app's whole run: opening a title and coming back shows Home as it was (same catalogs, same
 * place) instead of loading everything again and starting at the top.
 */
private val sharedHome by lazy {
    HomeState().also { state ->
        // Listened to for the app's whole run (not only while Home is on screen), so a profile switch or a catalog
        // edit made elsewhere still reloads Home.
        io.github.sherazi5110.cloudstream.Catalogs.onChange { state.catalogVersion++ }
        io.github.sherazi5110.cloudstream.Profiles.onChange {
            state.continueWatching = Library.continueWatching()
            state.catalogVersion++
        }
    }
}

/** Home's state, for the phone remote (which extension Home shows). */
internal val homeState: HomeState get() = sharedHome

@Composable
fun rememberHomeState(): HomeState {
    val state = remember { sharedHome }
    val version by PluginManager.version.collectAsState()
    LaunchedEffect(version) {
        state.providers = Engine.providers().filter { it.hasMainPage }.let(::pinnedFirst)
        val list = state.providers
        val last = Settings.lastHomeProvider
        // Extensions load one after another at start: until the one you used last has loaded, Home shows another
        // (picked for you); as soon as yours arrives, Home switches to it (TVs load slower and kept the stand-in).
        val remembered = last?.let { n -> list.firstOrNull { it.name == n } }
        if (state.standIn && remembered != null && state.api?.name != last) { state.api = remembered; state.standIn = false }
        val keep = state.api?.name ?: last
        // The same extension stays the same: replacing it with a new copy used to load Home again.
        if (state.api == null || list.none { it.name == state.api?.name }) {
            state.api = list.firstOrNull { it.name == keep } ?: list.firstOrNull()
            state.standIn = last != null && state.api?.name != last
        }
    }
    LaunchedEffect(state.api?.name, state.catalogVersion) { state.load() }
    DisposableEffect(Unit) {
        state.continueWatching = Library.continueWatching()
        val off = Library.onChange { state.continueWatching = Library.continueWatching() }
        onDispose { off() }
    }
    return state
}

/** Loads a title's page in the background (for the banner's backdrop and plot); null until it arrives. */
@Composable
fun rememberDetails(apiName: String?, url: String?): LoadResponse? {
    var response by remember(apiName, url) {
        mutableStateOf(apiName?.let { Engine.provider(it) }?.let { api -> url?.let { Titles.cached(api, it) } })
    }
    LaunchedEffect(apiName, url) {
        if (response != null || apiName == null || url == null) return@LaunchedEffect
        val api = Engine.provider(apiName) ?: return@LaunchedEffect
        response = runCatching { Titles.load(api, url) }.getOrNull()
    }
    return response
}

/** Opens a title page. */
fun openTitle(item: SearchResponse) {
    // A title from Discover or a list (WeTrakr, MDBList) has no sources of its own: search every extension for it.
    // With an IMDb/TMDB id it opens its own page (Play searches every extension for its sources); without, a search.
    if (item is io.github.sherazi5110.cloudstream.Discover.Title && !io.github.sherazi5110.cloudstream.DiscoverApi.canOpen(item.url))
        return Nav.search(item.searchName ?: item.name, comeBack = Nav.stack.isNotEmpty())
    Nav.open(Screen.Details(item.apiName, item.url, item.name, item.posterUrl))
}

fun openTitle(e: WatchEntry) = Nav.open(Screen.Details(e.apiName, e.url, e.name, e.posterUrl))

/** "75 min left" / "S1 E2 · 43 min left". */
fun WatchEntry.leftText(): String {
    val left = ((duration - position) / 60).toInt().coerceAtLeast(1)
    return listOfNotNull(episodeLabel?.substringBefore(" · ")?.takeIf { it.isNotBlank() && it != name }, "$left min left").joinToString(" · ")
}

/** Pinned extensions first (in the order they were pinned), then the rest by name. */
internal fun pinnedFirst(list: List<MainAPI>): List<MainAPI> {
    val pins = Settings.pinnedProviders
    return list.filter { it.name in pins }.sortedBy { pins.indexOf(it.name) } + list.filter { it.name !in pins }
}

/** Pins [api] to the top of Home's extension picker, or unpins it. */
fun HomeState.togglePin(api: MainAPI) {
    val pins = Settings.pinnedProviders
    Settings.pinnedProviders = if (api.name in pins) pins - api.name else pins + api.name
    providers = pinnedFirst(providers)
}

/** Opens Home on [api] (one of Your websites, chosen in Extensions): its rows show, as an extension's do. */
fun openOnHome(api: MainAPI) {
    if (sharedHome.providers.none { it.name == api.name }) sharedHome.providers = Engine.providers().filter { it.hasMainPage }.let(::pinnedFirst)
    sharedHome.choose(api)
    Nav.tab = Tab.HOME
}
