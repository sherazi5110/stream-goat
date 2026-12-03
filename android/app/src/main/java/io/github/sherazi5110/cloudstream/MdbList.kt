package io.github.sherazi5110.cloudstream

import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.app
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * MDBList lists as Home rows: any public list by its link (mdblist.com/lists/<user>/<list>, read as JSON, no key),
 * and with your own free API key (Settings → Metadata & integrations) all your lists. Their titles are IMDb ids,
 * opened through Cinemeta. Loaded at most once an hour.
 */
object MdbList {
    data class Row(val title: String, val items: List<SearchResponse>)
    data class Item(val title: String, val imdb: String, val series: Boolean, val year: Int?)

    private var cache: Pair<Long, List<Row>>? = null

    suspend fun rows(force: Boolean = false): List<Row> = withContext(Dispatchers.IO) {
        cache?.takeIf { !force && System.currentTimeMillis() - it.first < 3600_000 }?.let { return@withContext it.second }
        val cinemeta = Engine.providers().filterIsInstance<StremioApi>().firstOrNull { it.name.contains("Cinemeta", true) }
            ?: return@withContext emptyList()
        val key = Settings.mdblistKey.trim()
        val lists = buildList {
            Settings.mdblistLinks.forEach { url -> publicJson(url)?.let { add(nameOf(url) to it) } }
            if (key.isNotEmpty()) runCatching {
                val mine = JSONArray(app.get("https://api.mdblist.com/lists/user?apikey=$key", timeout = 15).text)
                (0 until mine.length()).mapNotNull { mine.optJSONObject(it) }.forEach { l ->
                    add(l.optString("name", "MDBList") to "https://api.mdblist.com/lists/${l.optLong("id")}/items?apikey=$key")
                }
            }
        }
        val rows = coroutineScope {
            lists.map { (name, url) -> async { runCatching {
                Row(name, parseItems(app.get(url, timeout = 20).text).take(60).map { cinemeta.titleFor(it.imdb, it.series, it.title, it.year) })
            }.getOrNull() } }.awaitAll().filterNotNull().filter { it.items.isNotEmpty() }
        }
        cache = System.currentTimeMillis() to rows
        rows
    }

    /** A list's page → its JSON address ("…/lists/user/name" → "…/lists/user/name/json"). */
    internal fun publicJson(link: String): String? {
        val m = Regex("mdblist\\.com/lists/([^/?#]+)/([^/?#]+)").find(link.trim()) ?: return null
        return "https://mdblist.com/lists/${m.groupValues[1]}/${m.groupValues[2]}/json"
    }

    private fun nameOf(link: String) = Regex("/lists/[^/]+/([^/?#]+)").find(link)?.groupValues?.get(1)
        ?.replace('-', ' ')?.replaceFirstChar { it.uppercase() } ?: "MDBList"

    /** A list's items: a plain array, or {"movies": […], "shows": […]} (the API). */
    internal fun parseItems(text: String): List<Item> {
        val t = text.trim()
        val arrays = if (t.startsWith("[")) listOf(JSONArray(t)) else JSONObject(t).let { o -> listOfNotNull(o.optJSONArray("movies"), o.optJSONArray("shows"), o.optJSONArray("items")) }
        return arrays.flatMap { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.mapNotNull { o ->
            val imdb = (o.optString("imdb_id").ifBlank { o.optJSONObject("ids")?.optString("imdb").orEmpty() }).takeIf { it.startsWith("tt") } ?: return@mapNotNull null
            val type = o.optString("mediatype").ifBlank { o.optString("type") }
            Item(o.optString("title"), imdb, type == "show" || type == "series" || type == "tv", o.optInt("release_year").takeIf { it > 0 } ?: o.optInt("year").takeIf { it > 0 })
        }.distinctBy { it.imdb }
    }
}
