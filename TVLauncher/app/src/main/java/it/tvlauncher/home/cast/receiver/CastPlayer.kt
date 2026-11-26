package it.tvlauncher.home.cast.receiver

import android.media.MediaCodec
import android.media.MediaFormat
import android.util.Log
import android.view.Surface
import it.tvlauncher.home.cast.Cast
import it.tvlauncher.home.cast.protocol.Frame
import it.tvlauncher.home.cast.protocol.FrameReader
import it.tvlauncher.home.cast.protocol.FrameType
import it.tvlauncher.home.cast.protocol.Hello
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Connects to a Sender, decodes its H.264 stream and draws it on [surface]. Runs on its own threads. */
class CastPlayer(
    private val host: String,
    private val port: Int,
    private val surface: Surface,
    initialVideoDelayMs: Int,
    private val onEnd: (reason: String) -> Unit,
) {
    private class Timed(val frame: Frame, val arrivedNs: Long)

    /** Video is shown this long after it arrives. Can change while playing. */
    @Volatile var videoDelayMs: Int = initialVideoDelayMs

    @Volatile private var stopped = false
    @Volatile private var active = true
    @Volatile private var decoder: MediaCodec? = null
    private var socket: Socket? = null
    private val video = LinkedBlockingQueue<Timed>(MAX_QUEUED_FRAMES)
    private val thread = Thread(::run, "cast-player")
    private val videoThread = Thread(::videoLoop, "cast-video")

    fun start() {
        videoThread.start()
        thread.start()
    }

    fun stop() {
        stopped = true
        active = false
        runCatching { socket?.close() } // unblocks the read
    }

    private fun run() {
        var audio: AudioPlayer? = null
        var reason = "Trasmissione terminata"
        try {
            val s = Socket()
            socket = s
            s.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
            s.tcpNoDelay = true
            val reader = FrameReader(s.getInputStream().buffered())
            var hello: Hello? = null

            while (!stopped) {
                val frame = reader.read() ?: break
                when (frame.type) {
                    FrameType.Hello -> hello = Hello.decode(frame.payload)
                    FrameType.VideoConfig -> if (decoder == null) {
                        val h = hello ?: Hello(Hello.VERSION, Cast.WIDTH, Cast.HEIGHT, 0, 0)
                        decoder = startDecoder(h, frame.payload)
                    }
                    FrameType.Video -> video.offer(Timed(frame, System.nanoTime())) // full queue: drop
                    FrameType.AudioConfig -> if (audio == null && hello?.hasAudio == true) {
                        val h = hello
                        audio = runCatching { AudioPlayer(h.audioSampleRate, h.audioChannels, frame.payload) }
                            .onFailure { Log.w(TAG, "no audio output", it) }
                            .getOrNull()
                    }
                    FrameType.Audio -> audio?.offer(frame.payload, frame.ptsUs)
                    FrameType.Bye -> break
                }
            }
        } catch (e: IOException) {
            if (!stopped) {
                Log.w(TAG, "connection ended", e)
                reason = "Connessione persa: ${e.message}"
            }
        } catch (e: Exception) {
            Log.e(TAG, "player failed", e)
            reason = "Errore: ${e.message}"
        } finally {
            active = false
            runCatching { videoThread.join(500) } // the video thread uses the decoder
            runCatching { audio?.stop() }
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { socket?.close() }
            if (!stopped) onEnd(reason)
        }
    }

    /** Feeds the decoder each frame once it is [videoDelayMs] old, so the picture waits for the later audio. */
    private fun videoLoop() {
        val info = MediaCodec.BufferInfo()
        try {
            while (active) {
                val t = video.poll(50, TimeUnit.MILLISECONDS) ?: continue
                while (active) {
                    val waitMs = (t.arrivedNs + videoDelayMs * 1_000_000L - System.nanoTime()) / 1_000_000L
                    if (waitMs <= 0) break
                    Thread.sleep(minOf(waitMs, MAX_SLEEP_MS)) // re-check: the delay can change meanwhile
                }
                val codec = decoder ?: continue
                feed(codec, t.frame.payload, t.frame.ptsUs)
                drain(codec, info)
            }
        } catch (e: InterruptedException) {
            // stopping
        } catch (e: IllegalStateException) {
            Log.w(TAG, "decoder gone", e)
        }
    }

    private fun startDecoder(h: Hello, config: ByteArray): MediaCodec {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, h.width, h.height).apply {
            setByteBuffer("csd-0", ByteBuffer.wrap(config)) // SPS + PPS in Annex B
            setInteger("low-latency", 1) // Android 11+, ignored before
        }
        return MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).also {
            it.configure(format, surface, null, 0)
            it.start()
        }
    }

    private fun feed(codec: MediaCodec, data: ByteArray, ptsUs: Long) {
        val i = codec.dequeueInputBuffer(INPUT_TIMEOUT_US)
        if (i < 0) return // decoder is behind: drop, the next keyframe heals the picture
        val buf = codec.getInputBuffer(i) ?: return
        buf.clear()
        buf.put(data)
        codec.queueInputBuffer(i, 0, data.size, ptsUs, 0)
    }

    private fun drain(codec: MediaCodec, info: MediaCodec.BufferInfo) {
        while (true) {
            val o = codec.dequeueOutputBuffer(info, 0)
            if (o < 0) return
            codec.releaseOutputBuffer(o, true) // show now: the delay was already applied before decoding
        }
    }

    private companion object {
        const val TAG = "CastPlayer"
        const val CONNECT_TIMEOUT_MS = 5_000
        const val INPUT_TIMEOUT_US = 20_000L
        const val MAX_SLEEP_MS = 20L
        const val MAX_QUEUED_FRAMES = 600 // 20 s at 30 fps, far above the 1 s maximum delay
    }
}
