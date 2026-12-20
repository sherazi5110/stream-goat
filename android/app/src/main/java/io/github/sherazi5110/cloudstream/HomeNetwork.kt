package io.github.sherazi5110.cloudstream

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface

/** This device's address on the home network, for the phone pages (Phone remote, Add from phone). */
object HomeNetwork {
    /** What each way of finding the address found, shown in Settings → Phone remote when none worked. */
    @Volatile var details: String = ""
        private set

    /**
     * Several ways, as devices differ (an iPhone hotspot's address is 172.20.10.x): Android's connection info for
     * Wi-Fi and Ethernet, then for any network, the network interfaces, the Wi-Fi service, and last the address
     * the system would send from (a UDP socket "connected" outward: nothing is sent).
     */
    fun address(): InetAddress? {
        val notes = StringBuilder()
        fun <T> attempt(name: String, f: () -> List<InetAddress>): InetAddress? {
            val found = runCatching(f).onFailure { notes.append("$name: ${it.javaClass.simpleName} ${it.message.orEmpty().take(60)}\n") }.getOrNull()
                ?: return null
            if (found.isNotEmpty() || notes.isNotEmpty()) notes.append("$name: ${found.joinToString { it.hostAddress.orEmpty() }.ifEmpty { "none" }}\n")
            else notes.append("$name: none\n")
            return pick(found)
        }
        val result = attempt<Unit>("Wi-Fi/Ethernet") { fromConnectivity(onlyLocal = true) }
            ?: attempt<Unit>("Any network") { fromConnectivity(onlyLocal = false) }
            ?: attempt<Unit>("Interfaces") { fromInterfaces() }
            ?: attempt<Unit>("Wi-Fi service") { fromWifi() }
            ?: attempt<Unit>("Route") { fromRoute() }
        details = if (result == null) notes.toString().trim() else ""
        return result
    }

    /** A private (home) address first, else any IPv4 that isn't loopback or link-local. */
    private fun pick(all: List<InetAddress>): InetAddress? {
        val v4 = all.filter { it is Inet4Address && !it.isLoopbackAddress && !it.isLinkLocalAddress && !it.isAnyLocalAddress }
        return v4.firstOrNull { it.isSiteLocalAddress } ?: v4.firstOrNull { isHome(it) } ?: v4.firstOrNull()
    }

    private fun fromConnectivity(onlyLocal: Boolean): List<InetAddress> {
        val cm = App.context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return emptyList()
        @Suppress("DEPRECATION")
        val networks = (listOfNotNull(cm.activeNetwork) + cm.allNetworks.toList()).distinct()
        return networks.filter { n ->
            if (!onlyLocal) return@filter true
            val caps = cm.getNetworkCapabilities(n) ?: return@filter false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        }.flatMap { cm.getLinkProperties(it)?.linkAddresses.orEmpty().map { a -> a.address } }
    }

    private fun fromInterfaces(): List<InetAddress> =
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { runCatching { !it.isLoopback }.getOrDefault(true) }
            .sortedBy { n -> if (n.name.startsWith("wlan") || n.name.startsWith("eth")) 0 else 1 }
            .flatMap { it.inetAddresses.toList() }

    @Suppress("DEPRECATION")
    private fun fromWifi(): List<InetAddress> {
        val wifi = App.context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? android.net.wifi.WifiManager ?: return emptyList()
        val ip = wifi.connectionInfo?.ipAddress ?: 0
        if (ip == 0) return emptyList()
        val bytes = byteArrayOf((ip and 0xff).toByte(), (ip shr 8 and 0xff).toByte(), (ip shr 16 and 0xff).toByte(), (ip shr 24 and 0xff).toByte())
        return listOf(InetAddress.getByAddress(bytes))
    }

    private fun fromRoute(): List<InetAddress> = listOf("8.8.8.8", "1.1.1.1", "172.20.10.1", "192.168.1.1").mapNotNull { target ->
        runCatching {
            java.net.DatagramSocket().use { s -> s.connect(InetAddress.getByName(target), 53); s.localAddress?.takeIf { !it.isAnyLocalAddress } }
        }.getOrNull()
    }.distinct()

    /** Devices on the home network: private addresses (and 100.64/10, which some hotspots and routers hand out). */
    fun isHome(a: InetAddress): Boolean {
        val b = a.address
        return a.isSiteLocalAddress || a.isLinkLocalAddress || a.isLoopbackAddress ||
            (b.size == 4 && (b[0].toInt() and 0xff) == 100 && (b[1].toInt() and 0xc0) == 64) ||
            (b.size == 16 && (b[0].toInt() and 0xfe) == 0xfc)
    }
}
