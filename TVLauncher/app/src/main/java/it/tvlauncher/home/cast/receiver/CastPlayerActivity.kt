package it.tvlauncher.home.cast.receiver

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.content.edit
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import it.tvlauncher.home.cast.Cast

/**
 * Fullscreen viewer for a Sender's stream. Back closes it.
 * Left/Right adjust how long the video waits for the audio; the value is kept per TV.
 */
class CastPlayerActivity : ComponentActivity() {
    private var player: CastPlayer? = null
    private lateinit var label: TextView
    private var delayMs = Cast.SYNC_DEFAULT_MS
    private val hideLabel = Runnable { label.visibility = TextView.GONE }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val host = intent.getStringExtra(EXTRA_HOST)
        val port = intent.getIntExtra(EXTRA_PORT, Cast.PORT)
        if (host.isNullOrBlank()) {
            finish()
            return
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).hide(WindowInsetsCompat.Type.systemBars())

        delayMs = Cast.adjustDelay(prefs().getInt(KEY_DELAY, Cast.SYNC_DEFAULT_MS), 0)

        val view = SurfaceView(this)
        label = TextView(this).apply {
            setTextColor(Color.WHITE)
            setShadowLayer(8f, 0f, 0f, Color.BLACK)
            textSize = 28f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(48, 36, 48, 36)
            visibility = TextView.GONE
        }
        setContentView(
            FrameLayout(this).apply {
                addView(view, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                addView(label, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END))
            },
        )
        view.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {
                player = CastPlayer(host.trim(), port, holder.surface, delayMs) { reason ->
                    runOnUiThread {
                        Toast.makeText(this@CastPlayerActivity, reason, Toast.LENGTH_LONG).show()
                        finish()
                    }
                }.also { it.start() }
                showLabel("◀ ▶  regola la sincronia audio/video  ($delayMs ms)")
            }

            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit

            override fun surfaceDestroyed(holder: SurfaceHolder) {
                player?.stop()
                player = null
            }
        })
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val steps = when (keyCode) {
            KeyEvent.KEYCODE_DPAD_RIGHT -> 1 // video waits longer: audio was later
            KeyEvent.KEYCODE_DPAD_LEFT -> -1
            else -> return super.onKeyDown(keyCode, event)
        }
        delayMs = Cast.adjustDelay(delayMs, steps)
        player?.videoDelayMs = delayMs
        prefs().edit { putInt(KEY_DELAY, delayMs) }
        showLabel("Ritardo video: $delayMs ms")
        return true
    }

    override fun onDestroy() {
        label.removeCallbacks(hideLabel)
        super.onDestroy()
    }

    private fun showLabel(text: String) {
        label.text = text
        label.visibility = TextView.VISIBLE
        label.removeCallbacks(hideLabel)
        label.postDelayed(hideLabel, LABEL_MS)
    }

    // Own file: the launcher's SettingsStore keeps its state in memory and must not be written from here.
    private fun prefs() = getSharedPreferences("cast", Context.MODE_PRIVATE)

    companion object {
        private const val EXTRA_HOST = "host"
        private const val EXTRA_PORT = "port"
        private const val KEY_DELAY = "video_delay_ms"
        private const val LABEL_MS = 2_500L

        fun intent(context: Context, host: String, port: Int = Cast.PORT): Intent =
            Intent(context, CastPlayerActivity::class.java).putExtra(EXTRA_HOST, host).putExtra(EXTRA_PORT, port)
    }
}
