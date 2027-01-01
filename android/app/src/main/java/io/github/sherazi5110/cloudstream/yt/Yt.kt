package io.github.sherazi5110.cloudstream.yt

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.liskovsoft.mediaserviceinterfaces.ServiceManager
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem
import com.liskovsoft.sharedutils.prefs.GlobalPreferences
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager
import io.reactivex.rxjava3.core.Observable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.rx3.awaitFirstOrNull
import kotlinx.coroutines.rx3.asFlow
import kotlinx.coroutines.withContext

/**
 * The YouTube engine of the YouTube and Music tabs: MeeTube's fork of SmartTube's MediaServiceCore (MIT). It talks to
 * YouTube the way YouTube's TV app does: sign in with a code at youtube.com/activate, your Home feed, subscriptions,
 * history and playlists, and playable streams without ads. One Google account for both tabs.
 */
object Yt {
    /** A video, channel or playlist as the tabs show it. */
    data class Item(
        val videoId: String?, val title: String, val subtitle: String, val thumbnail: String?, val durationMs: Long,
        val live: Boolean, val shorts: Boolean, val channelId: String?, val playlistId: String?, val type: Int,
        val badge: String?, val watched: Int, val raw: MediaItem,
    ) {
        val isVideo get() = videoId != null && type != MediaItem.TYPE_CHANNEL && type != MediaItem.TYPE_PLAYLIST
        val isChannel get() = type == MediaItem.TYPE_CHANNEL || (videoId == null && channelId != null && playlistId == null)
        val isPlaylist get() = type == MediaItem.TYPE_PLAYLIST || (videoId == null && playlistId != null)
    }

    /** A row (or a whole page) of items; [more] loads its next page. */
    data class Row(val title: String, val items: List<Item>, val raw: MediaGroup?)

    @Volatile private var ready = false
    var signedIn by mutableStateOf(false)
        private set
    var accountName by mutableStateOf<String?>(null)
        private set
    var accountAvatar by mutableStateOf<String?>(null)
        private set
    /** Goes up when the account changes (signed in, out or switched): pages load again with it. */
    var accountVersion by mutableStateOf(0)
        private set

    /** Signed in on the web (Google's own page, its youtube.com cookies): YouTube Music's Home and library are yours. */
    var webSignedIn by mutableStateOf(false)
        private set

    fun init(context: Context) {
        if (ready) return
        // The engine works with RxJava: a request that fails after its screen stopped listening (you left the page)
        // has nowhere to report, and RxJava then ends the app. Those are logged instead, as MeeTube does.
        runCatching {
            if (io.reactivex.rxjava3.plugins.RxJavaPlugins.getErrorHandler() == null) io.reactivex.rxjava3.plugins.RxJavaPlugins.setErrorHandler { e ->
                android.util.Log.w("yt", "late engine error: ${(if (e is io.reactivex.rxjava3.exceptions.UndeliverableException) e.cause else e)}")
            }
        }
        // InnerTube over HTTP/2 (MeeTube): its pings keep a mobile network's connection alive; over HTTP/1.1 a reused
        // dead connection stalled a request 7–8 s. Has to run before the engine builds its client.
        runCatching { com.liskovsoft.sharedutils.okhttp.OkHttpManager.setPreferHttp2(true) }
        GlobalPreferences.instance(context.applicationContext)
        configureForPhones()
        // The web sign-in's cookies live in the WebView's cookie store (as in MeeTube); the engine reads them from it.
        com.liskovsoft.youtubeapi.web.WebSession.cookieStore = object : com.liskovsoft.youtubeapi.web.CookieStore {
            override fun get(url: String): String? = android.webkit.CookieManager.getInstance().getCookie(url)
            override fun put(url: String, setCookie: String) {
                android.webkit.CookieManager.getInstance().apply { setCookie(url, setCookie); flush() }
            }
        }
        ready = true
        refreshAccount()
    }

    /**
     * The engine's phone setup, as MeeTube sets it at start: streams come first from YouTube clients whose links play
     * without a PO token (VisionOS, Android VR…), in MeeTube's measured order, with its answers to YouTube's walls.
     * Without it the engine used its old TV order, and YouTube refused those links (403) for videos and songs.
     */
    private fun configureForPhones() {
        val v = com.liskovsoft.youtubeapi.videoinfo.V2.VideoInfoService::class.java
        fun on(name: String, value: Boolean = true) =
            runCatching { v.getMethod(name, Boolean::class.javaPrimitiveType).invoke(null, value) }
                .onFailure { android.util.Log.w("yt", "engine setting $name: $it") }
        on("setPreferNoPotClient")
        runCatching { com.liskovsoft.youtubeapi.videoinfo.models.VodDelivery.setHlsEnabled(true) }
        on("setKidsChannelHintEnabled"); on("setLiveCardHintEnabled"); on("setEmbedRerollEnabled")
        on("setFoldHlsChallenge"); on("setKeepSigRuntimeAlive")
        on("setPreferDashManifestForLive"); on("setSkipLiveDashInfoWithManifest")
        on("setWallMemoryEnabled"); on("setVodVrLateEnabled"); on("setPlaybackRerollEnabled"); on("setPlaybackKeepEnabled")
    }

    /**
     * YouTube refused a stream (403): routine, as MeeTube treats it. The route that served it is benched and the
     * engine asks for fresh links from another client (never the same link again).
     */
    fun afterRefusedStream(videoId: String?) {
        runCatching {
            val vis = com.liskovsoft.youtubeapi.videoinfo.V2.VideoInfoService.instance()
            runCatching { vis.javaClass.getMethod("anchorRouteToVideo", String::class.java).invoke(vis, videoId) }
            vis.markCurrentPlaybackRouteForbidden()
        }
        runCatching { service.applyNoPlaybackFix() }
    }

    /** Checks the web sign-in (off the main thread: the cookie store may load the WebView). */
    fun refreshWebAccount() {
        val now = runCatching { com.liskovsoft.youtubeapi.web.WebSession.isSignedIn() }.getOrDefault(false)
        if (now != webSignedIn) { webSignedIn = now; accountVersion++ }
    }

    fun webSignOut() {
        android.webkit.CookieManager.getInstance().apply {
            removeAllCookies { flush(); refreshWebAccount() }
        }
    }

    val service: ServiceManager get() = YouTubeServiceManager.instance()

    fun refreshAccount() {
        val s = runCatching { service.signInService }.getOrNull() ?: return
        signedIn = runCatching { s.isSigned }.getOrDefault(false)
        val a = runCatching { s.selectedAccount }.getOrNull()
        val before = accountName to signedIn
        accountName = a?.name?.takeIf { signedIn }
        accountAvatar = a?.avatarImageUrl?.takeIf { signedIn }
        if (before != (accountName to signedIn)) {
            // The engine's cached pages were for the old account.
            runCatching { service.invalidateCache() }
            accountVersion++
        }
    }

    /** Sign-in: emits the code to enter at youtube.com/activate; completes once you've entered it. */
    fun signIn(): Flow<String> = service.signInService.signInObserve().asFlow().flowOn(Dispatchers.IO)

    suspend fun signOut() = withContext(Dispatchers.IO) {
        runCatching { service.signInService.selectedAccount?.let { service.signInService.removeAccount(it) } }
        runCatching { service.invalidateCache() }
        refreshAccount()
    }

    // ---------- feeds ----------

    private val content get() = service.contentService

    fun item(m: MediaItem) = Item(
        videoId = m.videoId, title = m.title.orEmpty(), subtitle = m.secondTitle?.toString().orEmpty(),
        thumbnail = m.cardImageUrl, durationMs = m.durationMs, live = m.isLive, shorts = m.isShorts,
        channelId = m.channelId, playlistId = m.playlistId, type = m.type, badge = m.badgeText, watched = m.percentWatched, raw = m,
    )

    /** A video known only by its id (a Music song's video, opened in the YouTube player). */
    fun videoItem(id: String, title: String, channel: String, thumbnail: String?, durationMs: Long): Item {
        val m = com.liskovsoft.youtubeapi.service.data.YouTubeMediaItem().apply {
            videoId = id; this.title = title; secondTitle = channel; cardImageUrl = thumbnail
        }
        return item(m).copy(durationMs = durationMs, type = MediaItem.TYPE_VIDEO)
    }

    fun row(g: MediaGroup?) = Row(g?.title.orEmpty(), g?.mediaItems.orEmpty().map(::item), g)

    /** Rows that arrive bit by bit (Home, search, a channel): each value is the whole list so far. */
    private fun rows(o: Observable<List<MediaGroup>>): Flow<List<Row>> {
        val seen = mutableListOf<MediaGroup>()
        return o.asFlow().flowOn(Dispatchers.IO).let { f ->
            kotlinx.coroutines.flow.flow { f.collect { batch -> seen += batch; emit(seen.map(::row).filter { it.items.isNotEmpty() }) } }
        }
    }

    fun home() = rows(content.homeObserve)
    fun search(q: String) = rows(content.getSearchObserve(q))
    /**
     * A channel's page, a row for each of its tabs and playlists. Asked for by the channel's id: a video's own record
     * (how the page is usually opened) has none, or the video's settings with it, and YouTube then sent nothing.
     */
    fun channel(item: Item): Flow<List<Row>> = kotlinx.coroutines.flow.flow {
        val id = item.channelId?.takeIf { it.isNotBlank() } ?: item.raw.channelId?.takeIf { it.isNotBlank() }
        val own = item.raw.videoId == null && item.raw.channelId == id
        var any = false
        var wrong: Throwable? = null
        suspend fun from(o: Observable<List<MediaGroup>>) {
            if (any) return
            try { rows(o).collect { if (it.isNotEmpty()) { any = true; emit(it) } } }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { if (!any) wrong = e else android.util.Log.w("yt", "channel: $e") }
        }
        // Its own record first when it says more than the id (YouTube Music's special channels).
        if (own && item.raw.params != null) from(content.getChannelObserve(item.raw))
        if (id != null) from(content.getChannelObserve(id))
        // Your subscriptions can name a channel only by the address of its page.
        item.raw.reloadPageKey?.takeIf { !any && own && it.isNotBlank() }?.let { key -> from(content.getGroupObserve(key).map { g -> listOf(g) }) }
        // Last: the public feed of its newest videos.
        if (id != null && id.startsWith("UC")) from(content.getRssFeedObserve(id).map { g -> listOf(g) })
        if (!any) wrong?.let { throw it }
    }
    fun music() = rows(content.musicObserve)
    fun trending() = rows(content.trendingObserve)
    fun live() = rows(content.liveObserve)
    fun news() = rows(content.newsObserve)
    fun gaming() = rows(content.gamingObserve)
    fun sports() = rows(content.sportsObserve)

    /** Refresh: the engine's kept pages are dropped, so Home comes again with new recommendations. */
    fun forgetPages() { runCatching { service.invalidateCache() } }

    private suspend fun one(o: Observable<MediaGroup>): Row = withContext(Dispatchers.IO) { row(o.awaitFirstOrNull()) }
    suspend fun shorts() = one(content.shortsObserve)
    suspend fun subscriptions() = one(content.subscriptionsObserve)
    suspend fun history() = one(content.historyObserve)
    /** Forgets what the account has watched, at YouTube. */
    suspend fun clearHistory() = withContext(Dispatchers.IO) { content.clearHistory() }
    suspend fun playlists() = one(content.playlistsObserve)
    /** A playlist's (or channel section's) videos; failing that, by its reload key (as MeeTube does). */
    suspend fun open(item: Item): Row = withContext(Dispatchers.IO) {
        val direct = runCatching { content.getGroupObserve(item.raw).awaitFirstOrNull() }.getOrNull()?.let(::row)?.takeIf { it.items.isNotEmpty() }
        direct ?: item.raw.reloadPageKey?.takeIf { it.isNotBlank() }?.let { key ->
            runCatching { content.getGroupObserve(key).awaitFirstOrNull() }.getOrNull()?.let(::row)?.takeIf { it.items.isNotEmpty() }
        } ?: error("YouTube didn't send this playlist")
    }
    suspend fun suggestions(q: String): List<String> = withContext(Dispatchers.IO) { content.getSearchTagsObserve(q).awaitFirstOrNull().orEmpty() }

    /** The next page of [row] (null when there's no more). */
    suspend fun more(row: Row): Row? = withContext(Dispatchers.IO) {
        val g = row.raw ?: return@withContext null
        content.continueGroupObserve(g).awaitFirstOrNull()?.let(::row)?.takeIf { it.items.isNotEmpty() }
    }

    // ---------- playing ----------

    /** Videos like [videoId] (the player's "Up next"). */
    suspend fun related(videoId: String): List<Item> = withContext(Dispatchers.IO) {
        runCatching { service.mediaItemService.getMetadata(videoId)?.suggestions.orEmpty().flatMap { it.mediaItems.orEmpty() }.map(::item).filter { it.isVideo } }
            .getOrDefault(emptyList())
    }

    /** Saves how far you watched to your YouTube history (signed in). */
    fun savePosition(videoId: String, seconds: Float) {
        if (!signedIn) return
        Thread { runCatching { service.mediaItemService.updateHistoryPosition(videoId, seconds) } }.start()
    }
}
