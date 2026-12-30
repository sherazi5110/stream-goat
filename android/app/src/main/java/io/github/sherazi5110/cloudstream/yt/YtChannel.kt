package io.github.sherazi5110.cloudstream.yt

import com.liskovsoft.mediaserviceinterfaces.data.CommunityPost
import com.liskovsoft.mediaserviceinterfaces.data.CommunityPostPage
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.rx3.awaitFirstOrNull
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * What a channel's page has besides its videos: the head (banner, photo, name, @handle, subscribers, description), the
 * orders its videos can be sorted in, a search among them, its posts, and your subscription.
 */
object YtChannel {
    /** The head of a channel's page; what YouTube didn't say is null. */
    data class Head(
        val name: String, val handle: String?, /** "666K subscribers", "8.3K videos", as YouTube words them. */ val numbers: List<String>,
        val about: String?, val photo: String?, val banner: String?, val hasPosts: Boolean,
    )

    // YouTube's website, asked as nobody: a channel's head is the same for everyone, and it refuses the TV sign-in.
    private const val ORIGIN = "https://www.youtube.com"
    private const val VERSION = "2.20260708.00.00"
    private const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    /** A channel page's Home, the lightest of its tabs. */
    private const val HOME = "EghmZWF0dXJlZPIGBAoCMgA%3D"

    /** The head of channel [id] ("UC…"); null when YouTube didn't answer or has no such channel. */
    suspend fun head(id: String): Head? = withContext(Dispatchers.IO) {
        val locale = java.util.Locale.getDefault()
        val body = JSONObject().put("browseId", id).put("params", HOME)
            .put("context", JSONObject().put("client", JSONObject().put("clientName", "WEB").put("clientVersion", VERSION)
                .put("hl", locale.language.ifBlank { "en" }).put("gl", locale.country.ifBlank { "US" }))).toString()
        val req = okhttp3.Request.Builder().url("$ORIGIN/youtubei/v1/browse?prettyPrint=false").post(body.toRequestBody("application/json".toMediaType()))
            .header("User-Agent", UA).header("Origin", ORIGIN).header("X-Youtube-Client-Name", "1").header("X-Youtube-Client-Version", VERSION).build()
        runCatching {
            com.lagradost.cloudstream3.app.baseClient.newCall(req).execute().use { r ->
                if (r.isSuccessful) parse(JSONObject(r.body.string())) else { android.util.Log.w("yt", "channel page: HTTP ${r.code}"); null }
            }
        }.onFailure { android.util.Log.w("yt", "channel page: $it") }.getOrNull()
    }

    /** Reads the head from YouTube's answer: its page header of today, or the one it had until 2024. */
    internal fun parse(page: JSONObject): Head? {
        val header = page.optJSONObject("header") ?: return null
        val about = page.optJSONObject("metadata")?.optJSONObject("channelMetadataRenderer")
        val now = header.optJSONObject("pageHeaderRenderer")
        val model = now?.optJSONObject("content")?.optJSONObject("pageHeaderViewModel")
        val old = header.optJSONObject("c4TabbedHeaderRenderer")
        if (model == null && old == null) return null
        val name = listOf(now?.optString("pageTitle"), old?.optString("title"), about?.optString("title")).firstOrNull { !it.isNullOrBlank() } ?: return null
        val lines = if (model != null) model.at("metadata", "contentMetadataViewModel")?.optJSONArray("metadataRows").objects()
            .flatMap { it.optJSONArray("metadataParts").objects() }.map { it.optJSONObject("text")?.optString("content").orEmpty() }
        else listOf("channelHandleText", "subscriberCountText", "videosCountText").map { text(old!!.optJSONObject(it)) }
        val said = lines.map { it.filter { c -> c.category != CharCategory.FORMAT }.trim() }.filter { it.isNotEmpty() }
        return Head(
            name = name,
            handle = said.firstOrNull { it.startsWith("@") },
            numbers = said.filter { !it.startsWith("@") }.take(3),
            about = listOf(about?.optString("description"), model?.at("description", "descriptionPreviewViewModel", "description")?.optString("content"))
                .firstOrNull { !it.isNullOrBlank() }?.trim(),
            photo = largest(model?.at("image", "decoratedAvatarViewModel", "avatar", "avatarViewModel", "image")?.optJSONArray("sources"), 240)
                ?: largest(old?.optJSONObject("avatar")?.optJSONArray("thumbnails"), 240)
                ?: largest(about?.optJSONObject("avatar")?.optJSONArray("thumbnails"), 900),
            banner = largest(model?.at("banner", "imageBannerViewModel", "image")?.optJSONArray("sources"), 1800)
                ?: largest(old?.optJSONObject("banner")?.optJSONArray("thumbnails"), 1800),
            // The Posts tab, whatever it's called in your language ("EgVwb3N0c…": posts, "Egljb21tdW5pdH…": community, as it was).
            hasPosts = page.at("contents", "twoColumnBrowseResultsRenderer")?.optJSONArray("tabs").objects()
                .any { it.at("tabRenderer", "endpoint", "browseEndpoint")?.optString("params").orEmpty().let { p -> p.startsWith("EgVwb3N0c") || p.startsWith("Egljb21tdW5pdH") } },
        )
    }

    private fun JSONObject.at(vararg path: String): JSONObject? = path.fold(this as JSONObject?) { o, key -> o?.optJSONObject(key) }
    private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
    private fun text(o: JSONObject?): String = o?.optJSONArray("runs").objects().joinToString("") { it.optString("text") }.ifEmpty { o?.optString("simpleText").orEmpty() }
    /** The biggest picture that isn't wider than [most]. */
    private fun largest(list: JSONArray?, most: Int): String? = list.objects().filter { it.optString("url").isNotBlank() }
        .let { all -> all.filter { it.optInt("width") <= most }.maxByOrNull { it.optInt("width") } ?: all.firstOrNull() }
        ?.optString("url")?.let { if (it.startsWith("//")) "https:$it" else it }

    /** Latest, Popular, Oldest (in YouTube's words) for the channel's videos or [shorts]; each opens with [Yt.more]. */
    suspend fun orders(id: String, shorts: Boolean): List<Yt.Row> = withContext(Dispatchers.IO) {
        Yt.service.contentService.getChannelSortingOptionsObserve(id, shorts).awaitFirstOrNull().orEmpty()
            .filter { g: MediaGroup? -> g != null && !g.title.isNullOrBlank() }.map { Yt.row(it) }
    }

    /** The channel's own videos that match [words]. */
    suspend fun search(id: String, words: String): Yt.Row =
        withContext(Dispatchers.IO) { Yt.row(Yt.service.contentService.getChannelSearchObserve(id, words).awaitFirstOrNull()) }

    /** The channel's posts, or the [next] page of them. */
    suspend fun posts(id: String, next: String? = null): CommunityPostPage? = withContext(Dispatchers.IO) {
        val s = Yt.service.communityService
        (if (next == null) s.getChannelPostsObserve(id) else s.continueChannelPostsObserve(next)).awaitFirstOrNull()
    }

    /** What a post says, in one piece. */
    fun words(p: CommunityPost): String = p.text.orEmpty().joinToString("") { it.text.orEmpty() }.trim()

    /** What the details of one of its videos say about the channel (who's signed in decides [subscribed]). */
    data class Known(val subscribed: Boolean, val subscribers: String?, val photo: String?)

    /** Whether you're subscribed, from [video] (any of the channel's): your list of channels is a much bigger download. */
    suspend fun known(id: String, video: String): Known? = withContext(Dispatchers.IO) {
        val m = runCatching { Yt.service.mediaItemService.getMetadata(video) }.getOrNull()?.takeIf { it.channelId == id } ?: return@withContext null
        Known(m.isSubscribed, m.subscriberCount?.takeIf { it.isNotBlank() }, m.authorImageUrl?.takeIf { it.isNotBlank() })
    }

    suspend fun subscribe(id: String, on: Boolean) = withContext(Dispatchers.IO) {
        if (on) Yt.service.mediaItemService.subscribe(id) else Yt.service.mediaItemService.unsubscribe(id)
    }
}
