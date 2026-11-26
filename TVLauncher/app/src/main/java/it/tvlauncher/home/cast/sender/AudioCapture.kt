package it.tvlauncher.home.cast.sender

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.projection.MediaProjection
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import it.tvlauncher.home.cast.Cast

/**
 * Captures what the apps play (not the microphone) with AudioPlaybackCapture and encodes it to AAC-LC.
 * Needs Android 10 and the RECORD_AUDIO permission; apps can opt out, then the stream is silent.
 */
@RequiresApi(29)
class AudioCapture private constructor(
    private val record: AudioRecord,
    private val encoder: MediaCodec,
    private val onConfig: (ByteArray) -> Unit,
    private val onFrame: (data: ByteArray, ptsUs: Long) -> Unit,
) {
    @Volatile private var running = false
    private var thread: Thread? = null

    fun start() {
        running = true
        thread = Thread(::loop, "cast-audio").also { it.start() }
    }

    fun stop() {
        running = false
        runCatching { thread?.join(500) }
        runCatching { record.stop() }
        runCatching { record.release() }
        runCatching { encoder.stop() }
        runCatching { encoder.release() }
    }

    private fun loop() {
        val pcm = ByteArray(PCM_CHUNK)
        val info = MediaCodec.BufferInfo()
        var samples = 0L
        var startUs = -1L
        try {
            record.startRecording()
            while (running) {
                val n = record.read(pcm, 0, pcm.size)
                if (n < 0) break
                if (n == 0) continue
                // Same clock as the video encoder (monotonic microseconds), so a browser can line them up.
                if (startUs < 0) startUs = System.nanoTime() / 1000 - (n / BYTES_PER_SAMPLE_FRAME) * 1_000_000L / Cast.AUDIO_SAMPLE_RATE
                val i = encoder.dequeueInputBuffer(10_000)
                if (i >= 0) {
                    val buf = encoder.getInputBuffer(i) ?: continue
                    buf.clear()
                    buf.put(pcm, 0, n)
                    encoder.queueInputBuffer(i, 0, n, startUs + samples * 1_000_000L / Cast.AUDIO_SAMPLE_RATE, 0)
                    samples += n / BYTES_PER_SAMPLE_FRAME
                }
                drain(info)
            }
        } catch (e: Exception) {
            Log.w(TAG, "audio stopped", e)
        }
    }

    private fun drain(info: MediaCodec.BufferInfo) {
        while (true) {
            val o = encoder.dequeueOutputBuffer(info, 0)
            if (o < 0) return
            val buf = encoder.getOutputBuffer(o)
            val bytes = ByteArray(info.size)
            buf?.position(info.offset)
            buf?.get(bytes)
            val flags = info.flags
            val pts = info.presentationTimeUs
            encoder.releaseOutputBuffer(o, false)
            if (flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) onConfig(bytes) else onFrame(bytes, pts)
        }
    }

    companion object {
        private const val TAG = "AudioCapture"
        private const val BYTES_PER_SAMPLE_FRAME = Cast.AUDIO_CHANNELS * 2 // 16-bit PCM
        private const val PCM_CHUNK = 1024 * BYTES_PER_SAMPLE_FRAME // one AAC frame

        /** Null when there is no permission or the device cannot capture playback audio. */
        fun create(
            context: Context,
            projection: MediaProjection,
            onConfig: (ByteArray) -> Unit,
            onFrame: (data: ByteArray, ptsUs: Long) -> Unit,
        ): AudioCapture? {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                return null
            }
            val capture = AudioPlaybackCaptureConfiguration.Builder(projection)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                .build()
            val format = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(Cast.AUDIO_SAMPLE_RATE)
                .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
                .build()
            val minBuffer = AudioRecord.getMinBufferSize(Cast.AUDIO_SAMPLE_RATE, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT)
            val record = AudioRecord.Builder()
                .setAudioPlaybackCaptureConfig(capture)
                .setAudioFormat(format)
                .setBufferSizeInBytes(maxOf(minBuffer, PCM_CHUNK) * 2)
                .build()
            if (record.state != AudioRecord.STATE_INITIALIZED) {
                record.release()
                return null
            }

            val aac = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, Cast.AUDIO_SAMPLE_RATE, Cast.AUDIO_CHANNELS).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, Cast.AUDIO_BITRATE)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, PCM_CHUNK)
            }
            val encoder = try {
                MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).also {
                    it.configure(aac, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                    it.start()
                }
            } catch (e: Exception) {
                record.release()
                throw e
            }
            return AudioCapture(record, encoder, onConfig, onFrame)
        }
    }
}
