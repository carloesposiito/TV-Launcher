package it.tvlauncher.home.ui

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.tvlauncher.home.HomeViewModel
import it.tvlauncher.home.SearchState
import it.tvlauncher.home.cast.Cast
import it.tvlauncher.home.cast.CastStatus
import it.tvlauncher.home.cast.DeviceName
import it.tvlauncher.home.cast.discovery.CastPeer
import it.tvlauncher.home.cast.discovery.DiscoveryScanner
import it.tvlauncher.home.cast.discovery.PeerList
import it.tvlauncher.home.data.TempUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

private enum class Page(val title: String) {
    Menu("Impostazioni"),
    Place("Luogo del meteo"),
    Apps("App visibili"),
    Wallpaper("Sfondo"),
    Cast("Trasmissione schermo"),
}

@Composable
fun SettingsScreen(
    vm: HomeViewModel,
    accent: Color,
    onOpenSystemSettings: () -> Unit,
    onStartCast: () -> Unit,
    onStopCast: () -> Unit,
    onWatchCast: (host: String, port: Int) -> Unit,
) {
    // Opened from the TVAirCast tile: start on the cast page and let Back return straight to the home screen.
    val fromCastTile = remember { vm.takeCastStart() }
    var page by remember { mutableStateOf(if (fromCastTile) Page.Cast else Page.Menu) }
    // Registered after the root handler, so it wins and steps back one page first.
    BackHandler(enabled = page != Page.Menu) {
        vm.clearSearch()
        if (fromCastTile && page == Page.Cast) vm.showSettings.value = false else page = Page.Menu
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            .padding(horizontal = 140.dp, vertical = 44.dp),
    ) {
        Text(page.title, color = Color.White, fontSize = 42.sp, fontWeight = FontWeight.Light)
        Spacer(Modifier.height(24.dp))
        when (page) {
            Page.Menu -> Menu(vm, accent, onOpenSystemSettings) { page = it }
            Page.Place -> PlacePage(vm, accent) { page = Page.Menu }
            Page.Apps -> AppsPage(vm, accent)
            Page.Wallpaper -> WallpaperPage(vm, accent)
            Page.Cast -> CastPage(vm, accent, onStartCast, onStopCast, onWatchCast)
        }
    }
}

@Composable
private fun Menu(vm: HomeViewModel, accent: Color, onOpenSystemSettings: () -> Unit, go: (Page) -> Unit) {
    val s by vm.settings.state.collectAsState()
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }

    val sending by Cast.sending.collectAsState()
    val hiddenCount = s.hidden.size
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
        item { SettingRow("Luogo del meteo", s.place.display, accent, { go(Page.Place) }, Modifier.focusRequester(first)) }
        item {
            SettingRow("Temperatura", s.unit.symbol, accent, {
                vm.settings.update { it.copy(unit = if (it.unit == TempUnit.CELSIUS) TempUnit.FAHRENHEIT else TempUnit.CELSIUS) }
            })
        }
        item {
            SettingRow("Orologio", if (s.use24h) "24 ore" else "12 ore", accent, {
                vm.settings.update { it.copy(use24h = !it.use24h) }
            })
        }
        item { SettingRow("Sfondo", Wallpapers[s.wallpaper.coerceIn(0, Wallpapers.lastIndex)].name, accent, { go(Page.Wallpaper) }) }
        item { SettingRow("App visibili", if (hiddenCount == 0) "Tutte" else "$hiddenCount nascoste", accent, { go(Page.Apps) }) }
        item {
            SettingRow("App per telefono", if (s.showPhoneApps) "Mostrate" else "Nascoste", accent, {
                vm.settings.update { it.copy(showPhoneApps = !it.showPhoneApps) }
            })
        }
        item { SettingRow("Trasmissione schermo", if (sending) "In corso" else "Spenta", accent, { go(Page.Cast) }) }
        item { SettingRow("Impostazioni di sistema", "Rete, audio, schermo", accent, onOpenSystemSettings) }
    }
}

@Composable
private fun CastPage(
    vm: HomeViewModel,
    accent: Color,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onWatch: (host: String, port: Int) -> Unit,
) {
    val context = LocalContext.current
    val sending by Cast.sending.collectAsState()
    val viewers by Cast.viewers.collectAsState()
    val address by vm.address.collectAsState()
    val saved by vm.settings.state.collectAsState()
    val ownIp = CastStatus.ip(address)
    var host by remember { mutableStateOf(saved.castHost) }
    // Blank in the settings means "not customised": show the Android name, which is what gets sent.
    var name by remember { mutableStateOf(saved.deviceName.ifBlank { DeviceName.default(context) }) }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }

    // Ask the LAN who is sharing while this page is open. Cancelled when the page closes.
    val peerList = remember { PeerList(PEER_TTL_MS) }
    var peers by remember { mutableStateOf(emptyList<CastPeer>()) }
    LaunchedEffect(Unit) {
        while (isActive) {
            val found = withContext(Dispatchers.IO) { runCatching { DiscoveryScanner.scan(context) }.getOrDefault(emptyList()) }
            peers = peerList.update(found, SystemClock.elapsedRealtime()).filter { it.host != ownIp }
            delay(SCAN_PAUSE_MS)
        }
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
        item { Hint("Nome di questa TV, visibile sulle altre") }
        item {
            // No initial focus here: focusing a text field pops the on-screen keyboard open on a TV.
            CastTextField(name, "Nome della TV", KeyboardType.Text) {
                name = it.take(DeviceName.MAX_CHARS)
                vm.settings.update { s -> s.copy(deviceName = name.trim()) }
            }
        }
        item { Hint("Questa TV: ${ownIp ?: "non connessa"}") }
        if (sending && ownIp != null) item { CastStatusLine(ownIp, viewers) }
        item {
            SettingRow(
                "Trasmetti questo schermo", if (sending) "Ferma" else "Avvia", accent,
                { if (sending) onStop() else onStart() }, focusRequester = first,
            )
        }
        item { Hint(if (peers.isEmpty()) "Cerco TV che trasmettono…" else "TV che trasmettono ora") }
        items(peers, key = { it.host }) { p ->
            SettingRow(p.name, p.host, accent, {
                vm.settings.update { it.copy(castHost = p.host) }
                onWatch(p.host, p.port)
            })
        }
        item { Hint("Oppure scrivi l'IP di una TV") }
        item { CastTextField(host, "IP della TV, es. 192.168.1.20", KeyboardType.Uri) { host = it } }
        item {
            SettingRow("Guarda", host.trim().ifEmpty { "—" }, accent, {
                val h = host.trim()
                if (h.isNotEmpty()) {
                    vm.settings.update { it.copy(castHost = h) }
                    onWatch(h, Cast.PORT)
                }
            })
        }
    }
}

private const val SCAN_PAUSE_MS = 800L
private const val PEER_TTL_MS = 6_000L

@Composable
private fun CastTextField(
    value: String,
    placeholder: String,
    keyboard: KeyboardType,
    focusRequester: FocusRequester? = null,
    onChange: (String) -> Unit,
) {
    val focus = LocalFocusManager.current
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        textStyle = TextStyle(color = Color.White, fontSize = 28.sp),
        cursorBrush = SolidColor(Color.White),
        keyboardOptions = KeyboardOptions(keyboardType = keyboard, imeAction = ImeAction.Done),
        modifier = Modifier
            .fillMaxWidth()
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            // The text field swallows D-pad keys; move focus explicitly.
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.DirectionDown -> focus.moveFocus(FocusDirection.Down)
                    Key.DirectionUp -> focus.moveFocus(FocusDirection.Up)
                    else -> false
                }
            },
        decorationBox = { inner ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.14f))
                    .padding(horizontal = 22.dp, vertical = 16.dp),
            ) {
                if (value.isEmpty()) Text(placeholder, color = Color.White.copy(alpha = 0.5f), fontSize = 28.sp)
                inner()
            }
        },
    )
}

@Composable
private fun PlacePage(vm: HomeViewModel, accent: Color, done: () -> Unit) {
    val state by vm.search.collectAsState()
    val current by vm.settings.state.collectAsState()
    var query by remember { mutableStateOf("") }
    val field = remember { FocusRequester() }
    val firstResult = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) {
        runCatching { field.requestFocus() }
        keyboard?.show()
    }
    // Search shortly after typing stops, so the user never has to find a "search" key on the remote.
    LaunchedEffect(query) {
        delay(600)
        vm.searchPlaces(query)
    }

    Text("Ora: ${current.place.display}", color = Color.White.copy(alpha = 0.7f), fontSize = 20.sp)
    Spacer(Modifier.height(12.dp))
    BasicTextField(
        value = query,
        onValueChange = { query = it },
        singleLine = true,
        textStyle = TextStyle(color = Color.White, fontSize = 28.sp),
        cursorBrush = SolidColor(Color.White),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { vm.searchPlaces(query) }),
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(field)
            // The text field swallows D-pad DOWN; hand focus to the first result explicitly.
            .onPreviewKeyEvent { e ->
                val hasResults = (state as? SearchState.Results)?.places?.isNotEmpty() == true
                if (hasResults && e.type == KeyEventType.KeyDown && e.key == Key.DirectionDown) {
                    runCatching { firstResult.requestFocus() }.isSuccess
                } else {
                    false
                }
            },
        decorationBox = { inner ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.14f))
                    .padding(horizontal = 22.dp, vertical = 16.dp),
            ) {
                if (query.isEmpty()) Text("Scrivi il nome di una città", color = Color.White.copy(alpha = 0.5f), fontSize = 28.sp)
                inner()
            }
        },
    )
    Spacer(Modifier.height(16.dp))

    when (val st = state) {
        SearchState.Idle -> Hint("Almeno due lettere. I risultati compaiono da soli.")
        SearchState.Loading -> Hint("Cerco…")
        SearchState.Failed -> Hint("Ricerca non riuscita. Controlla la connessione.")
        is SearchState.Results -> if (st.places.isEmpty()) {
            Hint("Nessun risultato.")
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                itemsIndexed(st.places, key = { _, it -> "${it.latitude},${it.longitude}" }) { i, p ->
                    SettingRow(p.name, listOfNotNull(p.region, p.country).joinToString(", "), accent, {
                        vm.settings.update { it.copy(place = p) }
                        vm.clearSearch()
                        done()
                    }, focusRequester = if (i == 0) firstResult else null)
                }
            }
        }
    }
}

@Composable
private fun AppsPage(vm: HomeViewModel, accent: Color) {
    val apps by vm.manageableApps.collectAsState()
    val s by vm.settings.state.collectAsState()
    if (apps.isEmpty()) {
        Hint("Nessuna app trovata.")
        return
    }
    val first = remember { FocusRequester() }
    LaunchedEffect(apps.isNotEmpty()) { runCatching { first.requestFocus() } }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
        items(apps, key = { it.key }) { app ->
            val hidden = app.key in s.hidden
            FocusSurface(
                accent = accent,
                onClick = {
                    vm.settings.update { st -> st.copy(hidden = if (hidden) st.hidden - app.key else st.hidden + app.key) }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp),
                shape = RoundedCornerShape(16.dp),
                focusedScale = 1.03f,
                focusRequester = if (app.key == apps.first().key) first else null,
            ) {
                Row(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    app.icon?.let { Image(it, null, Modifier.size(42.dp)) } ?: Spacer(Modifier.size(42.dp))
                    Spacer(Modifier.width(18.dp))
                    Text(
                        app.label, color = Color.White.copy(alpha = if (hidden) 0.5f else 1f), fontSize = 24.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                    Text(if (hidden) "Nascosta" else "Visibile", color = Color.White.copy(alpha = if (hidden) 0.5f else 0.8f), fontSize = 20.sp)
                }
            }
        }
    }
}

@Composable
private fun WallpaperPage(vm: HomeViewModel, accent: Color) {
    val s by vm.settings.state.collectAsState()
    val current = s.wallpaper.coerceIn(0, Wallpapers.lastIndex)
    val selectedFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { selectedFocus.requestFocus() } }

    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        contentPadding = PaddingValues(10.dp),
    ) {
        items(Wallpapers.indices.toList()) { i ->
            val w = Wallpapers[i]
            FocusSurface(
                accent = w.accent,
                onClick = { vm.settings.update { it.copy(wallpaper = i) } },
                modifier = Modifier.aspectRatio(16f / 9f),
                shape = RoundedCornerShape(18.dp),
                selected = i == current,
                focusedScale = 1.05f,
                focusRequester = if (i == current) selectedFocus else null,
            ) {
                WallpaperBackground(w, Modifier.fillMaxSize())
                Text(
                    if (i == current) "${w.name}  (in uso)" else w.name,
                    color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(14.dp),
                )
            }
        }
    }
}

@Composable
private fun SettingRow(title: String, value: String, accent: Color, onClick: () -> Unit, modifier: Modifier = Modifier, focusRequester: FocusRequester? = null) {
    FocusSurface(
        accent = accent,
        onClick = onClick,
        focusRequester = focusRequester,
        modifier = modifier
            .fillMaxWidth()
            .height(68.dp),
        shape = RoundedCornerShape(16.dp),
        focusedScale = 1.03f,
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = Color.White, fontSize = 24.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(value, color = Color.White.copy(alpha = 0.75f), fontSize = 22.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, color = Color.White.copy(alpha = 0.6f), fontSize = 22.sp)
}
