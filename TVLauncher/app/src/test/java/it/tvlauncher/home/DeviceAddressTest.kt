package it.tvlauncher.home

import it.tvlauncher.home.network.DeviceAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeviceAddressTest {
    @Test
    fun ipWithPort() = assertEquals("192.168.1.2:5555", DeviceAddress.format("192.168.1.2", 5555))

    @Test
    fun ipWithoutPort() = assertEquals("192.168.1.2", DeviceAddress.format("192.168.1.2", null))

    @Test
    fun noIpMeansNothingToShow() {
        assertNull(DeviceAddress.format(null, 5555))
        assertNull(DeviceAddress.format("", null))
    }

    @Test
    fun parsesValidPort() {
        assertEquals(5555, DeviceAddress.parsePort("5555\n"))
        assertEquals(65535, DeviceAddress.parsePort("65535"))
    }

    @Test
    fun rejectsInvalidPort() {
        assertNull(DeviceAddress.parsePort(null))
        assertNull(DeviceAddress.parsePort(""))
        assertNull(DeviceAddress.parsePort("-1"))
        assertNull(DeviceAddress.parsePort("0"))
        assertNull(DeviceAddress.parsePort("65536"))
        assertNull(DeviceAddress.parsePort("abc"))
    }
}
