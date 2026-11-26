package it.tvlauncher.home.cast.discovery

import android.util.Log
import it.tvlauncher.home.cast.Cast
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress

/** Sender side: while sharing, answers every discovery query with this TV's name and video port. */
class DiscoveryResponder(private val name: String, private val videoPort: Int) {
    private var socket: DatagramSocket? = null
    private var thread: Thread? = null

    fun start() {
        val s = DatagramSocket(null).apply {
            reuseAddress = true
            bind(InetSocketAddress(Cast.DISCOVERY_PORT)) // wildcard address: receives broadcasts too
        }
        socket = s
        thread = Thread({ loop(s) }, "cast-discovery").also { it.start() }
    }

    fun stop() {
        runCatching { socket?.close() } // unblocks receive()
        runCatching { thread?.join(500) }
    }

    private fun loop(s: DatagramSocket) {
        val reply = DiscoveryPacket.encodeReply(name, videoPort)
        val buf = ByteArray(64)
        while (!s.isClosed) {
            val p = DatagramPacket(buf, buf.size)
            try {
                s.receive(p)
            } catch (e: IOException) {
                if (!s.isClosed) Log.w(TAG, "receive failed", e)
                break
            }
            if (!DiscoveryPacket.isQuery(buf, p.length)) continue
            runCatching { s.send(DatagramPacket(reply, reply.size, p.address, p.port)) }
        }
    }

    private companion object {
        const val TAG = "DiscoveryResponder"
    }
}
