package it.tvlauncher.home.cast

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object Cast {
    /** Fixed in the first version; NSD will announce a free port later. */
    const val PORT = 8765

    /** HTTP port: the page and the fragmented MP4 stream for browsers. */
    const val WEB_PORT = 8767

    /** UDP port where a sharing TV answers "who is sharing?" queries. */
    const val DISCOVERY_PORT = 8766

    // 720p30 at 3 Mbps: the "Media" preset of the plan. Presets come with the settings page.
    const val WIDTH = 1280
    const val HEIGHT = 720
    const val BITRATE = 3_000_000
    const val FPS = 30

    // AAC-LC stereo 48 kHz at 128 kbps.
    const val AUDIO_SAMPLE_RATE = 48_000
    const val AUDIO_CHANNELS = 2
    const val AUDIO_BITRATE = 128_000

    // Receiver delays the video so it lines up with the audio, which always arrives later.
    const val SYNC_STEP_MS = 50
    const val SYNC_MAX_MS = 1000
    const val SYNC_DEFAULT_MS = 150

    /** [current] moved by [steps] x 50 ms, kept inside 0..1000 ms. */
    fun adjustDelay(current: Int, steps: Int): Int =
        (current + steps * SYNC_STEP_MS).coerceIn(0, SYNC_MAX_MS)

    private val _sending = MutableStateFlow(false)

    /** True while [it.tvlauncher.home.cast.sender.CaptureService] is running. */
    val sending: StateFlow<Boolean> = _sending.asStateFlow()

    internal fun setSending(value: Boolean) {
        _sending.value = value
    }

    private val _viewers = MutableStateFlow(0)

    /** How many TVs and browsers are watching right now. */
    val viewers: StateFlow<Int> = _viewers.asStateFlow()

    internal fun setViewers(value: Int) {
        _viewers.value = value
    }
}
