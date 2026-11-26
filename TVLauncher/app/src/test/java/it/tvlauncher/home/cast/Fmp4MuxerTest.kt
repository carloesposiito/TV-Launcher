package it.tvlauncher.home.cast

import it.tvlauncher.home.cast.web.AnnexB
import it.tvlauncher.home.cast.web.Fmp4Muxer
import java.nio.ByteBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Fmp4MuxerTest {
    private val sc4 = byteArrayOf(0, 0, 0, 1)
    private val sc3 = byteArrayOf(0, 0, 1)

    // SPS: type 7, profile 0x4D (Main), compat 0x40, level 0x1F
    private val sps = byteArrayOf(0x67, 0x4D, 0x40, 0x1F, 0x11, 0x22)
    private val pps = byteArrayOf(0x68, 0xEE.toByte(), 0x3C, 0x80.toByte())
    private val config = sc4 + sps + sc4 + pps
    private val idr = byteArrayOf(0x65, 1, 2, 3, 4)
    private val slice = byteArrayOf(0x41, 9, 8, 7)
    private val asc = byteArrayOf(0x11, 0x90.toByte()) // AAC-LC 48 kHz stereo

    private fun muxer(audio: Boolean = true) =
        Fmp4Muxer.create(config, 1280, 720, if (audio) Fmp4Muxer.AudioSpec(asc, 48_000, 2) else null)!!

    // --- tiny box reader ---

    private class B(val type: String, val start: Int, val size: Int)

    private fun boxes(d: ByteArray, from: Int = 0, to: Int = d.size): List<B> {
        val out = mutableListOf<B>()
        var p = from
        while (p < to) {
            val size = ByteBuffer.wrap(d, p, 4).int
            val type = String(d, p + 4, 4, Charsets.US_ASCII)
            assertTrue("bad box size $size at $p", size >= 8 && p + size <= to)
            out += B(type, p, size)
            p += size
        }
        assertEquals("boxes do not tile the buffer", to, p)
        return out
    }

    private fun child(d: ByteArray, parent: B, type: String) =
        boxes(d, parent.start + 8, parent.start + parent.size).firstOrNull { it.type == type }

    private fun contains(d: ByteArray, text: String): Boolean {
        val t = text.toByteArray(Charsets.ISO_8859_1) // 1 char = 1 byte, so binary SPS/PPS survive the round trip
        return (0..d.size - t.size).any { i -> t.indices.all { d[i + it] == t[it] } }
    }

    private fun u32(d: ByteArray, pos: Int) = ByteBuffer.wrap(d, pos, 4).int
    private fun u64(d: ByteArray, pos: Int) = ByteBuffer.wrap(d, pos, 8).long

    // --- Annex B ---

    @Test
    fun avccDropsSpsPpsAndUsesLengthPrefixes() {
        val out = AnnexB.toAvcc(sc4 + sps + sc4 + pps + sc4 + idr)
        assertArrayEquals(byteArrayOf(0, 0, 0, idr.size.toByte()) + idr, out)
    }

    @Test
    fun avccHandlesThreeByteStartCodesAndSeveralNals() {
        val out = AnnexB.toAvcc(sc3 + idr + sc3 + slice)
        assertArrayEquals(byteArrayOf(0, 0, 0, 5) + idr + byteArrayOf(0, 0, 0, 4) + slice, out)
    }

    @Test
    fun avccOfNothingIsEmpty() {
        assertEquals(0, AnnexB.toAvcc(ByteArray(0)).size)
        assertEquals(0, AnnexB.toAvcc(sc4 + sps).size)
    }

    @Test
    fun configNeedsBothSpsAndPps() {
        assertNotNull(Fmp4Muxer.create(config, 1280, 720, null))
        assertNull(Fmp4Muxer.create(sc4 + sps, 1280, 720, null))
        assertNull(Fmp4Muxer.create(ByteArray(0), 1280, 720, null))
    }

    @Test
    fun codecStringFromSps() {
        assertEquals("avc1.4D401F,mp4a.40.2", muxer().codecs)
        assertEquals("avc1.4D401F", muxer(audio = false).codecs)
    }

    // --- init segment ---

    @Test
    fun initSegmentHasFtypThenMoov() {
        val init = muxer().initSegment()
        assertEquals(listOf("ftyp", "moov"), boxes(init).map { it.type })
    }

    @Test
    fun initSegmentDescribesBothTracks() {
        val init = muxer().initSegment()
        val moov = boxes(init).first { it.type == "moov" }
        val kids = boxes(init, moov.start + 8, moov.start + moov.size).map { it.type }
        assertEquals(listOf("mvhd", "trak", "trak", "mvex"), kids)
        assertTrue(contains(init, "avcC"))
        assertTrue(contains(init, "mp4a"))
        assertTrue(contains(init, "esds"))
    }

    @Test
    fun initSegmentWithoutAudioHasOneTrack() {
        val init = muxer(audio = false).initSegment()
        val moov = boxes(init).first { it.type == "moov" }
        val kids = boxes(init, moov.start + 8, moov.start + moov.size).map { it.type }
        assertEquals(listOf("mvhd", "trak", "mvex"), kids)
        assertFalse(contains(init, "mp4a"))
    }

    @Test
    fun avcCCarriesSpsAndPps() {
        val init = muxer().initSegment()
        assertTrue(contains(init, String(sps, Charsets.ISO_8859_1)))
        assertTrue(contains(init, String(pps, Charsets.ISO_8859_1)))
    }

    // --- video fragments ---

    @Test
    fun firstVideoFrameIsHeldUntilTheNextOneGivesItsDuration() {
        val m = muxer()
        assertNull(m.video(1_000_000, true, sc4 + idr))
        val frag = m.video(1_033_000, false, sc4 + slice)
        assertNotNull(frag)
        assertEquals(listOf("moof", "mdat"), boxes(frag!!).map { it.type })
    }

    @Test
    fun deltaFramesBeforeTheFirstKeyframeAreIgnored() {
        val m = muxer()
        assertNull(m.video(1_000_000, false, sc4 + slice))
        assertNull(m.video(1_033_000, false, sc4 + slice))
        assertNull(m.video(1_066_000, true, sc4 + idr)) // first kept frame, held
        assertNotNull(m.video(1_100_000, false, sc4 + slice))
    }

    @Test
    fun trunOffsetPointsAtTheMdatPayload() {
        val m = muxer()
        m.video(0, true, sc4 + idr)
        val frag = m.video(33_000, false, sc4 + slice)!!
        val (moof, mdat) = boxes(frag)
        val traf = child(frag, moof, "traf")!!
        val trun = child(frag, traf, "trun")!!
        val dataOffset = u32(frag, trun.start + 8 + 8) // version/flags, sample_count, then data_offset
        assertEquals(mdat.start + 8, moof.start + dataOffset)
    }

    @Test
    fun durationAndTimeComeFromTimestamps() {
        val m = muxer()
        m.video(5_000_000, true, sc4 + idr)
        val first = m.video(5_040_000, false, sc4 + slice)!!
        val second = m.video(5_100_000, false, sc4 + slice)!!

        fun tfdtAndDuration(frag: ByteArray): Pair<Long, Int> {
            val moof = boxes(frag).first { it.type == "moof" }
            val traf = boxes(frag, moof.start + 8, moof.start + moof.size).first { it.type == "traf" }
            val parts = boxes(frag, traf.start + 8, traf.start + traf.size)
            val tfdt = parts.first { it.type == "tfdt" }
            val trun = parts.first { it.type == "trun" }
            return u64(frag, tfdt.start + 12) to u32(frag, trun.start + 8 + 12) // after ver/flags, count, offset
        }
        assertEquals(0L to 40_000, tfdtAndDuration(first))
        assertEquals(40_000L to 60_000, tfdtAndDuration(second))
    }

    @Test
    fun mdatHoldsTheAvccSample() {
        val m = muxer()
        m.video(0, true, sc4 + idr)
        val frag = m.video(33_000, false, sc4 + slice)!!
        val mdat = boxes(frag).first { it.type == "mdat" }
        val payload = frag.copyOfRange(mdat.start + 8, mdat.start + mdat.size)
        assertArrayEquals(byteArrayOf(0, 0, 0, 5) + idr, payload)
    }

    // --- audio fragments ---

    @Test
    fun audioBeforeTheFirstVideoKeyframeIsDropped() {
        val m = muxer()
        assertNull(m.audio(0, byteArrayOf(1, 2, 3)))
    }

    @Test
    fun audioIsContinuousAfterTheFirstFrame() {
        val m = muxer()
        m.video(1_000_000, true, sc4 + idr)
        val a1 = m.audio(1_000_000, byteArrayOf(1))!!
        val a2 = m.audio(1_021_333, byteArrayOf(2))!!

        fun tfdt(frag: ByteArray): Long {
            val moof = boxes(frag).first { it.type == "moof" }
            val traf = boxes(frag, moof.start + 8, moof.start + moof.size).first { it.type == "traf" }
            return u64(frag, boxes(frag, traf.start + 8, traf.start + traf.size).first { it.type == "tfdt" }.start + 12)
        }
        assertEquals(0L, tfdt(a1))
        assertEquals(1024L, tfdt(a2)) // exactly one AAC frame later, whatever the timestamps say
    }

    @Test
    fun audioEarlierThanTheVideoStartIsDropped() {
        val m = muxer()
        m.video(1_000_000, true, sc4 + idr)
        assertNull(m.audio(900_000, byteArrayOf(1)))
        assertNotNull(m.audio(1_010_000, byteArrayOf(1)))
    }

    @Test
    fun noAudioTrackMeansNoAudioFragments() {
        val m = muxer(audio = false)
        m.video(0, true, sc4 + idr)
        assertNull(m.audio(0, byteArrayOf(1)))
    }
}
