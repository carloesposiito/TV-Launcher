package it.tvlauncher.home

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import it.tvlauncher.home.cast.DeviceName
import it.tvlauncher.home.cast.receiver.CastPlayerActivity
import it.tvlauncher.home.cast.sender.CaptureService
import it.tvlauncher.home.data.AppEntry
import it.tvlauncher.home.ui.LauncherRoot

class MainActivity : ComponentActivity() {
    private val vm: HomeViewModel by viewModels()

    /** System consent dialog for screen capture; on OK the service starts streaming. */
    private val capturePermission = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val data = r.data
        if (r.resultCode == RESULT_OK && data != null) {
            val name = vm.settings.state.value.deviceName.ifBlank { DeviceName.default(this) }
            CaptureService.start(this, r.resultCode, data, name)
        } else {
            Toast.makeText(this, "Trasmissione non autorizzata", Toast.LENGTH_SHORT).show()
        }
    }

    /** Audio capture needs RECORD_AUDIO. Whatever the answer, the stream starts: denied means video only. */
    private val audioPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) Toast.makeText(this, "Senza permesso audio trasmetto solo il video", Toast.LENGTH_LONG).show()
        launchCaptureConsent()
    }

    private fun requestCapture() {
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (granted || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            launchCaptureConsent()
        } else {
            audioPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun launchCaptureConsent() {
        val mpm = getSystemService(MediaProjectionManager::class.java)
        try {
            capturePermission.launch(mpm.createScreenCaptureIntent())
        } catch (e: ActivityNotFoundException) {
            // Some TV firmwares ship without the consent screen.
            Toast.makeText(this, "Questa TV non supporta la cattura dello schermo", Toast.LENGTH_LONG).show()
        }
    }

    /** Keeps the grid in sync when apps are installed, updated or removed. */
    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = vm.refreshApps()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hideSystemBars()
        setContent {
            LauncherRoot(
                vm,
                onLaunch = ::launch,
                onOpenSystemSettings = ::openSystemSettings,
                onStartCast = ::requestCapture,
                onStopCast = { CaptureService.stop(this) },
                onWatchCast = { host, port -> startActivity(CastPlayerActivity.intent(this, host, port)) },
            )
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(this, packageReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // HOME pressed while we are already running: go back to a clean home screen.
        if (intent.hasCategory(Intent.CATEGORY_HOME)) vm.onHomePressed()
    }

    override fun onResume() {
        super.onResume()
        vm.refreshApps() // covers changes made while another app was in front
    }

    override fun onDestroy() {
        unregisterReceiver(packageReceiver)
        super.onDestroy()
    }

    private fun launch(app: AppEntry) {
        val intent = Intent(Intent.ACTION_MAIN)
            .setComponent(app.component)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "Impossibile aprire ${app.label}", Toast.LENGTH_SHORT).show()
            vm.refreshApps() // the app was probably just removed
        } catch (e: SecurityException) {
            Toast.makeText(this, "${app.label} non si può aprire da qui", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openSystemSettings() {
        try {
            startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "Impostazioni di sistema non disponibili", Toast.LENGTH_SHORT).show()
        }
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }
}
