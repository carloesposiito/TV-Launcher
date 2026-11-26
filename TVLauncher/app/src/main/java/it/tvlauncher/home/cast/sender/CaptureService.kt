package it.tvlauncher.home.cast.sender

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.util.Log
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.IntentCompat
import it.tvlauncher.home.R
import it.tvlauncher.home.cast.Cast
import it.tvlauncher.home.cast.discovery.DiscoveryResponder
import it.tvlauncher.home.cast.protocol.Frame
import it.tvlauncher.home.cast.protocol.FrameType
import it.tvlauncher.home.cast.protocol.FrameWriter
import it.tvlauncher.home.cast.protocol.Hello
import java.io.IOException
import java.net.ServerSocket
import java.net.Socket

/**
 * Captures the screen with MediaProjection, encodes it as H.264 and serves it to one Receiver at a time.
 * Video only for now.
 */
class CaptureService : Service() {
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var encoder: MediaCodec? = null
    private var server: ServerSocket? = null
    private val threads = mutableListOf<Thread>()

    @Volatile private var running = false
    private val lock = Any()
    private var client: Socket? = null // guarded by lock
    private var writer: FrameWriter? = null // guarded by lock
    private var config: ByteArray? = null // guarded by lock
    private var audioConfig: ByteArray? = null // guarded by lock
    private var audio: AudioCapture? = null
    private var responder: DiscoveryResponder? = null
    @Volatile private var needKey = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (running) return START_NOT_STICKY
        val code = intent?.getIntExtra(EXTRA_RESULT_CODE, 0) ?: 0
        val data = intent?.let { IntentCompat.getParcelableExtra(it, EXTRA_DATA, Intent::class.java) }
        if (data == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        // Must be foreground (type mediaProjection) before getMediaProjection() on Android 14+.
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        try {
            start(code, data, intent.getStringExtra(EXTRA_NAME).orEmpty())
        } catch (e: Exception) {
            Log.e(TAG, "start failed", e)
            Toast.makeText(this, "Trasmissione non riuscita: ${e.message}", Toast.LENGTH_LONG).show()
            stopSelf()
            return START_NOT_STICKY
        }
        return START_NOT_STICKY
    }

    private fun start(resultCode: Int, data: Intent, deviceName: String) {
        val mpm = getSystemService(MediaProjectionManager::class.java)
        val mp = mpm.getMediaProjection(resultCode, data) ?: error("consenso negato")
        projection = mp
        // Android 14+ requires a callback before createVirtualDisplay().
        mp.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() = stopSelf()
        }, null)

        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, Cast.WIDTH, Cast.HEIGHT).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, Cast.BITRATE)
            setInteger(MediaFormat.KEY_FRAME_RATE, Cast.FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            // A still screen produces no frames; repeat the last one so a new Receiver is never stuck.
            setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 500_000L)
            setInteger(MediaFormat.KEY_PRIORITY, 0) // real time
        }
        val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        encoder = enc
        enc.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val surface = enc.createInputSurface()
        enc.start()

        display = mp.createVirtualDisplay(
            "tvlauncher-cast", Cast.WIDTH, Cast.HEIGHT, resources.displayMetrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, surface, null, null,
        )

        audio = createAudio(mp) // decided before the first Receiver, so Hello tells the truth

        running = true
        server = ServerSocket(Cast.PORT).also { it.reuseAddress = true }
        threads += Thread({ acceptLoop(server!!) }, "cast-accept").also { it.start() }
        threads += Thread({ drainLoop(enc) }, "cast-encode").also { it.start() }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) audio?.start() // audio is null before Android 10
        // Discovery is a bonus: if its port is taken, sharing still works by IP.
        responder = runCatching { DiscoveryResponder(deviceName, Cast.PORT).also { it.start() } }
            .onFailure { Log.w(TAG, "discovery off", it) }
            .getOrNull()
        Cast.setSending(true)
    }

    /** Null (video only) on Android 9 and older, without RECORD_AUDIO, or when the device refuses. */
    private fun createAudio(mp: MediaProjection): AudioCapture? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return try {
            AudioCapture.create(
                this, mp,
                onConfig = { bytes ->
                    synchronized(lock) { audioConfig = bytes }
                    send(Frame(FrameType.AudioConfig, 0, 0, bytes))
                },
                onFrame = { bytes, pts -> send(Frame(FrameType.Audio, 0, pts, bytes)) },
            )
        } catch (e: Exception) {
            Log.w(TAG, "no audio", e)
            null
        }
    }

    private fun acceptLoop(srv: ServerSocket) {
        while (running) {
            val s = try {
                srv.accept()
            } catch (e: IOException) {
                break
            }
            try {
                s.tcpNoDelay = true
                synchronized(lock) {
                    closeClientLocked()
                    val w = FrameWriter(s.getOutputStream())
                    val hasAudio = audio != null
                    val hello = Hello(
                        Hello.VERSION, Cast.WIDTH, Cast.HEIGHT,
                        if (hasAudio) Cast.AUDIO_SAMPLE_RATE else 0,
                        if (hasAudio) Cast.AUDIO_CHANNELS else 0,
                    )
                    w.write(Frame(FrameType.Hello, 0, 0, hello.encode()))
                    config?.let { w.write(Frame(FrameType.VideoConfig, 0, 0, it)) }
                    audioConfig?.let { w.write(Frame(FrameType.AudioConfig, 0, 0, it)) }
                    client = s
                    writer = w
                    needKey = true
                }
                // The Receiver can only start on a keyframe.
                encoder?.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) })
            } catch (e: IOException) {
                runCatching { s.close() }
            }
        }
    }

    private fun drainLoop(enc: MediaCodec) {
        val info = MediaCodec.BufferInfo()
        while (running) {
            val i = try {
                enc.dequeueOutputBuffer(info, 100_000)
            } catch (e: IllegalStateException) {
                break
            }
            if (i < 0) continue
            val buf = enc.getOutputBuffer(i)
            val bytes = ByteArray(info.size)
            buf?.position(info.offset)
            buf?.get(bytes)
            val flags = info.flags
            val pts = info.presentationTimeUs
            enc.releaseOutputBuffer(i, false)

            if (flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                synchronized(lock) { config = bytes }
                send(Frame(FrameType.VideoConfig, 0, 0, bytes))
            } else {
                val key = flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0
                if (needKey && !key) continue
                if (key) needKey = false
                send(Frame(FrameType.Video, if (key) Frame.FLAG_KEY else 0, pts, bytes))
            }
        }
    }

    private fun send(frame: Frame) {
        synchronized(lock) {
            val w = writer ?: return
            try {
                w.write(frame)
            } catch (e: IOException) {
                closeClientLocked() // Receiver left; wait for the next one
            }
        }
    }

    private fun closeClientLocked() {
        runCatching { writer?.write(Frame(FrameType.Bye)) }
        runCatching { client?.close() }
        client = null
        writer = null
    }

    override fun onDestroy() {
        running = false
        Cast.setSending(false)
        runCatching { responder?.stop() }
        runCatching { server?.close() }
        synchronized(lock) { closeClientLocked() }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) runCatching { audio?.stop() }
        threads.forEach { runCatching { it.join(500) } }
        runCatching { display?.release() }
        runCatching { encoder?.stop() }
        runCatching { encoder?.release() }
        runCatching { projection?.stop() }
        super.onDestroy()
    }

    private fun notification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Trasmissione schermo", NotificationManager.IMPORTANCE_LOW))
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("Trasmissione schermo in corso")
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val TAG = "CaptureService"
        private const val CHANNEL = "cast"
        private const val NOTIFICATION_ID = 42
        private const val ACTION_STOP = "it.tvlauncher.home.cast.STOP"
        private const val EXTRA_RESULT_CODE = "resultCode"
        private const val EXTRA_DATA = "data"
        private const val EXTRA_NAME = "name"

        /** [deviceName] is what other TVs see in their list. */
        fun start(context: Context, resultCode: Int, data: Intent, deviceName: String) {
            val i = Intent(context, CaptureService::class.java)
                .putExtra(EXTRA_RESULT_CODE, resultCode)
                .putExtra(EXTRA_DATA, data)
                .putExtra(EXTRA_NAME, deviceName)
            context.startForegroundService(i)
        }

        fun stop(context: Context) {
            context.startService(Intent(context, CaptureService::class.java).setAction(ACTION_STOP))
        }
    }
}
