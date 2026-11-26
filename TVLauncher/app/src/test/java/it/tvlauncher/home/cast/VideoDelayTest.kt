package it.tvlauncher.home.cast

import org.junit.Assert.assertEquals
import org.junit.Test

class VideoDelayTest {
    @Test
    fun stepsUpAndDownByFiftyMs() {
        assertEquals(200, Cast.adjustDelay(150, 1))
        assertEquals(100, Cast.adjustDelay(150, -1))
    }

    @Test
    fun neverBelowZero() {
        assertEquals(0, Cast.adjustDelay(0, -1))
        assertEquals(0, Cast.adjustDelay(30, -1))
    }

    @Test
    fun neverAboveMax() {
        assertEquals(Cast.SYNC_MAX_MS, Cast.adjustDelay(Cast.SYNC_MAX_MS, 1))
        assertEquals(Cast.SYNC_MAX_MS, Cast.adjustDelay(Cast.SYNC_MAX_MS - 10, 1))
    }

    @Test
    fun savedGarbageIsClamped() {
        assertEquals(Cast.SYNC_MAX_MS, Cast.adjustDelay(99_999, 0))
        assertEquals(0, Cast.adjustDelay(-500, 0))
    }
}
