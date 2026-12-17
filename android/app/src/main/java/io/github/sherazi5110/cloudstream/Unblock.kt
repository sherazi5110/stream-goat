package io.github.sherazi5110.cloudstream

import android.util.Log
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.dnsoverhttps.DnsOverHttps
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Getting past networks that block extension sites (Settings → Network → Get past network blocks).
 *
 * Most school, office and internet-provider blocks work on the site's name (DNS): the network's DNS says the site
 * doesn't exist, or answers with a block server (0.0.0.0, 127.0.0.1, a private address) instead of the real one.
 * Nothing changes for sites that work. Only when one looks blocked is it asked of a secure DNS (DNS over HTTPS:
 * Cloudflare, Google, Quad9 — encrypted, so the network can't alter the answer), and only for that site. It goes back
 * to normal by itself after [HOLD_MS] or when the device changes network.
 *
 * It can't help when a network blocks the site's own address or reads the site's name inside the encrypted connection
 * (SNI); that needs a VPN.
 */
object Unblock {
    private const val HOLD_MS = 30 * 60_000L

    /** Sites being reached through the secure DNS right now, with until when. */
    private val rescued = ConcurrentHashMap<String, Long>()

    val enabled: Boolean get() = runCatching { Settings.autoUnblock }.getOrDefault(true)

    /** Sites being worked around right now (shown in Settings). */
    fun active(): List<String> = rescued.filterValues { it > System.currentTimeMillis() }.keys.sorted()

    fun needs(host: String): Boolean = (rescued[host] ?: 0L) > System.currentTimeMillis()

    fun mark(host: String) {
        if (!needs(host)) runCatching { Log.i("unblock", "$host looks blocked on this network; using secure DNS for it") }
        rescued[host] = System.currentTimeMillis() + HOLD_MS
    }

    /** A new network (Wi-Fi to mobile data, another Wi-Fi): start again with its own DNS. */
    fun reset() { rescued.clear() }

    /** Secure DNS, tried in order. Its own client, so its requests never come back through this workaround. */
    private val secure: List<Dns> by lazy {
        val boot = OkHttpClient.Builder().callTimeout(4, TimeUnit.SECONDS).build()
        listOf(
            "https://cloudflare-dns.com/dns-query" to listOf("1.1.1.1", "1.0.0.1"),
            "https://dns.google/dns-query" to listOf("8.8.8.8", "8.8.4.4"),
            "https://dns.quad9.net/dns-query" to listOf("9.9.9.9", "149.112.112.112"),
        ).map { (url, ips) -> DnsOverHttps.Builder().client(boot).url(url.toHttpUrl()).bootstrapDnsHosts(ips.map { InetAddress.getByName(it) }).build() }
    }

    /** The site's real addresses from the secure DNS, or null when none of them could answer. */
    fun secureLookup(host: String): List<InetAddress>? {
        for (dns in secure) {
            val found = runCatching { dns.lookup(host) }.getOrNull()
            if (!found.isNullOrEmpty()) return found
        }
        return null
    }

    /** What block servers answer with: nowhere (0.0.0.0, ::), this device, or a private network address. */
    internal fun suspicious(a: InetAddress): Boolean =
        a.isAnyLocalAddress || a.isLoopbackAddress || a.isSiteLocalAddress || a.isLinkLocalAddress

    internal fun isIp(host: String) = ':' in host || Regex("^\\d{1,3}(\\.\\d{1,3}){3}$").matches(host)

    /**
     * The network's DNS first; the secure DNS for a site the network won't name, or names as a block server.
     * A private address the secure DNS agrees with (a server on your own network) is kept.
     */
    class AutoDns(private val system: Dns, private val secure: (String) -> List<InetAddress>? = ::secureLookup,
        private val on: () -> Boolean = { enabled }) : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            if (!on() || isIp(hostname) || hostname == "localhost" || '.' !in hostname) return system.lookup(hostname)
            if (needs(hostname)) secure(hostname)?.let { return it }
            val local = try {
                system.lookup(hostname)
            } catch (e: UnknownHostException) {
                val real = secure(hostname) ?: throw e
                mark(hostname)
                return real
            }
            if (local.any(::suspicious)) {
                val real = secure(hostname)
                if (real != null && real.none(::suspicious)) { mark(hostname); return real }
            }
            return local
        }
    }

    /**
     * A site whose connection fails (refused, reset, timed out, broken handshake) or that answers 451 ("blocked for
     * legal reasons") is tried once more with the secure DNS's addresses — but only when those differ from what this
     * network gave, since otherwise the block isn't in DNS and trying again won't help.
     */
    object Retry : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            val host = request.url.host
            if (!enabled || needs(host) || isIp(host)) return chain.proceed(request)
            val response = try {
                chain.proceed(request)
            } catch (e: IOException) {
                // Only reads are sent again: a POST (a sign-in token refresh, a sync) may have reached the server
                // before the connection failed, and sending it twice could do it twice.
                val safe = request.method == "GET" || request.method == "HEAD"
                if (chain.call().isCanceled() || e is UnknownHostException || !differs(host)) throw e
                // The host is learnt either way (next requests use secure DNS); only a read is sent again now.
                mark(host)
                if (!safe) throw e
                return chain.proceed(request)
            }
            if (response.code == 451 && differs(host)) {
                response.close()
                mark(host)
                return chain.proceed(request)
            }
            return response
        }

        private fun differs(host: String): Boolean {
            val real = secureLookup(host) ?: return false
            val local = runCatching { Dns.SYSTEM.lookup(host) }.getOrNull().orEmpty()
            return real.toSet() != local.toSet()
        }
    }

    /** Forgets the workarounds when the device moves to another network. */
    fun watchNetworkChanges(context: android.content.Context) {
        if (android.os.Build.VERSION.SDK_INT < 24) return
        runCatching {
            val cm = context.getSystemService(android.net.ConnectivityManager::class.java) ?: return
            cm.registerDefaultNetworkCallback(object : android.net.ConnectivityManager.NetworkCallback() {
                private var last: android.net.Network? = null
                override fun onAvailable(network: android.net.Network) {
                    if (last != null && last != network) reset()
                    last = network
                }
            })
        }
    }
}
