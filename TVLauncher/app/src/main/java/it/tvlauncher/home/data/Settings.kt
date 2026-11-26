package it.tvlauncher.home.data

import android.content.SharedPreferences
import it.tvlauncher.home.weather.Place
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class TempUnit(val symbol: String, val apiName: String) {
    CELSIUS("°C", "celsius"),
    FAHRENHEIT("°F", "fahrenheit"),
}

val DefaultPlace = Place("Roma", "Lazio", "Italia", 41.8933, 12.4829)

data class SettingsState(
    val place: Place = DefaultPlace,
    val unit: TempUnit = TempUnit.CELSIUS,
    val use24h: Boolean = true,
    val wallpaper: Int = 0,
    val hidden: Set<String> = emptySet(),
    val showPhoneApps: Boolean = true,
    /** Last Sender address typed in the cast page. */
    val castHost: String = "",
    /** Name shown on other TVs. Blank = use the Android device name. */
    val deviceName: String = "",
)

/** Settings in SharedPreferences, exposed as a flow so the UI follows every change. */
class SettingsStore(private val prefs: SharedPreferences) {
    private val _state = MutableStateFlow(read())
    val state: StateFlow<SettingsState> = _state.asStateFlow()

    fun update(transform: (SettingsState) -> SettingsState) {
        val next = transform(_state.value)
        if (next == _state.value) return
        write(next)
        _state.value = next
    }

    private fun read(): SettingsState {
        val d = SettingsState()
        val name = prefs.getString(K_PLACE_NAME, null)
        val lat = prefs.getString(K_PLACE_LAT, null)?.toDoubleOrNull()
        val lon = prefs.getString(K_PLACE_LON, null)?.toDoubleOrNull()
        val place = if (name != null && lat != null && lon != null) {
            Place(name, prefs.getString(K_PLACE_REGION, null), prefs.getString(K_PLACE_COUNTRY, null), lat, lon)
        } else d.place
        return SettingsState(
            place = place,
            unit = prefs.getString(K_UNIT, null)?.let { runCatching { TempUnit.valueOf(it) }.getOrNull() } ?: d.unit,
            use24h = prefs.getBoolean(K_24H, d.use24h),
            wallpaper = prefs.getInt(K_WALLPAPER, d.wallpaper),
            hidden = prefs.getStringSet(K_HIDDEN, null)?.toSet() ?: d.hidden,
            showPhoneApps = prefs.getBoolean(K_PHONE_APPS, d.showPhoneApps),
            castHost = prefs.getString(K_CAST_HOST, null) ?: d.castHost,
            deviceName = prefs.getString(K_DEVICE_NAME, null) ?: d.deviceName,
        )
    }

    private fun write(s: SettingsState) {
        prefs.edit()
            .putString(K_PLACE_NAME, s.place.name)
            .putString(K_PLACE_REGION, s.place.region)
            .putString(K_PLACE_COUNTRY, s.place.country)
            .putString(K_PLACE_LAT, s.place.latitude.toString())
            .putString(K_PLACE_LON, s.place.longitude.toString())
            .putString(K_UNIT, s.unit.name)
            .putBoolean(K_24H, s.use24h)
            .putInt(K_WALLPAPER, s.wallpaper)
            .putStringSet(K_HIDDEN, HashSet(s.hidden)) // SharedPreferences must get a fresh set
            .putBoolean(K_PHONE_APPS, s.showPhoneApps)
            .putString(K_CAST_HOST, s.castHost)
            .putString(K_DEVICE_NAME, s.deviceName)
            .apply()
    }

    private companion object {
        const val K_PLACE_NAME = "place_name"
        const val K_PLACE_REGION = "place_region"
        const val K_PLACE_COUNTRY = "place_country"
        const val K_PLACE_LAT = "place_lat"
        const val K_PLACE_LON = "place_lon"
        const val K_UNIT = "unit"
        const val K_24H = "use_24h"
        const val K_WALLPAPER = "wallpaper"
        const val K_HIDDEN = "hidden"
        const val K_PHONE_APPS = "show_phone_apps"
        const val K_CAST_HOST = "cast_host"
        const val K_DEVICE_NAME = "device_name"
    }
}
