package io.github.sherazi5110.cloudstream

import okhttp3.Dns
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetAddress
import java.net.UnknownHostException

class UnblockTest {
    private val real = listOf(InetAddress.getByAddress("site.example", byteArrayOf(104, 21, 3, 7)))
    private var secureAsked = 0
    private val secure: (String) -> List<InetAddress>? = { secureAsked++; real }
    private fun dns(answer: (String) -> List<InetAddress>) = Unblock.AutoDns(Dns { answer(it) }, secure, on = { true })

    @Before fun clear() { Unblock.reset(); secureAsked = 0 }

    @Test fun workingSitesNeverTouchTheSecureDns() {
        assertEquals(real, dns { real }.lookup("site.example"))
        assertEquals(0, secureAsked)
        assertFalse(Unblock.needs("site.example"))
    }

    @Test fun aSiteTheNetworkWontNameIsFoundAndRemembered() {
        val d = dns { throw UnknownHostException(it) }
        assertEquals(real, d.lookup("blocked.example"))
        assertTrue(Unblock.needs("blocked.example"))
        assertEquals(real, d.lookup("blocked.example"))
    }

    @Test fun aBlockServerAnswerIsReplaced() {
        val sinkhole = listOf(InetAddress.getByAddress("x", byteArrayOf(0, 0, 0, 0)))
        assertEquals(real, dns { sinkhole }.lookup("blocked.example"))
        assertTrue(Unblock.needs("blocked.example"))
    }

    @Test fun aServerOnYourOwnNetworkIsKept() {
        val lan = listOf(InetAddress.getByAddress("nas.home", byteArrayOf(192.toByte(), 168.toByte(), 1, 20)))
        val d = Unblock.AutoDns(Dns { lan }, { lan }, on = { true })
        assertEquals(lan, d.lookup("nas.home.lan"))
        assertFalse(Unblock.needs("nas.home.lan"))
    }

    @Test fun offMeansOff() {
        val d = Unblock.AutoDns(Dns { throw UnknownHostException(it) }, secure, on = { false })
        assertTrue(runCatching { d.lookup("blocked.example") }.isFailure)
        assertEquals(0, secureAsked)
    }

    @Test fun ipAddressesAreLeftAlone() {
        assertTrue(Unblock.isIp("192.168.1.1")); assertTrue(Unblock.isIp("::1"))
        assertFalse(Unblock.isIp("1ad.be")); assertFalse(Unblock.isIp("cdn1.site.com"))
    }
}
