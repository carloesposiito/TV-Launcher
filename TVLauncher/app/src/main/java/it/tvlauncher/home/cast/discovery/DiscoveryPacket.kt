package it.tvlauncher.home.cast.discovery

import java.nio.ByteBuffer

/** A TV that is sharing its screen right now. */
data class CastPeer(val name: String, val host: String, val port: Int)

/**
 * UDP messages of the discovery. A Receiver broadcasts a query; every Sender that is sharing answers
 * the asker directly with its name and video port.
 *
 * Query: `"TVLQ" version`. Reply: `"TVLR" version port(2, big endian) name(UTF-8, rest)`.
 */
object DiscoveryPacket {
    const val VERSION = 1
    const val MAX_NAME_CHARS = 40
    private const val FALLBACK_NAME = "TV"
    private val QUERY_MAGIC = "TVLQ".toByteArray(Charsets.US_ASCII)
    private val REPLY_MAGIC = "TVLR".toByteArray(Charsets.US_ASCII)
    private const val REPLY_HEADER = 4 + 1 + 2

    data class Reply(val name: String, val port: Int)

    fun encodeQuery(): ByteArray = QUERY_MAGIC + byteArrayOf(VERSION.toByte())

    fun isQuery(data: ByteArray, length: Int): Boolean =
        length == QUERY_MAGIC.size + 1 && startsWith(data, QUERY_MAGIC) && data[QUERY_MAGIC.size].toInt() == VERSION

    fun encodeReply(name: String, port: Int): ByteArray {
        val bytes = name.trim().take(MAX_NAME_CHARS).toByteArray(Charsets.UTF_8)
        return ByteBuffer.allocate(REPLY_HEADER + bytes.size)
            .put(REPLY_MAGIC)
            .put(VERSION.toByte())
            .putShort(port.toShort())
            .put(bytes)
            .array()
    }

    /** Null for anything that is not a valid reply: the port is open to the whole LAN, so be strict. */
    fun decodeReply(data: ByteArray, length: Int): Reply? {
        if (length < REPLY_HEADER || length > data.size || !startsWith(data, REPLY_MAGIC)) return null
        if (data[REPLY_MAGIC.size].toInt() != VERSION) return null
        val port = ((data[5].toInt() and 0xff) shl 8) or (data[6].toInt() and 0xff)
        if (port == 0) return null
        val name = String(data, REPLY_HEADER, length - REPLY_HEADER, Charsets.UTF_8).trim().take(MAX_NAME_CHARS)
        return Reply(name.ifEmpty { FALLBACK_NAME }, port)
    }

    private fun startsWith(data: ByteArray, prefix: ByteArray): Boolean =
        data.size >= prefix.size && prefix.indices.all { data[it] == prefix[it] }
}

object Subnet {
    /** Broadcast address of the subnet of [ip] (4 bytes) with a prefix of [prefix] bits. */
    fun broadcast(ip: ByteArray, prefix: Int): ByteArray {
        val p = prefix.coerceIn(0, 32)
        val addr = ByteBuffer.wrap(ip).int
        // Kotlin shifts by (n mod 32), so 0 and 32 need their own cases.
        val hostMask = when (p) {
            0 -> -1
            32 -> 0
            else -> -1 ushr p
        }
        return ByteBuffer.allocate(4).putInt(addr or hostMask).array()
    }
}

/** Keeps TVs in the list for a while after their last answer, so one lost UDP packet does not make them blink. */
class PeerList(private val ttlMs: Long) {
    private class Seen(val peer: CastPeer, val atMs: Long)

    private val seen = LinkedHashMap<String, Seen>()

    fun update(found: List<CastPeer>, nowMs: Long): List<CastPeer> {
        found.forEach { seen[it.host] = Seen(it, nowMs) }
        seen.entries.removeAll { nowMs - it.value.atMs > ttlMs }
        return seen.values.map { it.peer }.sortedBy { it.name.lowercase() }
    }
}
