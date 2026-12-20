package io.github.sherazi5110.cloudstream

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface

/** This device's address on the home network, for the phone pages (Phone remote, Add from phone). */
object HomeNetwork {
    /**
     * Android's own connection info first (Wi-Fi, Ethernet; a phone's hotspot included: an iPhone's is 172.20.10.x),
     * then the network interfaces, which some devices don't list to apps.
     */
    fun address(): InetAddress? = runCatching { fromConnectivity() }.getOrNull() ?: runCatching { fromInterfaces() }.getOrNull()

    private fun fromConnectivity(): InetAddress? {
        val cm = App.context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return null
        val networks = listOfNotNull(cm.activeNetwork) + cm.allNetworks.toList()
        return networks.distinct()
            .filter { n ->
                val caps = cm.getNetworkCapabilities(n) ?: return@filter false
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            }
            .flatMap { cm.getLinkProperties(it)?.linkAddresses.orEmpty().map { a -> a.address } }
            .let { all -> all.firstOrNull { usable(it) && it.isSiteLocalAddress } ?: all.firstOrNull { usable(it) } }
    }

    private fun fromInterfaces(): InetAddress? {
        val all = NetworkInterface.getNetworkInterfaces().asSequence()
            .filter { it.isUp && !it.isLoopback }
            .sortedBy { n -> if (n.name.startsWith("wlan") || n.name.startsWith("eth")) 0 else 1 }
            .flatMap { it.inetAddresses.asSequence() }
            .filter { usable(it) }.toList()
        return all.firstOrNull { it.isSiteLocalAddress } ?: all.firstOrNull { (it.address[0].toInt() and 0xff) == 100 }
    }

    private fun usable(a: InetAddress) = a is Inet4Address && !a.isLoopbackAddress && !a.isLinkLocalAddress && !a.isAnyLocalAddress

    /** Devices on the home network: private addresses (and 100.64/10, which some hotspots and routers hand out). */
    fun isHome(a: InetAddress): Boolean {
        val b = a.address
        return a.isSiteLocalAddress || a.isLinkLocalAddress || a.isLoopbackAddress ||
            (b.size == 4 && (b[0].toInt() and 0xff) == 100 && (b[1].toInt() and 0xc0) == 64) ||
            (b.size == 16 && (b[0].toInt() and 0xfe) == 0xfc)
    }
}
