package io.github.sherazi5110.cloudstream

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Brings the add-ons of a Stremio account into the app (as Stremio itself does on a new device), with the account
 * API that Stremio's apps use (github.com/Stremio/stremio-core: src/types/api/request.rs, fetch_api.rs):
 *  - TV sign-in: GET link.stremio.com/api/v2/create?type=Create → {result:{code, link, qrcode}}; the person opens
 *    the link on a phone and allows it; GET …/api/v2/read?type=Read&code=… then answers {result:{authKey}}.
 *  - Or POST api.strem.io/api/login {type:"Login", email, password, facebook:false} → {result:{authKey}}.
 *  - POST api.strem.io/api/addonCollectionGet {type:"AddonCollectionGet", authKey, update:true}
 *    → {result:{addons:[{transportUrl, manifest, flags:{official, protected}}]}}.
 * Nothing about the account is kept: the key is used once. A sign-in with email and password is ended afterwards
 * (api/logout). A QR sign-in is left alone: Stremio may hand over the phone's own sign-in there, and ending it would
 * sign the phone out.
 */
object StremioAccount {
    private const val API = "https://api.strem.io/api/"
    private const val LINK = "https://link.stremio.com/api/v2/"
    private val client by lazy {
        // The app's client (its DNS and network-block settings), without its cookies.
        com.lagradost.cloudstream3.app.baseClient.newBuilder().cookieJar(okhttp3.CookieJar.NO_COOKIES).callTimeout(30, TimeUnit.SECONDS).build()
    }

    class Failed(message: String) : Exception(message)

    data class LinkCode(val code: String, val link: String)

    private suspend fun call(request: Request): JSONObject = withContext(Dispatchers.IO) {
        val text = try { client.newCall(request).execute().use { it.body?.string().orEmpty() } }
        catch (e: java.io.IOException) { throw Failed("Couldn't reach Stremio (${e.message ?: "no connection"})") }
        runCatching { JSONObject(text) }.getOrNull() ?: throw Failed("Stremio sent an answer the app doesn't understand")
    }

    private suspend fun post(path: String, body: JSONObject): JSONObject {
        val json = call(Request.Builder().url(API + path).post(body.toString().toRequestBody("application/json".toMediaType())).build())
        json.optJSONObject("error")?.let { e ->
            val message = e.optString("message").ifBlank { "error ${e.optInt("code")}" }
            throw Failed(if (message.contains("password", true) || message.contains("user not found", true))
                "Wrong email or password" else "Stremio: $message")
        }
        return json.optJSONObject("result") ?: throw Failed("Stremio sent no result")
    }

    /** A code for signing in from another device (shown as a QR code). */
    suspend fun createLink(): LinkCode {
        val r = call(Request.Builder().url(LINK + "create?type=Create").get().build()).optJSONObject("result")
            ?: throw Failed("Stremio didn't give a sign-in code: try email and password")
        val code = r.optString("code").ifBlank { throw Failed("Stremio didn't give a sign-in code") }
        val link = r.optString("link").takeIf { it.startsWith("http") } ?: "https://www.stremio.com/link?code=$code"
        return LinkCode(code, link)
    }

    /** The account's key once the code has been allowed on the other device, else null (still waiting). */
    suspend fun readLink(code: String): String? = runCatching {
        call(Request.Builder().url(LINK + "read?type=Read&code=" + java.net.URLEncoder.encode(code, "UTF-8")).get().build())
            .optJSONObject("result")?.optString("authKey")?.takeIf { it.isNotBlank() }
    }.getOrNull()

    suspend fun login(email: String, password: String): String =
        post("login", JSONObject().put("type", "Login").put("email", email.trim()).put("password", password).put("facebook", false))
            .optString("authKey").ifBlank { throw Failed("Stremio didn't sign in") }

    /** The account's add-ons, as (address, manifest): local ones (the Stremio app's own server on that device) left out. */
    suspend fun addons(authKey: String): List<Pair<String, JSONObject?>> {
        val list = post("addonCollectionGet", JSONObject().put("type", "AddonCollectionGet").put("authKey", authKey).put("update", true))
            .optJSONArray("addons") ?: return emptyList()
        return (0 until list.length()).mapNotNull { list.optJSONObject(it) }.mapNotNull { d ->
            val url = d.optString("transportUrl").takeIf { it.startsWith("http") } ?: return@mapNotNull null
            val host = runCatching { java.net.URI(url).host.orEmpty() }.getOrDefault("")
            if (host == "localhost" || host.startsWith("127.") || host.startsWith("192.168.") || host.startsWith("10.")) return@mapNotNull null
            url to d.optJSONObject("manifest")
        }
    }

    /** Ends the sign-in on Stremio's side, so the key the app saw stops working. */
    suspend fun logout(authKey: String) {
        runCatching { post("logout", JSONObject().put("type", "Logout").put("authKey", authKey)) }
    }

    /** [endSession]: sign this key out afterwards, whatever happens (after an email sign-in). */
    suspend fun import(authKey: String, endSession: Boolean): StremioAddons.ImportResult =
        try { StremioAddons.installMany(addons(authKey)) } finally { if (endSession) logout(authKey) }
}
