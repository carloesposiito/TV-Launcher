package it.tvlauncher.home.cast.protocol

import java.io.IOException
import java.nio.ByteBuffer

class ProtocolException(message: String) : IOException(message)

enum class FrameType(val id: Int) {
    Hello(0),
    VideoConfig(1),
    Video(2),
    AudioConfig(3),
    Audio(4),
    Bye(5),
    ;

    companion object {
        fun of(id: Int): FrameType? = entries.firstOrNull { it.id == id }
    }
}

/** One message on the cast socket: `[type:1][flags:1][ptsUs:8][len:4][payload]`, big endian. */
class Frame(
    val type: FrameType,
    val flags: Int = 0,
    val ptsUs: Long = 0,
    val payload: ByteArray = ByteArray(0),
) {
    val isKey: Boolean get() = flags and FLAG_KEY != 0

    companion object {
        const val FLAG_KEY = 1
        const val HEADER_SIZE = 14

        /** Upper bound for one payload. A 1080p keyframe at 6 Mbps stays far below this. */
        const val MAX_PAYLOAD = 4 * 1024 * 1024
    }
}

/** First frame the Sender writes: tells the Receiver what to expect. `audioChannels == 0` means no audio. */
data class Hello(
    val version: Int,
    val width: Int,
    val height: Int,
    val audioSampleRate: Int,
    val audioChannels: Int,
) {
    val hasAudio: Boolean get() = audioChannels > 0

    fun encode(): ByteArray = ByteBuffer.allocate(SIZE)
        .putInt(version).putInt(width).putInt(height).putInt(audioSampleRate).putInt(audioChannels)
        .array()

    companion object {
        const val VERSION = 1
        private const val SIZE = 20

        fun decode(payload: ByteArray): Hello {
            if (payload.size != SIZE) throw ProtocolException("Hello size ${payload.size}")
            val b = ByteBuffer.wrap(payload)
            return Hello(b.int, b.int, b.int, b.int, b.int)
        }
    }
}
