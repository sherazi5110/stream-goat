package io.github.sherazi5110.cloudstream

import com.lagradost.cloudstream3.app
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * The details of downloaded titles, kept on the phone once a download finishes: plot, year, genres, length and the
 * poster and backdrop pictures. The Downloads tab and the downloaded title's page then show them without a connection.
 */
object DownloadMeta {
    data class Info(val plot: String?, val year: Int?, val tags: List<String>, val minutes: Int?, val poster: String?, val backdrop: String?)

    private val cache = ConcurrentHashMap<String, Info>()
    private val running = ConcurrentHashMap.newKeySet<String>()

    private fun dir() = File(App.context.filesDir, "download_meta").apply { mkdirs() }
    private fun key(apiName: String, url: String) = Downloads.id(apiName, url)

    fun get(apiName: String, url: String): Info? {
        val k = key(apiName, url)
        cache[k]?.let { return it }
        val f = File(dir(), "$k.json")
        if (!f.isFile) return null
        return runCatching {
            val o = JSONObject(f.readText())
            val tags = o.optJSONArray("tags")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
            Info(o.optString("plot").ifBlank { null }, o.optInt("year").takeIf { it > 0 }, tags, o.optInt("minutes").takeIf { it > 0 },
                o.optString("poster").ifBlank { null }, o.optString("backdrop").ifBlank { null })
        }.getOrNull()?.also { cache[k] = it }
    }

    /** Saves the title's details and pictures (once per title). Called when a download finishes. */
    suspend fun fetch(item: Downloads.Item) = withContext(Dispatchers.IO) {
        if (get(item.apiName, item.url) != null) return@withContext
        val k = key(item.apiName, item.url)
        if (!running.add(k)) return@withContext
        try {
            val api = Engine.allProviders().firstOrNull { it.name == item.apiName }
            // Without the extension's answer (offline, extension gone) nothing is saved: it's tried again later.
            val r = api?.let { runCatching { Engine.load(it, item.url) }.getOrNull() } ?: return@withContext
            val headers = r.posterHeaders.orEmpty()
            fun save(url: String?, ext: String): String? {
                val u = url?.takeIf { it.startsWith("http", true) } ?: return url
                return runCatching {
                    val f = File(dir(), "$k$ext")
                    val b = Request.Builder().url(u)
                    headers.forEach { (n, v) -> b.header(n, v) }
                    app.baseClient.newCall(b.build()).execute().use { res ->
                        if (!res.isSuccessful) return@runCatching u
                        f.writeBytes(res.body.bytes())
                    }
                    android.net.Uri.fromFile(f).toString()
                }.getOrNull() ?: u
            }
            val info = Info(r.plot, r.year, r.tags.orEmpty(), r.duration,
                save(r.posterUrl ?: item.poster, ".poster.jpg"), save(r.backgroundPosterUrl, ".backdrop.jpg"))
            File(dir(), "$k.json").writeText(JSONObject()
                .put("plot", info.plot.orEmpty()).put("year", info.year ?: 0).put("tags", JSONArray(info.tags))
                .put("minutes", info.minutes ?: 0).put("poster", info.poster.orEmpty()).put("backdrop", info.backdrop.orEmpty()).toString())
            cache[k] = info
            Downloads.refresh()
        } finally {
            running.remove(k)
        }
    }

    fun forget(apiName: String, url: String) {
        val k = key(apiName, url)
        cache.remove(k)
        dir().listFiles()?.filter { it.name.startsWith(k) }?.forEach { it.delete() }
    }
}
