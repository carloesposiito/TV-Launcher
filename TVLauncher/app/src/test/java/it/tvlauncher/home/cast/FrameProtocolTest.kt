package it.tvlauncher.home.cast

import it.tvlauncher.home.cast.protocol.Frame
import it.tvlauncher.home.cast.protocol.FrameReader
import it.tvlauncher.home.cast.protocol.FrameType
import it.tvlauncher.home.cast.protocol.FrameWriter
import it.tvlauncher.home.cast.protocol.Hello
import it.tvlauncher.home.cast.protocol.ProtocolException
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class FrameProtocolTest {
    private fun bytes(vararg frames: Frame): ByteArray {
        val out = ByteArrayOutputStream()
        val w = FrameWriter(out)
        frames.forEach(w::write)
        return out.toByteArray()
    }

    @Test
    fun roundTripKeepsAllFields() {
        val f = Frame(FrameType.Video, Frame.FLAG_KEY, 1_234_567_890_123L, byteArrayOf(1, 2, 3, -1))
        val r = FrameReader(ByteArrayInputStream(bytes(f))).read()!!
        assertEquals(FrameType.Video, r.type)
        assertEquals(Frame.FLAG_KEY, r.flags)
        assertEquals(1_234_567_890_123L, r.ptsUs)
        assertArrayEquals(byteArrayOf(1, 2, 3, -1), r.payload)
    }

    @Test
    fun readsFramesInOrderThenNullAtCleanEof() {
        val reader = FrameReader(ByteArrayInputStream(bytes(Frame(FrameType.Audio, 0, 1, byteArrayOf(9)), Frame(FrameType.Bye))))
        assertEquals(FrameType.Audio, reader.read()!!.type)
        assertEquals(FrameType.Bye, reader.read()!!.type)
        assertNull(reader.read())
    }

    @Test
    fun emptyPayloadIsValid() {
        val r = FrameReader(ByteArrayInputStream(bytes(Frame(FrameType.Bye)))).read()!!
        assertEquals(0, r.payload.size)
    }

    @Test
    fun truncatedHeaderFails() {
        val data = bytes(Frame(FrameType.Video, 0, 0, byteArrayOf(1))).copyOf(5)
        assertFails(data)
    }

    @Test
    fun truncatedPayloadFails() {
        val full = bytes(Frame(FrameType.Video, 0, 0, ByteArray(100)))
        assertFails(full.copyOf(full.size - 1))
    }

    @Test
    fun unknownTypeFails() {
        val data = bytes(Frame(FrameType.Bye))
        data[0] = 99
        assertFails(data)
    }

    @Test
    fun oversizedLengthFailsWithoutAllocating() {
        val data = bytes(Frame(FrameType.Video))
        // length field = bytes 10..13, set to Int.MAX_VALUE
        data[10] = 0x7f; data[11] = -1; data[12] = -1; data[13] = -1
        assertFails(data)
    }

    @Test
    fun negativeLengthFails() {
        val data = bytes(Frame(FrameType.Video))
        data[10] = -1; data[11] = -1; data[12] = -1; data[13] = -1
        assertFails(data)
    }

    @Test
    fun helloRoundTrip() {
        val h = Hello(Hello.VERSION, 1280, 720, 48_000, 2)
        assertEquals(h, Hello.decode(h.encode()))
    }

    @Test
    fun helloWithoutAudio() {
        val h = Hello(Hello.VERSION, 1920, 1080, 0, 0)
        assertEquals(h, Hello.decode(h.encode()))
        assertTrue(!h.hasAudio)
    }

    @Test
    fun helloWrongSizeFails() {
        try {
            Hello.decode(ByteArray(3))
            fail("expected ProtocolException")
        } catch (_: ProtocolException) {
        }
    }

    private fun assertFails(data: ByteArray) {
        try {
            FrameReader(ByteArrayInputStream(data)).read()
            fail("expected ProtocolException")
        } catch (_: ProtocolException) {
        }
    }
}
