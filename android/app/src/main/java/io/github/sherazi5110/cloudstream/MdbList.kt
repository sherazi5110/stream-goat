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

    /** The rows, the settings they were loaded for and when: new settings (a link just added) load again at once. */
    private var cache: Triple<String, Long, List<Row>>? = null

    /** One list's outcome, for Settings' check: its row, or why it gave none. */
    data class Result(val name: String, val row: Row?, val problem: String?)

    suspend fun rows(force: Boolean = false): List<Row> = withContext(Dispatchers.IO) {
        val config = Settings.mdblistKey.trim() + "|" + Settings.mdblistLinks.joinToString("|")
        cache?.takeIf { !force && it.first == config && System.currentTimeMillis() - it.second < 3600_000 }?.let { return@withContext it.third }
        val rows = check().mapNotNull { it.row }
        // Nothing found isn't kept: the next visit to Home tries again.
        if (rows.isNotEmpty()) cache = Triple(config, System.currentTimeMillis(), rows)
        rows
    }

    /** Every list in the settings, loaded, with the reason when one gives no titles. */
    suspend fun check(): List<Result> = withContext(Dispatchers.IO) {
        val links = Settings.mdblistLinks.map { it.trim() }.filter { it.isNotEmpty() }
        val key = Settings.mdblistKey.trim()
        if (links.isEmpty() && key.isEmpty()) return@withContext listOf(Result("MDBList", null, "No list link or API key added yet."))
        // With Cinemeta a title opens its page; without it, a search of every extension for its name (as in Discover).
        val cinemeta = Engine.providers().filterIsInstance<StremioApi>().firstOrNull { it.name.contains("Cinemeta", true) }
        val bad = mutableListOf<Result>()
        val lists = buildList {
            links.forEach { url ->
                val json = publicJson(url)
                if (json == null) bad += Result(url, null, "Not a list link: it should look like https://mdblist.com/lists/user/list-name")
                else add(nameOf(url) to json)
            }
            if (key.isNotEmpty()) runCatching {
                val res = app.get("https://api.mdblist.com/lists/user?apikey=$key", timeout = 15)
                if (!res.isSuccessful) error("MDBList answered ${res.code}" + if (res.code == 401 || res.code == 403) " (check the API key)" else "")
                val mine = JSONArray(res.text)
                if (mine.length() == 0) bad += Result("Your lists", null, "Your MDBList account has no lists yet.")
                (0 until mine.length()).mapNotNull { mine.optJSONObject(it) }.forEach { l ->
                    add(l.optString("name", "MDBList") to "https://api.mdblist.com/lists/${l.optLong("id")}/items?apikey=$key")
                }
            }.onFailure { bad += Result("Your lists (API key)", null, it.message ?: it.toString()) }
        }
        val loaded = coroutineScope {
            lists.map { (name, url) -> async {
                runCatching {
                    val res = app.get(url, timeout = 20)
                    if (!res.isSuccessful) error("MDBList answered ${res.code}" + if (res.code == 404) " (no such list, or it's private)" else "")
                    val items = parseItems(res.text)
                    if (items.isEmpty()) Result(name, null, "The list has no movies or shows with IMDb ids.")
                    else Result(name, Row(name, items.take(60).map { cinemeta?.titleFor(it.imdb, it.series, it.title, it.year) ?: Discover.Title(it.title.ifBlank { it.imdb },
                        "discover:${it.imdb}", if (it.series) com.lagradost.cloudstream3.TvType.TvSeries else com.lagradost.cloudstream3.TvType.Movie,
                        "https://images.metahub.space/poster/medium/${it.imdb}/img", null, it.year, null) }), null)
                }.getOrElse { Result(name, null, "Couldn't load it: " + (it.message ?: it.javaClass.simpleName)) }
            } }.awaitAll()
        }
        loaded + bad
    }

    /** A public list to choose from (Settings → Browse lists). */
    data class ListInfo(val name: String, val user: String, val slug: String, val items: Int, val likes: Int) {
        val link: String get() = "https://mdblist.com/lists/$user/$slug"
    }

    /** MDBList's most liked lists, or the lists matching [query] (needs the API key). */
    suspend fun browse(query: String = ""): List<ListInfo> = withContext(Dispatchers.IO) {
        val key = Settings.mdblistKey.trim()
        require(key.isNotEmpty()) { "Add your free MDBList API key above first." }
        val url = if (query.isBlank()) "https://api.mdblist.com/lists/top?apikey=$key"
            else "https://api.mdblist.com/lists/search?query=" + java.net.URLEncoder.encode(query.trim(), "UTF-8") + "&apikey=$key"
        val res = app.get(url, timeout = 20)
        if (!res.isSuccessful) error("MDBList answered ${res.code}" + if (res.code == 401 || res.code == 403) " (check the API key)" else "")
        parseLists(res.text)
    }

    /** [{"name","slug","user_name","items","likes"}]. */
    internal fun parseLists(text: String): List<ListInfo> {
        val a = JSONArray(text.trim().ifEmpty { "[]" })
        return (0 until a.length()).mapNotNull { a.optJSONObject(it) }.mapNotNull { o ->
            val user = o.optString("user_name").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val slug = o.optString("slug").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            ListInfo(o.optString("name", slug), user, slug, o.optInt("items"), o.optInt("likes"))
        }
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
