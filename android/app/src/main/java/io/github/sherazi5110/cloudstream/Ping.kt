package io.github.sherazi5110.cloudstream

import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * How fast an extension's site or a stream answers (#156): the time until the first answer to a 1-byte request,
 * with the link's own headers. Any answer counts (a site behind Cloudflare answers 403 quickly but is up); none in
 * 8 s is "no answer". Results last for 5 minutes.
 */
object Ping {
    sealed interface Result
    object Running : Result
    data class Answered(val ms: Long, val code: Int) : Result
    object NoAnswer : Result

    /** By address; Compose redraws rows when one comes in. */
    val results = mutableStateMapOf<String, Result>()
    private val at = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val gate = Semaphore(4)
    private val client by lazy {
        com.lagradost.cloudstream3.app.baseClient.newBuilder().cookieJar(okhttp3.CookieJar.NO_COOKIES)
            .connectTimeout(8, TimeUnit.SECONDS).readTimeout(8, TimeUnit.SECONDS).callTimeout(8, TimeUnit.SECONDS)
            .followRedirects(true).build()
    }

    private fun fresh(url: String) = results[url] != null && System.currentTimeMillis() - (at[url] ?: 0) < 5 * 60_000

    /** Starts measuring the addresses not measured lately (the first [limit]). */
    fun start(urls: List<Pair<String, Map<String, String>>>, force: Boolean = false, limit: Int = 60) {
        urls.asSequence().filter { (u, _) -> u.startsWith("http://") || u.startsWith("https://") }
            .distinctBy { it.first }.filter { force || !fresh(it.first) }.take(limit).forEach { (url, headers) ->
                if (results[url] == Running) return@forEach
                results[url] = Running; at[url] = System.currentTimeMillis()
                App.scope.launch { results[url] = gate.withPermit { measure(url, headers) }; at[url] = System.currentTimeMillis() }
            }
    }

    private suspend fun measure(url: String, headers: Map<String, String>): Result = withContext(Dispatchers.IO) {
        runCatching {
            val b = Request.Builder().url(url).header("Range", "bytes=0-0")
            headers.forEach { (k, v) -> runCatching { b.header(k, v) } }
            val t0 = System.nanoTime()
            client.newCall(b.build()).execute().use { r -> Answered((System.nanoTime() - t0) / 1_000_000, r.code) }
        }.getOrDefault(NoAnswer)
    }

    /** "120 ms", "No answer", or null while not measured. */
    fun label(r: Result?): String? = when (r) {
        null -> null
        Running -> "…"
        NoAnswer -> "No answer"
        is Answered -> "${r.ms} ms"
    }
}
