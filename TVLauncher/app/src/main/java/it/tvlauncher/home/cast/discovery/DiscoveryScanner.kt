package it.tvlauncher.home.cast.discovery

import android.content.Context
import android.net.ConnectivityManager
import android.os.SystemClock
import it.tvlauncher.home.cast.Cast
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.SocketTimeoutException

/** Receiver side: asks the LAN who is sharing and collects the answers. Blocking: call it off the main thread. */
object DiscoveryScanner {
    private const val WINDOW_MS = 1_200L
    private const val POLL_MS = 150

    fun scan(context: Context): List<CastPeer> {
        val query = DiscoveryPacket.encodeQuery()
        val targets = broadcastTargets(context)
        val found = LinkedHashMap<String, CastPeer>()
        val buf = ByteArray(256)

        DatagramSocket().use { s ->
            s.broadcast = true
            s.soTimeout = POLL_MS
            val start = SystemClock.elapsedRealtime()
            var sends = 0
            while (SystemClock.elapsedRealtime() - start < WINDOW_MS) {
                // Twice, in case a UDP packet is lost.
                if (sends == 0 || (sends == 1 && SystemClock.elapsedRealtime() - start > WINDOW_MS / 2)) {
                    targets.forEach { runCatching { s.send(DatagramPacket(query, query.size, it, Cast.DISCOVERY_PORT)) } }
                    sends++
                }
                val p = DatagramPacket(buf, buf.size)
                try {
                    s.receive(p)
                } catch (e: SocketTimeoutException) {
                    continue
                }
                val reply = DiscoveryPacket.decodeReply(buf, p.length) ?: continue
                val host = p.address.hostAddress ?: continue
                found[host] = CastPeer(reply.name, host, reply.port)
            }
        }
        return found.values.toList()
    }

    /** The limited broadcast plus the subnet broadcast: some routers or TVs only pass one of them. */
    private fun broadcastTargets(context: Context): List<InetAddress> {
        val targets = mutableListOf(InetAddress.getByName("255.255.255.255"))
        runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java)
            val link = cm.activeNetwork?.let { cm.getLinkProperties(it) }
            link?.linkAddresses
                ?.firstOrNull { it.address is Inet4Address && !it.address.isLoopbackAddress }
                ?.let { targets += InetAddress.getByAddress(Subnet.broadcast(it.address.address, it.prefixLength)) }
        }
        return targets.distinct()
    }
}
