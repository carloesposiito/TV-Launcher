package it.tvlauncher.home.cast.sender

import android.util.Log
import it.tvlauncher.home.cast.Cast
import it.tvlauncher.home.cast.protocol.Frame
import it.tvlauncher.home.cast.protocol.FrameType
import it.tvlauncher.home.cast.protocol.FrameWriter
import it.tvlauncher.home.cast.protocol.Hello
import it.tvlauncher.home.cast.web.Fmp4Muxer
import java.io.IOException
import java.io.OutputStream
import java.net.Socket
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

/**
 * One viewer's backlog. The encoder never waits for a viewer: when a slow one falls behind, its backlog is
 * dropped and it rejoins at the next keyframe, so a bad Wi-Fi link to a phone cannot stall the TV.
 */
class ClientQueue(capacity: Int, private val onNeedKeyFrame: () -> Unit) {
    private val queue = ArrayBlockingQueue<Frame>(capacity)
    @Volatile private var needKey = true
    @Volatile private var closed = false

    fun offer(frame: Frame) {
        if (closed) return
        if (frame.type == FrameType.Video) {
            if (needKey && !frame.isKey) return
            if (frame.isKey) needKey = false
        }
        if (queue.offer(frame)) return
        // Full: this viewer is too slow. Start over from the next keyframe.
        queue.clear()
        needKey = true
        onNeedKeyFrame()
        if (frame.type == FrameType.Video && frame.isKey) {
            needKey = false
            queue.offer(frame)
        }
    }

    fun poll(): Frame? = queue.poll()

    fun isEmpty(): Boolean = queue.isEmpty()

    fun take(timeoutMs: Long): Frame? = queue.poll(timeoutMs, TimeUnit.MILLISECONDS)

    fun close() {
        closed = true
        queue.clear()
    }
}

/** What a viewer needs to know about the running stream. */
class StreamInfo(val videoConfig: ByteArray, val audioConfig: ByteArray?)

/** Fans the encoded stream out to every connected viewer (TVs and web browsers) without blocking the encoders. */
class CastHub(private val requestKeyFrame: () -> Unit) {
    private val clients = CopyOnWriteArrayList<Viewer>()
    private val lock = Any()
    private var videoConfig: ByteArray? = null // guarded by lock
    private var audioConfig: ByteArray? = null // guarded by lock
    @Volatile var hasAudio = false

    fun setVideoConfig(bytes: ByteArray) {
        synchronized(lock) { videoConfig = bytes }
        publish(Frame(FrameType.VideoConfig, 0, 0, bytes))
    }

    fun setAudioConfig(bytes: ByteArray) {
        synchronized(lock) { audioConfig = bytes }
        publish(Frame(FrameType.AudioConfig, 0, 0, bytes))
    }

    /** Null until the encoder has produced its config. */
    fun info(): StreamInfo? = synchronized(lock) { videoConfig?.let { StreamInfo(it, audioConfig) } }

    fun publish(frame: Frame) {
        for (c in clients) c.queue.offer(frame)
    }

    /** Asks the video encoder for a keyframe, e.g. for a viewer that joined or fell behind. */
    fun requestSync() = requestKeyFrame()

    /** Starts serving [viewer]. Returns false, leaving the socket to the caller, when too many are connected. */
    fun add(viewer: Viewer): Boolean {
        if (clients.size >= MAX_VIEWERS) return false
        viewer.hub = this
        clients += viewer
        Cast.setViewers(clients.size)
        viewer.start()
        requestKeyFrame() // the newcomer can only start on a keyframe
        return true
    }

    fun remove(viewer: Viewer) {
        clients.remove(viewer)
        Cast.setViewers(clients.size)
    }

    fun closeAll() {
        clients.forEach { it.stop() }
        clients.clear()
        Cast.setViewers(0)
    }

    companion object {
        const val MAX_VIEWERS = 4
        const val BACKLOG_FRAMES = 150 // about 2 s of video and audio
    }
}

/** One connected viewer with its own writer thread. */
abstract class Viewer(private val socket: Socket) {
    lateinit var hub: CastHub
    val queue = ClientQueue(CastHub.BACKLOG_FRAMES) { hub.requestSync() }
    @Volatile private var running = true
    private var thread: Thread? = null

    /** Writes the first bytes the viewer needs, then returns. Throws IOException to drop the viewer. */
    protected abstract fun open(out: OutputStream, info: StreamInfo?)

    /** Writes one frame. Throws IOException when the viewer is gone. */
    protected abstract fun write(out: OutputStream, frame: Frame)

    /** Called once, before the socket closes. */
    protected open fun goodbye(out: OutputStream) = Unit

    fun start() {
        thread = Thread(::run, "cast-viewer").also { it.start() }
    }

    /** Lets the writer thread say goodbye (TVs get a Bye frame), then closes the socket. */
    fun stop() {
        running = false
        queue.close()
        runCatching { thread?.join(STOP_WAIT_MS) }
        closeQuietly()
    }

    fun closeQuietly() {
        runCatching { socket.close() }
    }

    private fun run() {
        try {
            val out = socket.getOutputStream().buffered(OUT_BUFFER)
            open(out, hub.info())
            out.flush()
            while (running) {
                val frame = queue.take(200) ?: continue
                write(out, frame)
                if (queue.isEmpty()) out.flush() // batch what is already waiting, then push it out
            }
            runCatching { goodbye(out); out.flush() }
        } catch (e: IOException) {
            // viewer left or the link died
        } catch (e: Exception) {
            Log.w(TAG, "viewer failed", e)
        } finally {
            running = false
            queue.close()
            hub.remove(this)
            closeQuietly()
        }
    }

    private companion object {
        const val TAG = "Viewer"
        const val OUT_BUFFER = 64 * 1024
        const val STOP_WAIT_MS = 300L
    }
}

/** A TV running the launcher: speaks the framed protocol of `cast/protocol`. */
class TvViewer(socket: Socket) : Viewer(socket) {
    private var writer: FrameWriter? = null

    override fun open(out: OutputStream, info: StreamInfo?) {
        val w = FrameWriter(out)
        writer = w
        val audio = hub.hasAudio
        val hello = Hello(
            Hello.VERSION, Cast.WIDTH, Cast.HEIGHT,
            if (audio) Cast.AUDIO_SAMPLE_RATE else 0,
            if (audio) Cast.AUDIO_CHANNELS else 0,
        )
        w.write(Frame(FrameType.Hello, 0, 0, hello.encode()))
        info?.let { w.write(Frame(FrameType.VideoConfig, 0, 0, it.videoConfig)) }
        info?.audioConfig?.let { w.write(Frame(FrameType.AudioConfig, 0, 0, it)) }
    }

    override fun write(out: OutputStream, frame: Frame) {
        writer?.write(frame)
    }

    override fun goodbye(out: OutputStream) {
        writer?.write(Frame(FrameType.Bye))
    }
}

/** A browser: gets an HTTP response that never ends, carrying fragmented MP4 for Media Source Extensions. */
class WebViewer(socket: Socket) : Viewer(socket) {
    private var muxer: Fmp4Muxer? = null

    override fun open(out: OutputStream, info: StreamInfo?) {
        val audio = info?.audioConfig?.let { Fmp4Muxer.AudioSpec(it, Cast.AUDIO_SAMPLE_RATE, Cast.AUDIO_CHANNELS) }
        val m = info?.let { Fmp4Muxer.create(it.videoConfig, Cast.WIDTH, Cast.HEIGHT, audio.takeIf { hub.hasAudio }) }
        if (m == null) {
            out.write(HTTP_NOT_READY.toByteArray(Charsets.ISO_8859_1))
            throw IOException("stream not ready")
        }
        muxer = m
        val head = "HTTP/1.1 200 OK\r\n" +
            "Content-Type: video/mp4\r\n" +
            "X-Codecs: ${m.codecs}\r\n" +
            "Cache-Control: no-store\r\n" +
            "Connection: close\r\n\r\n"
        out.write(head.toByteArray(Charsets.ISO_8859_1))
        out.write(m.initSegment())
    }

    override fun write(out: OutputStream, frame: Frame) {
        val m = muxer ?: return
        val bytes = when (frame.type) {
            FrameType.Video -> m.video(frame.ptsUs, frame.isKey, frame.payload)
            FrameType.Audio -> m.audio(frame.ptsUs, frame.payload)
            else -> null
        }
        bytes?.let { out.write(it) }
    }

    private companion object {
        const val HTTP_NOT_READY = "HTTP/1.1 503 Service Unavailable\r\nConnection: close\r\nContent-Length: 0\r\n\r\n"
    }
}
