package io.github.sherazi5110.cloudstream

import android.util.Log
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.LoadResponse.Companion.getAniListId
import com.lagradost.cloudstream3.LoadResponse.Companion.getImdbId
import com.lagradost.cloudstream3.LoadResponse.Companion.getMalId
import com.lagradost.cloudstream3.LoadResponse.Companion.getTMDbId
import com.lagradost.cloudstream3.MovieLoadResponse
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.app
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * AniList, MyAnimeList and Simkl (Settings → Tracking), as in the official app: when an episode or film counts as
 * watched here, it's marked on the accounts you signed in to — anime on AniList and MyAnimeList (episode count,
 * Watching or Completed), anything on Simkl (its watch history).
 *
 * Each service needs an app ID you register once (free): from the build (GitHub secrets ANILIST_CLIENT_ID,
 * MAL_CLIENT_ID, SIMKL_CLIENT_ID) or typed in Settings. Only these public IDs are used: no secrets are stored or sent.
 * Sign-in: Simkl with a code entered on simkl.com/pin (works from a TV); AniList and MyAnimeList in the browser, which
 * comes back to the app at streamgoat://anilist and streamgoat://mal (the redirect to set on their developer pages).
 */
object Trackers {
    enum class Service(val label: String, val site: String) {
        ANILIST("AniList", "anilist.co"), MAL("MyAnimeList", "myanimelist.net"), SIMKL("Simkl", "simkl.com")
    }

    const val ANILIST_REDIRECT = "streamgoat://anilist"
    const val MAL_REDIRECT = "streamgoat://mal"

    private val prefs get() = App.context.getSharedPreferences(Profiles.file("trackers"), 0)
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()
    fun onChange(l: () -> Unit): () -> Unit { listeners += l; return { listeners -= l } }
    private fun changed() = listeners.forEach { runCatching { it() } }

    fun clientId(s: Service): String = prefs.getString("id_${s.name}", null)?.trim()?.ifBlank { null } ?: when (s) {
        Service.ANILIST -> BuildConfig.ANILIST_CLIENT_ID
        Service.MAL -> BuildConfig.MAL_CLIENT_ID
        Service.SIMKL -> BuildConfig.SIMKL_CLIENT_ID
    }
    fun setClientId(s: Service, id: String) { prefs.edit().putString("id_${s.name}", id.trim()).apply(); changed() }

    fun token(s: Service): String? = prefs.getString("token_${s.name}", null)
    fun user(s: Service): String? = prefs.getString("user_${s.name}", null)
    fun signedIn(s: Service) = token(s) != null

    private fun save(s: Service, token: String, user: String?) {
        prefs.edit().putString("token_${s.name}", token).putString("user_${s.name}", user ?: "").apply(); changed()
    }
    fun signOut(s: Service) { prefs.edit().remove("token_${s.name}").remove("user_${s.name}").apply(); changed() }

    // ---------- sign-in ----------

    /** AniList and MyAnimeList: the page to open in the browser. MyAnimeList's PKCE verifier is kept until it returns. */
    fun signInUrl(s: Service): String? {
        val id = clientId(s).ifBlank { return null }
        return when (s) {
            Service.ANILIST -> "https://anilist.co/api/v2/oauth/authorize?client_id=$id&response_type=token"
            Service.MAL -> {
                val verifier = (1..96).map { "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~".random() }.joinToString("")
                prefs.edit().putString("mal_verifier", verifier).apply()
                "https://myanimelist.net/v1/oauth2/authorize?response_type=code&client_id=$id&code_challenge=$verifier" +
                    "&code_challenge_method=plain&redirect_uri=${java.net.URLEncoder.encode(MAL_REDIRECT, "UTF-8")}"
            }
            Service.SIMKL -> null
        }
    }

    /** streamgoat://anilist#access_token=… or streamgoat://mal?code=…: finish signing in. True when it was ours. */
    fun handleRedirect(uri: String): Boolean {
        when {
            uri.startsWith(ANILIST_REDIRECT) -> {
                val token = Regex("access_token=([^&]+)").find(uri)?.groupValues?.get(1) ?: return true
                App.scope.launch {
                    val name = runCatching { aniList("query{Viewer{name}}", JSONObject(), token).optJSONObject("Viewer")?.optString("name") }.getOrNull()
                    save(Service.ANILIST, token, name); App.toast("AniList: signed in${name?.let { " as $it" } ?: ""}")
                }
                return true
            }
            uri.startsWith(MAL_REDIRECT) -> {
                val code = Regex("[?&]code=([^&]+)").find(uri)?.groupValues?.get(1) ?: return true
                App.scope.launch {
                    runCatching {
                        val body = FormBody.Builder().add("client_id", clientId(Service.MAL)).add("grant_type", "authorization_code")
                            .add("code", code).add("redirect_uri", MAL_REDIRECT).add("code_verifier", prefs.getString("mal_verifier", "").orEmpty()).build()
                        val json = call(Request.Builder().url("https://myanimelist.net/v1/oauth2/token").post(body).build())
                        val token = json.getString("access_token")
                        prefs.edit().putString("mal_refresh", json.optString("refresh_token")).apply()
                        val name = runCatching { call(Request.Builder().url("https://api.myanimelist.net/v2/users/@me").header("Authorization", "Bearer $token").build()).optString("name") }.getOrNull()
                        save(Service.MAL, token, name); App.toast("MyAnimeList: signed in${name?.let { " as $it" } ?: ""}")
                    }.onFailure { App.toast("MyAnimeList sign-in failed: ${it.message}") }
                }
                return true
            }
        }
        return false
    }

    class Pin(val code: String, val url: String, val expiresAt: Long, val interval: Long)

    /** Simkl: a code to enter on simkl.com/pin. */
    suspend fun simklPin(): Pin = withContext(Dispatchers.IO) {
        val id = clientId(Service.SIMKL).ifBlank { throw IllegalStateException("Add Simkl's app ID first") }
        val json = call(Request.Builder().url("https://api.simkl.com/oauth/pin?client_id=$id&redirect=").build())
        Pin(json.getString("user_code"), json.optString("verification_url", "https://simkl.com/pin"),
            System.currentTimeMillis() + json.optLong("expires_in", 900) * 1000, json.optLong("interval", 5).coerceAtLeast(3) * 1000)
    }

    /** Waits until the code is entered (true) or runs out (false). */
    suspend fun simklWait(pin: Pin): Boolean = withContext(Dispatchers.IO) {
        val id = clientId(Service.SIMKL)
        while (System.currentTimeMillis() < pin.expiresAt) {
            delay(pin.interval)
            val json = runCatching { call(Request.Builder().url("https://api.simkl.com/oauth/pin/${pin.code}?client_id=$id").build()) }.getOrNull() ?: continue
            val token = json.optString("access_token").ifBlank { null } ?: continue
            val name = runCatching {
                call(simkl("https://api.simkl.com/users/settings", token).post("".toRequestBody()).build()).optJSONObject("user")?.optString("name")
            }.getOrNull()
            save(Service.SIMKL, token, name)
            return@withContext true
        }
        false
    }

    // ---------- marking watched ----------

    /** Called once per playback when it counts as watched. Runs in the background; failures are only logged. */
    fun watched(r: LoadResponse, season: Int?, episode: Int?) {
        if (Service.entries.none(::signedIn)) return
        App.scope.launch(Dispatchers.IO) {
            val anime = SkipTimes.applies(r)
            if (anime && signedIn(Service.ANILIST)) runCatching { markAniList(r, episode) }.onFailure { Log.w("trackers", "AniList: $it") }
            if (anime && signedIn(Service.MAL)) runCatching { markMal(r, episode) }.onFailure { Log.w("trackers", "MyAnimeList: $it") }
            if (signedIn(Service.SIMKL)) runCatching { markSimkl(r, season, episode, anime) }.onFailure { Log.w("trackers", "Simkl: $it") }
        }
    }

    private suspend fun aniListId(r: LoadResponse): Int? = r.getAniListId()?.toIntOrNull() ?: runCatching {
        aniList("query(\$s:String){Media(search:\$s,type:ANIME){id}}", JSONObject().put("s", Metadata.cleanTitle(r.name).first), null)
            .optJSONObject("Media")?.optInt("id")?.takeIf { it > 0 }
    }.getOrNull()

    private suspend fun markAniList(r: LoadResponse, episode: Int?) {
        val token = token(Service.ANILIST) ?: return
        val id = aniListId(r) ?: return
        val total = aniList("query(\$i:Int){Media(id:\$i){episodes}}", JSONObject().put("i", id), token).optJSONObject("Media")?.optInt("episodes") ?: 0
        val ep = episode ?: 1
        val status = if (r is MovieLoadResponse || (total > 0 && ep >= total)) "COMPLETED" else "CURRENT"
        aniList("mutation(\$m:Int,\$p:Int,\$s:MediaListStatus){SaveMediaListEntry(mediaId:\$m,progress:\$p,status:\$s){id}}",
            JSONObject().put("m", id).put("p", if (r is MovieLoadResponse) 1 else ep).put("s", status), token)
        Log.i("trackers", "AniList: ${r.name} episode $ep ($status)")
    }

    private suspend fun malId(r: LoadResponse): Int? = r.getMalId()?.toIntOrNull()
        ?: r.getAniListId()?.toIntOrNull()?.let { runCatching { Metadata.anilistMalId(it) }.getOrNull() }
        ?: runCatching { Metadata.anilistMedia(Metadata.cleanTitle(r.name).first)?.optInt("idMal")?.takeIf { it > 0 } }.getOrNull()

    private suspend fun markMal(r: LoadResponse, episode: Int?) {
        val token = token(Service.MAL) ?: return
        val id = malId(r) ?: return
        val info = call(Request.Builder().url("https://api.myanimelist.net/v2/anime/$id?fields=num_episodes").header("Authorization", "Bearer $token").build())
        val total = info.optInt("num_episodes")
        val ep = if (r is MovieLoadResponse) 1 else episode ?: 1
        val status = if (total > 0 && ep >= total) "completed" else "watching"
        call(Request.Builder().url("https://api.myanimelist.net/v2/anime/$id/my_list_status").header("Authorization", "Bearer $token")
            .put(FormBody.Builder().add("status", status).add("num_watched_episodes", ep.toString()).build()).build())
        Log.i("trackers", "MyAnimeList: ${r.name} episode $ep ($status)")
    }

    private suspend fun markSimkl(r: LoadResponse, season: Int?, episode: Int?, anime: Boolean) {
        val token = token(Service.SIMKL) ?: return
        val ids = JSONObject()
        r.getImdbId()?.takeIf { it.startsWith("tt") }?.let { ids.put("imdb", it) }
        r.getTMDbId()?.toIntOrNull()?.let { ids.put("tmdb", it) }
        if (anime) malId(r)?.let { ids.put("mal", it) }
        if (ids.length() == 0) runCatching { Metadata.details(r) }.getOrNull()?.let { i -> i.imdbId?.let { ids.put("imdb", it) }; i.tmdbId?.let { ids.put("tmdb", it) } }
        if (ids.length() == 0) return
        val movie = r is MovieLoadResponse || r.type == TvType.Movie || r.type == TvType.AnimeMovie
        val item = JSONObject().put("title", r.name).put("ids", ids)
        val body = if (movie) JSONObject().put("movies", JSONArray().put(item))
        else JSONObject().put(if (anime) "anime" else "shows", JSONArray().put(item.put("seasons", JSONArray().put(
            JSONObject().put("number", season ?: 1).put("episodes", JSONArray().put(JSONObject().put("number", episode ?: 1)))))))
        call(simkl("https://api.simkl.com/sync/history", token).post(body.toString().toRequestBody("application/json".toMediaType())).build())
        Log.i("trackers", "Simkl: ${r.name}${if (movie) "" else " S${season ?: 1}E${episode ?: 1}"}")
    }

    // ---------- plumbing ----------

    private fun simkl(url: String, token: String) = Request.Builder().url(url)
        .header("Authorization", "Bearer $token").header("simkl-api-key", clientId(Service.SIMKL))

    private suspend fun aniList(query: String, variables: JSONObject, token: String?): JSONObject = withContext(Dispatchers.IO) {
        val b = Request.Builder().url("https://graphql.anilist.co")
            .post(JSONObject().put("query", query).put("variables", variables).toString().toRequestBody("application/json".toMediaType()))
            .header("Accept", "application/json")
        token?.let { b.header("Authorization", "Bearer $it") }
        val json = call(b.build())
        json.optJSONArray("errors")?.optJSONObject(0)?.optString("message")?.let { throw IllegalStateException(it) }
        json.optJSONObject("data") ?: JSONObject()
    }

    private fun call(request: Request): JSONObject = app.baseClient.newCall(request).execute().use { res ->
        val text = res.body.string()
        if (res.code == 401) throw IllegalStateException("signed out (401)")
        if (!res.isSuccessful) throw IllegalStateException("HTTP ${res.code}: ${text.take(120)}")
        runCatching { JSONObject(text) }.getOrDefault(JSONObject())
    }
}
