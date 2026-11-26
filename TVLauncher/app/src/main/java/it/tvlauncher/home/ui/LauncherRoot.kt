package it.tvlauncher.home.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import it.tvlauncher.home.HomeViewModel
import it.tvlauncher.home.cast.Cast
import it.tvlauncher.home.data.AppEntry

@Composable
fun LauncherRoot(
    vm: HomeViewModel,
    onLaunch: (AppEntry) -> Unit,
    onOpenSystemSettings: () -> Unit,
    onStartCast: () -> Unit,
    onStopCast: () -> Unit,
    onWatchCast: (host: String, port: Int) -> Unit,
) {
    val settings by vm.settings.state.collectAsState()
    val inSettings by vm.showSettings.collectAsState()
    val apps by vm.visibleApps.collectAsState()
    val weather by vm.weather.collectAsState()
    val homePresses by vm.homePresses.collectAsState()
    val address by vm.address.collectAsState()
    val sending by Cast.sending.collectAsState()
    val viewers by Cast.viewers.collectAsState()
    val wallpaper = Wallpapers[settings.wallpaper.coerceIn(0, Wallpapers.lastIndex)]

    Box(Modifier.fillMaxSize()) {
        WallpaperBackground(wallpaper)
        // A soft shade behind the clock and weather keeps white text readable on any wallpaper.
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(0.55f)
                .background(Brush.horizontalGradient(listOf(Color(0x80000000), Color.Transparent))),
        )
        if (inSettings) {
            SettingsScreen(vm, wallpaper.accent, onOpenSystemSettings, onStartCast, onStopCast, onWatchCast)
        } else {
            HomeScreen(
                apps = apps,
                weather = weather,
                address = address,
                place = settings.place,
                unit = settings.unit,
                use24h = settings.use24h,
                accent = wallpaper.accent,
                homePresses = homePresses,
                sending = sending,
                viewers = viewers,
                onLaunch = onLaunch,
                onOpenCast = vm::openCast,
                onOpenSettings = { vm.showSettings.value = true },
            )
        }
    }

    BackHandler(enabled = inSettings) { vm.showSettings.value = false }
    // A launcher has nowhere to go "back" to: swallow it on the home screen.
    BackHandler(enabled = !inSettings) { }
}
