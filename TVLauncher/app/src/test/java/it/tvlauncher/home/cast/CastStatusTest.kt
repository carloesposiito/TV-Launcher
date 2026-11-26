package it.tvlauncher.home.cast

import org.junit.Assert.assertEquals
import org.junit.Test

class CastStatusTest {
    @Test
    fun showsAddressAndWebPort() {
        assertEquals("Trasmettendo su 192.168.1.3:8767", CastStatus.text("192.168.1.3", 0))
    }

    @Test
    fun oneViewerIsSingular() {
        assertEquals("Trasmettendo su 192.168.1.3:8767 · 1 spettatore", CastStatus.text("192.168.1.3", 1))
    }

    @Test
    fun severalViewersArePlural() {
        assertEquals("Trasmettendo su 10.0.0.5:8767 · 3 spettatori", CastStatus.text("10.0.0.5", 3))
    }

    @Test
    fun negativeCountIsIgnored() {
        assertEquals("Trasmettendo su 10.0.0.5:8767", CastStatus.text("10.0.0.5", -1))
    }

    @Test
    fun adbPortIsStrippedFromTheAddress() {
        // The launcher's address can read "ip:5555" when ADB over TCP is on; the web page lives on its own port.
        assertEquals("192.168.1.3", CastStatus.ip("192.168.1.3:5555"))
        assertEquals("192.168.1.3", CastStatus.ip("192.168.1.3"))
        assertEquals(null, CastStatus.ip(null))
        assertEquals(null, CastStatus.ip(""))
    }
}
