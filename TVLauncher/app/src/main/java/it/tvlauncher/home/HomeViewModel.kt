package it.tvlauncher.home

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import it.tvlauncher.home.data.AppEntry
import it.tvlauncher.home.data.AppOrdering
import it.tvlauncher.home.data.AppRepository
import it.tvlauncher.home.data.SettingsStore
import it.tvlauncher.home.data.TempUnit
import it.tvlauncher.home.network.DeviceAddress
import it.tvlauncher.home.weather.Place
import it.tvlauncher.home.weather.Weather
import it.tvlauncher.home.weather.WeatherClient
import it.tvlauncher.home.weather.WeatherParser
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

sealed interface WeatherUi {
    data object Loading : WeatherUi
    data class Ready(val weather: Weather, val stale: Boolean) : WeatherUi
    data object Unavailable : WeatherUi
}

sealed interface SearchState {
    data object Idle : SearchState
    data object Loading : SearchState
    data class Results(val places: List<Place>) : SearchState
    data object Failed : SearchState
}

class HomeViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("launcher", Context.MODE_PRIVATE)
    private val repo = AppRepository(app)

    val settings = SettingsStore(prefs)

    private val allApps = MutableStateFlow<List<AppEntry>>(emptyList())

    /** Apps shown on the home grid: phone-style apps and hidden ones are filtered out per settings. */
    val visibleApps: StateFlow<List<AppEntry>> = combine(allApps, settings.state) { apps, s ->
        AppOrdering.visible(
            items = apps.filter { s.showPhoneApps || it.leanback },
            key = { it.key },
            label = { it.label },
            hidden = s.hidden,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Everything the user could hide, in display order (hidden ones included). */
    val manageableApps: StateFlow<List<AppEntry>> = combine(allApps, settings.state) { apps, s ->
        AppOrdering.visible(
            items = apps.filter { s.showPhoneApps || it.leanback },
            key = { it.key },
            label = { it.label },
            hidden = emptySet(),
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _weather = MutableStateFlow<WeatherUi>(WeatherUi.Loading)
    val weather: StateFlow<WeatherUi> = _weather.asStateFlow()

    private val _address = MutableStateFlow<String?>(null)
    /** "ip[:port]" of this box on the LAN, or null when offline. */
    val address: StateFlow<String?> = _address.asStateFlow()
    private val stopWatchingAddress = DeviceAddress.watch(app) { _address.value = it }

    val showSettings = MutableStateFlow(false)

    private var castFirst = false

    /** Opens the settings straight on the cast page (the TVAirCast tile on the home screen). */
    fun openCast() {
        castFirst = true
        showSettings.value = true
    }

    /** True once if the settings were opened by [openCast]; the settings screen starts on the cast page. */
    fun takeCastStart(): Boolean = castFirst.also { castFirst = false }

    /** Bumped each time the HOME button brings the launcher forward, to reset focus to the first app. */
    private val _homePresses = MutableStateFlow(0)
    val homePresses: StateFlow<Int> = _homePresses.asStateFlow()

    private val _search = MutableStateFlow<SearchState>(SearchState.Idle)
    val search: StateFlow<SearchState> = _search.asStateFlow()
    private var searchJob: Job? = null

    init {
        refreshApps()
        viewModelScope.launch {
            settings.state.map { it.place to it.unit }.distinctUntilChanged().collectLatest { (place, unit) ->
                showCached(place, unit)
                while (isActive) {
                    val ok = fetch(place, unit)
                    delay(if (ok) REFRESH_MS else RETRY_MS)
                }
            }
        }
    }

    override fun onCleared() {
        stopWatchingAddress()
    }

    fun refreshApps() {
        viewModelScope.launch { allApps.value = repo.load() }
    }

    fun onHomePressed() {
        showSettings.value = false
        _homePresses.value += 1
    }

    fun searchPlaces(query: String) {
        searchJob?.cancel()
        val q = query.trim()
        if (q.length < 2) {
            _search.value = SearchState.Idle
            return
        }
        searchJob = viewModelScope.launch {
            _search.value = SearchState.Loading
            _search.value = try {
                SearchState.Results(WeatherClient.search(q))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SearchState.Failed
            }
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        _search.value = SearchState.Idle
    }

    private fun cacheKey(place: Place, unit: TempUnit) = "${place.latitude},${place.longitude},${unit.name}"

    private fun showCached(place: Place, unit: TempUnit) {
        val raw = prefs.getString(CACHE_JSON, null)
        val key = prefs.getString(CACHE_KEY, null)
        val time = prefs.getLong(CACHE_TIME, 0L)
        _weather.value = if (raw != null && key == cacheKey(place, unit)) {
            runCatching { WeatherParser.parse(raw, time) }.fold(
                onSuccess = { WeatherUi.Ready(it, stale = true) },
                onFailure = { WeatherUi.Loading },
            )
        } else {
            WeatherUi.Loading
        }
    }

    /** Fetches and publishes the forecast. Returns false on failure, keeping the last data as stale. */
    private suspend fun fetch(place: Place, unit: TempUnit): Boolean = try {
        val now = System.currentTimeMillis()
        val raw = WeatherClient.forecastJson(place, unit)
        val weather = WeatherParser.parse(raw, now)
        prefs.edit()
            .putString(CACHE_JSON, raw)
            .putString(CACHE_KEY, cacheKey(place, unit))
            .putLong(CACHE_TIME, now)
            .apply()
        _weather.value = WeatherUi.Ready(weather, stale = false)
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        _weather.value = when (val cur = _weather.value) {
            is WeatherUi.Ready -> cur.copy(stale = true)
            else -> WeatherUi.Unavailable
        }
        false
    }

    private companion object {
        const val REFRESH_MS = 30 * 60 * 1000L
        const val RETRY_MS = 2 * 60 * 1000L
        const val CACHE_JSON = "weather_json"
        const val CACHE_KEY = "weather_key"
        const val CACHE_TIME = "weather_time"
    }
}
