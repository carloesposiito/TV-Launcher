package it.tvlauncher.home.cast.web

import java.nio.ByteBuffer

/** H.264 in "Annex B" form (start codes) as the encoder writes it, and in the length-prefixed form MP4 wants. */
object AnnexB {
    private const val NAL_SPS = 7
    private const val NAL_PPS = 8

    /** NAL units without their start codes. */
    fun nalUnits(data: ByteArray): List<ByteArray> {
        val starts = ArrayList<Int>() // first byte after each 00 00 01
        var i = 0
        while (i + 2 < data.size) {
            if (data[i].toInt() == 0 && data[i + 1].toInt() == 0 && data[i + 2].toInt() == 1) {
                starts += i + 3
                i += 3
            } else {
                i++
            }
        }
        return starts.mapIndexed { k, begin ->
            var end = if (k + 1 < starts.size) starts[k + 1] - 3 else data.size
            while (end > begin && data[end - 1].toInt() == 0) end-- // zero of a 4-byte start code
            data.copyOfRange(begin, end)
        }.filter { it.isNotEmpty() }
    }

    fun nalType(nal: ByteArray): Int = nal[0].toInt() and 0x1f

    /** Slices only, each with a 4-byte length. SPS/PPS live in the init segment, not in the samples. */
    fun toAvcc(data: ByteArray): ByteArray {
        val nals = nalUnits(data).filter { nalType(it) != NAL_SPS && nalType(it) != NAL_PPS }
        val out = ByteBuffer.allocate(nals.sumOf { 4 + it.size })
        nals.forEach { out.putInt(it.size).put(it) }
        return out.array()
    }

    fun sps(config: ByteArray): ByteArray? = nalUnits(config).firstOrNull { nalType(it) == NAL_SPS }
    fun pps(config: ByteArray): ByteArray? = nalUnits(config).firstOrNull { nalType(it) == NAL_PPS }
}

/**
 * Packs the encoder's frames into fragmented MP4 for a browser's Media Source Extensions: one init segment,
 * then one tiny `moof`+`mdat` fragment per frame. Not thread safe: one muxer per viewer.
 *
 * Video times are in microseconds (timescale 1 000 000), audio in samples. Video frames are held back one frame
 * so each fragment can state its exact duration; that costs about 33 ms.
 */
class Fmp4Muxer private constructor(
    private val sps: ByteArray,
    private val pps: ByteArray,
    private val width: Int,
    private val height: Int,
    private val audio: AudioSpec?,
) {
    class AudioSpec(val config: ByteArray, val sampleRate: Int, val channels: Int)

    private class Pending(val ptsUs: Long, val key: Boolean, val sample: ByteArray)

    private var sequence = 0
    private var baseUs = -1L
    private var pending: Pending? = null
    private var nextAudioTime = -1L

    /** For `MediaSource.isTypeSupported` and `addSourceBuffer`. */
    val codecs: String = buildString {
        append("avc1.")
        for (i in 1..3) append("%02X".format(sps[i].toInt() and 0xff))
        if (audio != null) append(",mp4a.40.2")
    }

    fun initSegment(): ByteArray {
        val tracks = mutableListOf(videoTrack())
        if (audio != null) tracks += audioTrack(audio)
        val trex = tracks.indices.map { trex(it + 1) }
        return ftyp() + Mp4.box("moov", mvhd(tracks.size + 1), *tracks.toTypedArray(), Mp4.box("mvex", *trex.toTypedArray()))
    }

    /** A fragment for the previous frame once this one tells its duration; null while waiting for a keyframe. */
    fun video(ptsUs: Long, key: Boolean, annexB: ByteArray): ByteArray? {
        if (baseUs < 0 && !key) return null
        val sample = AnnexB.toAvcc(annexB)
        if (sample.isEmpty()) return null
        if (baseUs < 0) baseUs = ptsUs
        val prev = pending
        pending = Pending(ptsUs, key, sample)
        prev ?: return null
        val duration = (ptsUs - prev.ptsUs).coerceAtLeast(1)
        return fragment(VIDEO_TRACK, prev.ptsUs - baseUs, duration, if (prev.key) FLAGS_SYNC else FLAGS_DELTA, prev.sample)
    }

    /** Audio frames are laid end to end from the first one; their own timestamps only place the first. */
    fun audio(ptsUs: Long, data: ByteArray): ByteArray? {
        val spec = audio ?: return null
        if (baseUs < 0) return null
        if (nextAudioTime < 0) {
            val start = (ptsUs - baseUs) * spec.sampleRate / 1_000_000L
            if (start < 0) return null
            nextAudioTime = start
        }
        val frag = fragment(AUDIO_TRACK, nextAudioTime, AAC_FRAME_SAMPLES.toLong(), FLAGS_SYNC, data)
        nextAudioTime += AAC_FRAME_SAMPLES
        return frag
    }

    // --- fragments ---

    private fun fragment(track: Int, time: Long, duration: Long, flags: Int, sample: ByteArray): ByteArray {
        // data_offset is measured from the start of the moof, so it depends on the moof's own size.
        val size = moof(track, time, duration, flags, sample.size, 0).size
        val moof = moof(track, time, duration, flags, sample.size, size + 8)
        return moof + Mp4.box("mdat", sample)
    }

    private fun moof(track: Int, time: Long, duration: Long, flags: Int, sampleSize: Int, dataOffset: Int): ByteArray {
        val mfhd = Mp4.full("mfhd", 0, 0, Mp4.buf(4) { putInt(++sequence) })
        val tfhd = Mp4.full("tfhd", 0, TFHD_DEFAULT_BASE_IS_MOOF, Mp4.buf(4) { putInt(track) })
        val tfdt = Mp4.full("tfdt", 1, 0, Mp4.buf(8) { putLong(time) })
        val trun = Mp4.full(
            "trun", 0, TRUN_OFFSET or TRUN_DURATION or TRUN_SIZE or TRUN_FLAGS,
            Mp4.buf(16) { putInt(1).putInt(dataOffset).putInt(duration.toInt()).putInt(sampleSize); },
            Mp4.buf(4) { putInt(flags) },
        )
        return Mp4.box("moof", mfhd, Mp4.box("traf", tfhd, tfdt, trun))
    }

    // --- init segment pieces ---

    private fun ftyp() = Mp4.box(
        "ftyp",
        Mp4.ascii("isom"), Mp4.buf(4) { putInt(512) },
        Mp4.ascii("isom"), Mp4.ascii("iso6"), Mp4.ascii("avc1"), Mp4.ascii("mp41"),
    )

    private fun mvhd(nextTrackId: Int) = Mp4.full(
        "mvhd", 0, 0,
        Mp4.buf(96) {
            putInt(0).putInt(0).putInt(1000).putInt(0) // creation, modification, timescale, duration
            putInt(0x00010000).putShort(0x0100).putShort(0).putInt(0).putInt(0) // rate, volume, reserved
            matrix()
            position(position() + 24) // pre_defined
            putInt(nextTrackId)
        },
    )

    private fun ByteBuffer.matrix() {
        putInt(0x00010000).putInt(0).putInt(0)
        putInt(0).putInt(0x00010000).putInt(0)
        putInt(0).putInt(0).putInt(0x40000000)
    }

    private fun tkhd(id: Int, audioTrack: Boolean) = Mp4.full(
        "tkhd", 0, 3, // enabled + in movie
        Mp4.buf(80) {
            putInt(0).putInt(0).putInt(id).putInt(0).putInt(0) // creation, modification, id, reserved, duration
            putInt(0).putInt(0) // reserved
            putShort(0).putShort(0).putShort(if (audioTrack) 0x0100 else 0).putShort(0) // layer, group, volume, reserved
            matrix()
            putInt(if (audioTrack) 0 else width shl 16).putInt(if (audioTrack) 0 else height shl 16)
        },
    )

    private fun mdhd(timescale: Int) = Mp4.full(
        "mdhd", 0, 0,
        Mp4.buf(20) { putInt(0).putInt(0).putInt(timescale).putInt(0).putShort(0x55c4).putShort(0) }, // language "und"
    )

    private fun hdlr(type: String, name: String) = Mp4.full(
        "hdlr", 0, 0,
        Mp4.buf(4) { putInt(0) }, Mp4.ascii(type), ByteArray(12), (name + "\u0000").toByteArray(Charsets.US_ASCII),
    )

    private fun dinf() = Mp4.box("dinf", Mp4.full("dref", 0, 0, Mp4.buf(4) { putInt(1) }, Mp4.full("url ", 0, 1)))

    private fun emptyTables(entry: ByteArray) = Mp4.box(
        "stbl",
        Mp4.full("stsd", 0, 0, Mp4.buf(4) { putInt(1) }, entry),
        Mp4.full("stts", 0, 0, Mp4.buf(4) { putInt(0) }),
        Mp4.full("stsc", 0, 0, Mp4.buf(4) { putInt(0) }),
        Mp4.full("stsz", 0, 0, Mp4.buf(8) { putInt(0).putInt(0) }),
        Mp4.full("stco", 0, 0, Mp4.buf(4) { putInt(0) }),
    )

    private fun videoTrack() = Mp4.box(
        "trak",
        tkhd(VIDEO_TRACK, false),
        Mp4.box(
            "mdia", mdhd(VIDEO_TIMESCALE), hdlr("vide", "VideoHandler"),
            Mp4.box(
                "minf",
                Mp4.full("vmhd", 0, 1, Mp4.buf(8) { }),
                dinf(),
                emptyTables(avc1()),
            ),
        ),
    )

    private fun audioTrack(spec: AudioSpec) = Mp4.box(
        "trak",
        tkhd(AUDIO_TRACK, true),
        Mp4.box(
            "mdia", mdhd(spec.sampleRate), hdlr("soun", "SoundHandler"),
            Mp4.box(
                "minf",
                Mp4.full("smhd", 0, 0, Mp4.buf(4) { }),
                dinf(),
                emptyTables(mp4a(spec)),
            ),
        ),
    )

    private fun trex(track: Int) = Mp4.full("trex", 0, 0, Mp4.buf(20) { putInt(track).putInt(1).putInt(0).putInt(0).putInt(0) })

    private fun avc1() = Mp4.box(
        "avc1",
        Mp4.buf(78) {
            position(6) // reserved
            putShort(1) // data reference index
            position(position() + 16) // pre_defined, reserved
            putShort(width.toShort()).putShort(height.toShort())
            putInt(0x00480000).putInt(0x00480000) // 72 dpi
            putInt(0).putShort(1) // reserved, frame count
            position(position() + 32) // compressor name
            putShort(0x0018).putShort(-1) // depth, pre_defined
        },
        avcC(),
    )

    private fun avcC(): ByteArray {
        val profile = sps[1].toInt() and 0xff
        val highProfile = profile in HIGH_PROFILES
        val size = 11 + sps.size + pps.size + (if (highProfile) 4 else 0)
        return Mp4.box(
            "avcC",
            Mp4.buf(size) {
                put(1).put(sps[1]).put(sps[2]).put(sps[3])
                put(0xFF.toByte()) // 4-byte NAL lengths
                put(0xE1.toByte()).putShort(sps.size.toShort()).put(sps)
                put(1).putShort(pps.size.toShort()).put(pps)
                if (highProfile) put(0xFD.toByte()).put(0xF8.toByte()).put(0xF8.toByte()).put(0) // 4:2:0, 8 bit, no SPS ext
            },
        )
    }

    private fun mp4a(spec: AudioSpec) = Mp4.box(
        "mp4a",
        Mp4.buf(28) {
            position(6) // reserved
            putShort(1) // data reference index
            position(position() + 8) // reserved
            putShort(spec.channels.toShort()).putShort(16) // channels, bits per sample
            putInt(0) // pre_defined, reserved
            putInt(spec.sampleRate shl 16)
        },
        esds(spec.config),
    )

    /** MPEG-4 descriptors: ES > DecoderConfig > AudioSpecificConfig, then SL config. All lengths fit in one byte. */
    private fun esds(asc: ByteArray): ByteArray {
        val decoderSpecific = byteArrayOf(0x05, asc.size.toByte()) + asc
        val decoderConfig = Mp4.buf(13) { put(0x40).put(0x15).put(0).putShort(0).putInt(0).putInt(0) } + decoderSpecific
        val dc = byteArrayOf(0x04, decoderConfig.size.toByte()) + decoderConfig
        val slConfig = byteArrayOf(0x06, 0x01, 0x02)
        val es = Mp4.buf(3) { putShort(AUDIO_TRACK.toShort()).put(0) } + dc + slConfig
        return Mp4.full("esds", 0, 0, byteArrayOf(0x03, es.size.toByte()) + es)
    }

    companion object {
        private const val VIDEO_TRACK = 1
        private const val AUDIO_TRACK = 2
        private const val VIDEO_TIMESCALE = 1_000_000
        private const val AAC_FRAME_SAMPLES = 1024
        private const val TFHD_DEFAULT_BASE_IS_MOOF = 0x020000
        private const val TRUN_OFFSET = 0x001
        private const val TRUN_DURATION = 0x100
        private const val TRUN_SIZE = 0x200
        private const val TRUN_FLAGS = 0x400
        private const val FLAGS_SYNC = 0x02000000 // depends on nothing
        private const val FLAGS_DELTA = 0x01010000 // depends on others, not a sync sample
        private val HIGH_PROFILES = setOf(100, 110, 122, 244, 44, 83, 86, 118, 128, 138, 139, 134, 135)

        /** Null when the encoder config has no SPS and PPS: nothing can be played without them. */
        fun create(videoConfig: ByteArray, width: Int, height: Int, audio: AudioSpec?): Fmp4Muxer? {
            val sps = AnnexB.sps(videoConfig) ?: return null
            val pps = AnnexB.pps(videoConfig) ?: return null
            if (sps.size < 4) return null
            return Fmp4Muxer(sps, pps, width, height, audio)
        }
    }
}

internal object Mp4 {
    fun buf(size: Int, fill: ByteBuffer.() -> Unit): ByteArray = ByteBuffer.allocate(size).also(fill).array()

    fun ascii(s: String): ByteArray = s.toByteArray(Charsets.US_ASCII)

    fun box(type: String, vararg parts: ByteArray): ByteArray {
        val size = 8 + parts.sumOf { it.size }
        val out = ByteBuffer.allocate(size).putInt(size).put(ascii(type))
        parts.forEach { out.put(it) }
        return out.array()
    }

    fun full(type: String, version: Int, flags: Int, vararg parts: ByteArray): ByteArray =
        box(type, buf(4) { putInt((version shl 24) or flags) }, *parts)
}
