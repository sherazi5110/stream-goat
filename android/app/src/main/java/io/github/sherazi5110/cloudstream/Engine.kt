package io.github.sherazi5110.cloudstream

import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.first
import com.lagradost.cloudstream3.APIHolder
import com.lagradost.cloudstream3.AnimeLoadResponse
import com.lagradost.cloudstream3.HomePageList
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LiveStreamLoadResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageData
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.MovieLoadResponse
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TorrentLoadResponse
import com.lagradost.cloudstream3.TvSeriesLoadResponse
import com.lagradost.cloudstream3.utils.ExtractorLink
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import com.lagradost.cloudstream3.TvType
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/** Something the user can press play on: a movie, or one episode of a series. */
data class Playable(
    val label: String,
    val data: String,
    val season: Int? = null,
    val episode: Int? = null,
    val name: String? = null,
    val posterUrl: String? = null,
    val description: String? = null,
    val dub: String? = null,
)

data class Links(val links: List<ExtractorLink>, val subtitles: List<SubtitleFile>)

sealed interface LinkEvent {
    data class Link(val link: ExtractorLink) : LinkEvent
    data class Subtitle(val subtitle: SubtitleFile) : LinkEvent
    data class Done(val error: Throwable?, val timedOut: Boolean) : LinkEvent
}

data class SearchBatch(val api: MainAPI, val results: List<SearchResponse>, val error: Throwable?)

/**
 * The provider call sequence the Android UI drives through APIRepository:
 * getMainPage / search -> load -> loadLinks. Everything streams: results reach the
 * UI as each provider, section or extractor finishes, and slow ones never block fast ones.
 */
object Engine {
    private val threads = AtomicInteger()

    /**
     * Extension code runs on its own pool so a misbehaving extension cannot starve the UI or IO. Its threads run
     * a little below normal priority, so the screen stays smooth while extensions parse pages.
     */
    val dispatcher = Executors.newFixedThreadPool(64) { r ->
        Thread({ runCatching { android.os.Process.setThreadPriority(EXTENSION_PRIORITY) }; r.run() },
            "extension-${threads.incrementAndGet()}").apply { isDaemon = true }
    }.asCoroutineDispatcher()

    /** Slightly below normal (0); 10 would be "background". */
    const val EXTENSION_PRIORITY = 3

    private const val DEFAULT_TIMEOUT = 45_000L

    /** Sorted by name: extensions load in parallel, so registration order isn't stable. */
    /** Extensions and Stremio add-ons the current profile may use: a kids profile sees only its allowed ones. */
    fun providers(): List<MainAPI> = allProviders().filter { ContentFilter.allows(it) }

    /** Every loaded extension and add-on, whatever the profile. */
    fun allProviders(): List<MainAPI> = (loadedExtensions() + StremioAddons.apis() + ListSources.apis())
        .onEach { SiteOverrides.apply(it) }
        // By name, ignoring leading flags and symbols ("🇮🇳 ⚡Cricify Live Events" goes under C, not after Z).
        .sortedBy { a -> a.name.dropWhile { !it.isLetterOrDigit() }.lowercase() }

    /**
     * A copy of the loaded extensions. Extensions register themselves from their own threads while others read the
     * list (Home, Search), and not every writer takes the list's lock: copying it all at once then crashed with
     * ConcurrentModificationException. This copies item by item and never throws.
     */
    fun loadedExtensions(): List<MainAPI> {
        val list = APIHolder.allProviders
        repeat(3) {
            runCatching { return list.withLock { ArrayList(list) } }
            Thread.yield()
        }
        val out = ArrayList<MainAPI>(list.size + 8)
        var i = 0
        while (true) {
            val item = runCatching { list.getOrNull(i) }.getOrNull() ?: if (i >= runCatching { list.size }.getOrDefault(0)) break else null
            if (item != null) out += item
            i++
        }
        return out.distinct()
    }

    fun provider(name: String): MainAPI? = providers().firstOrNull { it.name.equals(name, ignoreCase = true) }

    private fun log(api: MainAPI, what: String, t: Throwable) {
        if (t !is CancellationException) android.util.Log.w(api.name, "$what failed: $t")
    }

    /** Home sections in mainPage order; each one is emitted with its index as soon as it loads. */
    /** One loaded home row. [order] sorts rows: provider position, then the user's catalog order. */
    data class HomeSection(val order: Int, val api: MainAPI, val section: MainPageData, val list: HomePageList)

    /**
     * Home rows for [apis] (one, or several for the combined feed), using each extension's
     * enabled catalogs in the user's order. Rows arrive as soon as each catalog loads.
     */
    fun home(apis: List<MainAPI>): Flow<HomeSection> = channelFlow {
        apis.forEachIndexed { p, api ->
            Catalogs.enabled(api).forEachIndexed { position, entry ->
                // An adult catalog ("Hentai", "18+"…) of an ordinary extension: not loaded with adult content off.
                if (!ContentFilter.nsfwAllowed && AdultTitles.adultSection(entry.section.name)) return@forEachIndexed
                launch(dispatcher) {
                    val response = homePage(api, entry.section, 1)
                    // Titles came, but adult content is off and they were all hidden: Home says so instead of "nothing came".
                    if (!ContentFilter.nsfwAllowed && response != null && response.items.any { it.list.isNotEmpty() } &&
                        response.items.all { r -> ContentFilter.filter(r.list).isEmpty() || AdultTitles.adultSection(r.name) })
                        homeErrors[api.name] = "its titles look like adult content, which stays hidden while adult content is off (Settings → Profiles → Adult content)"
                    response?.items?.map { it.copy(list = ContentFilter.filter(it.list)) }
                        ?.map { it.copy(list = withoutAdultAnime(it.name, it.list)) }
                        ?.filter { it.list.isNotEmpty() && (ContentFilter.nsfwAllowed || !AdultTitles.adultSection(it.name)) }?.forEachIndexed { i, list ->
                        send(HomeSection(p * 1_000_000 + position * 100 + i, api, entry.section, list))
                    }
                }
            }
        }
    }

    suspend fun homePage(api: MainAPI, section: MainPageData, page: Int): HomePageResponse? = withContext(dispatcher) {
        try {
            withTimeoutOrNull(api.getMainPageTimeoutMs ?: DEFAULT_TIMEOUT) {
                api.getMainPage(page, MainPageRequest(section.name, section.data, section.horizontalImages))
            } ?: null.also { homeErrors[api.name] = "\"${section.name}\" didn't answer in time" }
        } catch (t: Throwable) {
            log(api, "home '${section.name}'", t)
            if (t !is CancellationException) homeErrors[api.name] = "\"${section.name}\": ${t.message ?: t.javaClass.simpleName}".take(200)
            null
        }
    }

    /** The last thing that went wrong loading an extension's Home (shown when Home stays empty). */
    val homeErrors = java.util.concurrent.ConcurrentHashMap<String, String>()

    private val animeRow = Regex("japan|anime|animation|donghua|china|chinese|korea|hentai|ova|manga", RegexOption.IGNORE_CASE)
    private val animeTypes = setOf(TvType.Anime, TvType.AnimeMovie, TvType.OVA)

    /**
     * Adult content off: titles checked on TMDB (adult films and anime, every title, fast) and, for anime and titles
     * that read as Japanese, on AniList and MyAnimeList, before they show (Home rows, View all, Search). Answers are
     * kept on the device; a title whose checks don't answer in time is let through.
     */
    /** Adult checks already answered (title key → adult), and the ones still running. */
    private val adultAnswers = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    private val adultRunning = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.Deferred<Unit>>()

    /**
     * Rows wait for these checks at most [waitMs] (2.5 s), so Home isn't held up by slow lookups: a title not answered
     * by then shows, its check carries on and is kept, and it is hidden the next time the row loads.
     */
    suspend fun withoutAdultAnime(rowName: String, items: List<SearchResponse>, waitMs: Long = 2_500): List<SearchResponse> {
        if (ContentFilter.nsfwAllowed || items.isEmpty()) return items
        val wholeRow = animeRow.containsMatchIn(rowName)
        if (adultAnswers.size > 20_000) adultAnswers.clear()
        val keys = items.map { item ->
            val anime = wholeRow || item.type in animeTypes || AdultTitles.romaji(item.name)
            val key = (if (anime) "a:" else "t:") + item.name
            if (!adultAnswers.containsKey(key)) adultRunning.getOrPut(key) {
                App.scope.async(Dispatchers.IO) {
                    try {
                        val adult = withTimeoutOrNull(20_000) {
                            Metadata.adultOnTmdb(item.name) ||
                                (anime && Metadata.anilist && (Metadata.adultOnAniList(item) || Metadata.adultOnMal(item.name)))
                        }
                        if (adult != null) adultAnswers[key] = adult
                    } catch (_: Throwable) {
                    } finally { adultRunning.remove(key) }
                }
            }
            key
        }
        withTimeoutOrNull(waitMs) { keys.mapNotNull { adultRunning[it] }.awaitAll() }
        return items.filterIndexed { i, _ -> adultAnswers[keys[i]] != true }
    }

    /**
     * Extensions whose search refused this session (ErrorLoadingException, e.g. a login window that was closed):
     * left out of searches across all extensions until the app restarts, so the window doesn't open again on every
     * search. Searching that extension alone still asks it.
     */
    private val refusedSearch = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /** One batch per provider, in completion order. */
    fun search(query: String, apis: List<MainAPI> = providers().filter { it !is WeTrakrApi && it !is MdbListApi && it !is DiscoverApi && it !is LocalApi }): Flow<SearchBatch> = channelFlow {
        val many = apis.size > 1
        if (!many) apis.forEach { refusedSearch.remove(it.name) }
        apis.filter { !many || it.name !in refusedSearch }.forEach { api ->
            launch(dispatcher) {
                val batch = try {
                    val results = withTimeout(api.searchTimeoutMs ?: DEFAULT_TIMEOUT) { api.search(query, 1)?.items.orEmpty() }.let(ContentFilter::filter)
                        .let { withoutAdultAnime(query, it) }
                    SearchBatch(api, results, null)
                } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                    log(api, "search", e); SearchBatch(api, emptyList(), e)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e // The search was left: stop, don't keep working.
                } catch (t: Throwable) {
                    log(api, "search", t)
                    if (many && t is com.lagradost.cloudstream3.ErrorLoadingException) refusedSearch += api.name
                    SearchBatch(api, emptyList(), t)
                }
                send(batch)
            }
        }
    }

    suspend fun load(api: MainAPI, url: String): LoadResponse? = withContext(dispatcher) {
        withTimeout(api.loadTimeoutMs ?: DEFAULT_TIMEOUT) { api.load(url) }
    }

    fun playables(response: LoadResponse): List<Playable> = when (response) {
        is MovieLoadResponse -> listOf(Playable(response.name, response.dataUrl))
        is LiveStreamLoadResponse -> listOf(Playable(response.name, response.dataUrl))
        is TorrentLoadResponse -> listOfNotNull(response.magnet ?: response.torrent).map { Playable(response.name, it) }
        is TvSeriesLoadResponse -> response.episodes.map { it.toPlayable(null) }
        is AnimeLoadResponse -> response.episodes.flatMap { (dub, eps) -> eps.map { it.toPlayable(dub.name) } }
        else -> emptyList()
    }

    private fun com.lagradost.cloudstream3.Episode.toPlayable(dub: String?): Playable {
        val code = listOfNotNull(season?.let { "S$it" }, episode?.let { "E$it" }).joinToString("")
        val label = listOf(code, name ?: "").filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "Episode" }
        return Playable(label, data, season, episode, name, posterUrl, description, dub)
    }

    /**
     * Streams links and subtitles as the extension reports them. The call is bounded by
     * the extension's own loadLinksTimeoutMs or the user's setting; links found before
     * the deadline are kept, which is how the Android player behaves too.
     */
    /**
     * One search for an episode's sources, shared by everyone who asks for them: the player, the search started
     * when the title's page opened ([prefetch]) and the download chooser read the same results. A complete search
     * is kept for [CACHE_MS] (like the official app's 20-minute link cache), so playing the same episode again
     * starts at once.
     */
    private class Session(val started: Long) {
        val events: MutableList<LinkEvent> = java.util.Collections.synchronizedList(mutableListOf())
        val updates = kotlinx.coroutines.flow.MutableStateFlow(0)
        @Volatile var done = false
        /** Finished without an error or a timeout, with sources: worth keeping. */
        @Volatile var complete = false
        var job: Job? = null
    }

    private const val CACHE_MS = 20 * 60_000L
    private val sessions = java.util.concurrent.ConcurrentHashMap<String, Session>()
    private val sessionScope = CoroutineScope(SupervisorJob() + dispatcher)

    private fun key(api: MainAPI, data: String) = api.name + "\u0000" + data

    /** Memory is short: forget finished source searches (they run again when needed). */
    fun trimSessions() = synchronized(sessions) { sessions.entries.removeIf { (_, s) -> s.done } }

    private fun session(api: MainAPI, data: String): Session = synchronized(sessions) {
        val now = System.currentTimeMillis()
        sessions.entries.removeIf { (_, s) -> s.done && now - s.started > CACHE_MS }
        sessions[key(api, data)]?.let { s -> if (!s.done || s.complete) return s }
        val s = Session(now)
        sessions[key(api, data)] = s
        fun add(e: LinkEvent) { s.events += e; s.updates.update { it + 1 } }
        s.job = sessionScope.launch {
            var error: Throwable? = null
            var found = 0
            val timeout = api.loadLinksTimeoutMs ?: (Settings.sourcesTimeoutSeconds * 1000L)
            val finished = try {
                withTimeoutOrNull(timeout) {
                    api.loadLinks(data, false, { add(LinkEvent.Subtitle(it)) }, { found++; add(LinkEvent.Link(it)) })
                    true
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                log(api, "loadLinks", t)
                error = t
                true
            }
            s.complete = error == null && finished != null && found > 0
            s.done = true
            add(LinkEvent.Done(error, timedOut = finished == null))
        }
        s
    }

    /** Starts finding an episode's sources in the background (when its title page opens), if that isn't done yet. */
    fun prefetch(api: MainAPI, data: String) {
        if (Settings.prepareSources) session(api, data)
    }

    /** Whether an episode's sources are already known (cached or being found), so playing it starts sooner. */
    fun cached(api: MainAPI, data: String): Boolean = sessions[key(api, data)]?.let { it.complete } == true

    /** How long ago an episode's cached sources were found (ms), or null when none are cached. */
    fun cachedAgeMs(api: MainAPI, data: String): Long? = sessions[key(api, data)]?.takeIf { it.complete }?.let { System.currentTimeMillis() - it.started }

    /** Forgets an episode's cached sources (they all failed: probably expired), so the next search asks again. */
    fun forget(api: MainAPI, data: String) {
        synchronized(sessions) { sessions.remove(key(api, data)) }
    }

    fun links(api: MainAPI, data: String): Flow<LinkEvent> = channelFlow {
        // A downloaded copy plays first (and works offline).
        Downloads.localFile(api.name, data)?.let { send(LinkEvent.Link(OfflineApi.local(it, Downloads.get(api.name, data)?.audioFile))) }
            // Still downloading: watch it now; the download carries on.
            ?: Downloads.playableEarly(api.name, data)?.let { send(LinkEvent.Link(OfflineApi.early(it))) }
        val s = session(api, data)
        var i = 0
        s.updates.first {
            while (true) {
                val e = synchronized(s.events) { s.events.getOrNull(i) } ?: break
                i++
                send(e)
                if (e is LinkEvent.Done) return@first true
            }
            false
        }
    }

    /** Collects everything at once.*/
    suspend fun allLinks(api: MainAPI, data: String): Links {
        val links = mutableListOf<ExtractorLink>()
        val subtitles = mutableListOf<SubtitleFile>()
        links(api, data).collect {
            when (it) {
                is LinkEvent.Link -> links += it.link
                is LinkEvent.Subtitle -> subtitles += it.subtitle
                is LinkEvent.Done -> Unit
            }
        }
        return Links(rank(links.distinctBy { it.url }), subtitles.distinctBy { it.url })
    }

    /** "hi" → "Hindi", "ja" → "Japanese"; a name stays a name. */
    fun languageName(code: String): String =
        if (code.length in 2..3) java.util.Locale(code).getDisplayLanguage(java.util.Locale.ENGLISH).ifBlank { code } else code.replaceFirstChar { it.uppercase() }

    /**
     * Best first, by Settings → Player → Language, quality and subtitles: the sources in your first language, then your
     * second…; among those the quality you chose, then the next ones below it, then higher ones.
     */
    fun rank(links: List<ExtractorLink>): List<ExtractorLink> = rank(links, Settings.audioLanguage, Settings.preferredQuality)

    internal fun rank(links: List<ExtractorLink>, languages: String, quality: Int): List<ExtractorLink> {
        val preferred = quality.takeIf { it > 0 } ?: Int.MAX_VALUE
        val wanted = Preferred.languages(languages)
        // Worked out once per source, not at every comparison.
        val places = links.associate { it.url to languagePlace(it, wanted) }
        fun height(l: ExtractorLink) = Preferred.height(l.name, l.quality)
        return links.sortedWith(compareBy<ExtractorLink> { if (it.source == OfflineApi.SOURCE) 0 else 1 }
            .thenBy { places[it.url] ?: 0 }
            .thenBy { if (height(it) <= preferred) 0 else 1 }
            .thenByDescending { if (height(it) <= preferred) height(it) else -height(it) })
    }

    private fun languagePlace(l: ExtractorLink, wanted: List<String>) = if (wanted.isEmpty()) 0 else
        Preferred.place(l.name + " " + l.source, io.github.sherazi5110.cloudstream.ui.SourceFilters.tags(l.name + " " + l.source, 0), wanted)

    /** The name says one of your languages (Settings → Player). */
    fun inYourLanguage(l: ExtractorLink): Boolean = Preferred.languages(Settings.audioLanguage).let { it.isNotEmpty() && languagePlace(l, it) < it.size }
}
