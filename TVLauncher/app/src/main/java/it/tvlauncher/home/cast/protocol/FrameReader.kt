package it.tvlauncher.home.cast.protocol

import java.io.InputStream
import java.nio.ByteBuffer

class FrameReader(private val input: InputStream) {
    /** Next frame, or null when the peer closed the socket exactly between two frames. */
    fun read(): Frame? {
        val header = ByteArray(Frame.HEADER_SIZE)
        val first = readFully(header, 0, header.size)
        if (first == 0) return null
        if (first < header.size) throw ProtocolException("truncated header")

        val b = ByteBuffer.wrap(header)
        val typeId = b.get().toInt() and 0xff
        val flags = b.get().toInt() and 0xff
        val pts = b.long
        val len = b.int
        val type = FrameType.of(typeId) ?: throw ProtocolException("unknown frame type $typeId")
        if (len < 0 || len > Frame.MAX_PAYLOAD) throw ProtocolException("bad payload length $len")

        val payload = ByteArray(len)
        if (readFully(payload, 0, len) < len) throw ProtocolException("truncated payload")
        return Frame(type, flags, pts, payload)
    }

    /** Reads up to [len] bytes; returns how many arrived before EOF. */
    private fun readFully(buf: ByteArray, off: Int, len: Int): Int {
        var got = 0
        while (got < len) {
            val n = input.read(buf, off + got, len - got)
            if (n < 0) break
            got += n
        }
        return got
    }
}
