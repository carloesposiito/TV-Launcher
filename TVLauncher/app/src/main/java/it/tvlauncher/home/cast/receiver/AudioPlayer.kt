package it.tvlauncher.home.cast.receiver

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.media.MediaCodec
import android.media.MediaFormat
import android.util.Log
import java.nio.ByteBuffer
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Decodes AAC and plays it. Runs on its own thread so a full audio buffer never stalls the video.
 * Audio is played as it arrives; the small A/V offset of a LAN stream is accepted.
 */
class AudioPlayer(sampleRate: Int, channels: Int, config: ByteArray) {
    private class Packet(val data: ByteArray, val ptsUs: Long)

    private val queue = ArrayBlockingQueue<Packet>(QUEUE_SIZE)
    @Volatile private var running = true
    private val codec: MediaCodec
    private val track: AudioTrack
    private val thread: Thread

    init {
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channels).apply {
            setByteBuffer("csd-0", ByteBuffer.wrap(config)) // AudioSpecificConfig
        }
        codec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).also {
            it.configure(format, null, null, 0)
            it.start()
        }
        val mask = if (channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
        val minBuffer = AudioTrack.getMinBufferSize(sampleRate, mask, AudioFormat.ENCODING_PCM_16BIT)
        track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(mask)
                    .build(),
            )
            .setBufferSizeInBytes(minBuffer) // smallest buffer = least audio delay; the feeder thread keeps it full
            .setTransferMode(AudioTrack.MODE_STREAM)
            .apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            }
            .build()
        track.play()
        thread = Thread(::loop, "cast-audio-play").also { it.start() }
    }

    /** Called from the socket thread. When the queue is full the oldest packet is dropped. */
    fun offer(data: ByteArray, ptsUs: Long) {
        val p = Packet(data, ptsUs)
        while (!queue.offer(p)) queue.poll()
    }

    fun stop() {
        running = false
        runCatching { thread.join(500) }
        runCatching { track.stop() }
        runCatching { track.release() }
        runCatching { codec.stop() }
        runCatching { codec.release() }
    }

    private fun loop() {
        val info = MediaCodec.BufferInfo()
        try {
            while (running) {
                val p = queue.poll(100, TimeUnit.MILLISECONDS) ?: continue
                val i = codec.dequeueInputBuffer(10_000)
                if (i >= 0) {
                    val buf = codec.getInputBuffer(i) ?: continue
                    buf.clear()
                    buf.put(p.data)
                    codec.queueInputBuffer(i, 0, p.data.size, p.ptsUs, 0)
                }
                while (true) {
                    val o = codec.dequeueOutputBuffer(info, 0)
                    if (o < 0) break
                    val out = codec.getOutputBuffer(o)
                    if (out != null && info.size > 0) {
                        val pcm = ByteArray(info.size)
                        out.position(info.offset)
                        out.get(pcm)
                        track.write(pcm, 0, pcm.size) // blocks until the device takes it
                    }
                    codec.releaseOutputBuffer(o, false)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "audio stopped", e)
        }
    }

    private companion object {
        const val TAG = "AudioPlayer"
        const val QUEUE_SIZE = 64 // about 1.4 s of AAC frames
    }
}
