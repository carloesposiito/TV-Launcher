package it.tvlauncher.home.cast

import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceNameTest {
    @Test
    fun takesTheFirstUsableCandidate() {
        assertEquals("Salotto", DeviceName.pick(listOf(null, "  ", "Salotto", "R2 Plus")))
    }

    @Test
    fun trimsSpaces() {
        assertEquals("Camera", DeviceName.pick(listOf("  Camera  ")))
    }

    @Test
    fun fallsBackWhenNothingIsUsable() {
        assertEquals("TV", DeviceName.pick(listOf(null, "", "   ")))
        assertEquals("TV", DeviceName.pick(emptyList()))
    }

    @Test
    fun longNameIsCut() {
        assertEquals(DeviceName.MAX_CHARS, DeviceName.pick(listOf("a".repeat(100))).length)
    }
}
