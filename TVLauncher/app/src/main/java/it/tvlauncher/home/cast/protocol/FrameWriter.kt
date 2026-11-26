package it.tvlauncher.home.cast.protocol

import java.io.OutputStream
import java.nio.ByteBuffer

/** Thread-safe: the audio and video encoders write to the same socket. */
class FrameWriter(private val out: OutputStream) {
    fun write(frame: Frame) {
        require(frame.payload.size <= Frame.MAX_PAYLOAD) { "payload too large" }
        // One buffer, one write: frames from two threads never interleave.
        val buf = ByteBuffer.allocate(Frame.HEADER_SIZE + frame.payload.size)
            .put(frame.type.id.toByte())
            .put(frame.flags.toByte())
            .putLong(frame.ptsUs)
            .putInt(frame.payload.size)
            .put(frame.payload)
        synchronized(this) {
            out.write(buf.array())
            out.flush()
        }
    }
}
