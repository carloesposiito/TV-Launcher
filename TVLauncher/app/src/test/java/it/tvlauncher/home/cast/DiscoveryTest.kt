package it.tvlauncher.home.cast

import it.tvlauncher.home.cast.discovery.CastPeer
import it.tvlauncher.home.cast.discovery.DiscoveryPacket
import it.tvlauncher.home.cast.discovery.PeerList
import it.tvlauncher.home.cast.discovery.Subnet
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoveryTest {
    private fun ip(a: Int, b: Int, c: Int, d: Int) = byteArrayOf(a.toByte(), b.toByte(), c.toByte(), d.toByte())

    // --- packets ---

    @Test
    fun queryRoundTrip() {
        val q = DiscoveryPacket.encodeQuery()
        assertTrue(DiscoveryPacket.isQuery(q, q.size))
    }

    @Test
    fun queryRejectsWrongMagicAndShortData() {
        val q = DiscoveryPacket.encodeQuery()
        assertFalse(DiscoveryPacket.isQuery(q, q.size - 1))
        assertFalse(DiscoveryPacket.isQuery("HTTP/".toByteArray(), 5))
        assertFalse(DiscoveryPacket.isQuery(ByteArray(0), 0))
    }

    @Test
    fun aReplyIsNotAQuery() {
        val r = DiscoveryPacket.encodeReply("Salotto", 8765)
        assertFalse(DiscoveryPacket.isQuery(r, r.size))
    }

    @Test
    fun replyRoundTrip() {
        val r = DiscoveryPacket.encodeReply("Salotto", 8765)
        assertEquals(DiscoveryPacket.Reply("Salotto", 8765), DiscoveryPacket.decodeReply(r, r.size))
    }

    @Test
    fun replyKeepsUnicode() {
        val r = DiscoveryPacket.encodeReply("Camera è così 📺", 9000)
        assertEquals("Camera è così 📺", DiscoveryPacket.decodeReply(r, r.size)!!.name)
    }

    @Test
    fun replyWithLongNameIsCut() {
        val r = DiscoveryPacket.encodeReply("x".repeat(500), 8765)
        assertEquals(DiscoveryPacket.MAX_NAME_CHARS, DiscoveryPacket.decodeReply(r, r.size)!!.name.length)
    }

    @Test
    fun blankNameBecomesTv() {
        val r = DiscoveryPacket.encodeReply("   ", 8765)
        assertEquals("TV", DiscoveryPacket.decodeReply(r, r.size)!!.name)
    }

    @Test
    fun decodeReplyIgnoresBytesPastLength() {
        val r = DiscoveryPacket.encodeReply("Sala", 8765)
        val padded = r.copyOf(512) // a receive buffer is bigger than the datagram
        assertEquals("Sala", DiscoveryPacket.decodeReply(padded, r.size)!!.name)
    }

    @Test
    fun badRepliesAreRejected() {
        val good = DiscoveryPacket.encodeReply("Sala", 8765)
        assertNull(DiscoveryPacket.decodeReply(good, 4)) // too short
        assertNull(DiscoveryPacket.decodeReply(DiscoveryPacket.encodeQuery(), 5)) // wrong magic
        assertNull(DiscoveryPacket.decodeReply(good.copyOf().also { it[4] = 99 }, good.size)) // other version
        assertNull(DiscoveryPacket.decodeReply(good.copyOf().also { it[5] = 0; it[6] = 0 }, good.size)) // port 0
    }

    // --- subnet broadcast ---

    @Test
    fun broadcastOfCommonSubnets() {
        assertArrayEquals(ip(192, 168, 1, 255), Subnet.broadcast(ip(192, 168, 1, 119), 24))
        assertArrayEquals(ip(192, 168, 255, 255), Subnet.broadcast(ip(192, 168, 1, 119), 16))
        assertArrayEquals(ip(10, 0, 2, 3), Subnet.broadcast(ip(10, 0, 2, 2), 30))
    }

    @Test
    fun broadcastEdgePrefixes() {
        assertArrayEquals(ip(255, 255, 255, 255), Subnet.broadcast(ip(10, 1, 2, 3), 0))
        assertArrayEquals(ip(10, 1, 2, 3), Subnet.broadcast(ip(10, 1, 2, 3), 32))
    }

    // --- peer list ---

    private fun peer(name: String, host: String) = CastPeer(name, host, 8765)

    @Test
    fun peersAreSortedByNameIgnoringCase() {
        val l = PeerList(6_000)
        val out = l.update(listOf(peer("camera", "10.0.0.3"), peer("Bagno", "10.0.0.2"), peer("Salotto", "10.0.0.1")), 0)
        assertEquals(listOf("Bagno", "camera", "Salotto"), out.map { it.name })
    }

    @Test
    fun aPeerSurvivesOneMissedScanButNotForever() {
        val l = PeerList(6_000)
        l.update(listOf(peer("Sala", "10.0.0.1")), 0)
        assertEquals(1, l.update(emptyList(), 3_000).size)
        assertEquals(0, l.update(emptyList(), 6_001).size)
    }

    @Test
    fun sameHostKeepsOneEntryWithNewestName() {
        val l = PeerList(6_000)
        l.update(listOf(peer("Sala", "10.0.0.1")), 0)
        val out = l.update(listOf(peer("Salotto", "10.0.0.1")), 1_000)
        assertEquals(listOf("Salotto"), out.map { it.name })
    }

    @Test
    fun emptyListStaysEmpty() {
        assertTrue(PeerList(6_000).update(emptyList(), 0).isEmpty())
    }
}
